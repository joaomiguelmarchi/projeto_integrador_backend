package org.pi.service

import io.quarkus.security.AuthenticationFailedException
import jakarta.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import java.math.BigDecimal

class IdentityServiceTest {
    @Test
    fun `reads session version from JSON and JVM numbers`() {
        assertEquals(0, sessionVersionClaim(Json.createValue(0)))
        assertEquals(3, sessionVersionClaim(Json.createValue(3)))
        assertEquals(3, sessionVersionClaim(3L))
    }

    @Test
    fun `rejects missing malformed fractional and overflowing versions`() {
        listOf(null, "3", Json.createValue(BigDecimal("1.5")),
            Json.createValue(2147483648L), Double.NaN).forEach { claim ->
            assertThrows(AuthenticationFailedException::class.java) { sessionVersionClaim(claim) }
        }
    }
}
