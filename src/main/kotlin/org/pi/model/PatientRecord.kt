package org.pi.model

import java.time.LocalDate
import java.time.LocalDateTime

enum class AnamnesisType { ADULTO, PEDIATRICO }
enum class HealthAnswer { SIM, NAO, NAO_SEI, POUCO, PEITO, MAMADEIRA }
enum class ExamType { RADIOGRAFIA_PANORAMICA, RADIOGRAFIA_PERIAPICAL, TOMOGRAFIA, FOTOGRAFIA_INTRAORAL, EXAME_LABORATORIAL, OUTRO }

class QuestionResponse(var answer: String? = null, var details: String? = "")

class AdultAnamnesis(
    var mainComplaint: String? = "",
    var brushingFrequency: String? = "",
    var flossUse: String? = "",
    var responses: Map<String, QuestionResponse?>? = null,
)
class PediatricAttends(var school: Boolean = false, var daycare: Boolean = false, var afterSchool: Boolean = false)
class PediatricSchoolServices(var medicalCare: Boolean = false, var dentalCare: Boolean = false, var food: Boolean = false)
class PediatricAnamnesis(
    var mainComplaint: String? = "",
    var siblingsCount: String? = "",
    var mainCaregiver: String? = "",
    var preferredActivity: String? = "",
    var attends: PediatricAttends? = PediatricAttends(),
    var schoolPeriod: String? = "",
    var brushing: String? = "",
    var brushingFrequency: String? = "",
    var flossUse: String? = "",
    var schoolServices: PediatricSchoolServices? = PediatricSchoolServices(),
    var firstDentistVisit: String? = null,
    var lastDentistVisit: String? = "",
    var responses: Map<String, QuestionResponse?>? = null,
)

/** Contrato `ApiAnamnesis`: `id`, `updatedAt` e `updatedByName` são somente leitura. */
class Anamnesis(
    var id: Long? = null,
    var patientId: Int? = null,
    var selectedType: String? = AnamnesisType.ADULTO.name,
    var updatedAt: LocalDateTime? = null,
    var updatedByName: String? = null,
    var adult: AdultAnamnesis? = AdultAnamnesis(),
    var pediatric: PediatricAnamnesis? = PediatricAnamnesis(),
)

/** Contrato `ApiExam`. */
class Exam(
    val id: Long,
    val patientId: Int,
    val type: String,
    val date: LocalDate,
    val notes: String,
    val fileName: String,
    val fileType: String,
    val size: Long,
    val createdAt: LocalDateTime,
)

/** Catálogo fixo de perguntas da anamnese (chaves definidas pelo frontend; não podem mudar). */
object AnamnesisCatalog {
    class Question(val key: String, val label: String, val options: Set<HealthAnswer>, val hasDetails: Boolean)

    private val SNX = setOf(HealthAnswer.SIM, HealthAnswer.NAO, HealthAnswer.NAO_SEI)
    private val SN = setOf(HealthAnswer.SIM, HealthAnswer.NAO)
    private fun q(key: String, label: String, options: Set<HealthAnswer>, details: Boolean = false) = Question(key, label, options, details)

    val adult: Map<String, Question> = listOf(
        q("currentHealthProblem", "Apresenta-se com algum problema de saúde?", SNX, true),
        q("medicalTreatment", "Está em tratamento médico atualmente?", SNX, true),
        q("currentMedication", "Está tomando algum medicamento?", SNX, true),
        q("seriousPastDisease", "Já teve alguma doença séria no passado?", SNX, true),
        q("hospitalizedOrOperated", "Já foi hospitalizado e/ou operado?", SNX, true),
        q("smoker", "Você é fumante?", SNX, true),
        q("cardiovascularProblem", "Tem ou teve algum problema cardiovascular?", SNX, true),
        q("breathOrChestPain", "Sente falta de ar ou dor no peito após esforços leves?", SNX),
        q("hypertension", "É hipertenso? Tem pressão alta?", SNX),
        q("frequentFainting", "Apresenta desmaios frequentes?", SNX),
        q("epilepsy", "Tem disritmia/epilepsia?", SNX),
        q("allergy", "Apresenta alergia a alguma medicação ou produto?", SNX, true),
        q("dentalAnesthesia", "Já se submeteu a alguma anestesia dentária?", SNX),
        q("asthmaOrRhinitis", "Tem asma ou rinite alérgica?", SNX),
        q("diabetes", "É diabético?", SNX),
        q("thirstOrHunger", "Sente sede ou fome na maior parte do tempo?", SNX),
        q("slowHealing", "As feridas demoram para cicatrizar?", SNX),
        q("abnormalBleeding", "Já teve sangramento anormal após extração dentária?", SNX),
        q("bloodProblem", "Apresenta algum problema de sangue?", SNX, true),
        q("mouthLesionTreatment", "Já se submeteu a cirurgia ou radioterapia devido a lesão na boca?", SN),
        q("nervous", "Considera-se excessivamente nervoso?", SNX),
        q("swallowingDifficulty", "Tem dificuldade em engolir?", SNX),
        q("skinDisease", "Tem alguma doença de pele?", SNX),
        q("frequentSoreThroat", "Sente dores de garganta frequentemente?", SNX),
        q("mouthBreathing", "Costuma respirar pela boca?", SNX),
        q("toothAppearanceComplaint", "Tem alguma queixa com relação à aparência dos dentes?", SN, true),
        q("dentalTreatmentAnxiety", "Fica apreensivo ao submeter-se a tratamento dentário?", SNX),
        q("seriousDentalTreatmentProblem", "Já teve algum problema sério relacionado a tratamento dentário?", SN, true),
        q("gumBleeding", "Sua gengiva sangra facilmente?", SNX),
        q("bruxism", "Range ou aperta os dentes à noite?", SNX),
        q("menstrualProblems", "Tem problemas associados ao período menstrual?", SNX),
        q("contraceptiveUse", "Faz uso de contraceptivo?", SNX),
        q("pregnant", "Está grávida?", SNX),
    ).associateBy { it.key }

    val pediatric: Map<String, Question> = listOf(
        q("prenatalCare", "Gravidez: Pré-natal com médico", SN, true),
        q("congenitalAnomalies", "Anomalias congênitas?", SN, true),
        q("childHealthProblems", "Problemas com a saúde da criança?", SN, true),
        q("hospitalized", "Já esteve hospitalizado?", SN, true),
        q("surgery", "Já se submeteu a alguma cirurgia?", SN, true),
        q("currentMedication", "Faz uso de alguma medicação?", SN, true),
        q("anesthesia", "Já tomou anestesia?", SNX),
        q("allergy", "Tem alguma alergia?", SNX, true),
        q("initialFeeding", "Alimentação inicial?", setOf(HealthAnswer.PEITO, HealthAnswer.MAMADEIRA), true),
        q("accessoryDevices", "Fez ou faz uso de dispositivos acessórios?", SN, true),
        q("fruitsAndVegetables", "Alimenta-se de frutas e verduras?", setOf(HealthAnswer.SIM, HealthAnswer.NAO, HealthAnswer.POUCO)),
    ).associateBy { it.key }

    fun questions(type: AnamnesisType) = if (type == AnamnesisType.ADULTO) adult else pediatric
}
