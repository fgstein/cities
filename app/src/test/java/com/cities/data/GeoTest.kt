package com.cities.data

import com.cities.Dataset
import com.cities.UiState
import com.cities.learn.CityProgress
import com.cities.pickNext
import com.cities.learn.Mark
import com.cities.ui.Show
import com.cities.ui.Sort
import com.cities.ui.placeList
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
        val done = CityProgress(seen = 1, correct = 1, lastDay = today - 2, mastered = true)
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

    @Test fun putBackAndMarkingReachTheSourceModes() {
        val river = geo("Seine", Kind.RIVER).code
        val paris = datasets.getValue(Mode.AGGLOS).cities.first().code
        val town = datasets.getValue(Mode.COMMUNES).cities.first().code
        val save = SaveData(mode = Mode.MIX).recorded(river, false, today).recorded(paris, false, today).recorded(town, false, today)
        assertEquals(2, UiState(datasets, save).waitingCount)
        val back = save.putBack(Mode.MIX)
        assertEquals(0, UiState(datasets, back).waitingCount)
        assertTrue(back.progress.getValue(town).waiting) // les communes ne sont pas dans le mélange
        val s = UiState(datasets, back)
        assertTrue(s.pickNext(s.data, today, null)!!.code in setOf(river, paris))
        val marked = back.edited(river) { it.withKnown(true) }
        assertTrue(marked.geo.progress.getValue(river).mastered)
        assertEquals(back.geo.days, marked.geo.days)
    }

    @Test fun listSearchFilterAndSort() {
        val all = UiState(datasets, SaveData()).everything
        assertEquals(datasets.values.sumOf { it.cities.size }, all.size)
        val river = geo("Seine", Kind.RIVER); val dome = geo("Puy de Dôme", Kind.SUMMIT)
        val save = SaveData().recorded(river.code, true, today, 1_000).recorded(dome.code, false, today, 2_000)
        val p = save.data(Mode.GEO).progress
        fun list(q: String = "", type: String? = null, m: Show = Show.ALL, sort: Sort = Sort.LAST_SEEN) = placeList(all, p, q, type, m, sort)
        assertEquals(listOf(dome, river), list().take(2))
        assertEquals(all.size, list().size)
        assertTrue(dome in list("puy de dome"))
        assertTrue(list(type = Kind.RIVER.label).all { it.kind == Kind.RIVER })
        assertEquals(datasets.getValue(Mode.AGGLOS).cities.size, list(type = Mode.AGGLOS.label).size)
        assertEquals(listOf(river), list(m = Show.KNOWN))
        assertEquals(all.size - 1, list(m = Show.UNKNOWN).size)
        val names = list(sort = Sort.NAME).map { com.cities.ui.normalize(it.name) }
        assertEquals(names.sorted(), names)
    }

    @Test fun excludedPlacesDisappearEverywhere() {
        val towns = datasets.getValue(Mode.COMMUNES).cities
        val (paris, chartres) = towns[0] to towns.first { it.code == SaveData.CHARTRES }
        val before = SaveData().recorded(paris.code, false, today)
        val s = UiState(datasets, before.edited(paris.code) { it.copy(mark = Mark.EXCLUDED) }.edited(chartres.code) { it.copy(mark = Mark.EXCLUDED) })
        assertEquals(towns.size - 2, s.cities.size)
        assertEquals(0, s.waitingCount)
        assertEquals(192, s.goalScope().size)
        assertEquals(chartres, s.goal) // l'objectif reste défini
        assertEquals(towns[1], s.pickNext(s.data, today, null))
        val p = s.data.progress
        fun list(show: Show) = placeList(s.everything, p, "", null, show, Sort.LAST_SEEN)
        assertFalse(listOf(Show.ALL, Show.UNKNOWN, Show.KNOWN).any { paris in list(it) })
        assertEquals(setOf(paris, chartres), list(Show.EXCLUDED).toSet())
        // Dans le mélange aussi.
        val mix = UiState(datasets, s.save.copy(mode = Mode.MIX, mixSources = setOf(Mode.COMMUNES, Mode.GEO)))
        assertFalse(paris.code in mix.byCode)
    }

    @Test fun resetKeepsMarksUnlessAsked() {
        val (a, b, c) = geo.take(3).map { it.code }
        val save = SaveData(mode = Mode.GEO).recorded(a, true, today).recorded(b, true, today).recorded(c, true, today)
            .edited(a) { it.copy(mark = Mark.ALWAYS) }.edited(b) { it.copy(mark = Mark.EXCLUDED) }
        val kept = save.reset(Mode.GEO).geo
        assertEquals(mapOf(a to Mark.ALWAYS, b to Mark.EXCLUDED), kept.progress.mapValues { it.value.mark })
        assertFalse(kept.progress.getValue(a).mastered)
        assertTrue(kept.days.isEmpty())
        assertEquals(setOf(b), save.reset(Mode.GEO, setOf(Mark.ALWAYS)).geo.progress.keys)
        assertTrue(save.reset(Mode.GEO, Mark.entries.toSet()).geo.progress.isEmpty())
        val dir = kotlin.io.path.createTempDirectory().toFile()
        ProgressStore(dir).save(save)
        assertEquals(save, ProgressStore(dir).load())
    }

    private fun withRegions(on: Boolean) = UiState(datasets, SaveData(mode = Mode.GEO).let { if (on) it.copy(mapView = it.mapView.toggle(MapOverlay.REGIONS)) else it })

    @Test fun regionsFormAPartition() {
        assertTrue(withRegions(false).regions.isEmpty())
        val s = withRegions(true)
        assertEquals(geo.count { it.kind == Kind.REGION } + 8, s.regions.size)
        assertTrue(s.regions.any { it.name == "Perche" })
        // Aucun point dans deux régions, sauf les régions en partie contenues dans une autre.
        val nested = setOf("Larzac", "Causse Méjean", "Médoc")
        val cells = s.regions.filter { it.name !in nested }
        var inside = 0
        for (i in 0..180) for (j in 0..290) {
            val lat = 42.0 + i * 0.05; val lon = -5.0 + j * 0.05
            val hit = cells.filter { it.contains(lat, lon) }
            assertTrue("$lat $lon ${hit.map { it.name }}", hit.size <= 1)
            inside += hit.size
        }
        assertTrue(inside > 8000)
        // Chaque région se désigne elle-même, y compris celles-ci.
        s.regions.filter { it.name != "Grands Causses" }.forEach { assertEquals(it, s.regionAt(it.lat, it.lon)) }
    }

    @Test fun withThePartitionTheNeighbourIsWrong() {
        val (off, on) = withRegions(false) to withRegions(true)
        val sologne = geo.first { it.name == "Sologne" }
        // Juste au nord de la Sologne, dans une région voisine, à moins de 5 km.
        val (lat, lon) = generateSequence(47.4) { it + 0.005 }.map { it to 1.9 }.first { (a, b) -> a > 47.6 && !sologne.contains(a, b) && on.regionAt(a, b) != null }
        val d = sologne.distanceKm(lat, lon)
        assertTrue(d > 0 && d < 5)
        assertTrue(off.accepts(sologne, lat, lon, d))
        assertFalse(on.accepts(sologne, lat, lon, d))
        assertTrue(on.accepts(sologne, sologne.lat, sologne.lon, 0.0))
        // Hors de toute région, la marge reste ; et une région écartée n'est plus dessinée.
        val out = on.copy(save = on.save.edited(on.regionAt(lat, lon)!!.code) { it.copy(mark = Mark.EXCLUDED) })
        assertEquals(on.regions.size - 1, out.regions.size)
        assertTrue(out.accepts(sologne, lat, lon, d))
    }
}
