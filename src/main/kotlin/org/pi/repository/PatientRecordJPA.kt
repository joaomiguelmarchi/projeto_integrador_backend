package org.pi.repository

import io.quarkus.hibernate.orm.panache.PanacheRepositoryBase
import jakarta.enterprise.context.ApplicationScoped
import jakarta.persistence.*
import org.pi.model.AnamnesisType
import org.pi.model.ExamType
import org.pi.model.HealthAnswer
import java.time.LocalDate
import java.time.LocalDateTime

@Entity
@Table(name = "anamnesis")
class AnamnesisJPA {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long = 0
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "patient_id", nullable = false, unique = true)
    lateinit var patient: PatientJPA
    @Enumerated(EnumType.STRING) @Column(name = "selected_type", nullable = false, length = 20)
    var selectedType: AnamnesisType = AnamnesisType.ADULTO

    @Column(name = "adult_main_complaint", length = 1000) var adultMainComplaint: String = ""
    @Column(name = "adult_brushing_frequency", length = 500) var adultBrushingFrequency: String = ""
    @Column(name = "adult_floss_use", length = 500) var adultFlossUse: String = ""

    @Column(name = "ped_main_complaint", length = 1000) var pedMainComplaint: String = ""
    @Column(name = "ped_siblings_count", length = 50) var pedSiblingsCount: String = ""
    @Column(name = "ped_main_caregiver", length = 500) var pedMainCaregiver: String = ""
    @Column(name = "ped_preferred_activity", length = 500) var pedPreferredActivity: String = ""
    @Column(name = "ped_attends_school", nullable = false) var pedAttendsSchool: Boolean = false
    @Column(name = "ped_attends_daycare", nullable = false) var pedAttendsDaycare: Boolean = false
    @Column(name = "ped_attends_after_school", nullable = false) var pedAttendsAfterSchool: Boolean = false
    @Column(name = "ped_school_period", length = 500) var pedSchoolPeriod: String = ""
    @Column(name = "ped_brushing", length = 500) var pedBrushing: String = ""
    @Column(name = "ped_brushing_frequency", length = 500) var pedBrushingFrequency: String = ""
    @Column(name = "ped_floss_use", length = 500) var pedFlossUse: String = ""
    @Column(name = "ped_school_medical_care", nullable = false) var pedSchoolMedicalCare: Boolean = false
    @Column(name = "ped_school_dental_care", nullable = false) var pedSchoolDentalCare: Boolean = false
    @Column(name = "ped_school_food", nullable = false) var pedSchoolFood: Boolean = false
    @Enumerated(EnumType.STRING) @Column(name = "ped_first_dentist_visit", length = 10)
    var pedFirstDentistVisit: HealthAnswer? = null
    @Column(name = "ped_last_dentist_visit", length = 500) var pedLastDentistVisit: String = ""

    @OneToMany(mappedBy = "anamnesis", cascade = [CascadeType.ALL], orphanRemoval = true)
    var responses: MutableList<AnamnesisResponseJPA> = mutableListOf()

    @Column(name = "created_at", nullable = false) var createdAt: LocalDateTime = LocalDateTime.now()
    @Column(name = "updated_at", nullable = false) var updatedAt: LocalDateTime = LocalDateTime.now()
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "updated_by")
    var updatedBy: UserJPA? = null
    @Version var version: Long = 0
}

@Entity
@Table(
    name = "anamnesis_response",
    uniqueConstraints = [UniqueConstraint(columnNames = ["anamnesis_id", "model", "question_key"])],
)
class AnamnesisResponseJPA {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long = 0
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "anamnesis_id", nullable = false)
    lateinit var anamnesis: AnamnesisJPA
    @Enumerated(EnumType.STRING) @Column(name = "model", nullable = false, length = 20)
    var model: AnamnesisType = AnamnesisType.ADULTO
    @Column(name = "question_key", nullable = false, length = 64)
    var questionKey: String = ""
    @Enumerated(EnumType.STRING) @Column(name = "answer", length = 20)
    var answer: HealthAnswer? = null
    @Column(name = "details", length = 500)
    var details: String = ""
}

@Entity
@Table(name = "exam", indexes = [Index(name = "idx_exam_patient", columnList = "patient_id")])
class ExamJPA {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long = 0
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "patient_id", nullable = false)
    lateinit var patient: PatientJPA
    @Enumerated(EnumType.STRING) @Column(name = "type", nullable = false, length = 40)
    var type: ExamType = ExamType.OUTRO
    @Column(name = "exam_date", nullable = false) var examDate: LocalDate = LocalDate.now()
    @Column(name = "notes", length = 500) var notes: String = ""
    @Column(name = "file_name", nullable = false, length = 255) var fileName: String = ""
    @Column(name = "file_type", nullable = false, length = 100) var fileType: String = ""
    @Column(name = "size_bytes", nullable = false) var sizeBytes: Long = 0
    /** Chave interna no armazenamento de arquivos; nunca exposta pela API. */
    @Column(name = "storage_key", nullable = false, length = 255) var storageKey: String = ""
    @Column(name = "created_at", nullable = false) var createdAt: LocalDateTime = LocalDateTime.now()
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "created_by")
    var createdBy: UserJPA? = null
    @Column(name = "deleted_at") var deletedAt: LocalDateTime? = null
}

@ApplicationScoped
class AnamnesisRepositoryJPA : PanacheRepositoryBase<AnamnesisJPA, Long>

@ApplicationScoped
class ExamRepositoryJPA : PanacheRepositoryBase<ExamJPA, Long>
