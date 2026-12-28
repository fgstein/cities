package com.cities.screenshot

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import org.robolectric.shadows.ShadowDialog
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.cities.Answer
import com.cities.AppContent
import com.cities.Tab
import com.cities.Dataset
import com.cities.UiState
import com.cities.data.City
import com.cities.data.MapBase
import com.cities.data.MapOverlay
import com.cities.data.MapView
import com.cities.data.Mode
import com.cities.data.ModeData
import com.cities.data.DayCount
import com.cities.data.SaveData
import com.cities.data.loadCities
import com.cities.learn.CityProgress
import com.cities.learn.Mark
import com.cities.ui.ResetDialog
import com.cities.ui.CitiesTheme
import com.cities.ui.MapMenu
import com.cities.ui.Palette
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Captures de l'interface rendue par Robolectric (rendu Android natif sur la JVM).
 * La carte MapLibre (code natif) ne tourne pas ici : un rendu de la carte fait à part
 * (MapLibre GL JS, même style) peut être posé en fond via -PmapsDir=... (map_france.png, map_answer.png).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h851dp-xxhdpi")
class ScreenshotTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun load(name: String) = javaClass.classLoader!!.getResourceAsStream(name).use { loadCities(it) }
    private val cities = load("cities.json")
    private val agglos = load("agglos.json")
    private val geo = load("geo.json")
    private val datasets = mapOf(Mode.COMMUNES to Dataset(cities), Mode.AGGLOS to Dataset(agglos), Mode.GEO to Dataset(geo))
    private val today = 20_000L
    private val out = File(System.getProperty("screenshots.dir") ?: "build/screenshots").apply { mkdirs() }
    private val mapsDir = System.getProperty("maps.dir")?.let(::File)

    /** Progression fictive : ~150 villes vues, avec un mélange de statuts. */
    private fun fake(list: List<City>, n: Int) = list.take(n).mapIndexed { i, c ->
            c.code to when {
                i % 7 == 3 -> CityProgress(seen = 1, wrong = 1, lastDay = today, lastAt = 1_000L - i, missed = true)
                i % 11 == 5 -> CityProgress(seen = 2, correct = 1, wrong = 1, lastDay = today - 1, lastAt = 1_000L - i)
                else -> CityProgress(seen = 1, correct = 1, lastDay = today - 2, lastAt = 1_000L - i, mastered = true)
            }
        }.toMap()

    private fun save(mode: Mode) = SaveData(
        progress = fake(cities, 150), days = mapOf(today to DayCount(34, 27)), mode = mode,
        agglo = ModeData(fake(agglos, 60), SaveData.CHARTRES_UU, mapOf(today to DayCount(12, 9))),
        geo = ModeData(fake(geo, 60), SaveData.GEO_LEVEL, mapOf(today to DayCount(15, 11))),
    )

    private fun state(city: String, answer: Answer? = null, mode: Mode = Mode.COMMUNES): UiState {
        val c = UiState(datasets, save(mode)).cities.first { it.name == city }
        return UiState(datasets, save(mode), c, answer, today)
    }

    private fun mapBackground(name: String): @androidx.compose.runtime.Composable () -> Unit {
        val bmp: Bitmap? = mapsDir?.let { File(it, "map_$name.png") }?.takeIf { it.exists() }
            ?.let { BitmapFactory.decodeFile(it.absolutePath) }
        return {
            if (bmp != null) Image(bmp.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
            else Box(Modifier.fillMaxSize().background(Color(0xFF2C3A2E)))
        }
    }

    private fun show(state: UiState, tab: Tab, map: String) {
        rule.setContent {
            CitiesTheme {
                AppContent(state, tab, {}, { _, _ -> }, { _, _ -> }, {}, {}, {}, mapOverride = mapBackground(map))
            }
        }
        rule.waitForIdle()
    }

    private fun capture(name: String, dialog: Boolean = false) {
        rule.waitForIdle()
        val view: View = if (dialog) {
            // La boîte de dialogue Compose est une fenêtre à part : on la dessine par-dessus l'écran.
            val base = drawView(rule.activity.window.decorView)
            val dlg = ShadowDialog.getLatestDialog().window!!.decorView
            val top = drawView(dlg)
            val canvas = Canvas(base)
            canvas.drawColor(0x99000000.toInt())
            canvas.drawBitmap(top, ((base.width - top.width) / 2).toFloat(), ((base.height - top.height) / 2).toFloat(), null)
            File(out, "$name.png").outputStream().use { base.compress(Bitmap.CompressFormat.PNG, 100, it) }
            return
        } else rule.activity.window.decorView
        File(out, "$name.png").outputStream().use { drawView(view).compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun drawView(v: View): Bitmap {
        val bmp = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(bmp))
        return bmp
    }

    @Test fun question() {
        show(state("Chartres"), Tab.PLAY, "france")
        capture("1_question")
    }

    @Test fun answerMissed() {
        val c = cities.first { it.name == "Chartres" }
        show(state("Chartres", Answer(48.475, 1.545, false, c.distanceKm(48.475, 1.545))), Tab.PLAY, "answer")
        capture("2_reponse_manquee")
    }

    @Test fun markAfterAnswer() {
        val c = cities.first { it.name == "Chartres" }
        val st = mutableStateOf(state("Chartres", Answer(48.475, 1.545, false, c.distanceKm(48.475, 1.545))))
        rule.setContent {
            CitiesTheme {
                AppContent(
                    st.value, Tab.PLAY, {}, { _, _ -> }, { _, _ -> }, {}, {}, {},
                    onMark = { code, m -> st.value = st.value.let { it.copy(save = it.save.edited(code) { p -> p.copy(mark = m) }) } },
                    mapOverride = mapBackground("answer"),
                )
            }
        }
        rule.onNodeWithText("Toujours connu").performClick()
        rule.waitForIdle()
        assertEquals(Mark.ALWAYS, st.value.data.progress[c.code]?.mark)
        capture("20_toujours_connu")
        rule.onNodeWithText("✓ Toujours connu").performClick()
        rule.onNodeWithText("Écarter").performClick()
        rule.waitForIdle()
        assertEquals(Mark.EXCLUDED, st.value.data.progress[c.code]?.mark)
    }

    @Test fun resetDialog() {
        var asked: Set<Mark>? = null
        val base = state("Chartres")
        val save = cities.take(9).foldIndexed(base.save) { i, s, c -> s.edited(c.code) { it.copy(mark = if (i < 6) Mark.ALWAYS else Mark.EXCLUDED) } }
        rule.setContent { CitiesTheme { ResetDialog(base.copy(save = save), { asked = it }, {}) } }
        capture("21_reinitialiser", dialog = true)
        rule.onNodeWithText("écartés", substring = true).performClick()
        rule.onNodeWithText("Réinitialiser").performClick()
        assertEquals(setOf(Mark.EXCLUDED), asked)
    }

    @Test fun answerFound() {
        show(state("Chartres", Answer(48.447, 1.488, true, 0.0)), Tab.PLAY, "answer")
        capture("3_reponse_trouvee")
    }

    @Test fun stats() {
        show(state("Chartres"), Tab.STATS, "france")
        capture("4_stats")
    }

    @Test fun goalPicker() {
        show(state("Chartres"), Tab.STATS, "france")
        rule.onNodeWithText("Changer d'objectif").performClick()
        rule.waitForIdle()
        capture("5_objectif", dialog = true)
    }

    @Test fun roundOver() {
        val base = state("Chartres")
        val done = cities.withIndex().associate { (i, c) -> c.code to CityProgress(seen = 1, mastered = i >= 12, missed = i < 12) }
        show(base.copy(save = base.save.copy(progress = done), current = null), Tab.PLAY, "france")
        rule.onNodeWithText("Remettre en jeu les 12 ratés").assertExists()
        capture("9_tout_vu")
    }

    @Test fun list() {
        val st = mutableStateOf(state("Chartres"))
        rule.setContent {
            CitiesTheme {
                AppContent(
                    st.value, Tab.LIST, {}, { _, _ -> }, { _, _ -> }, {}, {}, {},
                    onKnown = { code, on -> st.value = st.value.let { it.copy(save = it.save.edited(code) { p -> p.withKnown(on) }) } },
                    onMark = { code, m -> st.value = st.value.let { it.copy(save = it.save.edited(code) { p -> p.copy(mark = m) }) } },
                    mapOverride = mapBackground("france"),
                )
            }
        }
        capture("18_liste")
        rule.onNode(hasSetTextAction()).performTextInput("puy de dome")
        rule.onNodeWithText("Puy de Dôme").performClick()
        val code = geo.first { it.name == "Puy de Dôme" }.code
        rule.waitForIdle()
        val before = state("Chartres").save.geo.progress[code]?.mastered == true
        assertEquals(!before, st.value.save.geo.progress.getValue(code).mastered)
        capture("19_liste_recherche")
        // Écarté depuis le menu : le lieu disparaît de la liste, sauf sous son filtre.
        rule.onNodeWithContentDescription("Marquer Puy de Dôme").performClick()
        rule.onNodeWithText(Mark.EXCLUDED.label).performClick()
        rule.onNodeWithText("Puy de Dôme").assertDoesNotExist()
        rule.onNodeWithText("Écartés").performScrollTo().performClick()
        rule.onNodeWithText("Puy de Dôme").assertExists()
    }

    @Test fun aggloQuestion() {
        show(state("Lyon", mode = Mode.AGGLOS), Tab.PLAY, "france_agglos")
        capture("6_agglo_question")
    }

    @Test fun aggloAnswer() {
        val c = agglos.first { it.name == "Lyon" }
        show(state("Lyon", Answer(45.62, 4.70, false, c.distanceKm(45.62, 4.70)), Mode.AGGLOS), Tab.PLAY, "agglo_answer")
        capture("7_agglo_reponse")
    }

    @Test fun aggloStats() {
        show(state("Lyon", mode = Mode.AGGLOS), Tab.STATS, "france_agglos")
        capture("8_agglo_stats")
    }

    @Test fun geoAnswerRiver() {
        val c = geo.first { it.code == "geo:river:yonne" }
        show(state("Yonne", Answer(48.05, 2.75, false, c.distanceKm(48.05, 2.75)), Mode.GEO), Tab.PLAY, "geo_river")
        capture("10_geo_cours_d_eau")
    }

    @Test fun geoAnswerRegion() {
        val c = geo.first { it.name == "Champagne" }
        show(state("Champagne", Answer(48.9, 4.6, true, c.distanceKm(48.9, 4.6)), Mode.GEO), Tab.PLAY, "geo_region")
        capture("11_geo_region_historique")
    }

    @Test fun geoAnswerSummit() {
        val c = geo.first { it.name == "Ballon d'Alsace" }
        show(state("Ballon d'Alsace", Answer(47.95, 6.95, false, c.distanceKm(47.95, 6.95)), Mode.GEO), Tab.PLAY, "geo_summit")
        capture("12_geo_sommet")
    }

    private fun regions(map: String, name: String) {
        val s = state("Sologne", mode = Mode.GEO)
        show(s.copy(save = s.save.copy(mapView = s.save.mapView.toggle(MapOverlay.REGIONS))), Tab.PLAY, map)
        capture(name)
    }

    @Test fun regionsQuestion() = regions("regions", "22_regions_naturelles")

    @Test fun regionsZoomed() = regions("regions_zoom", "23_regions_zoom")

    @Test fun geoStats() {
        show(state("Yonne", mode = Mode.GEO), Tab.STATS, "france")
        capture("13_geo_stats")
    }

    @Test fun mixStats() {
        show(state("Yonne", mode = Mode.MIX), Tab.STATS, "france")
        capture("14_melange_stats")
    }

    @Test fun mixQuestion() {
        show(state("Morvan", mode = Mode.MIX), Tab.PLAY, "france_mix")
        capture("15_melange_question")
    }

    @Test fun reliefQuestion() {
        val base = state("Yonne", mode = Mode.GEO)
        val st = mutableStateOf(base.copy(save = base.save.copy(mapView = MapView(MapBase.ALTITUDES))))
        rule.setContent {
            CitiesTheme {
                AppContent(
                    st.value, Tab.PLAY, {}, { _, _ -> }, { _, _ -> }, {}, {}, {},
                    onMapView = { v -> st.value = st.value.let { it.copy(save = it.save.copy(mapView = v)) } },
                    mapOverride = mapBackground("relief_france"),
                )
            }
        }
        capture("16_carte_relief")
        // Le menu reste ouvert : plusieurs calques d'affilée.
        rule.onNodeWithContentDescription("Fond de carte").performClick()
        listOf(MapBase.SATELLITE.label, MapOverlay.CONTOURS.label, MapOverlay.RIVERS.label)
            .forEach { rule.onNode(hasText(it) and hasClickAction()).performClick() }
        rule.waitForIdle()
        val view = st.value.save.mapView
        assertEquals(MapBase.SATELLITE, view.base)
        assertEquals(setOf(MapOverlay.SHADING, MapOverlay.CONTOURS, MapOverlay.RIVERS), view.overlays)
    }

    @Test fun mapMenu() {
        // Le vrai menu est une fenêtre flottante, que la capture ne voit pas : on dessine son contenu dans l'écran.
        rule.setContent {
            CitiesTheme {
                Box(Modifier.fillMaxSize()) {
                    mapBackground("combined")()
                    Surface(Modifier.align(Alignment.BottomEnd).padding(12.dp), color = Palette.Surface, shape = RoundedCornerShape(6.dp)) {
                        Column(Modifier.padding(vertical = 8.dp)) {
                            MapMenu(MapView().toggle(MapOverlay.CONTOURS).toggle(MapOverlay.RIVERS)) {}
                        }
                    }
                }
            }
        }
        capture("17_menu_calques")
    }
}
