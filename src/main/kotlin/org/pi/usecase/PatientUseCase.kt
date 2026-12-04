package org.pi.usecase

import jakarta.enterprise.context.ApplicationScoped
import jakarta.transaction.Transactional
import org.pi.model.Patient
import org.pi.repository.PatientRepository
import org.pi.repository.PatientRepositoryJPA
import org.pi.utils.*
import org.pi.utils.entities.DefaultResponse

@ApplicationScoped
class PatientUseCase(private val patientRepository: PatientRepository, private val jpa: PatientRepositoryJPA) {
    @Transactional
    fun insertPatient(patient: Patient): DefaultResponse<Patient> {
        patient.id = null
        patient.statusCode = 0
        validate(patient)
        return DefaultResponse(patientRepository.insertNewPatient(patient))
    }
    fun list() = DefaultResponse(patientRepository.findAllPatients().sortedByDescending { it.id })
    fun details(id: Int) = DefaultResponse(patientRepository.findPatientById(id) ?: missing("Paciente"))
    @Transactional
    fun edit(patient: Patient): DefaultResponse<Patient> {
        val id = patient.id ?: invalid("ID é obrigatório.")
        if (jpa.findById(id) == null) missing("Paciente")
        validate(patient)
        return DefaultResponse(patientRepository.updatePatient(patient))
    }
    @Transactional
    fun delete(id: Int): DefaultResponse<Boolean> {
        if (!patientRepository.deletePatient(id)) missing("Paciente")
        return DefaultResponse(true)
    }
    private fun validate(patient: Patient) {
        patient.name = required(patient.name, "Nome", 100)
        patient.email = patient.email?.takeIf { it.isNotBlank() }?.let { email(it) }.orEmpty()
        patient.age = age(patient.birthday)
        patient.sex = required(patient.sex, "Sexo")
        if (patient.sex !in setOf("Masculino", "Feminino", "Outro")) invalid("Sexo inválido.")
        patient.responsible = patient.responsible?.takeIf { it.isNotBlank() }?.let { required(it, "Responsável") }
        patient.document = cpf(patient.document)
        patient.address = required(patient.address, "Endereço")
        patient.addressesNumber = patient.addressesNumber?.trim().orEmpty().also {
            if (it.length > 8) invalid("O número do endereço deve ter até 8 caracteres.")
        }
        patient.city = patient.city?.trim().orEmpty().also {
            if (it.isEmpty()) invalid("A cidade é obrigatória.")
            if (it.length > 100) invalid("A cidade deve ter até 100 caracteres.")
        }
        patient.statusCode = activeStatus(patient.statusCode)
        val duplicate = jpa.find("document", patient.document).firstResult<org.pi.repository.PatientJPA>()
        if (duplicate != null && duplicate.id != patient.id) conflict("CPF já cadastrado.")
    }
}
