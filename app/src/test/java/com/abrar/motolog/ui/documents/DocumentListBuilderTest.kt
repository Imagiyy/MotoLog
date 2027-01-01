package com.abrar.motolog.ui.documents

import com.abrar.motolog.data.local.entity.BikeEntity
import com.abrar.motolog.data.local.entity.DocumentEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class DocumentListBuilderTest {

    private val today = 20_000L
    private val pulsar = BikeEntity(id = 1L, name = "Pulsar", createdAt = 2L)
    private val oldBike = BikeEntity(id = 2L, name = "Splendor", createdAt = 1L, isArchived = true)

    @Test
    fun licenceFirstThenBikesThenUnlinked() {
        val docs = listOf(
            DocumentEntity(id = 1L, type = "PUC", bikeId = 1L, expiryDateEpochDay = today + 100),
            DocumentEntity(id = 2L, type = "INSURANCE", bikeId = 2L, expiryDateEpochDay = today + 5),
            DocumentEntity(id = 3L, type = "LICENCE", expiryDateEpochDay = today + 400),
            DocumentEntity(id = 4L, type = "RC", bikeId = 1L),
            DocumentEntity(id = 5L, type = "INSURANCE", bikeId = null, expiryDateEpochDay = today - 3),
            DocumentEntity(id = 6L, type = "OTHER", customName = "FASTag", bikeId = 77L)
        )
        // Archived bike listed first in input: active bikes must still come first.
        val groups = DocumentListBuilder.groups(docs, listOf(oldBike, pulsar), today)

        assertEquals(listOf("Licence", "Pulsar", "Splendor (archived)", "Not linked to a bike"), groups.map { it.title })
        // Within a bike, RC before PUC (type order).
        assertEquals(listOf(4L, 1L), groups[1].items.map { it.document.id })
        assertEquals(listOf(5L, 6L), groups[3].items.map { it.document.id })
        assertEquals("FASTag", groups[3].items[1].label)
        assertEquals("Expired 3 days ago", groups[3].items[0].status.text)
    }

    @Test
    fun summaryCountsWarningsAndExpired() {
        val docs = listOf(
            DocumentEntity(id = 1L, type = "PUC", expiryDateEpochDay = today + 10),
            DocumentEntity(id = 2L, type = "INSURANCE", expiryDateEpochDay = today - 1),
            DocumentEntity(id = 3L, type = "RC")
        )
        val summary = DocumentListBuilder.summary(docs, today)
        assertEquals(DocumentsSummary(total = 3, expiringSoon = 1, expired = 1), summary)
        assertEquals("3 documents · 1 expired · 1 expiring soon", summary.text)
        assertEquals("Licence, RC, insurance, PUC", DocumentsSummary().text)
    }

    @Test
    fun detailPrefersNumberThenProvider() {
        val withNumber = DocumentListBuilder.item(DocumentEntity(type = "INSURANCE", number = "P-1", provider = "X"), today)
        val withProvider = DocumentListBuilder.item(DocumentEntity(type = "INSURANCE", provider = "X"), today)
        assertEquals("P-1", withNumber.detail)
        assertEquals("X", withProvider.detail)
    }
}
