package org.pi.controller

import jakarta.ws.rs.*
import jakarta.ws.rs.core.MediaType
import org.pi.model.*
import org.pi.usecase.AccountUseCase

@Path("/account")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
class AccountController(private val accounts: AccountUseCase) {
    @GET @Path("/list") fun list(@QueryParam("status") status: String?, @QueryParam("patientId") patientId: Int?) =
        accounts.list(status, patientId)
    @GET @Path("/debtors") fun debtors() = accounts.debtors()
    @GET @Path("/details/{id}") fun details(@PathParam("id") id: Long) = accounts.details(id)
    @PATCH @Path("/{id}/invoice") fun invoice(@PathParam("id") id: Long, body: InvoiceRequest?) = accounts.invoice(id, body)
    @PATCH @Path("/{id}/payments")
    fun editPayments(@PathParam("id") id: Long, body: EditPaymentsRequest?) = accounts.editPayments(id, body)
    @PATCH @Path("/{id}/payments/{paymentId}/pay")
    fun pay(@PathParam("id") id: Long, @PathParam("paymentId") paymentId: Long, body: PayRequest?) = accounts.pay(id, paymentId, body)
    @PATCH @Path("/{id}/reactivate") fun reactivate(@PathParam("id") id: Long) = accounts.reactivate(id)
    @DELETE @Path("/{id}/permanent") fun deletePermanent(@PathParam("id") id: Long) = accounts.deletePermanent(id)
    @DELETE @Path("/delete/{id}") fun delete(@PathParam("id") id: Long) = accounts.delete(id)
}
