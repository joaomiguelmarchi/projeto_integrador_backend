package org.pi.model

import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalDateTime

class ProcedureItem(
    var id: Long? = null,
    var procedureId: Int? = null,
    var procedureCode: String? = null,
    var description: String? = null,
    var value: BigDecimal? = null,
    var classification: String? = null,
)
class Quotation(
    var id: Long? = null,
    var code: String? = null,
    var patientId: Int? = null,
    var patientName: String? = null,
    var patientCpf: String? = null,
    var status: String? = "PENDENTE",
    var generationDate: LocalDate? = null,
    var totalValue: BigDecimal? = null,
    var procedures: List<ProcedureItem> = emptyList(),
)
class StatusChange(var status: String? = null)
class ScheduleChange(var start: LocalDateTime? = null, var end: LocalDateTime? = null)
class AttendanceHistory(
    val id: Int,
    val patientId: Int?,
    val patientCpf: String?,
    val date: LocalDateTime,
    val status: String,
    val professional: String?,
    val procedures: List<String>,
    val notes: String?,
)
