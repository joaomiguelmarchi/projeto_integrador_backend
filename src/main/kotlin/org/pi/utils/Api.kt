package org.pi.utils

import jakarta.ws.rs.WebApplicationException
import jakarta.ws.rs.core.Response
import jakarta.ws.rs.ext.ExceptionMapper
import jakarta.ws.rs.ext.Provider
import org.pi.utils.entities.DefaultError
import org.pi.utils.entities.DefaultResponse
import org.jboss.logging.Logger
import java.time.LocalDate
import java.time.Period
import java.math.BigDecimal
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale

class ApiException(val status: Int, val code: String, override val message: String) : RuntimeException(message)
fun invalid(message: String): Nothing = throw ApiException(400, "VALIDATION_ERROR", message)
fun missing(label: String): Nothing = throw ApiException(404, "NOT_FOUND", "$label não encontrado.")
fun patientNotFound(): Nothing = throw ApiException(404, "PATIENT_NOT_FOUND", "Paciente não encontrado.")
fun patientInactive(): Nothing =
    throw ApiException(409, "PATIENT_INACTIVE", "Não é possível alterar o prontuário de um paciente inativo.")

val CLINIC_ZONE: ZoneId = ZoneId.of("America/Sao_Paulo")
/** Data/hora local da clínica, sem fração de segundo (formato `YYYY-MM-DDTHH:mm:ss`). */
fun clinicNow(): LocalDateTime = LocalDateTime.now(CLINIC_ZONE).truncatedTo(ChronoUnit.SECONDS)
fun conflict(message: String): Nothing = throw ApiException(409, "CONFLICT", message)
fun required(value: String?, label: String, max: Int = 255): String {
    val result = value?.trim().orEmpty()
    if (result.isEmpty() || result.length > max) invalid("$label é obrigatório e deve ter até $max caracteres.")
    return result
}
fun email(value: String?): String {
    val result = required(value, "E-mail", 90).lowercase(Locale.ROOT)
    if (!Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$").matches(result)) invalid("E-mail inválido.")
    return result
}
fun cpf(value: String?): String {
    val raw = required(value, "CPF", 20)
    if (raw.any { !it.isDigit() && it !in ".- " }) invalid("CPF inválido.")
    val digits = raw.filter { it in '0'..'9' }
    if (digits.length != 11 || digits.toSet().size == 1) invalid("CPF inválido.")
    for (length in 9..10) {
        val sum = (0 until length).sumOf { (digits[it] - '0') * (length + 1 - it) }
        val check = (sum * 10 % 11).let { if (it == 10) 0 else it }
        if (check != digits[length] - '0') invalid("CPF inválido.")
    }
    return digits
}
fun age(birthday: LocalDate?): Int {
    if (birthday == null || birthday.isAfter(LocalDate.now())) invalid("Data de nascimento inválida.")
    return Period.between(birthday, LocalDate.now()).years
}
fun activeStatus(status: Int?): Int = (status ?: 0).also {
    if (it !in 0..1) invalid("Status deve ser 0 (ativo) ou 1 (inativo).")
}
fun money(value: BigDecimal?, positive: Boolean = false): BigDecimal {
    if (value == null || value.signum() < 0 || (positive && value.signum() == 0) || value > BigDecimal("9999999999.99"))
        invalid("Valor monetário inválido.")
    return try { value.setScale(2, java.math.RoundingMode.UNNECESSARY) }
    catch (_: ArithmeticException) { invalid("Valor deve ter no máximo duas casas decimais.") }
}

@Provider
class ApiExceptionMapper : ExceptionMapper<ApiException> {
    override fun toResponse(e: ApiException): Response = Response.status(e.status)
        .entity(DefaultResponse<Any>(error = DefaultError(e.code, e.message))).build()
}

@Provider
class UnexpectedExceptionMapper : ExceptionMapper<Exception> {
    override fun toResponse(e: Exception): Response {
        val causes = generateSequence<Throwable>(e) { it.cause }.take(12).toList()
        if (causes.any { it is jakarta.persistence.OptimisticLockException }) {
            return Response.status(409).entity(DefaultResponse<Any>(error =
                DefaultError("CONFLICT", "Registro alterado por outra operação. Recarregue os dados."))).build()
        }
        if (causes.filterIsInstance<java.sql.SQLException>().any { it.errorCode == 1062 || it.sqlState == "23505" }) {
            return Response.status(409).entity(DefaultResponse<Any>(error =
                DefaultError("CONFLICT", "CPF ou e-mail já cadastrado."))).build()
        }
        if (e is WebApplicationException) {
            val status = e.response.status
            val message = when (status) {
                401 -> "Autenticação necessária."
                403 -> "Acesso negado."
                404 -> "Recurso não encontrado."
                413 -> "Arquivo excede o limite permitido."
                else -> "Requisição inválida."
            }
            return Response.status(status).entity(DefaultResponse<Any>(error = DefaultError("HTTP_$status", message))).build()
        }
        Logger.getLogger(javaClass).error("Falha ao processar requisição", e)
        return Response.serverError().entity(DefaultResponse<Any>(error = DefaultError("UNEXPECTED", "Não foi possível concluir a operação."))).build()
    }
}

@Provider
class AuthenticationExceptionMapper : ExceptionMapper<io.quarkus.security.AuthenticationFailedException> {
    override fun toResponse(e: io.quarkus.security.AuthenticationFailedException): Response =
        Response.status(401).entity(DefaultResponse<Any>(error = DefaultError("UNAUTHORIZED", "Sessão inválida ou expirada."))).build()
}

@Provider
class UnauthorizedExceptionMapper : ExceptionMapper<io.quarkus.security.UnauthorizedException> {
    override fun toResponse(e: io.quarkus.security.UnauthorizedException): Response =
        Response.status(401).entity(DefaultResponse<Any>(error = DefaultError("UNAUTHORIZED", "Autenticação necessária."))).build()
}

@Provider
class ForbiddenExceptionMapper : ExceptionMapper<io.quarkus.security.ForbiddenException> {
    override fun toResponse(e: io.quarkus.security.ForbiddenException): Response =
        Response.status(403).entity(DefaultResponse<Any>(error = DefaultError("FORBIDDEN", "Acesso negado."))).build()
}
