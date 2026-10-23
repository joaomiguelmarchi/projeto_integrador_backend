package org.pi.service

import io.quarkus.security.AuthenticationFailedException
import io.quarkus.security.identity.AuthenticationRequestContext
import io.quarkus.security.identity.SecurityIdentity
import io.quarkus.security.identity.SecurityIdentityAugmentor
import io.quarkus.security.runtime.QuarkusSecurityIdentity
import io.smallrye.mutiny.Uni
import jakarta.enterprise.context.ApplicationScoped
import jakarta.json.JsonNumber
import java.math.BigDecimal
import org.eclipse.microprofile.jwt.JsonWebToken
import org.pi.repository.UserRepositoryJPA
import org.pi.repository.UserJPA
import io.quarkus.narayana.jta.QuarkusTransaction

@ApplicationScoped
class IdentityService(private val users: UserRepositoryJPA) : SecurityIdentityAugmentor {
    override fun augment(identity: SecurityIdentity, context: AuthenticationRequestContext): Uni<SecurityIdentity> {
        if (identity.isAnonymous) return Uni.createFrom().item(identity)
        return context.runBlocking {
          QuarkusTransaction.requiringNew().call {
            val user = users.find("email", identity.principal.name).firstResult<UserJPA>()
                ?: throw AuthenticationFailedException("Usuário inválido")
            val jwt = identity.principal as? JsonWebToken ?: throw AuthenticationFailedException()
            val version = sessionVersionClaim(jwt.getClaim<Any>("sessionVersion"))
            if (user.statusCode != 0 || user.sessionVersion != version) throw AuthenticationFailedException("Sessão expirada")
            val dto = user.toUser().apply { password = null }
            QuarkusSecurityIdentity.builder(identity).addAttribute("user", dto).build()
          }
        }
    }
}

internal fun sessionVersionClaim(claim: Any?): Int = try {
    when (claim) {
        is JsonNumber -> claim.intValueExact()
        is Number -> BigDecimal(claim.toString()).intValueExact()
        else -> throw AuthenticationFailedException("Sessão inválida")
    }
} catch (_: ArithmeticException) {
    throw AuthenticationFailedException("Sessão inválida")
} catch (_: NumberFormatException) {
    throw AuthenticationFailedException("Sessão inválida")
}
