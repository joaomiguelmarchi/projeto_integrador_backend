package org.pi.service

import jakarta.inject.Singleton
import jakarta.ws.rs.core.NewCookie
import org.eclipse.microprofile.config.inject.ConfigProperty
import org.pi.model.Token

@Singleton
class CookieService {
    @ConfigProperty(name = "mp.jwt.token.cookie")
    lateinit var cookieName: String

    @ConfigProperty(name = "app.cookie.secure", defaultValue = "false")
    var secureCookie: Boolean = false

    fun cleanCookie(): NewCookie = NewCookie.Builder(cookieName)
        .value("")
        .path("/")
        .maxAge(0)
        .httpOnly(true)
        .secure(secureCookie)
        .sameSite(NewCookie.SameSite.STRICT)
        .build()

    fun generateCookieFromToken(token: Token): NewCookie = NewCookie.Builder(cookieName)
        .value(token.token)
        .path("/")
        .httpOnly(true)
        .secure(secureCookie)
        .sameSite(NewCookie.SameSite.STRICT)
        .maxAge(token.expiration!!.toInt())
        .build()
}
