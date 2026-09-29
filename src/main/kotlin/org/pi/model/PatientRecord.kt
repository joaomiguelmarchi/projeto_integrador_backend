package org.pi.model

import java.time.LocalDate

class QuestionResponse(var answer: String? = null, var details: String? = null)
class AdultAnamnesis(
    var mainComplaint: String? = null,
    var brushingFrequency: String? = null,
    var flossUse: String? = null,
    var responses: Map<String, QuestionResponse> = emptyMap(),
)
class PediatricAttends(var school: Boolean = false, var daycare: Boolean = false, var afterSchool: Boolean = false)
class PediatricSchoolServices(var medicalCare: Boolean = false, var dentalCare: Boolean = false, var food: Boolean = false)
class PediatricAnamnesis(
    var mainComplaint: String? = null,
    var siblingsCount: String? = null,
    var mainCaregiver: String? = null,
    var preferredActivity: String? = null,
    var attends: PediatricAttends = PediatricAttends(),
    var schoolPeriod: String? = null,
    var brushing: String? = null,
    var brushingFrequency: String? = null,
    var flossUse: String? = null,
    var schoolServices: PediatricSchoolServices = PediatricSchoolServices(),
    var firstDentistVisit: String? = null,
    var lastDentistVisit: String? = null,
    var responses: Map<String, QuestionResponse> = emptyMap(),
)
class Anamnesis(
    var selectedAnamnesisType: String = "adult",
    var adultAnamnesis: AdultAnamnesis = AdultAnamnesis(),
    var pediatricAnamnesis: PediatricAnamnesis = PediatricAnamnesis(),
)
class ExamAttachment(
    val id: Long, val type: String, val date: LocalDate, val notes: String?,
    val fileName: String, val fileType: String, val size: Long, val url: String,
)
class PatientRecord(
    val patientId: Int,
    val selectedAnamnesisType: String,
    val adultAnamnesis: AdultAnamnesis,
    val pediatricAnamnesis: PediatricAnamnesis,
    val exams: List<ExamAttachment>,
    val attendances: List<AttendanceHistory>,
)
