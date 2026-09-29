package org.pi

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.pi.utils.*
import org.pi.service.ExamFiles
import java.time.LocalDate
import java.math.BigDecimal

class ValidationTest {
    @Test fun validatesCpfCheckDigitsAndNormalizes() {
        assertEquals("52998224725", cpf("529.982.247-25"))
        assertThrows(ApiException::class.java) { cpf("52998224726") }
        assertThrows(ApiException::class.java) { cpf("11111111111") }
    }
    @Test fun computesInfantAgeAndRejectsFutureBirthdays() {
        assertEquals(0, age(LocalDate.now()))
        assertThrows(ApiException::class.java) { age(LocalDate.now().plusDays(1)) }
    }
    @Test fun validatesMoneyWithoutFloatingPointRounding() {
        assertEquals(BigDecimal("0.30"), money(BigDecimal("0.10") + BigDecimal("0.20")))
        assertThrows(ApiException::class.java) { money(BigDecimal("-1")) }
        assertThrows(ApiException::class.java) { money(BigDecimal("1.001")) }
        assertThrows(ApiException::class.java) { money(BigDecimal.ZERO, true) }
    }
    @Test fun rejectsExecutableAndSvgAttachments() {
        assertThrows(ApiException::class.java) { ExamFiles.contentType("<svg onload='alert(1)'>".toByteArray()) }
        assertThrows(ApiException::class.java) { ExamFiles.contentType(byteArrayOf(0x4d, 0x5a)) }
        assertThrows(ApiException::class.java) { ExamFiles.contentType(ByteArray(ExamFiles.MAX_SIZE + 1)) }
        assertEquals("exame.pdf", ExamFiles.safeName("../../exame.pdf"))
    }
}
