package org.pi.controller

import jakarta.ws.rs.*
import jakarta.ws.rs.core.MediaType
import jakarta.ws.rs.core.Response
import org.jboss.resteasy.reactive.RestForm
import org.jboss.resteasy.reactive.multipart.FileUpload
import org.pi.usecase.ExamUpload
import org.pi.usecase.ExamUseCase
import java.net.URLEncoder

@Path("/exam")
@Produces(MediaType.APPLICATION_JSON)
class ExamController(private val exams: ExamUseCase) {
    @GET @Path("/list")
    fun list(@QueryParam("patientId") patientId: String?) = exams.list(patientId)

    @POST @Path("/upload") @Consumes(MediaType.MULTIPART_FORM_DATA)
    fun upload(
        @RestForm("patientId") patientId: String?,
        @RestForm("type") type: String?,
        @RestForm("date") date: String?,
        @RestForm("notes") notes: String?,
        @RestForm("files") files: List<@JvmSuppressWildcards FileUpload>?,
    ) = exams.upload(patientId, type, date, notes, files.orEmpty().map { ExamUpload(it.fileName(), it.uploadedFile()) })

    /** Binário sem envelope; o frontend baixa como blob (CORS expõe Content-Disposition). */
    @GET @Path("/{id}/file") @Produces(MediaType.WILDCARD)
    fun file(@PathParam("id") id: Long): Response {
        val file = exams.file(id)
        val ascii = file.name.map { if (it.code in 32..126) it else '_' }.joinToString("")
        val encoded = URLEncoder.encode(file.name, Charsets.UTF_8).replace("+", "%20")
        return Response.ok(file.path.toFile(), file.contentType)
            .header("Content-Disposition", "inline; filename=\"$ascii\"; filename*=UTF-8''$encoded")
            .header("Cache-Control", "no-store")
            .header("X-Content-Type-Options", "nosniff")
            .header("Content-Security-Policy", "sandbox")
            .build()
    }

    @DELETE @Path("/delete/{id}")
    fun delete(@PathParam("id") id: Long) = exams.delete(id)
}
