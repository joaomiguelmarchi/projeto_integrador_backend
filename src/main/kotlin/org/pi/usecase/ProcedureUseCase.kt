package org.pi.usecase

import jakarta.enterprise.context.ApplicationScoped
import jakarta.transaction.Transactional
import org.pi.model.Procedure
import org.pi.repository.ProcedureRepository
import org.pi.utils.*
import org.pi.utils.entities.DefaultResponse

@ApplicationScoped
class ProcedureUseCase(private val procedureRepository: ProcedureRepository) {
    @Transactional
    fun insertProcedure(procedure: Procedure): DefaultResponse<Procedure> {
        procedure.id = null
        procedure.statusCode = 0
        validate(procedure)
        return DefaultResponse(procedureRepository.insertNewProcedure(procedure))
    }
    fun list() = DefaultResponse(procedureRepository.findAllProcedures().sortedByDescending { it.id })
    fun details(id: Int) = DefaultResponse(procedureRepository.findProcedureById(id) ?: missing("Procedimento"))
    @Transactional
    fun edit(procedure: Procedure): DefaultResponse<Procedure> {
        val id = procedure.id ?: invalid("ID é obrigatório.")
        if (procedureRepository.findProcedureById(id) == null) missing("Procedimento")
        validate(procedure)
        return DefaultResponse(procedureRepository.updateProcedure(procedure))
    }
    @Transactional
    fun delete(id: Int): DefaultResponse<Boolean> {
        if (!procedureRepository.deleteProcedure(id)) missing("Procedimento")
        return DefaultResponse(true)
    }
    @Transactional
    fun permanentlyDelete(id: Int): DefaultResponse<Boolean> {
        if (!procedureRepository.deleteInactive(id)) invalid("Apenas procedimentos inativos podem ser excluídos.")
        return DefaultResponse(true)
    }

    private fun validate(procedure: Procedure) {
        procedure.name = required(procedure.name, "Nome", 100)
        procedure.type = required(procedure.type, "Classificação")
        if (procedure.type !in setOf("Prevenção", "Dentística", "Clareamento", "Endodontia",
            "Periodontia", "Cirurgia", "Prótese", "Radiologia", "Ortodontia", "Implantes")) invalid("Classificação inválida.")
        procedure.value = money(procedure.value, positive = true)
        procedure.statusCode = activeStatus(procedure.statusCode)
    }
}
