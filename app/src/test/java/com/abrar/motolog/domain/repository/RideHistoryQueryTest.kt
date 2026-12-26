package com.abrar.motolog.domain.repository

import com.abrar.motolog.data.local.entity.RideEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class RideHistoryQueryTest {

    @Test
    fun likePattern_escapesWildcardsAndTrims() {
        assertNull(RideHistoryQuery("   ").likePattern())
        assertEquals("%canyon%", RideHistoryQuery("  canyon ").likePattern())
        assertEquals("%100\\%\\_run\\\\x%", RideHistoryQuery("100%_run\\x").likePattern())
    }

    @Test
    fun defaultNameHours_matchGeneratedNames() {
        assertEquals((5..11).toList(), RideHistoryQuery("morning").defaultNameHours())
        assertEquals((17..20).toList(), RideHistoryQuery("EVENING").defaultNameHours())
        assertEquals((0 until 24).toList(), RideHistoryQuery("ride").defaultNameHours())
        assertTrue(RideHistoryQuery("canyon").defaultNameHours().isEmpty())
        assertTrue(RideHistoryQuery("").defaultNameHours().isEmpty())
    }

    @Test
    fun matches_usesNameDefaultNameBikeNameAndBikeFilter() {
        val morningMs = LocalDate.of(2025, 6, 1).atTime(8, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val unnamed = RideEntity(id = 1, name = "", startTime = morningMs, bikeId = 3L)
        assertTrue(RideHistoryQuery("morning").matches(unnamed))
        assertTrue(RideHistoryQuery("duke").matches(unnamed, mapOf(3L to "KTM Duke")))
        assertFalse(RideHistoryQuery("duke").matches(unnamed))
        assertFalse(RideHistoryQuery(bikeId = 4L).matches(unnamed))
        assertTrue(RideHistoryQuery(bikeId = 3L).matches(unnamed))
    }

    @Test
    fun comparator_breaksTiesByNewestThenId() {
        val a = RideEntity(id = 1, startTime = 100, distanceMeters = 5.0)
        val b = RideEntity(id = 2, startTime = 200, distanceMeters = 5.0)
        val c = RideEntity(id = 3, startTime = 50, distanceMeters = 9.0)
        val sorted = listOf(a, b, c).sortedWith(RideHistoryQuery(sort = RideHistorySort.LONGEST).comparator)
        assertEquals(listOf(3L, 2L, 1L), sorted.map { it.id })
    }
}
