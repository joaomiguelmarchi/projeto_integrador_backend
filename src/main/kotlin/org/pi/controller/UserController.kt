package org.pi.controller

import jakarta.ws.rs.*
import jakarta.ws.rs.core.MediaType
import jakarta.ws.rs.core.Response
import org.pi.model.*
import org.pi.service.CookieService
import org.pi.usecase.UserUseCase

@Path("/user")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
class UserController(private val users: UserUseCase, private val cookies: CookieService) {
    @POST @Path("/login")
    fun login(body: Login): Response {
        val response = users.login(body)
        return Response.ok(response).cookie(cookies.generateCookieFromToken(response.data!!)).build()
    }
    @POST @Path("/create")
    fun create(body: User) = Response.status(201).entity(users.create(body)).build()
    @GET @Path("/me")
    fun me() = users.currentUser()
    @POST @Path("/logout")
    fun logout() = Response.ok(users.logout()).cookie(cookies.cleanCookie()).build()
    @POST @Path("/recover_password")
    fun recoverLegacy(body: PasswordRecovery) = users.recoverPassword(body)
    @POST @Path("/password-recovery/request")
    fun recover(body: PasswordRecovery) = users.recoverPassword(body)
    @POST @Path("/password-recovery/reset")
    fun reset(body: PasswordReset) = Response.ok(users.resetPassword(body)).cookie(cookies.cleanCookie()).build()
    @POST @Path("/change_password")
    fun change(body: PasswordChange) = Response.ok(users.changePassword(body)).cookie(cookies.cleanCookie()).build()
}
