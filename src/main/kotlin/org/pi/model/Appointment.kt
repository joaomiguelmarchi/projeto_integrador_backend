package org.pi.model

import java.time.LocalDateTime

class Appointment(
    var id: Int? = null,
    var statusCode: Int? = null,
    var date: LocalDateTime? = null,
    var title: String? = null,
    var patientId: Int? = null,
    var procedureIds: List<Int>? = null,
    var code: String? = null,
    var status: String? = null,
    var start: LocalDateTime? = null,
    var end: LocalDateTime? = null,
    var patientName: String? = null,
    var patientCpf: String? = null,
    var procedures: List<ProcedureItem>? = null,
    var professionalUserId: Int? = null,
    var notes: String? = null,
)
