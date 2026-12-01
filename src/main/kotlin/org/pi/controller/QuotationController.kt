package org.pi.controller

import jakarta.ws.rs.*
import jakarta.ws.rs.core.MediaType
import org.pi.model.*
import org.pi.usecase.QuotationUseCase

@Path("/quotation")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
class QuotationController(private val quotations: QuotationUseCase) {
    @GET @Path("/list") fun list() = quotations.list()
    @GET @Path("/details/{id}") fun details(@PathParam("id") id: Long) = quotations.details(id)
    @POST @Path("/register") fun register(body: Quotation) = quotations.register(body)
    @POST @Path("/edit") fun edit(body: Quotation) = quotations.edit(body)
    @PATCH @Path("/{id}/reopen") fun reopen(@PathParam("id") id: Long) = quotations.status(id, StatusChange("PENDENTE"))
    @PATCH @Path("/{id}/status") fun status(@PathParam("id") id: Long, body: StatusChange) = quotations.status(id, body)
    @POST @Path("/{id}/appointment")
    fun appointment(@PathParam("id") id: Long, body: ScheduleChange?) = quotations.appointment(id, body)
    @DELETE @Path("/delete/{id}") fun delete(@PathParam("id") id: Long) = quotations.delete(id)
}
