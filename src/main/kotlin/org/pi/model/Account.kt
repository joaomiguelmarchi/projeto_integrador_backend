package org.pi.model

import java.math.BigDecimal
import java.time.LocalDate

class ApiAccountProcedure(
    val id: Long,
    val procedureId: Int?,
    val description: String,
    val quantity: Int,
    val unitValue: BigDecimal,
)
class ApiAccountPayment(
    val id: Long,
    val installmentNumber: Int,
    val dueDate: LocalDate,
    val value: BigDecimal,
    val status: String,
    val paidAt: LocalDate?,
)
class ApiAccount(
    val id: Long,
    val code: String,
    val status: String,
    val generatedAt: LocalDate,
    val invoicedAt: LocalDate?,
    val patientId: Int?,
    val patientName: String,
    val patientPhone: String?,
    val appointmentId: Int,
    val appointmentCode: String,
    val paymentMethod: String?,
    val quotationId: Long?,
    val totalValue: BigDecimal,
    val paidValue: BigDecimal,
    val openValue: BigDecimal,
    val overdueValue: BigDecimal,
    val procedures: List<ApiAccountProcedure>,
    val payments: List<ApiAccountPayment>,
)
class InvoiceRequest(var installments: Int? = null, var dueDates: List<LocalDate?>? = null)
class EditPaymentsRequest(var pendingIds: List<Long>? = null, var installments: List<InstallmentInput?>? = null)
class InstallmentInput(var value: BigDecimal? = null, var dueDate: LocalDate? = null)
class PayRequest(var paidAt: LocalDate? = null)
