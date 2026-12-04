package org.pi.repository

import io.quarkus.hibernate.orm.panache.PanacheRepositoryBase
import jakarta.enterprise.context.ApplicationScoped
import jakarta.persistence.*
import java.time.LocalDateTime

@Entity
@Table(name = "agenda_lock")
class AgendaLock {
    @Id var id: Int = 1
}

@Entity
@Table(name = "appointment")
class AppointmentJPA {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Int = 0
    @Column(name = "status_code", nullable = false)
    var statusCode: Int = 1
    @Column(name = "appointment_date", nullable = false)
    lateinit var start: LocalDateTime
    @Column(name = "end_at")
    var end: LocalDateTime? = null
    @Column(name = "title", nullable = false, length = 150)
    var title: String = ""
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "patient_id", nullable = true)
    var patient: PatientJPA? = null
    @ManyToMany
    @JoinTable(name = "appointment_procedure", joinColumns = [JoinColumn(name = "appointment_id")],
        inverseJoinColumns = [JoinColumn(name = "procedure_id")])
    var procedures: MutableList<ProcedureJPA> = mutableListOf()
    var patientName: String? = null
    var patientCpf: String? = null
    @Lob @Column(columnDefinition = "LONGTEXT")
    var proceduresJson: String? = null
    @Lob @Column(name = "planned_procedures_json", columnDefinition = "LONGTEXT")
    var plannedProceduresJson: String? = null
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "professional_user_id")
    var professional: UserJPA? = null
    @Column(length = 4000)
    var notes: String? = null
    /** Orçamento que originou o atendimento (via POST /quotation/{id}/appointment). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "quotation_id")
    var quotation: QuotationJPA? = null
    @Lob @Column(name = "clinical_description", columnDefinition = "TEXT")
    var clinicalDescription: String? = null
    @Version
    var version: Long = 0
}
@ApplicationScoped
class AppointmentRepositoryJPA : PanacheRepositoryBase<AppointmentJPA, Int>
