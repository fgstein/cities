package com.cities.learn

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SchedulerTest {
    private val codes = listOf("A", "B", "C", "D")

    @Test fun newCitiesComeInPopulationOrder() {
        assertEquals("A", Scheduler.next(codes, emptyMap(), 100))
        val p = mapOf("A" to Scheduler.answer(null, true, 100))
        assertEquals("B", Scheduler.next(codes, p, 100))
    }

    @Test fun firstTryIsMastered() {
        val p = Scheduler.answer(null, true, 100)
        assertEquals(Status.MASTERED, Scheduler.status(p))
        assertEquals(107L, p.dueDay)
    }

    @Test fun missedCityNeverComesBackTheSameDay() {
        val p = mapOf("A" to Scheduler.answer(null, false, 100))
        assertEquals(Status.TO_REVIEW, Scheduler.status(p["A"]))
        assertEquals("B", Scheduler.next(codes, p, 100))
        // Tout a été vu aujourd'hui : plus rien à proposer.
        val all = codes.associateWith { Scheduler.answer(null, false, 100) }
        assertNull(Scheduler.next(codes, all, 100))
        // Le lendemain, la ville ratée passe avant les nouvelles.
        assertEquals("A", Scheduler.next(codes, p, 101))
    }

    @Test fun missedCitiesBeforeDueMasteredOnes() {
        val p = mapOf(
            "A" to CityProgress(seen = 3, correct = 3, intervalDays = 7, dueDay = 90, lastDay = 83, lastCorrect = true),
            "B" to Scheduler.answer(null, false, 99),
        )
        assertEquals("B", Scheduler.next(codes, p, 100))
    }

    @Test fun twoSuccessesOnDifferentDaysToRemaster() {
        var p = Scheduler.answer(null, false, 100)
        p = Scheduler.answer(p, true, 101)
        assertEquals(Status.LEARNING, Scheduler.status(p))
        assertEquals(104L, p.dueDay)
        p = Scheduler.answer(p, true, 104)
        assertEquals(Status.MASTERED, Scheduler.status(p))
        p = Scheduler.answer(p, false, 120)
        assertEquals(Status.TO_REVIEW, Scheduler.status(p))
        assertEquals(121L, p.dueDay)
    }

    @Test fun reviewsAheadWhenNothingElse() {
        val p = mapOf(
            "A" to CityProgress(seen = 1, correct = 1, intervalDays = 7, dueDay = 120, lastDay = 99, lastCorrect = true),
            "B" to CityProgress(seen = 1, correct = 1, intervalDays = 7, dueDay = 110, lastDay = 99, lastCorrect = true),
        )
        assertEquals("B", Scheduler.next(listOf("A", "B"), p, 100))
        assertEquals("A", Scheduler.next(listOf("A", "B"), p, 100, exclude = "B"))
    }
}
