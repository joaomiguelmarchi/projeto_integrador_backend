package org.pi.usecase

import jakarta.enterprise.context.ApplicationScoped
import jakarta.transaction.Transactional
import org.eclipse.microprofile.config.inject.ConfigProperty
import org.pi.model.Exam
import org.pi.model.ExamType
import org.pi.repository.*
import org.pi.service.ExamFiles
import org.pi.service.ExamStorage
import org.pi.utils.*
import org.pi.utils.entities.DefaultResponse
import org.pi.utils.entities.Session
import java.nio.file.Files
import java.nio.file.Path
import java.time.LocalDate
import java.time.format.DateTimeParseException

class ExamUpload(val fileName: String?, val path: Path)
class ExamDownload(val name: String, val contentType: String, val path: Path)

@ApplicationScoped
class ExamUseCase(
    private val exams: ExamRepositoryJPA,
    private val patients: PatientRepositoryJPA,
    private val users: UserRepositoryJPA,
    private val session: Session,
    private val storage: ExamStorage,
) {
    @ConfigProperty(name = "app.exam.max-file-size-mb", defaultValue = "10")
    var maxFileSizeMb: Int = 10

    @ConfigProperty(name = "app.exam.max-files", defaultValue = "10")
    var maxFiles: Int = 10

    @Transactional
    fun list(patientIdRaw: String?): DefaultResponse<List<Exam>> {
        val patientId = patientId(patientIdRaw)
        patients.findById(patientId) ?: patientNotFound()
        val result = exams.find("patient.id = ?1 and deletedAt is null order by createdAt desc, id desc", patientId)
            .list<ExamJPA>().map(::dto)
        return DefaultResponse(result)
    }

    /** Tudo ou nada: valida todos os arquivos antes de gravar qualquer um. */
    @Transactional
    fun upload(patientIdRaw: String?, typeRaw: String?, dateRaw: String?, notesRaw: String?, files: List<ExamUpload>): DefaultResponse<List<Exam>> {
        val patient = patients.findById(patientId(patientIdRaw)) ?: patientNotFound()
        if (patient.statusCode != 0) patientInactive()
        val type = typeRaw?.trim()?.let { raw -> ExamType.entries.firstOrNull { it.name == raw } }
            ?: invalid("Tipo de exame inválido.")
        val date = dateRaw?.trim()?.ifEmpty { null }?.let {
            try { LocalDate.parse(it) } catch (_: DateTimeParseException) { invalid("Data do exame inválida. Use YYYY-MM-DD.") }
        } ?: invalid("A data do exame é obrigatória.")
        if (date.isAfter(LocalDate.now(CLINIC_ZONE))) invalid("A data do exame não pode ser futura.")
        val notes = notesRaw?.trim().orEmpty()
        if (notes.length > 500) invalid("As observações devem ter até 500 caracteres.")
        if (files.isEmpty()) invalid("Selecione ao menos um arquivo.")
        if (files.size > maxFiles) invalid("Envie no máximo $maxFiles arquivos por vez.")

        val maxBytes = maxFileSizeMb * 1024L * 1024L
        val checked = files.map { file ->
            val name = ExamFiles.safeName(file.fileName)
            val size = Files.size(file.path)
            if (size == 0L) throw ApiException(400, "EXAM_INVALID_FILE", "O arquivo '$name' está vazio.")
            if (size > maxBytes)
                throw ApiException(413, "EXAM_FILE_TOO_LARGE", "O arquivo '$name' excede o limite de $maxFileSizeMb MB.")
            val header = Files.newInputStream(file.path).use { it.readNBytes(ExamFiles.HEADER_SIZE) }
            val mime = ExamFiles.contentType(header)
                ?: throw ApiException(400, "EXAM_INVALID_FILE", "O arquivo '$name' não é permitido. Envie apenas imagens ou PDF.")
            Checked(file.path, name, mime, size)
        }

        val user = session.getUser().id?.let { users.findById(it) }
        val now = clinicNow()
        val storedKeys = mutableListOf<String>()
        try {
            val created = checked.map { file ->
                val key = storage.store(file.path).also { storedKeys += it }
                ExamJPA().apply {
                    this.patient = patient
                    this.type = type
                    examDate = date
                    this.notes = notes
                    fileName = file.name
                    fileType = file.mime
                    sizeBytes = file.size
                    storageKey = key
                    createdAt = now
                    createdBy = user
                }.also { exams.persist(it) }
            }
            exams.flush()
            return DefaultResponse(created.map(::dto))
        } catch (e: Exception) {
            // Não deixa arquivos órfãos no disco se a gravação no banco falhar.
            storedKeys.forEach { runCatching { storage.delete(it) } }
            throw e
        }
    }

    @Transactional
    fun file(id: Long): ExamDownload {
        val exam = active(id)
        val path = storage.find(exam.storageKey) ?: examNotFound()
        return ExamDownload(exam.fileName, exam.fileType, path)
    }

    /** Remoção lógica; o arquivo físico é mantido (política de retenção a definir). */
    @Transactional
    fun delete(id: Long): DefaultResponse<Boolean> {
        val exam = active(id)
        if (exam.patient.statusCode != 0) patientInactive()
        exam.deletedAt = clinicNow()
        return DefaultResponse(true)
    }

    private class Checked(val path: Path, val name: String, val mime: String, val size: Long)

    private fun active(id: Long): ExamJPA = exams.findById(id)?.takeIf { it.deletedAt == null } ?: examNotFound()
    private fun examNotFound(): Nothing = throw ApiException(404, "EXAM_NOT_FOUND", "Exame não encontrado.")
    private fun patientId(raw: String?): Int =
        raw?.trim()?.ifEmpty { null }?.let { it.toIntOrNull() ?: invalid("Paciente inválido.") } ?: invalid("O paciente é obrigatório.")
    private fun dto(e: ExamJPA) = Exam(
        id = e.id, patientId = e.patient.id, type = e.type.name, date = e.examDate, notes = e.notes,
        fileName = e.fileName, fileType = e.fileType, size = e.sizeBytes, createdAt = e.createdAt,
    )
}
