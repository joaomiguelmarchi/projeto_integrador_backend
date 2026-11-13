package org.pi.service

import jakarta.enterprise.context.ApplicationScoped
import org.eclipse.microprofile.config.inject.ConfigProperty
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.StandardCopyOption
import java.util.UUID

object ExamFiles {
    /** Bytes iniciais suficientes para reconhecer todos os formatos aceitos. */
    const val HEADER_SIZE = 16

    /** Detecta o MIME pelo conteúdo (magic bytes). Retorna null se não for imagem ou PDF aceito. */
    fun contentType(header: ByteArray): String? {
        fun starts(vararg prefix: Int) = header.size >= prefix.size &&
            prefix.indices.all { (header[it].toInt() and 255) == prefix[it] }
        fun ascii(offset: Int, length: Int) =
            if (header.size >= offset + length) String(header, offset, length, Charsets.US_ASCII) else ""
        return when {
            starts(0x25, 0x50, 0x44, 0x46, 0x2d) -> "application/pdf"
            starts(0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a) -> "image/png"
            starts(0xff, 0xd8, 0xff) -> "image/jpeg"
            ascii(0, 6) == "GIF87a" || ascii(0, 6) == "GIF89a" -> "image/gif"
            ascii(0, 4) == "RIFF" && ascii(8, 4) == "WEBP" -> "image/webp"
            ascii(0, 2) == "BM" && header.size >= 14 -> "image/bmp"
            else -> null
        }
    }

    fun safeName(name: String?): String = name.orEmpty().replace('\\', '/').substringAfterLast('/')
        .filter { !it.isISOControl() && it != '"' }.take(200).ifBlank { "exame" }
}

/** Armazena os arquivos de exame fora do banco, em pasta configurável, com nomes gerados (UUID). */
@ApplicationScoped
class ExamStorage {
    @ConfigProperty(name = "app.exam.storage-dir", defaultValue = "data/exams")
    lateinit var directory: String

    private val root: Path by lazy { Paths.get(directory).toAbsolutePath().normalize() }

    fun store(source: Path): String {
        Files.createDirectories(root)
        val key = UUID.randomUUID().toString()
        Files.copy(source, resolve(key), StandardCopyOption.REPLACE_EXISTING)
        return key
    }
    fun find(key: String): Path? = resolve(key).takeIf { Files.isRegularFile(it) }
    fun delete(key: String) { Files.deleteIfExists(resolve(key)) }

    private fun resolve(key: String): Path = root.resolve(key).normalize().also {
        check(it.parent == root) { "Chave de armazenamento inválida." }
    }
}
