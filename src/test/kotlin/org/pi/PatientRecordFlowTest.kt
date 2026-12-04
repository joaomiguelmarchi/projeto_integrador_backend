package org.pi

import io.quarkus.test.InjectMock
import io.quarkus.test.junit.QuarkusTest
import io.restassured.RestAssured.given
import io.restassured.specification.RequestSpecification
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.pi.service.EmailService
import java.time.LocalDate

@QuarkusTest
class PatientRecordFlowTest {
    @InjectMock lateinit var emailService: EmailService

    private val png = byteArrayOf(0x89.toByte(), 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a, 0, 0, 0, 0x0d)
    private val pdf = "%PDF-1.4\n1 0 obj <<>> endobj\n%%EOF".toByteArray()

    private fun signup(email: String): String {
        given().contentType("application/json").body(mapOf("name" to "Dra. Ana", "email" to email, "password" to "senha123"))
            .post("/user/create").then().statusCode(201)
        return given().contentType("application/json").body(mapOf("email" to email, "password" to "senha123"))
            .post("/user/login").then().statusCode(200).extract().cookie("smilehub-test")
    }
    private fun json(cookie: String) = given().cookie("smilehub-test", cookie).contentType("application/json")
    private fun patientBody(cpf: String) = mutableMapOf<String, Any?>(
        "name" to "Maria Oliveira", "email" to "maria@example.com", "birthday" to "1990-05-10",
        "sex" to "Feminino", "responsible" to "Própria", "document" to cpf,
        "address" to "Rua das Flores", "addressesNumber" to "123", "city" to "  Joinville ", "statusCode" to 0,
    )
    private fun createPatient(cookie: String, cpf: String): Int =
        json(cookie).body(patientBody(cpf)).post("/patient/register").then().statusCode(200).extract().jsonPath().getInt("data.id")
    private fun upload(cookie: String, patientId: Any, vararg files: Pair<String, ByteArray>): RequestSpecification {
        var spec = given().cookie("smilehub-test", cookie)
            .multiPart("patientId", patientId.toString()).multiPart("type", "RADIOGRAFIA_PANORAMICA")
            .multiPart("date", LocalDate.now().toString()).multiPart("notes", "Pré-tratamento")
        files.forEach { (name, bytes) -> spec = spec.multiPart("files", name, bytes) }
        return spec
    }

    @Test fun patientCityIsRequiredAndReturned() {
        val cookie = signup("city@example.com")
        json(cookie).body(patientBody("24843803480") - "city").post("/patient/register").then().statusCode(400)
        json(cookie).body(patientBody("24843803480") + ("city" to "   ")).post("/patient/register").then().statusCode(400)
        val id = createPatient(cookie, "24843803480")
        val list = json(cookie).get("/patient/list").jsonPath()
        assertEquals("Joinville", list.getString("data.find { it.id == $id }.city"))
    }

    @Test fun anamnesisUpsertAndValidation() {
        val cookie = signup("anamnesis@example.com")
        val patientId = createPatient(cookie, "15350946056")

        val empty = json(cookie).get("/anamnesis/details/$patientId").then().statusCode(200).extract().jsonPath()
        assertNull(empty.get<Any?>("data.id"))
        assertEquals("ADULTO", empty.getString("data.selectedType"))
        assertEquals(33, empty.getMap<String, Any>("data.adult.responses").size)
        assertEquals(11, empty.getMap<String, Any>("data.pediatric.responses").size)
        assertNull(empty.get<Any?>("data.adult.responses.pregnant.answer"))
        assertEquals("", empty.getString("data.adult.responses.pregnant.details"))
        assertEquals(false, empty.getBoolean("data.pediatric.attends.school"))
        json(cookie).get("/anamnesis/details/999999").then().statusCode(404).body("error.code", org.hamcrest.Matchers.equalTo("PATIENT_NOT_FOUND"))

        val body = mutableMapOf<String, Any?>(
            "patientId" to patientId, "selectedType" to "PEDIATRICO",
            "adult" to mapOf("mainComplaint" to "Dor no dente 36", "responses" to mapOf(
                "currentMedication" to mapOf("answer" to "SIM", "details" to "Losartana 50mg"),
                "hypertension" to mapOf("answer" to "SIM", "details" to "ignorado"))),
            "pediatric" to mapOf("attends" to mapOf("school" to true), "firstDentistVisit" to "NAO",
                "responses" to mapOf("fruitsAndVegetables" to mapOf("answer" to "POUCO"))),
        )
        val saved = json(cookie).body(body).post("/anamnesis/save").then().statusCode(200).extract().jsonPath()
        val id = saved.getLong("data.id")
        assertNotNull(saved.getString("data.updatedAt"))
        assertEquals("Dra. Ana", saved.getString("data.updatedByName"))
        assertEquals("Losartana 50mg", saved.getString("data.adult.responses.currentMedication.details"))
        assertEquals("", saved.getString("data.adult.responses.hypertension.details"))
        assertEquals("POUCO", saved.getString("data.pediatric.responses.fruitsAndVegetables.answer"))

        body["selectedType"] = "ADULTO"
        body["adult"] = mapOf("mainComplaint" to "Revisão", "responses" to mapOf("diabetes" to mapOf("answer" to "NAO")))
        val updated = json(cookie).body(body).post("/anamnesis/save").then().statusCode(200).extract().jsonPath()
        assertEquals(id, updated.getLong("data.id"))
        val loaded = json(cookie).get("/anamnesis/details/$patientId").jsonPath()
        assertEquals(id, loaded.getLong("data.id"))
        assertEquals("ADULTO", loaded.getString("data.selectedType"))
        assertEquals("Revisão", loaded.getString("data.adult.mainComplaint"))
        assertEquals("NAO", loaded.getString("data.adult.responses.diabetes.answer"))
        assertNull(loaded.get<Any?>("data.adult.responses.currentMedication.answer"))
        assertEquals(true, loaded.getBoolean("data.pediatric.attends.school"))
        assertEquals("NAO", loaded.getString("data.pediatric.firstDentistVisit"))

        body["adult"] = mapOf("responses" to mapOf("unknownQuestion" to mapOf("answer" to "SIM")))
        json(cookie).body(body).post("/anamnesis/save").then().statusCode(400).body("error.code", org.hamcrest.Matchers.equalTo("VALIDATION_ERROR"))
        body["adult"] = mapOf("responses" to mapOf("diabetes" to mapOf("answer" to "POUCO")))
        json(cookie).body(body).post("/anamnesis/save").then().statusCode(400)
            .body("error.message", org.hamcrest.Matchers.equalTo("Resposta inválida para a pergunta 'É diabético?'."))
        body["adult"] = null
        body["selectedType"] = "OUTRO"
        json(cookie).body(body).post("/anamnesis/save").then().statusCode(400)

        json(cookie).delete("/patient/delete/$patientId").then().statusCode(409)
            .body("error.code", org.hamcrest.Matchers.equalTo("CONFLICT"))
        body["selectedType"] = "ADULTO"
        json(cookie).body(body).post("/anamnesis/save").then().statusCode(200)
    }

    @Test fun examUploadListDownloadAndDelete() {
        val cookie = signup("exams@example.com")
        val patientId = createPatient(cookie, "86288366757")

        assertEquals(0, json(cookie).get("/exam/list?patientId=$patientId").then().statusCode(200).extract().jsonPath().getList<Any>("data").size)
        val created = upload(cookie, patientId, "panoramica.png" to png, "laudo.pdf" to pdf)
            .post("/exam/upload").then().statusCode(200).extract().jsonPath()
        assertEquals(2, created.getList<Any>("data").size)
        assertEquals("image/png", created.getString("data[0].fileType"))
        assertEquals(png.size, created.getInt("data[0].size"))
        assertEquals("RADIOGRAFIA_PANORAMICA", created.getString("data[0].type"))
        val pdfId = created.getLong("data[1].id")

        // Tudo ou nada: um arquivo inválido rejeita a requisição inteira.
        upload(cookie, patientId, "ok.png" to png, "doc.docx" to "PK\u0003\u0004".toByteArray())
            .post("/exam/upload").then().statusCode(400).body("error.code", org.hamcrest.Matchers.equalTo("EXAM_INVALID_FILE"))
        upload(cookie, patientId, "grande.pdf" to (pdf + ByteArray(1024 * 1024)))
            .post("/exam/upload").then().statusCode(413).body("error.code", org.hamcrest.Matchers.equalTo("EXAM_FILE_TOO_LARGE"))
        upload(cookie, patientId).post("/exam/upload").then().statusCode(400)
        given().cookie("smilehub-test", cookie).multiPart("patientId", patientId.toString()).multiPart("type", "TOMOGRAFIA")
            .multiPart("date", LocalDate.now().plusDays(1).toString()).multiPart("files", "a.png", png)
            .post("/exam/upload").then().statusCode(400)

        val list = json(cookie).get("/exam/list?patientId=$patientId").jsonPath()
        assertEquals(2, list.getList<Any>("data").size)
        assertNull(list.get<Any?>("data[0].storageKey"))

        given().get("/exam/$pdfId/file").then().statusCode(401)
        val response = given().cookie("smilehub-test", cookie).get("/exam/$pdfId/file").then().statusCode(200).extract()
        assertArrayEquals(pdf, response.asByteArray())
        assertTrue(response.contentType().startsWith("application/pdf"))
        assertTrue(response.header("Content-Disposition").startsWith("inline; filename=\"laudo.pdf\""))

        json(cookie).delete("/exam/delete/$pdfId").then().statusCode(200).body("data", org.hamcrest.Matchers.equalTo(true))
        json(cookie).delete("/exam/delete/$pdfId").then().statusCode(404).body("error.code", org.hamcrest.Matchers.equalTo("EXAM_NOT_FOUND"))
        json(cookie).get("/exam/$pdfId/file").then().statusCode(404)
        assertEquals(1, json(cookie).get("/exam/list?patientId=$patientId").jsonPath().getList<Any>("data").size)
        json(cookie).get("/exam/list?patientId=999999").then().statusCode(404)
    }

    @Test fun appointmentHistoryByPatient() {
        val cookie = signup("history@example.com")
        val patientId = createPatient(cookie, "71428793860")
        val otherId = createPatient(cookie, "34608514300")
        val professionalId = json(cookie).get("/user/me").jsonPath().getInt("data.id")
        val procedureId = json(cookie).body(mapOf("name" to "Limpeza Simples", "type" to "Prevenção", "value" to 150))
            .post("/procedure/register").then().statusCode(200).extract().jsonPath().getInt("data.id")
        fun schedule(patient: Int, start: String, end: String) = json(cookie).body(mapOf(
            "patientId" to patient, "start" to start, "end" to end, "status" to "PENDENTE",
            "procedures" to listOf(mapOf("procedureId" to procedureId)), "professionalUserId" to professionalId,
        )).post("/appointment/register").then().statusCode(200)
        schedule(patientId, "2026-08-18T09:00:00", "2026-08-18T10:00:00")
        schedule(patientId, "2026-09-18T09:00:00", "2026-09-18T10:00:00")
        schedule(otherId, "2026-09-19T09:00:00", "2026-09-19T10:00:00")

        val history = json(cookie).get("/appointment/list?patientId=$patientId").then().statusCode(200).extract().jsonPath()
        assertEquals(listOf("2026-09-18T09:00:00", "2026-08-18T09:00:00"), history.getList<String>("data.start"))
        assertEquals("Dra. Ana", history.getString("data[0].professionalName"))
        assertEquals("Limpeza Simples", history.getString("data[0].procedures[0].description"))
        json(cookie).get("/appointment/list?patientId=999999").then().statusCode(404)
    }
}
