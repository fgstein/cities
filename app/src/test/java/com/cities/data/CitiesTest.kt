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
}
