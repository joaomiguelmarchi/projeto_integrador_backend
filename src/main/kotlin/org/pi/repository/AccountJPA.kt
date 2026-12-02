package org.pi.repository

import jakarta.persistence.*
import java.math.BigDecimal
import java.time.LocalDate

@Entity
@Table(name = "account", indexes = [Index(columnList = "status"), Index(columnList = "patient_id")])
class AccountJPA {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long = 0
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "patient_id")
    var patient: PatientJPA? = null
    @Column(nullable = false)
    var patientName: String = ""
    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "appointment_id", nullable = false, unique = true)
    lateinit var appointment: AppointmentJPA
    @Column(nullable = false)
    var status: String = "PENDENTE"
    @Column(nullable = false)
    var generatedAt: LocalDate = LocalDate.now()
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "quotation_id", unique = true)
    var quotation: QuotationJPA? = null
    var paymentMethod: String? = null
    var invoicedAt: LocalDate? = null
    var inactivatedAt: LocalDate? = null
    @OneToMany(mappedBy = "account", cascade = [CascadeType.ALL], orphanRemoval = true)
    @OrderBy("id")
    var procedures: MutableList<AccountProcedureJPA> = mutableListOf()
    @OneToMany(mappedBy = "account", cascade = [CascadeType.ALL], orphanRemoval = true)
    @OrderBy("installmentNumber")
    var payments: MutableList<AccountPaymentJPA> = mutableListOf()
    @Version
    var version: Long = 0
}

@Entity
@Table(name = "account_procedure")
class AccountProcedureJPA {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long = 0
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "account_id")
    lateinit var account: AccountJPA
    var procedureId: Int? = null
    @Column(name = "extra_appointment_id")
    var extraAppointmentId: Int? = null
    @Column(nullable = false)
    var description: String = ""
    @Column(nullable = false)
    var quantity: Int = 1
    @Column(nullable = false, precision = 12, scale = 2)
    var unitValue: BigDecimal = BigDecimal.ZERO
}

@Entity
@Table(name = "account_payment", indexes = [Index(columnList = "dueDate")])
class AccountPaymentJPA {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long = 0
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "account_id")
    lateinit var account: AccountJPA
    @Column(nullable = false)
    var installmentNumber: Int = 1
    @Column(nullable = false)
    var dueDate: LocalDate = LocalDate.now()
    @Column(name = "payment_value", nullable = false, precision = 12, scale = 2)
    var value: BigDecimal = BigDecimal.ZERO
    @Column(nullable = false)
    var status: String = "PENDENTE"
    var paidAt: LocalDate? = null
}
