package org.pi.usecase

import com.fasterxml.jackson.databind.ObjectMapper
import jakarta.enterprise.context.ApplicationScoped
import jakarta.transaction.Transactional
import jakarta.persistence.EntityManager
import jakarta.persistence.LockModeType
import org.pi.model.*
import org.pi.repository.*
import org.pi.service.ExamFiles
import org.pi.utils.*
import org.pi.utils.entities.DefaultResponse
import java.time.LocalDate
import java.time.Instant

@ApplicationScoped
class PatientRecordUseCase(
    private val em: EntityManager, private val patients: PatientRepositoryJPA,
    private val appointments: AppointmentRepository, private val json: ObjectMapper,
) {
    @Transactional
    fun get(patientId: Int): DefaultResponse<PatientRecord> {
        patient(patientId)
        val stored = em.find(ClinicalRecordJPA::class.java, patientId)
        val anamnesis = stored?.let { json.readValue(it.anamnesisJson, Anamnesis::class.java) } ?: Anamnesis()
        // Project metadata only; avoid loading attachment bytes for the record page.
        val exams = em.createQuery(
            "select e.id, e.type, e.examDate, e.notes, e.originalFileName, e.contentType, e.fileSize " +
                "from ExamAttachmentJPA e where e.patient.id = :patient order by e.examDate desc, e.id desc",
            Array<Any>::class.java
        ).setParameter("patient", patientId).resultList.map {
            ExamAttachment((it[0] as Number).toLong(), it[1] as String, it[2] as LocalDate, it[3] as String?,
                it[4] as String, it[5] as String, (it[6] as Number).toLong(), url(patientId, (it[0] as Number).toLong()))
        }
        return DefaultResponse(PatientRecord(patientId, anamnesis.selectedAnamnesisType,
            anamnesis.adultAnamnesis, anamnesis.pediatricAnamnesis, exams, appointments.history(patientId)))
    }
    @Transactional
    fun save(patientId: Int, body: Anamnesis): DefaultResponse<Anamnesis> {
        patients.findById(patientId, LockModeType.PESSIMISTIC_WRITE) ?: missing("Paciente")
        if (body.selectedAnamnesisType !in setOf("adult", "pediatric")) invalid("Tipo de anamnese inválido.")
        validateResponses(body.adultAnamnesis.responses, setOf("", "Sim", "Não", "Não sei"))
        validateResponses(body.pediatricAnamnesis.responses, setOf("", "Sim", "Não", "Não sei", "Pouco", "Peito", "Mamadeira"))
        val value = json.writeValueAsString(body)
        if (value.length > 100_000) invalid("Anamnese excede o tamanho permitido.")
        val entity = em.find(ClinicalRecordJPA::class.java, patientId) ?: ClinicalRecordJPA().apply {
            this.patientId = patientId
            em.persist(this)
        }
        entity.anamnesisJson = value
        entity.updatedAt = Instant.now()
        return DefaultResponse(body)
    }
    @Transactional
    fun history(patientId: Int) = DefaultResponse(appointments.history(patientId))
    @Transactional
    fun upload(patientId: Int, type: String?, date: LocalDate?, notes: String?, fileName: String?, bytes: ByteArray): DefaultResponse<ExamAttachment> {
        val owner = patient(patientId)
        val detected = ExamFiles.contentType(bytes)
        val entity = ExamAttachmentJPA().apply {
            patient = owner
            this.type = required(type, "Tipo de exame")
            examDate = date ?: invalid("Data do exame é obrigatória.")
            this.notes = notes?.also { if (it.length > 4000) invalid("Observações excedem 4000 caracteres.") }
            originalFileName = ExamFiles.safeName(fileName)
            contentType = detected
            fileSize = bytes.size.toLong()
            content = bytes
        }
        em.persist(entity)
        em.flush()
        return DefaultResponse(ExamAttachment(entity.id, entity.type, entity.examDate, entity.notes,
            entity.originalFileName, entity.contentType, entity.fileSize, url(patientId, entity.id)))
    }
    @Transactional
    fun delete(patientId: Int, examId: Long): DefaultResponse<Boolean> {
        em.remove(exam(patientId, examId))
        return DefaultResponse(true)
    }
    @Transactional
    fun file(patientId: Int, examId: Long): ExamDownload {
        val entity = exam(patientId, examId)
        return ExamDownload(entity.originalFileName, entity.contentType, entity.content)
    }
    private fun exam(patientId: Int, examId: Long): ExamAttachmentJPA {
        patient(patientId)
        return em.find(ExamAttachmentJPA::class.java, examId)?.takeIf { it.patient.id == patientId } ?: missing("Exame")
    }
    private fun patient(id: Int) = patients.findById(id) ?: missing("Paciente")
    private fun url(patientId: Int, id: Long) = "/patient-record/$patientId/exams/$id/file"
    private fun validateResponses(responses: Map<String, QuestionResponse>, allowed: Set<String>) {
        if (responses.size > 100) invalid("Quantidade de respostas excedida.")
        responses.forEach { (key, value) ->
            if (key.isBlank() || key.length > 100 || value.answer != null && value.answer !in allowed)
                invalid("Resposta de anamnese inválida.")
            if ((value.details?.length ?: 0) > 4000) invalid("Detalhes excedem 4000 caracteres.")
        }
    }
}
class ExamDownload(val name: String, val contentType: String, val bytes: ByteArray)
