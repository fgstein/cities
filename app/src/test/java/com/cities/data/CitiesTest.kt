package com.cities.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CitiesTest {
    private val cities = javaClass.classLoader!!.getResourceAsStream("cities.json").use { loadCities(it) }
    private fun city(name: String) = cities.first { it.name == name }

    @Test fun orderedByPopulation() {
        assertEquals("Paris", cities[0].name)
        assertTrue(cities.zipWithNext().all { (a, b) -> a.population >= b.population })
        assertTrue(cities.size > 900)
    }

    @Test fun chartresIsTheDefaultGoal() {
        assertEquals(SaveData.CHARTRES, city("Chartres").code)
    }

    @Test fun pointInCommune() {
        assertTrue(city("Paris").contains(48.8584, 2.2945)) // tour Eiffel
        assertFalse(city("Paris").contains(48.8049, 2.1204)) // château de Versailles
        assertTrue(city("Versailles").contains(48.8049, 2.1204))
        assertTrue(city("Chartres").contains(48.4478, 1.4875)) // cathédrale
        assertTrue(city("Marseille").contains(43.2965, 5.3698))
        assertTrue(city("Ajaccio").contains(41.9192, 8.7386))
    }

    @Test fun distance() {
        val paris = city("Paris")
        assertEquals(0.0, paris.distanceKm(48.8584, 2.2945), 0.0)
        val d = paris.distanceKm(48.8049, 2.1204) // Versailles : ~ 8 km du bord de Paris
        assertTrue("distance $d", d in 5.0..12.0)
    }

    private val agglos = javaClass.classLoader!!.getResourceAsStream("agglos.json").use { loadCities(it) }

    @Test fun agglomerations() {
        assertEquals("Paris", agglos[0].name)
        assertTrue(agglos.zipWithNext().all { (a, b) -> a.population >= b.population })
        val chartres = agglos.first { it.code == SaveData.CHARTRES_UU }
        assertEquals("Chartres", chartres.name)
        assertTrue(chartres.communeCount > 1)
        val paris = agglos[0]
        assertTrue(paris.contains(48.8049, 2.1204)) // Versailles fait partie de l'agglomération parisienne
        assertTrue(paris.contains(48.8584, 2.2945))
        assertFalse(paris.contains(48.4478, 1.4875)) // Chartres n'en fait pas partie
        assertTrue(agglos.first { it.name == "Lyon" }.contains(45.7667, 4.8800)) // Villeurbanne
    }

    @Test fun oldSaveFilesStillLoad() {
        val dir = kotlin.io.path.createTempDirectory().toFile()
        java.io.File(dir, "progress.json").writeText(
            """{"progress":{"75056":{"seen":1,"correct":1,"intervalDays":7,"dueDay":10,"lastDay":3,"lastCorrect":true}},"goalCode":"69123"}"""
        )
        val save = ProgressStore(dir).load()
        assertEquals(Mode.COMMUNES, save.mode)
        assertEquals("69123", save.data(Mode.COMMUNES).goalCode)
        assertEquals(1, save.data(Mode.COMMUNES).progress.size)
        assertEquals(SaveData.CHARTRES_UU, save.data(Mode.AGGLOS).goalCode)
        assertTrue(save.data(Mode.AGGLOS).progress.isEmpty())
        // Les modes restent indépendants.
        val upd = save.with(Mode.AGGLOS, save.agglo.copy(goalCode = "UU00759"))
        assertEquals("69123", upd.goalCode)
        assertEquals("UU00759", upd.data(Mode.AGGLOS).goalCode)
    }
}
