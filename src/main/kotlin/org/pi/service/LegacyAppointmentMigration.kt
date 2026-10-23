package org.pi.service

import io.quarkus.runtime.StartupEvent
import jakarta.enterprise.context.ApplicationScoped
import jakarta.enterprise.event.Observes
import jakarta.transaction.Transactional
import org.pi.model.ProcedureItem
import org.pi.repository.AppointmentRepositoryJPA
import org.pi.repository.AppointmentJPA

/** Freeze legacy catalog values once, before new requests can edit procedures. */
@ApplicationScoped
class LegacyAppointmentMigration(private val appointments: AppointmentRepositoryJPA, private val items: ProcedureItems) {
    @Transactional
    fun onStart(@Observes event: StartupEvent) {
        appointments.find("proceduresJson is null").list<AppointmentJPA>().forEach { appointment ->
            appointment.end = appointment.end ?: appointment.start.plusHours(1)
            appointment.patientName = appointment.patientName ?: appointment.patient?.name ?: appointment.title
            appointment.patientCpf = appointment.patientCpf ?: appointment.patient?.document
            appointment.proceduresJson = items.encode(appointment.procedures.mapIndexed { index, p ->
                ProcedureItem((index + 1).toLong(), p.id, "#%07d".format(p.id), p.name, p.value, p.type)
            })
        }
    }
}
