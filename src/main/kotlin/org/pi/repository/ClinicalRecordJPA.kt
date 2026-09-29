package org.pi.repository

import jakarta.persistence.*
import java.time.Instant
import java.time.LocalDate

@Entity
@Table(name = "clinical_records")
class ClinicalRecordJPA {
    @Id
    var patientId: Int = 0
    @Lob @Column(nullable = false, columnDefinition = "LONGTEXT")
    var anamnesisJson: String = "{}"
    var updatedAt: Instant = Instant.now()
    @Version var version: Long = 0
}
@Entity
@Table(name = "exam_attachments")
class ExamAttachmentJPA {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long = 0
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "patient_id")
    lateinit var patient: PatientJPA
    var type: String = ""
    var examDate: LocalDate = LocalDate.now()
    @Column(length = 4000)
    var notes: String? = null
    var originalFileName: String = ""
    var contentType: String = ""
    var fileSize: Long = 0
    @Lob @Basic(fetch = FetchType.LAZY) @Column(nullable = false, columnDefinition = "LONGBLOB")
    var content: ByteArray = byteArrayOf()
    var createdAt: Instant = Instant.now()
}
