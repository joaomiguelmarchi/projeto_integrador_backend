package org.pi.usecase

import jakarta.enterprise.context.ApplicationScoped
import jakarta.persistence.LockModeType
import jakarta.transaction.Transactional
import org.pi.model.*
import org.pi.repository.*
import org.pi.utils.*
import org.pi.utils.entities.DefaultResponse
import org.pi.utils.entities.Session

@ApplicationScoped
class AnamnesisUseCase(
    private val anamneses: AnamnesisRepositoryJPA,
    private val patients: PatientRepositoryJPA,
    private val users: UserRepositoryJPA,
    private val session: Session,
) {
    /** Devolve a anamnese do paciente ou, se ainda não existir, uma anamnese vazia (nunca 404 nesse caso). */
    @Transactional
    fun details(patientId: Int): DefaultResponse<Anamnesis> {
        patients.findById(patientId) ?: patientNotFound()
        return DefaultResponse(find(patientId)?.let(::dto) ?: empty(patientId))
    }

    /** Upsert: cria a anamnese do paciente ou substitui todo o conteúdo da existente. */
    @Transactional
    fun save(body: Anamnesis): DefaultResponse<Anamnesis> {
        val patientId = body.patientId ?: invalid("O paciente é obrigatório.")
        // Serializa saves concorrentes do mesmo paciente (evita duas anamneses no primeiro cadastro).
        val patient = patients.findById(patientId, LockModeType.PESSIMISTIC_WRITE) ?: patientNotFound()
        if (patient.statusCode != 0) patientInactive()

        val selected = when (body.selectedType?.trim()?.ifEmpty { null }) {
            null, "ADULTO" -> AnamnesisType.ADULTO
            "PEDIATRICO" -> AnamnesisType.PEDIATRICO
            else -> invalid("Tipo de anamnese inválido. Use ADULTO ou PEDIATRICO.")
        }
        val adult = body.adult ?: AdultAnamnesis()
        val ped = body.pediatric ?: PediatricAnamnesis()
        val answers = mapOf(
            AnamnesisType.ADULTO to responses(AnamnesisType.ADULTO, adult.responses),
            AnamnesisType.PEDIATRICO to responses(AnamnesisType.PEDIATRICO, ped.responses),
        )

        val entity = find(patientId) ?: AnamnesisJPA().apply {
            this.patient = patient
            createdAt = clinicNow()
            anamneses.persist(this)
        }
        entity.selectedType = selected
        entity.adultMainComplaint = text(adult.mainComplaint, "Queixa principal (adulto)", 1000)
        entity.adultBrushingFrequency = text(adult.brushingFrequency, "Frequência de escovação (adulto)")
        entity.adultFlossUse = text(adult.flossUse, "Uso de fio dental (adulto)")
        entity.pedMainComplaint = text(ped.mainComplaint, "Queixa principal (pediátrico)", 1000)
        entity.pedSiblingsCount = text(ped.siblingsCount, "Número de irmãos", 50)
        entity.pedMainCaregiver = text(ped.mainCaregiver, "Cuidador principal")
        entity.pedPreferredActivity = text(ped.preferredActivity, "Atividade preferida")
        entity.pedAttendsSchool = ped.attends?.school ?: false
        entity.pedAttendsDaycare = ped.attends?.daycare ?: false
        entity.pedAttendsAfterSchool = ped.attends?.afterSchool ?: false
        entity.pedSchoolPeriod = text(ped.schoolPeriod, "Período escolar")
        entity.pedBrushing = text(ped.brushing, "Escovação (pediátrico)")
        entity.pedBrushingFrequency = text(ped.brushingFrequency, "Frequência de escovação (pediátrico)")
        entity.pedFlossUse = text(ped.flossUse, "Uso de fio dental (pediátrico)")
        entity.pedSchoolMedicalCare = ped.schoolServices?.medicalCare ?: false
        entity.pedSchoolDentalCare = ped.schoolServices?.dentalCare ?: false
        entity.pedSchoolFood = ped.schoolServices?.food ?: false
        entity.pedFirstDentistVisit = when (ped.firstDentistVisit?.trim()?.ifEmpty { null }) {
            null -> null
            "SIM" -> HealthAnswer.SIM
            "NAO" -> HealthAnswer.NAO
            else -> invalid("Resposta inválida para a pergunta 'Primeira visita ao dentista?'.")
        }
        entity.pedLastDentistVisit = text(ped.lastDentistVisit, "Última visita ao dentista")

        // Atualiza as linhas existentes no lugar (o catálogo é fixo), evitando delete+insert na mesma chave única.
        val existing = entity.responses.associateBy { it.model to it.questionKey }
        answers.forEach { (model, values) ->
            values.forEach { (key, value) ->
                val row = existing[model to key] ?: AnamnesisResponseJPA().also {
                    it.anamnesis = entity
                    it.model = model
                    it.questionKey = key
                    entity.responses.add(it)
                }
                row.answer = value.first
                row.details = value.second
            }
        }
        entity.updatedAt = clinicNow()
        entity.updatedBy = session.getUser().id?.let { users.findById(it) }
        anamneses.flush()
        return DefaultResponse(dto(entity))
    }

    private fun find(patientId: Int): AnamnesisJPA? = anamneses.find("patient.id", patientId).firstResult()

    /** Valida chaves e opções contra o catálogo; devolve todas as perguntas do modelo (não respondidas = null). */
    private fun responses(model: AnamnesisType, input: Map<String, QuestionResponse?>?): Map<String, Pair<HealthAnswer?, String>> {
        val catalog = AnamnesisCatalog.questions(model)
        val modelName = if (model == AnamnesisType.ADULTO) "adulto" else "pediátrico"
        input.orEmpty().keys.firstOrNull { it !in catalog }?.let { invalid("Pergunta desconhecida no modelo $modelName: '$it'.") }
        return catalog.mapValues { (key, question) ->
            val response = input?.get(key)
            val answer = response?.answer?.trim()?.ifEmpty { null }?.let { raw ->
                HealthAnswer.entries.firstOrNull { it.name == raw }?.takeIf { it in question.options }
                    ?: invalid("Resposta inválida para a pergunta '${question.label}'.")
            }
            val details = if (question.hasDetails) text(response?.details, "Detalhes da pergunta '${question.label}'") else ""
            answer to details
        }
    }

    private fun text(value: String?, label: String, max: Int = 500): String {
        val result = value?.trim().orEmpty()
        if (result.length > max) invalid("$label deve ter até $max caracteres.")
        return result
    }

    private fun responsesDto(model: AnamnesisType, rows: List<AnamnesisResponseJPA>): Map<String, QuestionResponse> {
        val stored = rows.filter { it.model == model }.associateBy { it.questionKey }
        return AnamnesisCatalog.questions(model).keys.associateWith { key ->
            stored[key]?.let { QuestionResponse(it.answer?.name, it.details) } ?: QuestionResponse(null, "")
        }
    }

    private fun empty(patientId: Int) = Anamnesis(
        id = null, patientId = patientId, selectedType = AnamnesisType.ADULTO.name,
        adult = AdultAnamnesis(responses = responsesDto(AnamnesisType.ADULTO, emptyList())),
        pediatric = PediatricAnamnesis(responses = responsesDto(AnamnesisType.PEDIATRICO, emptyList())),
    )

    private fun dto(entity: AnamnesisJPA) = Anamnesis(
        id = entity.id,
        patientId = entity.patient.id,
        selectedType = entity.selectedType.name,
        updatedAt = entity.updatedAt,
        updatedByName = entity.updatedBy?.name,
        adult = AdultAnamnesis(
            mainComplaint = entity.adultMainComplaint,
            brushingFrequency = entity.adultBrushingFrequency,
            flossUse = entity.adultFlossUse,
            responses = responsesDto(AnamnesisType.ADULTO, entity.responses),
        ),
        pediatric = PediatricAnamnesis(
            mainComplaint = entity.pedMainComplaint,
            siblingsCount = entity.pedSiblingsCount,
            mainCaregiver = entity.pedMainCaregiver,
            preferredActivity = entity.pedPreferredActivity,
            attends = PediatricAttends(entity.pedAttendsSchool, entity.pedAttendsDaycare, entity.pedAttendsAfterSchool),
            schoolPeriod = entity.pedSchoolPeriod,
            brushing = entity.pedBrushing,
            brushingFrequency = entity.pedBrushingFrequency,
            flossUse = entity.pedFlossUse,
            schoolServices = PediatricSchoolServices(entity.pedSchoolMedicalCare, entity.pedSchoolDentalCare, entity.pedSchoolFood),
            firstDentistVisit = entity.pedFirstDentistVisit?.name,
            lastDentistVisit = entity.pedLastDentistVisit,
            responses = responsesDto(AnamnesisType.PEDIATRICO, entity.responses),
        ),
    )
}
