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
        appointments.persistAndFlush(entity)
        accounts.sync(entity, snapshot(entity))
        return dto(entity)
    }
    @Transactional
    fun findAll(start: LocalDateTime?, end: LocalDateTime?): List<Appointment> {
        if (start != null && end != null && !end.isAfter(start)) invalid("Intervalo inválido.")
        return appointments.listAll().filter {
            (end == null || it.start.isBefore(end)) && (start == null || effectiveEnd(it).isAfter(start))
        }.sortedBy { it.start }.map { dto(it) }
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
        accounts.sync(entity, snapshot(entity))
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
    @Transactional
    fun history(patientId: Int): List<AttendanceHistory> {
        val patient = patients.findById(patientId) ?: missing("Paciente")
        return appointments.listAll().filter {
            it.patient?.id == patientId || (it.patient == null && it.patientCpf == patient.document)
        }.sortedByDescending { it.start }.map {
            val appointment = dto(it)
            AttendanceHistory(it.id, it.patient?.id, appointment.patientCpf, it.start,
                appointment.status!!, it.professional?.name, appointment.procedures!!.map { item -> item.description!! }, it.notes)
        }
    }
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
        val professional = entity.professional ?: return
        // Serialize reservations for the same professional, including concurrent requests.
        users.findById(professional.id, LockModeType.PESSIMISTIC_WRITE)
        if (entity.statusCode == 2) return
        val collision = appointments.find("professional.id = ?1 and statusCode <> 2", professional.id)
            .list<AppointmentJPA>().any {
                it.id != entity.id && it.start.isBefore(effectiveEnd(entity)) && effectiveEnd(it).isAfter(entity.start)
            }
        if (collision) conflict("Profissional já possui atendimento nesse horário.")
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
        professionalUserId = entity.professional?.id, notes = entity.notes,
    )
}
