package org.pi.repository

import jakarta.enterprise.context.ApplicationScoped
import jakarta.transaction.Transactional
import jakarta.persistence.LockModeType
import org.pi.model.*
import org.pi.service.ProcedureItems
import org.pi.usecase.AccountUseCase
import org.pi.utils.*
import java.time.LocalDateTime

@ApplicationScoped
class AppointmentRepository(
    private val em: jakarta.persistence.EntityManager,
    private val appointments: AppointmentRepositoryJPA,
    private val patients: PatientRepositoryJPA,
    private val users: UserRepositoryJPA,
    private val items: ProcedureItems,
    private val accounts: AccountUseCase,
) {
    private val statuses = mapOf(1 to "PENDENTE", 2 to "CANCELADO", 3 to "CONFIRMADO", 4 to "REALIZADO")

    @Transactional
    fun insert(body: Appointment): Appointment {
        val entity = AppointmentJPA()
        applyChanges(entity, body)
        body.quotationId?.let { id ->
            val quotation = em.find(QuotationJPA::class.java, id, LockModeType.PESSIMISTIC_WRITE) ?: missing("Orçamento")
            if (quotation.status !in setOf("PENDENTE", "APROVADO") || quotation.patient?.id != entity.patient?.id || entity.patient == null)
                invalid("Orçamento indisponível para este paciente.")
            entity.quotation = quotation
            entity.plannedProceduresJson = entity.proceduresJson
        }
        appointments.persistAndFlush(entity)
        accounts.sync(entity, snapshot(entity))
        return dto(entity)
    }
    @Transactional
    fun findAll(start: LocalDateTime?, end: LocalDateTime?, patientId: Int? = null): List<Appointment> {
        if (start != null && end != null && !end.isAfter(start)) invalid("Intervalo inválido.")
        // Com paciente: inclui atendimentos avulsos (sem vínculo) cujo CPF corresponde ao do paciente.
        val patient = patientId?.let { patients.findById(it) ?: patientNotFound() }
        val result = appointments.listAll().filter {
            (end == null || it.start.isBefore(end)) && (start == null || effectiveEnd(it).isAfter(start)) &&
                (patient == null || it.patient?.id == patient.id || (it.patient == null && it.patientCpf == patient.document))
        }
        // Histórico do paciente: mais recente primeiro; agenda: ordem cronológica.
        return (if (patient != null) result.sortedByDescending { it.start } else result.sortedBy { it.start }).map { dto(it) }
    }
    @Transactional
    fun clinicalHistory(patientId: Int): List<ClinicalHistoryEntry> {
        val patient = patients.findById(patientId) ?: patientNotFound()
        val cpf = patient.document.orEmpty()
        return appointments.list("statusCode = 4 and (patient.id = ?1 or (patient is null and patientCpf <> '' and patientCpf = ?2)) order by start desc, id desc", patientId, cpf)
            .map { ClinicalHistoryEntry(dto(it), it.clinicalDescription.orEmpty()) }
    }

    @Transactional
    fun clinicalDescription(patientId: Int, id: Int, body: ClinicalDescriptionChange): String {
        val patient = patients.findById(patientId) ?: patientNotFound()
        val appointment = entity(id)
        val linked = appointment.patient?.id == patientId ||
            (appointment.patient == null && !patient.document.isNullOrBlank() && appointment.patientCpf == patient.document)
        if (!linked) missing("Atendimento")
        if (appointment.statusCode != 4) invalid("Somente atendimentos realizados possuem histórico clínico.")
        val description = body.description ?: invalid("Informe a descrição.")
        if (description.length > 10000) invalid("A descrição deve ter até 10000 caracteres.")
        val current = appointment.clinicalDescription.orEmpty()
        if (current != body.previous && current != description)
            throw ApiException(409, "CLINICAL_NOTE_CHANGED", "A descrição mudou. Copie seu texto e reabra o histórico antes de salvar.")
        appointment.clinicalDescription = description
        return description
    }

    @Transactional
    fun findById(id: Int): Appointment = dto(entity(id))
    @Transactional
    fun update(body: Appointment): Appointment {
        val entity = entity(body.id ?: invalid("ID é obrigatório."))
        applyChanges(entity, body)
        accounts.sync(entity, snapshot(entity))
        return dto(entity)
    }
    @Transactional
    fun softDelete(id: Int): Boolean {
        val entity = entity(id)
        entity.statusCode = 2
        accounts.sync(entity, snapshot(entity))
        return true
    }
    @Transactional
    fun status(id: Int, body: StatusChange): Appointment {
        val entity = entity(id)
        entity.statusCode = statusCode(body.status)
        checkConflict(entity)
        accounts.sync(entity, snapshot(entity), body.adjustmentConfirmation, body.extraDueDate)
        return dto(entity)
    }
    @Transactional
    fun schedule(id: Int, body: ScheduleChange): Appointment {
        val entity = entity(id)
        entity.start = body.start ?: invalid("Início é obrigatório.")
        entity.end = body.end ?: invalid("Fim é obrigatório.")
        validateDates(entity)
        checkConflict(entity)
        return dto(entity)
    }
    /**
     * Gera um atendimento PENDENTE a partir de um orçamento APROVADO (o chamador deve ter o orçamento travado).
     * Um orçamento só pode ter um atendimento ativo; se o anterior foi cancelado, é possível gerar outro.
     */
    @Transactional
    fun createFromQuotation(quotation: QuotationJPA, body: ScheduleChange): Appointment {
        if (quotation.status != "APROVADO")
            throw ApiException(409, "QUOTATION_NOT_APPROVED", "Somente orçamentos aprovados podem gerar agendamento.")
        val patient = quotation.patient
        if (patient != null && patient.statusCode != 0) invalid("Paciente inativo.")
        val entity = AppointmentJPA()
        entity.quotation = quotation
        entity.start = body.start ?: invalid("Início é obrigatório.")
        entity.end = body.end ?: invalid("Fim é obrigatório.")
        entity.patient = patient
        entity.patientName = required(quotation.patientName, "Nome do paciente", 150)
        entity.patientCpf = quotation.patientCpf ?: patient?.document
        entity.title = entity.patientName!!
        // Copia o snapshot do orçamento (valores históricos); orçamento sem itens vira um item único com o total.
        val snapshot = items.decode(quotation.proceduresJson).ifEmpty {
            listOf(ProcedureItem(id = 1, description = "Orçamento #%07d".format(quotation.id),
                value = quotation.totalValue, classification = "Orçamento"))
        }
        entity.proceduresJson = items.encode(snapshot)
        entity.plannedProceduresJson = entity.proceduresJson
        validateDates(entity)
        checkConflict(entity)
        appointments.persistAndFlush(entity)
        return dto(entity)
    }
    fun activeForQuotation(quotationId: Long): AppointmentJPA? =
        appointments.find("quotation.id = ?1 and statusCode <> 2", quotationId).firstResult()
    private fun entity(id: Int) = appointments.findById(id, LockModeType.PESSIMISTIC_WRITE) ?: missing("Atendimento")
    private fun statusCode(status: String?): Int = statuses.entries.firstOrNull { it.value == status }?.key
        ?: invalid("Status de atendimento inválido.")
    private fun effectiveEnd(entity: AppointmentJPA) = entity.end ?: entity.start.plusHours(1)
    private fun validateDates(entity: AppointmentJPA) {
        if (!effectiveEnd(entity).isAfter(entity.start)) invalid("Fim deve ser posterior ao início.")
    }
    private fun applyChanges(entity: AppointmentJPA, body: Appointment) {
        val old = snapshot(entity)
        entity.start = body.start ?: invalid("Início é obrigatório.")
        entity.end = body.end ?: invalid("Fim é obrigatório.")
        entity.statusCode = body.status?.let { statusCode(it) } ?: 1
        if (entity.statusCode !in statuses) invalid("Status de atendimento inválido.")
        entity.patient = body.patientId?.let {
            val patient = patients.findById(it) ?: missing("Paciente")
            if (patient.statusCode != 0 && entity.patient?.id != patient.id) invalid("Paciente inativo.")
            patient
        }
        entity.patientName = required(body.patientName ?: entity.patient?.name ?: body.title, "Nome do paciente", 150)
        entity.patientCpf = body.patientCpf?.takeIf { it.isNotBlank() }?.let { cpf(it) } ?: entity.patient?.document
        entity.title = body.title?.takeIf { it.isNotBlank() }?.let { required(it, "Título", 150) } ?: entity.patientName!!
        val requested = body.procedures ?: emptyList()
        if (requested.isEmpty()) invalid("Ao menos um procedimento é obrigatório.")
        val validated = items.validate(requested, old)
        entity.proceduresJson = items.encode(validated)
        entity.procedures.clear()
        entity.professional = body.professionalUserId?.let {
            users.findById(it)?.also { user -> if (user.statusCode != 0) invalid("Profissional inativo.") } ?: missing("Profissional")
        }
        entity.notes = body.notes?.also { if (it.length > 4000) invalid("Observações excedem 4000 caracteres.") }
        validateDates(entity)
        checkConflict(entity)
    }
    private fun checkConflict(entity: AppointmentJPA) {
        if (entity.statusCode == 2) return
        // Serialize reservations even when the clinic calendar has no appointments yet.
        em.createNativeQuery("insert into agenda_lock (id) values (1) on duplicate key update id = 1").executeUpdate()
        val overlaps = em.createQuery(
            "from AppointmentJPA a where a.id <> :id and a.statusCode <> 2 and a.start < :end " +
                "and (a.end > :start or (a.end is null and a.start > :legacyStart))",
            AppointmentJPA::class.java
        ).setParameter("id", entity.id).setParameter("start", entity.start)
            .setParameter("end", effectiveEnd(entity)).setParameter("legacyStart", entity.start.minusHours(1))
            .setLockMode(LockModeType.PESSIMISTIC_WRITE).setMaxResults(1).resultList
        if (overlaps.isNotEmpty()) conflict("Já existe um atendimento neste horário.")
    }
    private fun snapshot(entity: AppointmentJPA): List<ProcedureItem> =
        if (entity.proceduresJson != null) items.decode(entity.proceduresJson)
        else entity.procedures.mapIndexed { index, p ->
            ProcedureItem((index + 1).toLong(), p.id, "#%07d".format(p.id), p.name, p.value, p.type)
        }
    private fun dto(entity: AppointmentJPA) = Appointment(
        id = entity.id, code = "#%07d".format(entity.id),
        status = statuses[entity.statusCode] ?: "PENDENTE", start = entity.start, end = effectiveEnd(entity),
        title = entity.title, patientId = entity.patient?.id,
        patientName = entity.patientName ?: entity.patient?.name,
        patientCpf = entity.patientCpf ?: entity.patient?.document, procedures = snapshot(entity),
        professionalUserId = entity.professional?.id, professionalName = entity.professional?.name, notes = entity.notes,
        quotationId = entity.quotation?.id,
    )
}
