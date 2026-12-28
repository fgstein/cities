package com.cities.data

import com.cities.map.BaseStyle
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MapViewTest {
    private val source = javaClass.classLoader!!.getResource("style.json")!!.readText()
    private val base = BaseStyle(source)

    @Test fun everyLayerOfEachBackgroundExists() {
        val ids = Regex("\"id\":\\s*\"([^\"]+)\"").findAll(source).map { it.groupValues[1] }.toSet()
        // Le découpage des régions est dessiné par l'appli, à partir de geo.json.
        assertEquals(ids - "bg", MapView.allLayers - MapOverlay.REGIONS.layers(MapBase.SATELLITE))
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
        assertTrue(source.contains("asset://contours.geojson"))
        assertFalse(base.json.contains("asset://contours.geojson"))
    }

    @Test fun overlaysAddUpAndEachBaseKeepsItsOwn() {
        val v = MapView().toggle(MapOverlay.CONTOURS).toggle(MapOverlay.RIVERS)
        assertEquals(setOf(MapOverlay.SHADING, MapOverlay.CONTOURS, MapOverlay.RIVERS), v.overlays)
        assertTrue(v.layers.containsAll(setOf("ortho", "shade-satellite", "contours", "base-river")))
        val alt = v.copy(base = MapBase.ALTITUDES)
        assertEquals(MapView().onAltitudes, alt.overlays)
        assertFalse("ortho" in alt.layers || "shade-satellite" in alt.layers)
        assertEquals(v, alt.toggle(MapOverlay.CITIES).toggle(MapOverlay.CITIES).copy(base = MapBase.SATELLITE))
        assertEquals(setOf("ortho"), MapView().toggle(MapOverlay.SHADING).layers)
    }

    @Test fun choiceIsSavedAndOldSavesStillLoad() {
        val json = Json { ignoreUnknownKeys = true }
        val save = SaveData(mapView = MapView().toggle(MapOverlay.CONTOURS))
        assertEquals(save, json.decodeFromString<SaveData>(json.encodeToString(save)))
        assertEquals(MapView(), json.decodeFromString<SaveData>("{\"mapStyle\":\"RELIEF\"}").mapView)
    }

    @Test fun noTextOnTheMap() = assertFalse(source.contains("symbol") || source.contains("text-field"))
}
