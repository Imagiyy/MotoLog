package com.abrar.motolog.ui.history.detail

import com.abrar.motolog.data.repository.SpotRepositoryImpl
import com.abrar.motolog.domain.repository.PhotoImportResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RideSpotsTextTest {

    @Test
    fun photoMessage_plainCounts() {
        assertEquals("1 photo added", RideSpotsViewModel.photoResultMessage(PhotoImportResult(1, 1, 0)))
        assertEquals("3 photos added", RideSpotsViewModel.photoResultMessage(PhotoImportResult(3, 3, 0)))
    }

    @Test
    fun photoMessage_mentionsPhotosWithoutLocation() {
        assertEquals(
            "3 photos added, 1 without a location",
            RideSpotsViewModel.photoResultMessage(PhotoImportResult(3, 2, 0))
        )
        assertEquals(
            "1 photo added, no location found",
            RideSpotsViewModel.photoResultMessage(PhotoImportResult(1, 0, 0))
        )
        assertEquals(
            "No photos added, 2 could not be read",
            RideSpotsViewModel.photoResultMessage(PhotoImportResult(0, 0, 2))
        )
    }

    @Test
    fun spotNote_isTrimmedAndLimited() {
        assertEquals("nice view", SpotRepositoryImpl.cleanNote("  nice \n view  "))
        val long = "a".repeat(500)
        assertTrue(SpotRepositoryImpl.cleanNote(long).length <= SpotRepositoryImpl.MAX_NOTE_LENGTH)
    }

    @Test
    fun spotMarkersJson_isFeatureCollectionWithIds() {
        assertEquals("{\"type\":\"FeatureCollection\",\"features\":[]}", spotMarkersJson(emptyList()))
        val json = spotMarkersJson(listOf(MapSpotMarker(5L, 12.5, 77.25, isPhoto = true)))
        assertTrue(json.contains("\"id\":5"))
        assertTrue(json.contains("[77.25,12.5]"))
    }
}
