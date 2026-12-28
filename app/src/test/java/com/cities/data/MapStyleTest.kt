package com.cities.data

import com.cities.map.BaseStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MapStyleTest {
    private val source = javaClass.classLoader!!.getResource("style.json")!!.readText()
    private val base = BaseStyle(source)

    @Test fun everyLayerOfEachBackgroundExists() {
        val ids = Regex("\"id\":\\s*\"([^\"]+)\"").findAll(source).map { it.groupValues[1] }.toSet()
        assertEquals(ids - "bg", MapStyle.entries.flatMap { it.layers }.toSet())
    }

    @Test fun embeddedFilesExist() {
        val files = Regex("asset://([a-z_.]+)").findAll(source).map { it.groupValues[1] }.toList()
        assertEquals(4, files.size)
        files.forEach { assertNotNull(it, javaClass.classLoader!!.getResource(it)) }
    }

    @Test fun tintsAreAddedLaterInOrder() {
        assertEquals(listOf("tint-large", "tint-france"), base.tints.map { it.id })
        assertTrue(base.tints.all { it.corners.size == 4 })
        assertFalse(base.json.contains("tint-"))
        assertTrue(base.json.contains("terrarium"))
    }

    @Test fun noTextOnTheMap() = assertFalse(source.contains("symbol") || source.contains("text-field"))
}
