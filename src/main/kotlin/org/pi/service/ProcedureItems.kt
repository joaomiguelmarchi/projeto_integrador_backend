package org.pi.service

import com.fasterxml.jackson.core.type.TypeReference
import com.fasterxml.jackson.databind.ObjectMapper
import jakarta.enterprise.context.ApplicationScoped
import org.pi.model.ProcedureItem
import org.pi.repository.ProcedureRepositoryJPA
import org.pi.utils.*

@ApplicationScoped
class ProcedureItems(private val procedures: ProcedureRepositoryJPA, private val json: ObjectMapper) {
    fun encode(items: List<ProcedureItem>): String = json.writeValueAsString(items)
    fun decode(value: String?): List<ProcedureItem> = if (value.isNullOrBlank()) emptyList()
        else json.readValue(value, object : TypeReference<List<ProcedureItem>>() {})

    fun validate(items: List<ProcedureItem>, previous: List<ProcedureItem> = emptyList()): List<ProcedureItem> {
        if (items.size > 200) invalid("Limite de 200 procedimentos.")
        return items.mapIndexed { index, item ->
            val source = item.procedureId?.let { procedures.findById(it) ?: missing("Procedimento") }
            val old = previous.firstOrNull { it.id == item.id && it.procedureId == item.procedureId }
            if (source != null && source.statusCode != 0 && old == null) invalid("Procedimento inativo.")
            ProcedureItem(
                id = (index + 1).toLong(),
                procedureId = source?.id,
                procedureCode = source?.id?.let { "#%07d".format(it) },
                description = required(item.description ?: old?.description ?: source?.name, "Descrição"),
                value = money(item.value ?: old?.value ?: source?.value),
                classification = required(item.classification ?: old?.classification ?: source?.type, "Classificação"),
            )
        }
    }
}
