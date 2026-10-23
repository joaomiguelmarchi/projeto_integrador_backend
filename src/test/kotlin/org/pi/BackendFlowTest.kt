package org.pi

import io.quarkus.test.junit.QuarkusTest
import io.quarkus.test.InjectMock
import io.restassured.RestAssured.given
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Assertions.*
import org.mockito.Mockito.*
import org.mockito.ArgumentCaptor
import org.pi.service.EmailService
import org.pi.utils.entities.Email
import java.time.LocalDate

@QuarkusTest
class BackendFlowTest {
    @InjectMock lateinit var emailService: EmailService

    private fun signup(email: String): String {
        given().contentType("application/json").body(mapOf("name" to "Dentista", "email" to email, "password" to "senha123"))
            .post("/user/create").then().statusCode(201)
        return login(email, "senha123")
    }
    private fun login(email: String, password: String): String =
        given().contentType("application/json").body(mapOf("email" to email, "password" to password))
            .post("/user/login").then().statusCode(200).extract().cookie("smilehub-test")
    private fun patient(name: String, cpf: String) = mutableMapOf<String, Any?>(
        "name" to name, "email" to "PACIENTE@example.com", "birthday" to "1990-05-10",
        "sex" to "Feminino", "responsible" to "Responsável", "document" to cpf,
        "address" to "Rua Um", "addressesNumber" to "10", "statusCode" to 0,
    )
    private fun request(cookie: String) = given().cookie("smilehub-test", cookie).contentType("application/json")

    @Test fun patientAndProcedureLifecycle() {
        val cookie = signup("lifecycle@example.com")
        val body = patient("Paciente", "529.982.247-25")
        val created = request(cookie).body(body).post("/patient/register").then().statusCode(200).extract().jsonPath()
        val id = created.getInt("data.id")
        assertEquals("paciente@example.com", created.getString("data.email"))
        assertEquals("52998224725", created.getString("data.document"))
        assertEquals(0, created.getInt("data.statusCode"))
        request(cookie).body(body).post("/patient/register").then().statusCode(409)
        body["id"] = id
        body["statusCode"] = 1
        request(cookie).body(body).post("/patient/edit").then().statusCode(200)
        assertEquals(1, request(cookie).get("/patient/details/$id").jsonPath().getInt("data.statusCode"))
        body["statusCode"] = 0
        request(cookie).body(body).post("/patient/edit").then().statusCode(200)
        request(cookie).delete("/patient/delete/$id").then().statusCode(200)
        assertEquals(1, request(cookie).get("/patient/details/$id").jsonPath().getInt("data.statusCode"))
        request(cookie).get("/patient/details/999999").then().statusCode(404)
        val procedure = mutableMapOf<String, Any>("name" to "Limpeza", "value" to 150, "type" to "Prevenção", "statusCode" to 1)
        val procedureId = request(cookie).body(procedure).post("/procedure/register").then().statusCode(200).extract().jsonPath().getInt("data.id")
        assertEquals(0, request(cookie).get("/procedure/details/$procedureId").jsonPath().getInt("data.statusCode"))
        request(cookie).delete("/procedure/delete/$procedureId").then().statusCode(200)
        assertEquals(1, request(cookie).get("/procedure/details/$procedureId").jsonPath().getInt("data.statusCode"))
        procedure["value"] = -1
        request(cookie).body(procedure).post("/procedure/register").then().statusCode(400)
    }

    @Test fun quotationScheduleRecordAndExams() {
        val cookie = signup("clinical@example.com")
        val patientId = request(cookie).body(patient("Maria", "11144477735")).post("/patient/register")
            .then().statusCode(200).extract().jsonPath().getInt("data.id")
        val procedureId = request(cookie).body(mapOf("name" to "Consulta", "type" to "Prevenção", "value" to 100))
            .post("/procedure/register").then().statusCode(200).extract().jsonPath().getInt("data.id")
        val items = listOf(mapOf("procedureId" to procedureId))
        val quotation = request(cookie).body(mapOf("patientName" to "Visitante", "totalValue" to 0, "procedures" to items))
            .post("/quotation/register").then().statusCode(200).extract().jsonPath()
        val quotationId = quotation.getLong("data.id")
        assertEquals(100f, quotation.getFloat("data.totalValue"))
        request(cookie).body(mapOf("status" to "APROVADO")).patch("/quotation/$quotationId/status").then().statusCode(200)
        request(cookie).delete("/quotation/delete/$quotationId").then().statusCode(200)
        request(cookie).body(mapOf("status" to "APROVADO")).patch("/quotation/$quotationId/status").then().statusCode(400)
        request(cookie).body(mapOf("status" to "PENDENTE")).patch("/quotation/$quotationId/status").then().statusCode(200)

        val professionalId = request(cookie).get("/user/me").jsonPath().getInt("data.id")
        val appointment = mutableMapOf<String, Any>(
            "patientId" to patientId, "start" to "2026-10-10T10:00:00", "end" to "2026-10-10T11:00:00",
            "procedures" to items, "status" to "PENDENTE", "professionalUserId" to professionalId,
        )
        request(cookie).body(appointment - "start").post("/appointment/register").then().statusCode(400)
        request(cookie).body(appointment - "end").post("/appointment/register").then().statusCode(400)
        val createdAppointment = request(cookie).body(appointment).post("/appointment/register")
            .then().statusCode(200).extract().jsonPath()
        val appointmentId = createdAppointment.getInt("data.id")
        assertEquals("2026-10-10T10:00:00", createdAppointment.getString("data.start"))
        assertEquals("2026-10-10T11:00:00", createdAppointment.getString("data.end"))
        val appointmentFields = createdAppointment.getMap<String, Any?>("data")
        assertEquals(false, appointmentFields.containsKey("date"))
        assertEquals(false, appointmentFields.containsKey("statusCode"))
        assertEquals(false, appointmentFields.containsKey("procedureIds"))
        request(cookie).body(appointment).post("/appointment/register").then().statusCode(409)
        request(cookie).body(mapOf("start" to "2026-10-10T12:00:00", "end" to "2026-10-10T11:00:00"))
            .patch("/appointment/$appointmentId/schedule").then().statusCode(400)
        request(cookie).body(mapOf("start" to "2026-10-10T12:00:00", "end" to "2026-10-10T13:00:00"))
            .patch("/appointment/$appointmentId/schedule").then().statusCode(200)
        request(cookie).body(mapOf("status" to "REALIZADO")).patch("/appointment/$appointmentId/status").then().statusCode(200)
        val history = request(cookie).get("/patient-record/$patientId/attendances").then().statusCode(200).extract().jsonPath()
        assertEquals("REALIZADO", history.getString("data[0].status"))
        request(cookie).body(mapOf("id" to procedureId, "name" to "Consulta alterada", "type" to "Prevenção", "value" to 200, "statusCode" to 0))
            .post("/procedure/edit").then().statusCode(200)
        assertEquals(100f, request(cookie).get("/quotation/details/$quotationId").jsonPath().getFloat("data.procedures[0].value"))
        assertEquals("Consulta", request(cookie).get("/appointment/details/$appointmentId").jsonPath().getString("data.procedures[0].description"))

        val anamnesis = mapOf("selectedAnamnesisType" to "adult",
            "adultAnamnesis" to mapOf("mainComplaint" to "Dor", "responses" to mapOf("allergy" to mapOf("answer" to "Não"))))
        request(cookie).body(anamnesis).post("/patient-record/$patientId/anamnesis").then().statusCode(200)
        assertEquals("Dor", request(cookie).get("/patient-record/$patientId").jsonPath().getString("data.adultAnamnesis.mainComplaint"))
        val pdf = "%PDF-1.4\n1 0 obj <<>> endobj\n%%EOF".toByteArray()
        val examId = given().cookie("smilehub-test", cookie)
            .multiPart("file", "exame.pdf", pdf, "application/pdf").multiPart("type", "Radiografia")
            .multiPart("date", LocalDate.now().toString()).post("/patient-record/$patientId/exams")
            .then().statusCode(201).extract().jsonPath().getLong("data.id")
        given().get("/patient-record/$patientId/exams/$examId/file").then().statusCode(401)
        val download = request(cookie).get("/patient-record/$patientId/exams/$examId/file").then().statusCode(200).extract().asByteArray()
        assertArrayEquals(pdf, download)
        request(cookie).delete("/patient-record/$patientId/exams/$examId").then().statusCode(200)
        request(cookie).get("/patient-record/$patientId/exams/$examId/file").then().statusCode(404)
    }

    @Test fun passwordRecoveryAndSessionRevocation() {
        val email = "recovery@example.com"
        val cookie = signup(email)
        given().contentType("application/json").body(mapOf("email" to email, "password" to "errada"))
            .post("/user/login").then().statusCode(401)
        given().contentType("application/json").body(mapOf("email" to "unknown@example.com"))
            .post("/user/password-recovery/request").then().statusCode(200)
        given().contentType("application/json").body(mapOf("email" to email))
            .post("/user/password-recovery/request").then().statusCode(200)
        val captor = ArgumentCaptor.forClass(Email::class.java)
        verify(emailService, timeout(5000)).publish(captor.capture() ?: Email("", "", emptyList()))
        val token = Regex("token=([A-Za-z0-9_-]+)").find(captor.value.content)!!.groupValues[1]
        given().contentType("application/json").body(mapOf("token" to token, "password" to "novaSenha"))
            .post("/user/password-recovery/reset").then().statusCode(200)
        given().contentType("application/json").body(mapOf("token" to token, "password" to "outraSenha"))
            .post("/user/password-recovery/reset").then().statusCode(400)
        request(cookie).get("/user/me").then().statusCode(401)
        val newCookie = login(email, "novaSenha")
        request(newCookie).post("/user/logout").then().statusCode(200)
        request(newCookie).get("/user/me").then().statusCode(401)
    }
}
