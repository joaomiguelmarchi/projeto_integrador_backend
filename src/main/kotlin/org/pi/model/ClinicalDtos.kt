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
    /** Somente leitura: atendimento ativo (não cancelado) gerado a partir do orçamento. */
    var appointmentId: Int? = null,
)
class StatusChange(var status: String? = null, var adjustmentConfirmation: String? = null, var extraDueDate: java.time.LocalDate? = null)
class ScheduleChange(var start: LocalDateTime? = null, var end: LocalDateTime? = null)
