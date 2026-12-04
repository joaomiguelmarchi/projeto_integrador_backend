package org.pi.usecase

import jakarta.enterprise.context.ApplicationScoped
import jakarta.transaction.Transactional
import jakarta.persistence.EntityManager
import jakarta.persistence.LockModeType
import org.pi.model.*
import org.pi.repository.*
import org.pi.service.ProcedureItems
import org.pi.utils.*
import org.pi.utils.entities.DefaultResponse
import org.pi.utils.entities.Session
import java.time.Instant
import java.time.LocalDate
import java.math.BigDecimal

@ApplicationScoped
class QuotationUseCase(
    private val em: EntityManager, private val patients: PatientRepositoryJPA,
    private val items: ProcedureItems, private val session: Session,
    private val appointments: AppointmentRepository,
) {
    @Transactional
    fun list(): DefaultResponse<List<Quotation>> {
        // Atendimentos ativos por orçamento em uma única consulta, evitando N+1 na listagem.
        val scheduled = em.createQuery(
            "select a.quotation.id, a.id from AppointmentJPA a where a.quotation is not null and a.statusCode <> 2",
            Array<Any>::class.java,
        ).resultList.associate { (it[0] as Long) to (it[1] as Int) }
        return DefaultResponse(em.createQuery("from QuotationJPA order by id desc", QuotationJPA::class.java).resultList
            .map { dto(it, scheduled[it.id]) })
    }
    @Transactional
    fun details(id: Long) = DefaultResponse(dto(entity(id)))
    @Transactional
    fun register(body: Quotation): DefaultResponse<Quotation> {
        val entity = QuotationJPA()
        apply(entity, body)
        entity.createdByUserId = session.getUser().id
        em.persist(entity)
        em.flush()
        return DefaultResponse(dto(entity))
    }
    @Transactional
    fun edit(body: Quotation): DefaultResponse<Quotation> {
        val entity = entity(body.id ?: invalid("ID é obrigatório."))
        if (entity.status == "APROVADO") invalid("Reabra o orçamento antes de editar.")
        apply(entity, body)
        return DefaultResponse(dto(entity))
    }
    @Transactional
    fun status(id: Long, body: StatusChange): DefaultResponse<Quotation> {
        val entity = entity(id)
        transition(entity, body.status ?: invalid("Status é obrigatório."))
        return DefaultResponse(dto(entity))
    }
    /** Transforma um orçamento aprovado em agendamento (atendimento PENDENTE). */
    @Transactional
    fun appointment(id: Long, body: ScheduleChange?) =
        DefaultResponse(appointments.createFromQuotation(entity(id), body ?: ScheduleChange()))
    @Transactional
    fun delete(id: Long): DefaultResponse<Boolean> {
        transition(entity(id), "INATIVO")
        return DefaultResponse(true)
    }
    private fun entity(id: Long) = em.find(QuotationJPA::class.java, id, LockModeType.PESSIMISTIC_WRITE) ?: missing("Orçamento")
    private fun transition(entity: QuotationJPA, status: String) {
        if (status !in setOf("PENDENTE", "APROVADO", "REJEITADO", "INATIVO")) invalid("Status de orçamento inválido.")
        if (status != entity.status) {
            if (entity.id != 0L && (status in setOf("PENDENTE", "INATIVO") || entity.status == "APROVADO")) {
                val origin = "Agendamento gerado a partir do orçamento #%07d.".format(entity.id)
                val sessions = em.createQuery("from AppointmentJPA where quotation.id = :id or (quotation is null and notes = :origin)", AppointmentJPA::class.java)
                    .setParameter("id", entity.id).setParameter("origin", origin).setLockMode(LockModeType.PESSIMISTIC_WRITE).resultList
                val billed = em.createQuery("select count(a) from AccountJPA a join a.appointment ap where a.quotation.id = :id or ap.quotation.id = :id or (ap.quotation is null and ap.notes = :origin)", Long::class.javaObjectType)
                    .setParameter("id", entity.id).setParameter("origin", origin).singleResult
                if (status == "INATIVO" && sessions.any { it.statusCode != 2 })
                    conflict("Este orçamento possui um agendamento vinculado e não pode ser inativado.")
                if (sessions.any { it.statusCode == 4 } || billed > 0)
                    conflict("Este orçamento possui atendimento realizado ou conta gerada e não pode ser reaberto ou inativado.")
                if (status == "PENDENTE" && entity.status != "INATIVO") sessions.filter { it.statusCode in setOf(1, 3) }.forEach { it.statusCode = 2 }
            }
            if (entity.status == "INATIVO" && status != "PENDENTE") invalid("Reative o orçamento como pendente.")
            if (status in setOf("APROVADO", "REJEITADO") && entity.status != "PENDENTE")
                invalid("Somente orçamentos pendentes podem ser aprovados ou rejeitados.")
        }
        entity.status = status
        entity.updatedAt = Instant.now()
    }
    private fun apply(entity: QuotationJPA, body: Quotation) {
        val requestedStatus = body.status ?: "PENDENTE"
        transition(entity, requestedStatus)
        entity.patient = body.patientId?.let { patients.findById(it) ?: missing("Paciente") }
        entity.patientName = required(body.patientName ?: entity.patient?.name, "Nome do paciente")
        entity.patientCpf = body.patientCpf?.takeIf { it.isNotBlank() }?.let { cpf(it) } ?: entity.patient?.document
        entity.generationDate = body.generationDate ?: if (entity.id == 0L) LocalDate.now() else entity.generationDate
        val validated = items.validate(body.procedures, items.decode(entity.proceduresJson))
        val providedTotal = money(body.totalValue)
        entity.totalValue = if (providedTotal.signum() == 0 && validated.isNotEmpty())
            money(validated.fold(BigDecimal.ZERO) { sum, item -> sum + item.value!! }) else providedTotal
        if (validated.isEmpty() && entity.totalValue.signum() <= 0) invalid("Informe itens ou um total maior que zero.")
        entity.proceduresJson = items.encode(validated)
    }
    private fun dto(entity: QuotationJPA, appointmentId: Int? = appointments.activeForQuotation(entity.id)?.id) = Quotation(
        id = entity.id, code = "#%07d".format(entity.id), patientId = entity.patient?.id,
        patientName = entity.patientName, patientCpf = entity.patientCpf, status = entity.status,
        generationDate = entity.generationDate, totalValue = entity.totalValue, procedures = items.decode(entity.proceduresJson),
        appointmentId = appointmentId,
    )
}
