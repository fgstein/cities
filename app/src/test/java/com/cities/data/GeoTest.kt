package com.cities.data

import com.cities.Dataset
import com.cities.UiState
import com.cities.learn.CityProgress
import com.cities.nextQueued
import com.cities.pickNext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GeoTest {
    private fun load(name: String) = javaClass.classLoader!!.getResourceAsStream(name).use { loadCities(it) }
    private val datasets = Mode.sources.associateWith { Dataset(load(it.asset!!)) }
    private val geo = datasets.getValue(Mode.GEO).cities
    private fun geo(name: String, kind: Kind) = geo.first { it.name == name && it.kind == kind }
    private fun found(c: City, lat: Double, lon: Double) = c.accepts(c.distanceKm(lat, lon))
    private val today = 20_000L

    @Test fun dataIsComplete() {
        assertTrue(Kind.entries.all { k -> geo.count { it.kind == k } >= 20 })
        assertEquals(geo.size, geo.map { it.code }.toSet().size)
        assertTrue(geo.all { Mode.ofCode(it.code) == Mode.GEO && it.level in 1..3 && it.toleranceKm > 0 && it.departmentName.isNotEmpty() })
        assertTrue(geo.zipWithNext().all { (a, b) -> a.level <= b.level })
        // Le repère de chaque élément est lui-même une bonne réponse.
        assertEquals(emptyList<String>(), geo.filterNot { found(it, it.lat, it.lon) }.map { it.name })
    }

    @Test fun rivers() {
        val seine = geo("Seine", Kind.RIVER)
        assertTrue(found(seine, 48.8566, 2.3522)) // Paris
        assertTrue(found(seine, 49.4431, 1.0993)) // Rouen
        assertFalse(found(seine, 48.4478, 1.4875)) // Chartres
        assertTrue(seine.distanceKm(48.4478, 1.4875) in 40.0..80.0)
        val loire = geo("Loire", Kind.RIVER)
        assertTrue(found(loire, 47.9029, 1.9039)) // Orléans
        assertTrue(found(loire, 47.2184, -1.5536)) // Nantes
        assertFalse(found(loire, 47.75, 1.5)) // entre deux méandres : le tracé n'est pas fermé
        assertTrue(found(geo("Eure", Kind.RIVER), 48.4478, 1.4875)) // Chartres
    }

    @Test fun regionsForestsSummitsLakes() {
        assertTrue(found(geo("Beauce", Kind.REGION), 48.23, 1.85))
        assertFalse(found(geo("Beauce", Kind.REGION), 47.5, 1.9))
        assertTrue(found(geo("Champagne", Kind.HISTORIC), 49.2583, 4.0317)) // Reims
        assertTrue(found(geo("Vosges", Kind.MASSIF), 48.04, 7.0))
        assertTrue(found(geo("Forêt de Fontainebleau", Kind.FOREST), 48.41, 2.67))
        assertTrue(found(geo("Lac Léman", Kind.COAST), 46.45, 6.55))
        val dome = geo("Puy de Dôme", Kind.SUMMIT)
        assertTrue(dome.isPoint)
        assertEquals(1465, dome.altitude)
        assertTrue(found(dome, 45.80, 2.96))
        assertFalse(found(dome, 45.7772, 3.0870)) // Clermont-Ferrand, à 9 km
    }

    @Test fun mixDefaultsAndSharedProgress() {
        var save = SaveData(mode = Mode.MIX)
        assertEquals(setOf(Mode.AGGLOS, Mode.GEO), save.mixSources)
        val river = geo("Seine", Kind.RIVER).code
        save = save.with(Mode.GEO, save.geo.copy(currentCode = river)).with(Mode.MIX, save.mix.copy(currentCode = river))
        save = save.recorded(river, true, today)
        assertEquals(1, save.geo.progress.size) // rangée dans le mode d'origine
        assertTrue(save.mix.progress.isEmpty() && save.agglo.progress.isEmpty())
        assertEquals(1, save.data(Mode.MIX).progress.size)
        assertEquals(DayCount(1, 1), save.data(Mode.MIX).days[today])
        assertEquals(null, save.geo.currentCode)
        assertEquals(null, save.mix.currentCode)
        // Écrire l'état du mélange ne recopie ni ne perd la progression.
        val again = save.with(Mode.MIX, save.data(Mode.MIX).copy(currentCode = "UU00851"))
        assertTrue(again.mix.progress.isEmpty())
        assertEquals(save.geo, again.geo)
        val dir = kotlin.io.path.createTempDirectory().toFile()
        ProgressStore(dir).save(again.copy(geoHidden = setOf(Kind.COAST)))
        assertEquals(again.copy(geoHidden = setOf(Kind.COAST)), ProgressStore(dir).load())
    }

    @Test fun mixAlternatesEvenWhenOneSourceIsAhead() {
        val done = CityProgress(seen = 1, correct = 1, intervalDays = 7, dueDay = today + 5, lastDay = today - 2, lastCorrect = true)
        val agglos = datasets.getValue(Mode.AGGLOS).cities.take(60).associate { it.code to done }
        var save = SaveData(mode = Mode.MIX, agglo = ModeData(agglos, SaveData.CHARTRES_UU))
        var last: String? = null
        val asked = (1..10).map {
            val s = UiState(datasets, save)
            val c = s.pickNext(s.data, today, last)!!
            save = save.recorded(c.code, true, today)
            last = c.code
            Mode.ofCode(c.code)
        }
        assertEquals(5, asked.count { it == Mode.GEO })
        assertTrue(asked.zipWithNext().all { (a, b) -> a != b })
    }

    @Test fun filtersAndGoals() {
        val s = UiState(datasets, SaveData(mode = Mode.GEO, geoHidden = Kind.entries.toSet() - Kind.RIVER))
        assertTrue(s.cities.isNotEmpty() && s.cities.all { it.kind == Kind.RIVER })
        assertTrue(s.goalScope().all { it.level == 1 })
        val mix = UiState(datasets, SaveData(mode = Mode.MIX, mixSources = setOf(Mode.COMMUNES, Mode.AGGLOS)))
        assertEquals(194 + 65, mix.goalScope().size)
        assertNotEquals(Mode.ofCode(mix.cities[0].code), Mode.ofCode(mix.cities[1].code))
    }

    @Test fun reviewSkipsWhatWasFoundInAnotherMode() {
        val (a, b) = geo.take(2).map { it.code }
        var save = SaveData(mode = Mode.GEO).recorded(a, false, today).recorded(b, false, today)
        save = save.with(Mode.GEO, save.geo.copy(reviewQueue = listOf(a, b), reviewTotal = 2)).recorded(a, true, today)
        val s = UiState(datasets, save)
        assertEquals(b, s.nextQueued(s.data)?.code)
    }
}
