package com.cities.learn

import com.cities.data.ProgressStore
import com.cities.data.SaveData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ProgressTest {
    private val codes = listOf("A", "B", "C")
    private fun answer(ok: Boolean, p: CityProgress = CityProgress()) = p.answered(ok, 100, 1_000)

    @Test fun foundIsMasteredAndNeverAskedAgain() {
        val p = answer(true)
        assertTrue(p.mastered)
        assertEquals("B", nextCode(codes, mapOf("A" to p)))
        assertNull(nextCode(codes, codes.associateWith { p }))
    }

    @Test fun missedWaitsUntilPutBack() {
        val p = answer(false)
        assertFalse(p.mastered || p.playable)
        assertEquals("B", nextCode(codes, mapOf("A" to p)))
        assertNull(nextCode(codes, codes.associateWith { p }))
        val back = mapOf("A" to answer(true), "C" to p.copy(missed = false))
        assertEquals("C", nextCode(codes, back)) // déjà vu : avant les nouveaux
        assertEquals("B", nextCode(codes, back, last = "C"))
    }

    @Test fun missingAMasteredPlaceUnmastersIt() = assertFalse(answer(false, answer(true)).mastered)

    @Test fun markingByHandKeepsTheLastView() {
        val p = answer(false)
        assertEquals(p.copy(mastered = true, missed = false), p.withKnown(true))
        assertTrue(p.withKnown(true).withKnown(false).playable)
        assertEquals(0, CityProgress().withKnown(true).seen)
    }

    @Test fun marksWinOverAnswersWithoutChangingThem() {
        for (p in listOf(answer(true), answer(false), CityProgress())) {
            val always = p.copy(mark = Mark.ALWAYS); val out = p.copy(mark = Mark.EXCLUDED)
            assertTrue(always.known && !always.playable && !always.waiting)
            assertTrue(out.excluded && !out.known && !out.playable && !out.waiting)
            assertEquals(p, always.copy(mark = null))
        }
        assertEquals("C", nextCode(codes, mapOf("A" to CityProgress(mark = Mark.ALWAYS), "B" to CityProgress(mark = Mark.EXCLUDED))))
    }

    @Test fun oldSaveIsConverted() {
        val dir = kotlin.io.path.createTempDirectory().toFile()
        File(dir, "progress.json").writeText(
            """{"progress":{
              "75056":{"seen":1,"correct":1,"streak":1,"intervalDays":7,"dueDay":20007,"lastDay":20000,"lastCorrect":true},
              "13055":{"seen":2,"correct":1,"wrong":1,"streak":1,"intervalDays":3,"dueDay":20003,"lastDay":20000,"lastCorrect":true},
              "69123":{"seen":1,"wrong":1,"intervalDays":1,"dueDay":20001,"lastDay":20000,"aside":true}},
              "days":{"20000":{"answered":3,"correct":2}},"reviewQueue":["69123"],"reviewTotal":1}""",
        )
        val save: SaveData = ProgressStore(dir).load()
        assertEquals(setOf("75056", "13055"), save.progress.filterValues { it.mastered }.keys)
        assertTrue(save.progress.getValue("69123").waiting)
        assertEquals(20_000L, save.progress.getValue("75056").lastDay)
        assertEquals(3, save.days.getValue(20_000L).answered)
        ProgressStore(dir).save(save)
        assertEquals(save, ProgressStore(dir).load())
    }
}
