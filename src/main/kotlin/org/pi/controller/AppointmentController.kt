package org.pi.controller

import jakarta.ws.rs.*
import jakarta.ws.rs.core.MediaType
import org.pi.model.*
import org.pi.usecase.AppointmentUseCase
import org.pi.utils.invalid
import java.time.LocalDateTime

@Path("/appointment")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
class AppointmentController(private val appointments: AppointmentUseCase) {
    @POST @Path("/register") fun register(body: Appointment) = appointments.insert(body)
    @POST @Path("/edit") fun edit(body: Appointment) = appointments.edit(body)
    @GET @Path("/list") fun list(
        @QueryParam("start") start: String?,
        @QueryParam("end") end: String?,
        @QueryParam("patientId") patientId: String?,
    ) = appointments.list(parse(start), parse(end), patientId?.trim()?.ifEmpty { null }?.let { it.toIntOrNull() ?: invalid("Paciente inválido.") })
    @GET @Path("/patient/{patientId}/clinical-history")
    fun clinicalHistory(@PathParam("patientId") patientId: Int) = appointments.clinicalHistory(patientId)
    @PATCH @Path("/patient/{patientId}/clinical-history/{id}")
    fun clinicalDescription(@PathParam("patientId") patientId: Int, @PathParam("id") id: Int, body: ClinicalDescriptionChange) =
        appointments.clinicalDescription(patientId, id, body)
    @GET @Path("/details/{id}") fun details(@PathParam("id") id: Int) = appointments.details(id)
    @DELETE @Path("/delete/{id}") fun delete(@PathParam("id") id: Int) = appointments.delete(id)
    @PATCH @Path("/{id}/status") fun status(@PathParam("id") id: Int, body: StatusChange) = appointments.status(id, body)
    @PATCH @Path("/{id}/schedule") fun schedule(@PathParam("id") id: Int, body: ScheduleChange) = appointments.schedule(id, body)
    private fun parse(value: String?): LocalDateTime? = value?.let {
        try { LocalDateTime.parse(it) } catch (_: java.time.format.DateTimeParseException) { invalid("Data/hora inválida. Use ISO 8601 sem fuso.") }
    }
}
