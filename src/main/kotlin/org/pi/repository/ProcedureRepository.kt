package org.pi.repository

import jakarta.enterprise.context.ApplicationScoped
import jakarta.persistence.LockModeType
import jakarta.transaction.Transactional
import org.pi.model.Procedure
import org.pi.service.ProcedureItems
import org.pi.utils.conflict
import java.util.*

@ApplicationScoped
class ProcedureRepository(
    private val procedureRepositoryJPA: ProcedureRepositoryJPA,
    private val items: ProcedureItems,
) {
    @Transactional
    fun insertNewProcedure(procedure: Procedure): Procedure {
        val procedureJpa = ProcedureJPA()

        procedureJpa.name = procedure.name!!
        procedureJpa.value = procedure.value!!
        procedureJpa.type = procedure.type!!
        procedureJpa.statusCode = 0

        procedureRepositoryJPA.persist(procedureJpa)

        return procedureJpa.toProcedure()
    }

    @Transactional
    fun deleteInactive(id: Int): Boolean {
        val entityManager = procedureRepositoryJPA.getEntityManager()
        val linked = entityManager.createNativeQuery(
            "select count(*) from appointment_procedure where procedure_id = :id"
        ).setParameter("id", id).singleResult as Number
        if (linked.toLong() > 0) org.pi.utils.invalid("Procedimento vinculado a atendimento.")
        return procedureRepositoryJPA.delete("id = ?1 and statusCode = 1", id) == 1L
    }

    fun findAllProcedures(): List<Procedure> {
        val proceduresJpa = procedureRepositoryJPA.listAll()
        val procedures = ArrayList<Procedure>()

        for (procedureJpa in proceduresJpa) {
            procedures.add(procedureJpa.toProcedure())
        }

        return procedures
    }

    fun findProcedureById(id: Int): Procedure? {
        return procedureRepositoryJPA
            .findById(id)
            ?.toProcedure()
    }

    @Transactional
    fun updateProcedure(procedure: Procedure): Procedure {
        val procedureJpa = procedureRepositoryJPA.findById(procedure.id!!, LockModeType.PESSIMISTIC_WRITE)
            ?: throw IllegalArgumentException("Procedure not found")

        if (procedureJpa.statusCode != 1 && procedure.statusCode == 1) checkDependencies(procedureJpa.id)

        procedureJpa.id = procedure.id!!
        procedureJpa.name = procedure.name!!
        procedureJpa.value = procedure.value!!
        procedureJpa.statusCode = procedure.statusCode!!
        procedureJpa.type = procedure.type!!

        procedureRepositoryJPA.persist(procedureJpa)

        return procedureJpa.toProcedure()
    }

    @Transactional
    fun deleteProcedure(id: Int): Boolean {
        val procedureJpa = procedureRepositoryJPA.findById(id, LockModeType.PESSIMISTIC_WRITE)
            ?: return false

        if (procedureJpa.statusCode != 1) checkDependencies(id)

        procedureJpa.statusCode = 1

        return true
    }

    private fun checkDependencies(id: Int) {
        val em = procedureRepositoryJPA.entityManager
        val appointmentLink = em.createQuery(
            "select a.id from AppointmentJPA a join a.procedures p where a.statusCode in (1, 3) and p.id = :id",
        ).setParameter("id", id).setMaxResults(1).resultList.isNotEmpty()
        val appointmentItems = "from AppointmentJPA where statusCode in (1, 3)"
        if (appointmentLink || usesProcedure("select proceduresJson $appointmentItems", id) ||
            usesProcedure("select plannedProceduresJson $appointmentItems", id)) {
            conflict("Este procedimento está em uso em um agendamento e não pode ser inativado.")
        }

        if (usesProcedure("select proceduresJson from QuotationJPA where status in ('PENDENTE', 'APROVADO')", id)) {
            conflict("Este procedimento está em uso em um orçamento e não pode ser inativado.")
        }

        val pendingAccount = em.createQuery(
            "select id from AccountProcedureJPA where procedureId = :id and account.status = 'PENDENTE'",
        ).setParameter("id", id).setMaxResults(1).resultList.isNotEmpty()
        if (pendingAccount) conflict("Este procedimento está em uso em uma conta pendente e não pode ser inativado.")
    }

    private fun usesProcedure(query: String, id: Int): Boolean = procedureRepositoryJPA.entityManager
        .createQuery(query, String::class.java).resultStream.use { snapshots ->
            snapshots.anyMatch { snapshot -> items.decode(snapshot).any { it.procedureId == id } }
        }
}
