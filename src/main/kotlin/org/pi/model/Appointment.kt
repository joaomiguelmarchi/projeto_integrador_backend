package org.pi.model

import java.time.LocalDateTime

class ClinicalHistoryEntry(val appointment: Appointment, val description: String)
class ClinicalDescriptionChange(var description: String? = null, var previous: String? = null)

class Appointment(
    var id: Int? = null,
    var title: String? = null,
    var patientId: Int? = null,
    var code: String? = null,
    var status: String? = null,
    var start: LocalDateTime? = null,
    var end: LocalDateTime? = null,
    var patientName: String? = null,
    var patientCpf: String? = null,
    var procedures: List<ProcedureItem>? = null,
    var professionalUserId: Int? = null,
    /** Somente leitura: nome do profissional responsável. */
    var professionalName: String? = null,
    var notes: String? = null,
    /** Somente leitura: orçamento que originou o atendimento. */
    var quotationId: Long? = null,
)
