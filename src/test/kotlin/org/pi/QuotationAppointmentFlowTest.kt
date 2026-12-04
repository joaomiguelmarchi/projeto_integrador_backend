package org.pi

import io.quarkus.test.InjectMock
import io.quarkus.test.junit.QuarkusTest
import io.restassured.RestAssured.given
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.pi.service.EmailService

/** Fluxo orçamento aprovado → agendamento → atendimento realizado → conta (faturamento). */
@QuarkusTest
class QuotationAppointmentFlowTest {
    @InjectMock lateinit var emailService: EmailService

    private fun request(cookie: String) = given().cookie("smilehub-test", cookie).contentType("application/json")
    private fun signup(email: String): String {
        given().contentType("application/json").body(mapOf("name" to "Dentista", "email" to email, "password" to "senha123"))
            .post("/user/create").then().statusCode(201)
        return given().contentType("application/json").body(mapOf("email" to email, "password" to "senha123"))
            .post("/user/login").then().statusCode(200).extract().cookie("smilehub-test")
    }
    private fun patient(cookie: String, cpf: String) = request(cookie).body(mapOf(
        "name" to "Joana", "email" to "q$cpf@example.com", "birthday" to "1990-05-10", "sex" to "Feminino",
        "responsible" to "R", "document" to cpf, "address" to "Rua", "addressesNumber" to "1", "city" to "Joinville", "statusCode" to 0,
    )).post("/patient/register").then().statusCode(200).extract().jsonPath().getInt("data.id")
    private fun procedure(cookie: String, value: Int) =
        request(cookie).body(mapOf("name" to "Proc $value", "type" to "Prevenção", "value" to value))
            .post("/procedure/register").then().statusCode(200).extract().jsonPath().getInt("data.id")
    private fun approvedQuotation(cookie: String, body: Map<String, Any>): Long {
        val id = request(cookie).body(body).post("/quotation/register").then().statusCode(200).extract().jsonPath().getLong("data.id")
        request(cookie).body(mapOf("status" to "APROVADO")).patch("/quotation/$id/status").then().statusCode(200)
        return id
    }
    private fun schedule(day: Int) = mapOf("start" to "2026-12-%02dT09:00:00".format(day), "end" to "2026-12-%02dT10:00:00".format(day))
    private fun accountOf(cookie: String, appointmentId: Int) = request(cookie).get("/account/list").then().statusCode(200)
        .extract().jsonPath().getList<Map<String, Any>>("data").first { it["appointmentId"] == appointmentId }

    @Test fun approvedQuotationBecomesAppointmentAndAccountChargesQuotationTotal() {
        val cookie = signup("quotation-flow1@example.com")
        val patientId = patient(cookie, "31415926590")
        val items = listOf(mapOf("procedureId" to procedure(cookie, 100)), mapOf("procedureId" to procedure(cookie, 50)))
        val pendingId = request(cookie).body(mapOf("patientId" to patientId, "totalValue" to 120, "procedures" to items))
            .post("/quotation/register").then().statusCode(200).extract().jsonPath().getLong("data.id")

        // Orçamento pendente não pode virar agendamento.
        request(cookie).body(schedule(1)).post("/quotation/$pendingId/appointment").then().statusCode(409)
            .body("error.code", equalTo("QUOTATION_NOT_APPROVED"))
        request(cookie).body(mapOf("status" to "APROVADO")).patch("/quotation/$pendingId/status").then().statusCode(200)
        request(cookie).delete("/patient/delete/$patientId").then().statusCode(409)
        request(cookie).delete("/procedure/delete/${items.first().getValue("procedureId")}").then().statusCode(409)
        // Aprovar não gera agendamento automaticamente.
        assertNull(request(cookie).get("/quotation/details/$pendingId").jsonPath().get<Any?>("data.appointmentId"))

        request(cookie).body(mapOf("start" to "2026-12-01T09:00:00")).post("/quotation/$pendingId/appointment").then().statusCode(400)
        request(cookie).body(mapOf("start" to "2026-12-01T10:00:00", "end" to "2026-12-01T09:00:00"))
            .post("/quotation/$pendingId/appointment").then().statusCode(400)
        request(cookie).body(schedule(1)).post("/quotation/999999/appointment").then().statusCode(404)

        val appointment = request(cookie).body(schedule(1)).post("/quotation/$pendingId/appointment")
            .then().statusCode(200).extract().jsonPath()
        val appointmentId = appointment.getInt("data.id")
        assertEquals("PENDENTE", appointment.getString("data.status"))
        assertEquals(pendingId, appointment.getLong("data.quotationId"))
        assertEquals(patientId, appointment.getInt("data.patientId"))
        assertEquals("2026-12-01T09:00:00", appointment.getString("data.start"))
        assertEquals(listOf(100f, 50f), appointment.getList<Float>("data.procedures.value"))
        assertEquals(appointmentId, request(cookie).get("/quotation/details/$pendingId").jsonPath().getInt("data.appointmentId"))
        val listed = request(cookie).get("/quotation/list").jsonPath().getList<Map<String, Any>>("data").first { (it["id"] as Number).toLong() == pendingId }
        assertEquals(appointmentId, listed["appointmentId"])

        request(cookie).delete("/quotation/delete/$pendingId").then().statusCode(409)
        request(cookie).body(mapOf("status" to "INATIVO")).patch("/quotation/$pendingId/status").then().statusCode(409)
        assertEquals("APROVADO", request(cookie).get("/quotation/details/$pendingId").jsonPath().getString("data.status"))

        val secondId = request(cookie).body(schedule(2)).post("/quotation/$pendingId/appointment").then().statusCode(200)
            .extract().jsonPath().getInt("data.id")

        request(cookie).body(mapOf("status" to "REALIZADO")).patch("/appointment/$appointmentId/status").then().statusCode(200)
        val accountId = (accountOf(cookie, appointmentId)["id"] as Number).toLong()
        val account = request(cookie).get("/account/details/$accountId").then().statusCode(200).extract().jsonPath()
        assertEquals("PENDENTE", account.getString("data.status"))
        assertEquals(pendingId, account.getLong("data.quotationId"))
        assertEquals(120f, account.getFloat("data.totalValue"))
        assertEquals(2, account.getList<Any>("data.procedures").size)
        assertTrue(account.getList<Float>("data.payments.value").isEmpty())
        request(cookie).patch("/quotation/$pendingId/reopen").then().statusCode(409)
        assertEquals("PENDENTE", request(cookie).get("/appointment/details/$secondId").jsonPath().getString("data.status"))
        request(cookie).body(mapOf("status" to "REALIZADO")).patch("/appointment/$secondId/status").then().statusCode(200)
        val linked = request(cookie).get("/account/list").jsonPath().getList<Map<String, Any?>>("data").filter { (it["quotationId"] as? Number)?.toLong() == pendingId }
        assertEquals(1, linked.size)
    }

    @Test fun cancelledAppointmentAllowsNewScheduleAndQuotationWithoutItems() {
        val cookie = signup("quotation-flow2@example.com")
        val id = approvedQuotation(cookie, mapOf("patientName" to "Avulso", "totalValue" to 80))

        val first = request(cookie).body(schedule(3)).post("/quotation/$id/appointment").then().statusCode(200).extract().jsonPath()
        assertEquals("Orçamento #%07d".format(id), first.getString("data.procedures[0].description"))
        assertEquals(80f, first.getFloat("data.procedures[0].value"))
        assertEquals("Avulso", first.getString("data.patientName"))

        request(cookie).delete("/appointment/delete/${first.getInt("data.id")}").then().statusCode(200)
        assertNull(request(cookie).get("/quotation/details/$id").jsonPath().get<Any?>("data.appointmentId"))

        val second = request(cookie).body(schedule(4)).post("/quotation/$id/appointment").then().statusCode(200)
            .extract().jsonPath().getInt("data.id")
        assertNotEquals(first.getInt("data.id"), second)
        request(cookie).body(mapOf("status" to "REALIZADO")).patch("/appointment/$second/status").then().statusCode(200)
        val account = accountOf(cookie, second)
        assertEquals(80f, (account["totalValue"] as Number).toFloat())
        assertTrue((account["procedures"] as List<*>).isEmpty())
    }

    @Test fun onlyRealizedAppointmentCreatesAccount() {
        val cookie = signup("quotation-flow3@example.com")
        val id = approvedQuotation(cookie, mapOf("patientName" to "Confirmado", "totalValue" to 60))
        val appointmentId = request(cookie).body(schedule(5)).post("/quotation/$id/appointment").then().statusCode(200)
            .extract().jsonPath().getInt("data.id")
        val countAccounts = {
            request(cookie).get("/account/list").jsonPath().getList<Map<String, Any>>("data").count { it["appointmentId"] == appointmentId }
        }
        assertEquals(0, countAccounts())

        request(cookie).body(mapOf("status" to "CONFIRMADO")).patch("/appointment/$appointmentId/status").then().statusCode(200)
        assertEquals(0, countAccounts())
        request(cookie).body(mapOf("status" to "REALIZADO")).patch("/appointment/$appointmentId/status").then().statusCode(200)
        assertEquals(1, countAccounts())
    }
}
