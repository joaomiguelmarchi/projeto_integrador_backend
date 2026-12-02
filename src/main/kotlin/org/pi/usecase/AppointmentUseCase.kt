package org.pi.usecase

import jakarta.enterprise.context.ApplicationScoped
import org.pi.model.*
import org.pi.repository.AppointmentRepository
import org.pi.utils.entities.DefaultResponse
import java.time.LocalDateTime

@ApplicationScoped
class AppointmentUseCase(private val repository: AppointmentRepository) {
    fun insert(body: Appointment) = DefaultResponse(repository.insert(body))
    fun list(start: LocalDateTime? = null, end: LocalDateTime? = null, patientId: Int? = null) =
        DefaultResponse(repository.findAll(start, end, patientId))
    fun clinicalHistory(patientId: Int) = DefaultResponse(repository.clinicalHistory(patientId))
    fun clinicalDescription(patientId: Int, id: Int, body: ClinicalDescriptionChange) =
        DefaultResponse(repository.clinicalDescription(patientId, id, body))
    fun details(id: Int) = DefaultResponse(repository.findById(id))
    fun edit(body: Appointment) = DefaultResponse(repository.update(body))
    fun delete(id: Int) = DefaultResponse(repository.softDelete(id))
    fun status(id: Int, body: StatusChange) = DefaultResponse(repository.status(id, body))
    fun schedule(id: Int, body: ScheduleChange) = DefaultResponse(repository.schedule(id, body))
}
