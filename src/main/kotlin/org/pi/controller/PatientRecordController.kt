package org.pi.controller

import jakarta.ws.rs.*
import jakarta.ws.rs.core.MediaType
import jakarta.ws.rs.core.Response
import org.jboss.resteasy.reactive.RestForm
import org.jboss.resteasy.reactive.multipart.FileUpload
import org.pi.model.Anamnesis
import org.pi.service.ExamFiles
import org.pi.usecase.PatientRecordUseCase
import org.pi.utils.invalid
import java.nio.file.Files
import java.net.URLEncoder
import java.time.LocalDate

@Path("/patient-record")
@Produces(MediaType.APPLICATION_JSON)
class PatientRecordController(private val records: PatientRecordUseCase) {
    @GET @Path("/{patientId}")
    fun get(@PathParam("patientId") id: Int) = records.get(id)
    @POST @Path("/{patientId}/anamnesis") @Consumes(MediaType.APPLICATION_JSON)
    fun save(@PathParam("patientId") id: Int, body: Anamnesis) = records.save(id, body)
    @GET @Path("/{patientId}/attendances")
    fun history(@PathParam("patientId") id: Int) = records.history(id)
    @POST @Path("/{patientId}/exams") @Consumes(MediaType.MULTIPART_FORM_DATA)
    fun upload(
        @PathParam("patientId") id: Int,
        @RestForm("file") file: FileUpload?,
        @RestForm("type") type: String?,
        @RestForm("date") date: String?,
        @RestForm("notes") notes: String?,
    ): Response {
        val uploaded = file ?: invalid("Arquivo é obrigatório.")
        if (uploaded.size() > ExamFiles.MAX_SIZE) invalid("Arquivo maior que 10 MB.")
        val parsedDate = try { date?.let { LocalDate.parse(it) } }
            catch (_: java.time.format.DateTimeParseException) { invalid("Data inválida. Use YYYY-MM-DD.") }
        val bytes = Files.newInputStream(uploaded.uploadedFile()).use { it.readNBytes(ExamFiles.MAX_SIZE + 1) }
        return Response.status(201).entity(records.upload(id, type, parsedDate, notes, uploaded.fileName(), bytes)).build()
    }
    @DELETE @Path("/{patientId}/exams/{examId}")
    fun delete(@PathParam("patientId") id: Int, @PathParam("examId") examId: Long) = records.delete(id, examId)
    @GET @Path("/{patientId}/exams/{examId}/file") @Produces(MediaType.WILDCARD)
    fun file(@PathParam("patientId") id: Int, @PathParam("examId") examId: Long): Response {
        val file = records.file(id, examId)
        val name = URLEncoder.encode(file.name, Charsets.UTF_8).replace("+", "%20")
        return Response.ok(file.bytes, file.contentType)
            .header("Content-Disposition", "inline; filename*=UTF-8''$name")
            .header("Cache-Control", "no-store")
            .header("X-Content-Type-Options", "nosniff")
            .header("Content-Security-Policy", "sandbox")
            .build()
    }
}
