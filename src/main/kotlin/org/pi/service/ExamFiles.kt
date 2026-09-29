package org.pi.service

import org.pi.utils.invalid

object ExamFiles {
    const val MAX_SIZE = 10 * 1024 * 1024
    fun contentType(bytes: ByteArray): String {
        if (bytes.isEmpty() || bytes.size > MAX_SIZE) invalid("Arquivo vazio ou maior que 10 MB.")
        fun starts(vararg prefix: Int) = bytes.size >= prefix.size &&
            prefix.indices.all { (bytes[it].toInt() and 255) == prefix[it] }
        return when {
            starts(0x25, 0x50, 0x44, 0x46, 0x2d) -> "application/pdf"
            starts(0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a) -> "image/png"
            starts(0xff, 0xd8, 0xff) -> "image/jpeg"
            bytes.size >= 6 && String(bytes, 0, 6, Charsets.US_ASCII) in setOf("GIF87a", "GIF89a") -> "image/gif"
            bytes.size >= 12 && String(bytes, 0, 4, Charsets.US_ASCII) == "RIFF" &&
                String(bytes, 8, 4, Charsets.US_ASCII) == "WEBP" -> "image/webp"
            else -> invalid("Envie PDF ou imagem PNG, JPEG, GIF ou WebP.")
        }
    }
    fun safeName(name: String?): String = name.orEmpty().replace('\\', '/').substringAfterLast('/')
        .filter { !it.isISOControl() && it != '"' }.take(200).ifBlank { "exame" }
}
