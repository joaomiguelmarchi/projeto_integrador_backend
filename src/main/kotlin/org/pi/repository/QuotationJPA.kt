package org.pi.repository

import jakarta.persistence.*
import java.time.LocalDate
import java.time.Instant
import java.math.BigDecimal

@Entity
@Table(name = "quotations")
class QuotationJPA {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long = 0
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "patient_id")
    var patient: PatientJPA? = null
    @Column(nullable = false)
    var patientName: String = ""
    var patientCpf: String? = null
    @Column(nullable = false)
    var status: String = "PENDENTE"
    @Column(nullable = false)
    var generationDate: LocalDate = LocalDate.now()
    @Column(nullable = false, precision = 12, scale = 2)
    var totalValue: BigDecimal = BigDecimal.ZERO
    @Lob @Column(nullable = false, columnDefinition = "LONGTEXT")
    var proceduresJson: String = "[]"
    var createdByUserId: Int? = null
    var createdAt: Instant = Instant.now()
    var updatedAt: Instant = Instant.now()
    @Version
    var version: Long = 0
}
