package org.pi.controller

import jakarta.ws.rs.*
import jakarta.ws.rs.core.MediaType
import org.pi.model.Anamnesis
import org.pi.usecase.AnamnesisUseCase
import org.pi.utils.invalid

@Path("/anamnesis")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
class AnamnesisController(private val anamneses: AnamnesisUseCase) {
    @GET @Path("/details/{patientId}")
    fun details(@PathParam("patientId") patientId: Int) = anamneses.details(patientId)

    @POST @Path("/save")
    fun save(body: Anamnesis?) = anamneses.save(body ?: invalid("O corpo da requisição é obrigatório."))
}
