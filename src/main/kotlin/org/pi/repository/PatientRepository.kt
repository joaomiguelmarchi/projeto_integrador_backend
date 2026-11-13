package org.pi.repository

import jakarta.enterprise.context.ApplicationScoped
import jakarta.transaction.Transactional
import org.pi.model.Patient
import org.pi.model.Procedure
import java.util.ArrayList

@ApplicationScoped
class PatientRepository(
    private val patientRepositoryJPA: PatientRepositoryJPA,
) {
    @Transactional
    fun insertNewPatient(patient: Patient): Patient {
        val patientJpa = PatientJPA().apply {
            this.name = patient.name!!
            this.statusCode = 0
            this.email = patient.email!!
            this.birthday = patient.birthday!!
            this.age = patient.age!!
            this.sex = patient.sex!!
            this.responsible = patient.responsible!!
            this.document = patient.document!!
            this.address = patient.address!!
            this.addressesNumber = patient.addressesNumber!!
            this.city = patient.city!!
            this.homePhoneNumber = patient.homePhoneNumber
            this.commercialPhoneNumber = patient.commercialPhoneNumber
            this.phoneNumber = patient.phoneNumber
            this.occupation = patient.occupation
        }

        patientRepositoryJPA.persist(patientJpa)

        return patientJpa.toPatient()
    }

    fun findAllPatients(): List<Patient> {
        val patientsJpa = patientRepositoryJPA.listAll()
        val patients = ArrayList<Patient>()

        for (procedureJpa in patientsJpa) {
            patients.add(procedureJpa.toPatient())
        }

        return patients
    }

    fun findPatientById(id: Int): Patient? {
        return patientRepositoryJPA
            .findById(id)
            ?.toPatient()
    }

    @Transactional
    fun updatePatient(patient: Patient): Patient {
        val patientJpa = patientRepositoryJPA.findById(patient.id!!)
            ?: throw IllegalArgumentException("Patient not found")

        patientJpa.id = patient.id!!
        patientJpa.name = patient.name!!
        patientJpa.statusCode = patient.statusCode!!
        patientJpa.email = patient.email!!
        patientJpa.birthday = patient.birthday!!
        patientJpa.age = patient.age!!
        patientJpa.sex = patient.sex!!
        patientJpa.responsible = patient.responsible!!
        patientJpa.document = patient.document!!
        patientJpa.address = patient.address!!
        patientJpa.addressesNumber = patient.addressesNumber!!
        patientJpa.city = patient.city!!
        patientJpa.homePhoneNumber = patient.homePhoneNumber
        patientJpa.commercialPhoneNumber = patient.commercialPhoneNumber
        patientJpa.phoneNumber = patient.phoneNumber
        patientJpa.occupation = patient.occupation

        patientRepositoryJPA.persist(patientJpa)

        return patientJpa.toPatient()
    }

    @Transactional
    fun deletePatient(id: Int): Boolean {
        val patientJpa = patientRepositoryJPA.findById(id)
            ?: return false

        patientJpa.statusCode = 1

        return true
    }
}
