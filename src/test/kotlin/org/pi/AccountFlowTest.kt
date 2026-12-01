package org.pi

import io.quarkus.test.InjectMock
import io.quarkus.test.junit.QuarkusTest
import io.restassured.RestAssured.given
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.pi.service.EmailService
import java.time.LocalDate

@QuarkusTest
class AccountFlowTest {
    @InjectMock lateinit var emailService: EmailService

    private fun request(cookie: String) = given().cookie("smilehub-test", cookie).contentType("application/json")
    private fun signup(email: String): String {
        given().contentType("application/json").body(mapOf("name" to "Dentista", "email" to email, "password" to "senha123"))
            .post("/user/create").then().statusCode(201)
        return given().contentType("application/json").body(mapOf("email" to email, "password" to "senha123"))
            .post("/user/login").then().statusCode(200).extract().cookie("smilehub-test")
    }
    /** Creates an appointment with [procedures] (procedure value, repeated per entry) and marks it REALIZADO. */
    private fun realizedAppointment(cookie: String, cpf: String, hour: Int, values: List<Int>): Int {
        val patientId = request(cookie).body(mapOf(
            "name" to "Maria", "email" to "m$cpf@example.com", "birthday" to "1990-05-10", "sex" to "Feminino",
            "responsible" to "R", "document" to cpf, "address" to "Rua", "addressesNumber" to "1", "city" to "Joinville", "statusCode" to 0,
            "commercialPhoneNumber" to "(11) 3333-4444",
        )).post("/patient/register").then().statusCode(200).extract().jsonPath().getInt("data.id")
        val ids = values.distinct().associateWith { value ->
            request(cookie).body(mapOf("name" to "Proc $value", "type" to "Prevenção", "value" to value))
                .post("/procedure/register").then().statusCode(200).extract().jsonPath().getInt("data.id")
        }
        val items = values.map { mapOf("procedureId" to ids.getValue(it)) }
        val start = "2026-11-%02dT10:00:00".format(hour)
        val end = "2026-11-%02dT11:00:00".format(hour)
        val id = request(cookie).body(mapOf("patientId" to patientId, "start" to start, "end" to end, "procedures" to items))
            .post("/appointment/register").then().statusCode(200).extract().jsonPath().getInt("data.id")
        request(cookie).body(mapOf("status" to "REALIZADO")).patch("/appointment/$id/status").then().statusCode(200)
        return id
    }
    private fun accountOf(cookie: String, appointmentId: Int) = request(cookie).get("/account/list").then().statusCode(200)
        .extract().jsonPath().getList<Map<String, Any>>("data").first { it["appointmentId"] == appointmentId }

    @Test fun generatesInvoicesAndPays() {
        val cookie = signup("account1@example.com")
        val appointmentId = realizedAppointment(cookie, "12345678909", 1, listOf(100))
        // Marking REALIZADO again must not duplicate the account.
        request(cookie).body(mapOf("status" to "REALIZADO")).patch("/appointment/$appointmentId/status").then().statusCode(200)
        val summary = accountOf(cookie, appointmentId)
        assertEquals(1, request(cookie).get("/account/list").jsonPath().getList<Any>("data").count { (it as Map<*, *>)["appointmentId"] == appointmentId })
        val id = (summary["id"] as Number).toLong()
        val account = request(cookie).get("/account/details/$id").then().statusCode(200).extract().jsonPath()
        assertEquals("PENDENTE", account.getString("data.status"))
        assertEquals("CTA-%06d".format(id), account.getString("data.code"))
        assertEquals("(11) 3333-4444", account.getString("data.patientPhone"))
        assertEquals(100f, account.getFloat("data.totalValue"))
        assertEquals(0, account.getList<Any>("data.payments").size)
        val paymentId = 1L

        request(cookie).patch("/account/$id/payments/$paymentId/pay").then().statusCode(409)
            .body("error.code", org.hamcrest.Matchers.equalTo("ACCOUNT_INVALID_STATUS"))
        request(cookie).body(mapOf("installments" to 25)).patch("/account/$id/invoice").then().statusCode(400)
        val invoiced = request(cookie).body(mapOf("installments" to 3, "dueDates" to listOf("2026-01-31", "2026-02-12", "2026-03-19")))
            .patch("/account/$id/invoice").then().statusCode(200).extract().jsonPath()
        assertEquals("FATURADO", invoiced.getString("data.status"))
        assertEquals(listOf(33.33f, 33.33f, 33.34f), invoiced.getList<Float>("data.payments.value"))
        assertEquals(listOf("2026-01-31", "2026-02-12", "2026-03-19"), invoiced.getList<String>("data.payments.dueDate"))
        assertEquals(100f, invoiced.getFloat("data.overdueValue"))
        request(cookie).patch("/account/$id/invoice").then().statusCode(409)

        val first = invoiced.getLong("data.payments[0].id")
        request(cookie).body(mapOf("paidAt" to LocalDate.now().plusDays(3).toString()))
            .patch("/account/$id/payments/$first/pay").then().statusCode(400)
        val paid = request(cookie).patch("/account/$id/payments/$first/pay").then().statusCode(200).extract().jsonPath()
        assertEquals("PAGO", paid.getString("data.payments[0].status"))
        assertEquals(33.33f, paid.getFloat("data.paidValue"))
        assertEquals(66.67f, paid.getFloat("data.overdueValue"))
        request(cookie).patch("/account/$id/payments/$first/pay").then().statusCode(409)
            .body("error.code", org.hamcrest.Matchers.equalTo("PAYMENT_ALREADY_PAID"))
        request(cookie).patch("/account/$id/payments/999999/pay").then().statusCode(404)
            .body("error.code", org.hamcrest.Matchers.equalTo("PAYMENT_NOT_FOUND"))
        assertTrue(request(cookie).get("/account/debtors").jsonPath().getList<Int>("data.id").contains(id.toInt()))

        request(cookie).delete("/account/delete/$id").then().statusCode(200).body("data", org.hamcrest.Matchers.equalTo(true))
        request(cookie).delete("/account/delete/$id").then().statusCode(409)
        val inactive = request(cookie).get("/account/details/$id").jsonPath()
        assertEquals("INATIVO", inactive.getString("data.status"))
        assertEquals(0f, inactive.getFloat("data.overdueValue"))
        assertEquals(0, request(cookie).get("/account/debtors").jsonPath().getList<Int>("data.id").count { it == id.toInt() })
        request(cookie).get("/account/details/999999").then().statusCode(404)
            .body("error.code", org.hamcrest.Matchers.equalTo("ACCOUNT_NOT_FOUND"))
        request(cookie).get("/account/list?status=XYZ").then().statusCode(400)
    }

    @Test fun groupsProceduresAndInactivatesPendingWhenAppointmentCancelled() {
        val cookie = signup("account2@example.com")
        val appointmentId = realizedAppointment(cookie, "98765432100", 2, listOf(50, 50, 30))
        val summary = accountOf(cookie, appointmentId)
        val id = (summary["id"] as Number).toLong()
        val account = request(cookie).get("/account/details/$id").jsonPath()
        assertEquals(130f, account.getFloat("data.totalValue"))
        assertEquals(2, account.getList<Any>("data.procedures").size)
        request(cookie).body(mapOf("installments" to 1, "dueDates" to listOf("2026-01-31"))).patch("/account/$id/invoice").then().statusCode(200)
            .body("data.payments.size()", org.hamcrest.Matchers.equalTo(1))

        val other = realizedAppointment(cookie, "39053344705", 3, listOf(80))
        val otherId = (accountOf(cookie, other)["id"] as Number).toLong()
        request(cookie).body(mapOf("status" to "CANCELADO")).patch("/appointment/$other/status").then().statusCode(200)
        assertEquals("INATIVO", request(cookie).get("/account/details/$otherId").jsonPath().getString("data.status"))
        assertTrue(request(cookie).get("/account/list?status=INATIVO").jsonPath().getList<Int>("data.id").contains(otherId.toInt()))
        // Faturado accounts survive an appointment status change.
        request(cookie).body(mapOf("status" to "CANCELADO")).patch("/appointment/$appointmentId/status").then().statusCode(200)
        assertEquals("FATURADO", request(cookie).get("/account/details/$id").jsonPath().getString("data.status"))
    }
}
