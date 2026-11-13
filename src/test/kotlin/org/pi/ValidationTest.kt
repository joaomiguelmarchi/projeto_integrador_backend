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
        assertNull(ExamFiles.contentType("<svg onload='alert(1)'>".toByteArray()))
        assertNull(ExamFiles.contentType(byteArrayOf(0x4d, 0x5a)))
        assertNull(ExamFiles.contentType(ByteArray(0)))
        assertEquals("application/pdf", ExamFiles.contentType("%PDF-1.7".toByteArray()))
        assertEquals("image/jpeg", ExamFiles.contentType(byteArrayOf(0xff.toByte(), 0xd8.toByte(), 0xff.toByte(), 0xe0.toByte())))
        assertEquals("exame.pdf", ExamFiles.safeName("../../exame.pdf"))
    }
}
