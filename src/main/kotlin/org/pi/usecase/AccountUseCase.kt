package org.pi.usecase

import jakarta.enterprise.context.ApplicationScoped
import jakarta.persistence.EntityManager
import jakarta.persistence.LockModeType
import jakarta.transaction.Transactional
import org.pi.model.*
import org.pi.repository.*
import org.pi.utils.*
import org.pi.utils.entities.DefaultResponse
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.ZoneId

@ApplicationScoped
class AccountUseCase(private val em: EntityManager, private val procedureItems: org.pi.service.ProcedureItems) {
    private val statuses = setOf("PENDENTE", "FATURADO", "INATIVO")

    @Transactional
    fun list(status: String?, patientId: Int?): DefaultResponse<List<ApiAccount>> {
        if (status != null && status !in statuses) invalid("Status de conta inválido.")

        val accounts = em.createQuery("from AccountJPA order by generatedAt desc, id desc", AccountJPA::class.java).resultList
            .filter { (status == null || it.status == status) && (patientId == null || it.patient?.id == patientId) }
        return DefaultResponse(accounts.map { dto(it) })
    }
    @Transactional
    fun debtors(): DefaultResponse<List<ApiAccount>> {
        val today = today()
        val accounts = em.createQuery("from AccountJPA where status = 'FATURADO'", AccountJPA::class.java).resultList
            .mapNotNull { account -> oldestOverdue(account, today)?.let { account to it } }
            .sortedBy { it.second }
        return DefaultResponse(accounts.map { dto(it.first) })
    }
    @Transactional
    fun details(id: Long) = DefaultResponse(dto(find(id)))

    @Transactional
    fun invoice(id: Long, body: InvoiceRequest?): DefaultResponse<ApiAccount> {
        val account = find(id, lock = true)
        if (account.status != "PENDENTE") invalidStatus("Apenas contas pendentes podem ser faturadas.")
        val installments = body?.installments ?: invalid("Informe a quantidade de parcelas.")
        val dates = body.dueDates ?: invalid("Informe os vencimentos.")
        if (dates.size != installments || dates.any { it == null }) invalid("Informe um vencimento para cada parcela.")
        run {
            if (installments !in 1..24) invalid("O número de parcelas deve estar entre 1 e 24.")
            val total = total(account)
            if (total.movePointRight(2).toBigInteger() < installments.toBigInteger()) invalid("Valor insuficiente para o número de parcelas.")
            account.payments.removeAll { it.status == "PENDENTE" }
            val base = total.divide(BigDecimal(installments), 2, RoundingMode.DOWN)
            val number = (account.payments.maxOfOrNull { it.installmentNumber } ?: 0)
            repeat(installments) { index ->
                val value = if (index == installments - 1) total - base * BigDecimal(installments - 1) else base
                account.payments.add(payment(account, number + index + 1, dates[index]!!, value))
            }
        }
        account.status = "FATURADO"
        account.invoicedAt = today()
        em.flush()
        return DefaultResponse(dto(account))
    }

    @Transactional
    fun editPayments(id: Long, body: EditPaymentsRequest?): DefaultResponse<ApiAccount> {
        val account = find(id, lock = true)
        val pending = account.payments.filter { it.status == "PENDENTE" }
        if (account.status != "FATURADO" || pending.isEmpty()) invalidStatus("Esta conta não possui parcelas editáveis.")
        if (body?.pendingIds?.sorted() != pending.map { it.id }.sorted())
            invalidStatus("Os pagamentos foram alterados. Abra a edição novamente.")
        val rows = body?.installments ?: invalid("Informe as parcelas.")
        val paidNumbers = account.payments.filter { it.status == "PAGO" }.map { it.installmentNumber }.toSet()
        if (rows.size !in 1..(24 - paidNumbers.size)) invalid("Quantidade de parcelas inválida.")
        val numbers = (1..24).filter { it !in paidNumbers }
        val replacements = rows.mapIndexed { index, row ->
            val amount = row?.value ?: invalid("Informe o valor da parcela.")
            if (amount.signum() <= 0 || amount.stripTrailingZeros().scale() > 2) invalid("Valor de parcela inválido.")
            payment(account, numbers[index], row.dueDate ?: invalid("Informe o vencimento."), amount)
        }
        if (replacements.sumOf { it.value }.compareTo(pending.sumOf { it.value }) != 0)
            invalid("A soma das parcelas deve corresponder ao saldo em aberto.")
        account.payments.removeAll(pending.toSet())
        account.payments.addAll(replacements)
        em.flush()
        return DefaultResponse(dto(account))
    }

    @Transactional
    fun pay(id: Long, paymentId: Long, body: PayRequest?): DefaultResponse<ApiAccount> {
        val account = find(id, lock = true)
        val paidAt = body?.paidAt ?: today()
        if (paidAt.isAfter(today())) invalid("A data de pagamento não pode ser futura.")
        if (account.status != "FATURADO") invalidStatus("Pagamentos só podem ser registrados em contas faturadas.")
        val payment = account.payments.firstOrNull { it.id == paymentId }
            ?: throw ApiException(404, "PAYMENT_NOT_FOUND", "Parcela não encontrada.")
        if (payment.status == "PAGO") throw ApiException(409, "PAYMENT_ALREADY_PAID", "Esta parcela já foi paga.")
        payment.status = "PAGO"
        payment.paidAt = paidAt
        return DefaultResponse(dto(account))
    }

    @Transactional
    fun delete(id: Long): DefaultResponse<Boolean> {
        val account = find(id, lock = true)
        if (account.status == "INATIVO") invalidStatus("Esta conta já está inativa.")
        inactivate(account)
        return DefaultResponse(true)
    }

    @Transactional
    fun reactivate(id: Long): DefaultResponse<ApiAccount> {
        val account = inactiveAccount(id)
        account.status = if (account.invoicedAt == null) "PENDENTE" else "FATURADO"
        account.inactivatedAt = null
        return DefaultResponse(dto(account))
    }

    @Transactional
    fun deletePermanent(id: Long): DefaultResponse<Boolean> {
        val account = inactiveAccount(id)
        if (account.invoicedAt != null) invalidStatus("Contas já faturadas não podem ser excluídas.")
        em.remove(account)
        return DefaultResponse(true)
    }

    private fun inactiveAccount(id: Long): AccountJPA {
        val account = find(id, lock = true)
        if (account.status != "INATIVO") invalidStatus("A conta precisa estar inativa.")
        return account
    }

    /** Keeps the account in sync with the appointment status; called inside the appointment's transaction. */
    fun sync(appointment: AppointmentJPA, items: List<ProcedureItem>, confirmation: String? = null, extraDueDate: LocalDate? = null) {
        if (appointment.statusCode != 4) {
            if (appointment.quotation == null && appointment.statusCode == 2) {
                em.createQuery("from AccountJPA where appointment.id = :id and quotation is null and status = 'PENDENTE'", AccountJPA::class.java)
                    .setParameter("id", appointment.id).resultList.forEach { inactivate(it) }
            }
            return
        }
        // Sessões antigas guardavam somente o código do orçamento nas observações.
        val legacyId = appointment.notes?.lineSequence()?.mapNotNull {
            Regex("Agendamento gerado a partir do orçamento #([0-9]+)\\.").matchEntire(it.trim())?.groupValues?.get(1)?.toLongOrNull()
        }?.firstOrNull()
        val quotation = appointment.quotation ?: legacyId?.let { id ->
            em.find(QuotationJPA::class.java, id, LockModeType.PESSIMISTIC_WRITE)?.takeIf { it.patient?.id == appointment.patient?.id }
        }
        if (quotation != null) {
            em.lock(quotation, LockModeType.PESSIMISTIC_WRITE)
            if (quotation.status != "APROVADO") invalid("A realização exige orçamento aprovado.")
            appointment.quotation = quotation
            val existing = em.createQuery("from AccountJPA where quotation.id = :id or appointment.quotation.id = :id or (appointment.quotation is null and appointment.notes = :origin)", AccountJPA::class.java)
                .setParameter("origin", "Agendamento gerado a partir do orçamento #%07d.".format(quotation.id))
                .setParameter("id", quotation.id).setLockMode(LockModeType.PESSIMISTIC_WRITE).resultList
            val account = if (existing.isEmpty()) create(appointment, items)
                else existing.firstOrNull { it.status != "INATIVO" } ?: return
            val before = total(account)
            syncExtraProcedures(account, appointment, quotation, items)
            if (account.status == "FATURADO") {
                adjustInstallment(account, appointment.id, total(account) - before, confirmation, extraDueDate)
            }
            return
        } else if (em.createQuery("select count(a) from AccountJPA a where a.appointment.id = :id", Long::class.javaObjectType)
            .setParameter("id", appointment.id).singleResult > 0) return
        create(appointment, items)
    }

    private fun adjustInstallment(account: AccountJPA, appointmentId: Int, difference: BigDecimal,
                                  confirmation: String?, extraDueDate: LocalDate?) {
        if (difference.signum() == 0) return
        if (difference.signum() < 0) invalidStatus("A redução de uma cobrança já faturada exige revisão financeira.")
        val pending = account.payments.filter { it.status == "PENDENTE" }.maxByOrNull { it.installmentNumber }
        fun amount(value: BigDecimal) = "R$ " + value.setScale(2).toPlainString().replace('.', ',')
        val items = account.procedures.filter { it.extraAppointmentId == appointmentId }
            .joinToString(", ") { "${it.quantity} × ${it.description}" }
        val impact = if (pending == null) "Será criada uma parcela adicional. Escolha o vencimento."
            else "A parcela ${pending.installmentNumber}, com vencimento em ${pending.dueDate}, passará de ${amount(pending.value)} para ${amount(pending.value + difference)}."
        val preview = "Conta #${account.id} • $items. Acréscimo de ${amount(difference)}. Novo total: ${amount(total(account))}. $impact"
        if (confirmation != preview) throw ApiException(409,
            if (pending == null) "EXTRA_DUE_DATE_REQUIRED" else "EXTRA_CONFIRMATION_REQUIRED", preview)
        if (pending != null) pending.value += difference
        else {
            val date = extraDueDate ?: invalid("Informe o vencimento da parcela adicional.")
            val next = (account.payments.maxOfOrNull { it.installmentNumber } ?: 0) + 1
            account.payments.add(payment(account, next, date, difference))
        }
    }

    private fun syncExtraProcedures(account: AccountJPA, appointment: AppointmentJPA,
                                    quotation: QuotationJPA, performed: List<ProcedureItem>) {
        val planned = procedureItems.decode(appointment.plannedProceduresJson ?: quotation.proceduresJson)
        fun identity(item: ProcedureItem): Any = item.procedureId ?: item.description.orEmpty()
        val remaining = planned.groupingBy(::identity).eachCount().toMutableMap()
        val extras = performed.filter { item ->
            val key = identity(item)
            val available = remaining.getOrDefault(key, 0)
            if (available > 0) remaining[key] = available - 1
            available == 0
        }.groupingBy { Triple(it.procedureId, it.description!!, it.value!!.setScale(2)) }.eachCount().toMutableMap()
        val previous = account.procedures.filter { it.extraAppointmentId == appointment.id }
        for (row in previous) {
            val quantity = extras.remove(Triple(row.procedureId, row.description, row.unitValue))
            if (quantity == null) account.procedures.remove(row) else row.quantity = quantity
        }
        for ((key, quantity) in extras) {
            account.procedures.add(AccountProcedureJPA().also {
                it.account = account
                it.extraAppointmentId = appointment.id
                it.procedureId = key.first
                it.description = key.second
                it.unitValue = key.third
                it.quantity = quantity
            })
        }
    }

    private fun create(appointment: AppointmentJPA, items: List<ProcedureItem>): AccountJPA {
        val account = AccountJPA()
        account.quotation = appointment.quotation
        account.appointment = appointment
        account.patient = appointment.patient
        account.patientName = appointment.patientName ?: appointment.patient?.name ?: appointment.title
        account.generatedAt = today()
        val budgetItems = appointment.quotation?.let { procedureItems.decode(it.proceduresJson) } ?: items
        budgetItems.groupBy { Triple(it.procedureId, it.description!!, it.value!!) }.forEach { (key, group) ->
            account.procedures.add(AccountProcedureJPA().also {
                it.account = account
                it.procedureId = key.first
                it.description = key.second
                it.unitValue = key.third
                it.quantity = group.size
            })
        }
        // Atendimento originado de orçamento: cobra o total acordado no orçamento, lançando a diferença como ajuste.
        appointment.quotation?.let { quotation ->
            val difference = quotation.totalValue.setScale(2) - total(account)
            if (difference.signum() != 0) account.procedures.add(AccountProcedureJPA().also {
                it.account = account
                it.description = (if (difference.signum() < 0) "Desconto" else "Ajuste") + " do orçamento #%07d".format(quotation.id)
                it.unitValue = difference
                it.quantity = 1
            })
        }
        em.persist(account)
        em.flush()
        return account
    }
    private fun payment(account: AccountJPA, number: Int, dueDate: LocalDate, value: BigDecimal) = AccountPaymentJPA().also {
        it.account = account
        it.installmentNumber = number
        it.dueDate = dueDate
        it.value = value
    }
    private fun inactivate(account: AccountJPA) {
        account.status = "INATIVO"
        account.inactivatedAt = today()
    }
    private fun find(id: Long, lock: Boolean = false) =
        (if (lock) em.find(AccountJPA::class.java, id, LockModeType.PESSIMISTIC_WRITE) else em.find(AccountJPA::class.java, id))
            ?: throw ApiException(404, "ACCOUNT_NOT_FOUND", "Conta não encontrada.")
    private fun invalidStatus(message: String): Nothing = throw ApiException(409, "ACCOUNT_INVALID_STATUS", message)
    private fun today(): LocalDate = LocalDate.now(ZoneId.of("America/Sao_Paulo"))
    private fun total(account: AccountJPA) =
        account.procedures.fold(BigDecimal.ZERO) { sum, it -> sum + it.unitValue * BigDecimal(it.quantity) }.setScale(2)
    private fun overdue(account: AccountJPA, today: LocalDate) =
        account.payments.filter { it.status == "PENDENTE" && it.dueDate.isBefore(today) }
    private fun oldestOverdue(account: AccountJPA, today: LocalDate) = overdue(account, today).minOfOrNull { it.dueDate }

    private fun dto(account: AccountJPA): ApiAccount {
        val today = today()
        val sum = { payments: List<AccountPaymentJPA> -> payments.fold(BigDecimal.ZERO) { s, it -> s + it.value }.setScale(2) }
        val patient = account.patient
        val phone = listOfNotNull(patient?.phoneNumber, patient?.commercialPhoneNumber, patient?.homePhoneNumber)
            .firstOrNull { it.isNotBlank() }
        return ApiAccount(
            id = account.id, code = "CTA-%06d".format(account.id), status = account.status,
            generatedAt = account.generatedAt, invoicedAt = account.invoicedAt,
            patientId = patient?.id, patientName = account.patientName, patientPhone = phone,
            appointmentId = account.appointment.id, appointmentCode = "#%07d".format(account.appointment.id),
            paymentMethod = account.paymentMethod,
            quotationId = account.quotation?.id ?: account.appointment.quotation?.id,
            totalValue = total(account),
            paidValue = sum(account.payments.filter { it.status == "PAGO" }),
            openValue = if (account.status == "PENDENTE") total(account) else sum(account.payments.filter { it.status == "PENDENTE" }),
            overdueValue = if (account.status != "FATURADO") BigDecimal.ZERO.setScale(2) else sum(overdue(account, today)),
            procedures = (account.quotation ?: account.appointment.quotation)?.let { quotation ->
                procedureItems.decode(quotation.proceduresJson).groupBy { Triple(it.procedureId, it.description!!, it.value!!) }
                    .entries.mapIndexed { index, (item, rows) -> ApiAccountProcedure(index.toLong() + 1, item.first, item.second, rows.size, item.third) } + account.procedures.filter { it.extraAppointmentId != null }.map {
                        ApiAccountProcedure(-it.id, it.procedureId, it.description, it.quantity, it.unitValue)
                    }
            } ?: account.procedures.map { ApiAccountProcedure(it.id, it.procedureId, it.description, it.quantity, it.unitValue) },
            payments = account.payments.sortedBy { it.installmentNumber }.map {
                ApiAccountPayment(it.id, it.installmentNumber, it.dueDate, it.value, it.status, it.paidAt)
            },
        )
    }
}
