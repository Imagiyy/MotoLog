package com.abrar.motolog.ui.documents

import com.abrar.motolog.data.local.entity.BikeEntity
import com.abrar.motolog.data.local.entity.DocumentEntity
import com.abrar.motolog.shared.domain.engine.DocumentExpiryCalculator
import com.abrar.motolog.shared.domain.engine.DocumentExpiryState
import com.abrar.motolog.shared.domain.engine.DocumentExpiryStatus
import com.abrar.motolog.shared.domain.model.DocumentType

data class DocumentListItem(
    val document: DocumentEntity,
    val type: DocumentType,
    val label: String,
    /** Number or provider, whichever the rider filled in; may be blank. */
    val detail: String,
    val status: DocumentExpiryStatus
)

data class DocumentGroup(
    val key: String,
    val title: String,
    val bikeId: Long?,
    val items: List<DocumentListItem>
)

data class DocumentsSummary(
    val total: Int = 0,
    val expiringSoon: Int = 0,
    val expired: Int = 0
) {
    /** "3 papers · 1 expiring soon", or a hint when there are none. */
    val text: String
        get() {
            if (total == 0) return "Licence, RC, insurance, PUC"
            val parts = mutableListOf(if (total == 1) "1 document" else "$total documents")
            if (expired > 0) parts += "$expired expired"
            if (expiringSoon > 0) parts += "$expiringSoon expiring soon"
            return parts.joinToString(" · ")
        }
}

object DocumentListBuilder {

    fun item(document: DocumentEntity, todayEpochDay: Long): DocumentListItem {
        val type = DocumentType.fromName(document.type)
        return DocumentListItem(
            document = document,
            type = type,
            label = type.labelFor(document.customName),
            detail = listOf(document.number, document.provider).firstOrNull { it.isNotBlank() }.orEmpty(),
            status = DocumentExpiryCalculator.status(document.expiryDateEpochDay, todayEpochDay)
        )
    }

    /**
     * Licence (and other rider papers with no bike) first, then one group per bike in the
     * order given (active bikes first), then papers whose bike no longer exists.
     */
    fun groups(
        documents: List<DocumentEntity>,
        bikes: List<BikeEntity>,
        todayEpochDay: Long
    ): List<DocumentGroup> {
        val items = documents.map { item(it, todayEpochDay) }
        val bikeIds = bikes.map { it.id }.toSet()
        val result = mutableListOf<DocumentGroup>()

        val riderPapers = items.filter { it.document.bikeId == null && !it.type.belongsToBike }
        if (riderPapers.isNotEmpty()) {
            result += DocumentGroup("rider", "Licence", null, sort(riderPapers))
        }
        val orderedBikes = bikes.sortedBy { it.isArchived }
        for (bike in orderedBikes) {
            val forBike = items.filter { it.document.bikeId == bike.id }
            if (forBike.isEmpty()) continue
            val title = if (bike.isArchived) "${bike.name} (archived)" else bike.name
            result += DocumentGroup("bike_${bike.id}", title, bike.id, sort(forBike))
        }
        val unlinked = items.filter {
            (it.document.bikeId == null && it.type.belongsToBike) ||
                (it.document.bikeId != null && it.document.bikeId !in bikeIds)
        }
        if (unlinked.isNotEmpty()) {
            result += DocumentGroup("unlinked", "Not linked to a bike", null, sort(unlinked))
        }
        return result
    }

    fun summary(documents: List<DocumentEntity>, todayEpochDay: Long): DocumentsSummary {
        val states = documents.map { DocumentExpiryCalculator.status(it.expiryDateEpochDay, todayEpochDay).state }
        return DocumentsSummary(
            total = documents.size,
            expiringSoon = states.count { it == DocumentExpiryState.EXPIRING_SOON },
            expired = states.count { it == DocumentExpiryState.EXPIRED }
        )
    }

    private fun sort(items: List<DocumentListItem>): List<DocumentListItem> =
        items.sortedWith(compareBy({ it.type.ordinal }, { it.document.expiryDateEpochDay ?: Long.MAX_VALUE }, { it.document.id }))
}
