package com.cities

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.cities.data.City
import com.cities.data.Kind
import com.cities.data.MapOverlay
import com.cities.data.MapView
import com.cities.data.Mode
import com.cities.data.ModeData
import com.cities.data.ProgressStore
import com.cities.data.SaveData
import com.cities.data.loadCities
import com.cities.learn.Mark
import com.cities.learn.nextCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

data class Answer(val lat: Double, val lon: Double, val correct: Boolean, val distanceKm: Double, val gaveUp: Boolean = false)

/** Liste de villes d'un mode, triée par population, avec un index par code. */
class Dataset(val cities: List<City>) {
    val byCode: Map<String, City> = cities.associateBy { it.code }
}

data class UiState(
    val datasets: Map<Mode, Dataset> = emptyMap(),
    val save: SaveData = SaveData(),
    val current: City? = null,
    val answer: Answer? = null,
    val today: Long = LocalDate.now().toEpochDay(),
) {
    val mode: Mode get() = save.mode
    /** Éléments proposés dans le mode actif, dans l'ordre d'importance. */
    val cities: List<City> by lazy { list(mode) }
    val byCode: Map<String, City> by lazy { cities.associateBy { it.code } }
    /** Progression du mode actif. */
    val data: ModeData by lazy { save.data(mode) }
    /** Tous les lieux de tous les modes, pour la liste. */
    val everything: List<City> get() = interleave(Mode.sources.map { datasets[it]?.cities.orEmpty() })
    val loaded: Boolean get() = datasets.isNotEmpty()
    /** Ville objectif (communes et agglomérations). */
    val goal: City? get() = datasets[mode]?.byCode?.get(data.goalCode)

    /** Régions dessinées par le calque « Régions naturelles » (sans les écartées) ; vide s'il est décoché. */
    val regions: List<City> by lazy {
        if (MapOverlay.REGIONS !in save.mapView.overlays) emptyList()
        else datasets[Mode.GEO]?.cities.orEmpty().filter { it.cell }.shown(Mode.GEO)
    }

    /** Région dessinée sous ce point ; la plus petite si l'une en contient une autre (Larzac et Grands Causses). */
    fun regionAt(lat: Double, lon: Double): City? =
        regions.filter { it.contains(lat, lon) }.minByOrNull { (it.maxLat - it.minLat) * (it.maxLon - it.minLon) }

    /**
     * Le point visé est-il juste pour [city] ? Quand le découpage est affiché, la marge de tolérance ne permet
     * pas de désigner une région voisine : elle ne joue que hors de toute autre région.
     */
    fun accepts(city: City, lat: Double, lon: Double, distanceKm: Double): Boolean = city.accepts(distanceKm) &&
        (distanceKm == 0.0 || !city.cell || regions.none { it !== city && it.contains(lat, lon) })

    private fun List<City>.shown(m: Mode): List<City> = save.data(m).progress.let { p -> filterNot { p[it.code]?.excluded == true } }

    /** Éléments d'un mode, sans les écartés : catégories cochées en géographie physique, sources alternées dans le mélange. */
    fun list(m: Mode): List<City> = when (m) {
        Mode.GEO -> datasets[m]?.cities.orEmpty().let { all ->
            if (save.geoHidden.isEmpty()) all else all.filter { it.kind !in save.geoHidden }
        }.shown(m)
        Mode.MIX -> interleave(mixSources().map(::list))
        else -> datasets[m]?.cities.orEmpty().shown(m)
    }

    /** Sources du mélange ; la géographie sépare les deux listes de villes, qui se ressemblent. */
    fun mixSources(): List<Mode> = listOf(Mode.AGGLOS, Mode.GEO, Mode.COMMUNES).filter { it in save.mixSources }

    /** Éléments comptant pour l'objectif d'un mode ; dans le mélange, ceux de toutes les sources réunies. */
    fun goalScope(m: Mode = mode): List<City> = when (m) {
        Mode.MIX -> mixSources().flatMap { goalScope(it) }
        Mode.GEO -> goalLevel.let { level -> list(m).filter { it.level <= level } }
        else -> datasets[m]?.let { ds -> ds.byCode[save.data(m).goalCode]?.let { ds.cities.take(it.rank) } }.orEmpty().shown(m)
    }

    /** Niveau d'importance visé en géographie physique (1 à 3). */
    val goalLevel: Int get() = save.geo.goalCode.removePrefix("N").toIntOrNull() ?: 1
    /** Lieux ratés du mode actif, en attente de la remise en jeu. */
    val waitingCount: Int by lazy { cities.count { data.progress[it.code]?.waiting == true } }
}

/** Un élément de chaque liste à tour de rôle. */
fun <T> interleave(lists: List<List<T>>): List<T> =
    (0 until (lists.maxOfOrNull { it.size } ?: 0)).flatMap { i -> lists.mapNotNull { it.getOrNull(i) } }

/** Prochaine question ; [last] est la dernière posée. */
fun UiState.pickNext(d: ModeData, today: Long, last: String?): City? {
    val codes = if (mode != Mode.MIX) cities.map { it.code } else {
        // Les nouveautés alternent entre les sources, même si l'une est bien plus avancée que l'autre :
        // on commence par la source qui suit celle de la dernière question.
        val sources = mixSources()
        val start = last?.let { sources.indexOf(Mode.ofCode(it)) + 1 } ?: (d.days[today]?.answered ?: 0)
        val turn = sources.indices.map { sources[(start + it) % sources.size] }
        val (fresh, seen) = turn.map { m -> list(m).map { it.code }.partition { (d.progress[it]?.seen ?: 0) == 0 } }.unzip()
        interleave(seen) + interleave(fresh)
    }
    return nextCode(codes, d.progress, last)?.let { byCode[it] }
}

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val store = ProgressStore(app.filesDir)
    /** Écritures sérialisées : une seule à la fois, dans l'ordre. */
    private val writer = Dispatchers.IO.limitedParallelism(1)
    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state

    init {
        viewModelScope.launch {
            val (datasets, loaded) = withContext(Dispatchers.IO) {
                Mode.sources.associateWith { m -> Dataset(app.assets.open(m.asset!!).use { loadCities(it) }) } to store.load()
            }
            var save = loaded
            for (m in listOf(Mode.COMMUNES, Mode.AGGLOS)) {
                val d = save.data(m)
                if (d.goalCode !in datasets.getValue(m).byCode) save = save.with(m, d.copy(goalCode = SaveData.defaultGoal(m)))
            }
            _state.value = resume(UiState(datasets, save), LocalDate.now().toEpochDay())
        }
    }

    /** Reprend la question en attente du mode actif, ou en choisit une nouvelle. */
    private fun resume(s: UiState, today: Long): UiState {
        val pending = s.data.currentCode?.let { s.byCode[it] }?.takeIf { s.playable(it) }
        return s.ask(pending ?: s.pickNext(s.data, today, null), today)
    }

    private fun UiState.playable(c: City): Boolean = data.progress[c.code]?.playable ?: true

    private fun UiState.ask(c: City?, today: Long): UiState =
        copy(save = save.with(mode, data.copy(currentCode = c?.code)), current = c, answer = null, today = today)

    private fun record(lat: Double, lon: Double, gaveUp: Boolean) {
        val s = _state.value
        val city = s.current ?: return
        if (s.answer != null) return
        val today = LocalDate.now().toEpochDay()
        val distance = city.distanceKm(lat, lon)
        val correct = !gaveUp && s.accepts(city, lat, lon, distance)
        val save = s.save.recorded(city.code, correct, today)
        _state.value = s.copy(save = save, answer = Answer(lat, lon, correct, distance, gaveUp), today = today)
        persist(save)
    }

    /** Valide la position du réticule pour la ville courante. */
    fun submit(lat: Double, lon: Double) = record(lat, lon, gaveUp = false)

    /** « Je ne sais pas » : compte comme une erreur, la ville est montrée. */
    fun giveUp(lat: Double, lon: Double) = record(lat, lon, gaveUp = true)

    fun next() {
        val today = LocalDate.now().toEpochDay()
        commit(_state.value.let { it.ask(it.pickNext(it.data, today, it.current?.code), today) })
    }

    /** Remet en jeu les lieux ratés du mode actif ; ils repassent en premier. */
    fun putBack() {
        val s = _state.value.let { it.copy(save = it.save.putBack(it.mode)) }
        val today = LocalDate.now().toEpochDay()
        commit(s.ask(s.pickNext(s.data, today, null), today))
    }

    /** Connu ou non, changé à la main depuis la liste. */
    fun setKnown(code: String, on: Boolean) = refilter { s -> s.edited(code) { it.withKnown(on) } }

    /** Pose ou retire (null) une marque. */
    fun setMark(code: String, mark: Mark?) = refilter { s -> s.edited(code) { it.copy(mark = mark) } }

    private fun commit(s: UiState) {
        _state.value = s
        persist(s.save)
    }

    /** Change de mode ; la progression de chaque mode est conservée. */
    fun setMode(mode: Mode) {
        val s = _state.value
        if (s.mode == mode || !s.loaded) return
        val switched = resume(s.copy(save = s.save.copy(mode = mode)), LocalDate.now().toEpochDay())
        _state.value = switched
        persist(switched.save)
    }

    fun setGoal(code: String) {
        _state.update { it.copy(save = it.save.with(it.mode, it.data.copy(goalCode = code))) }
        persist(_state.value.save)
    }

    /** Coche ou décoche une catégorie de géographie physique (il en reste toujours une). */
    fun setGeoKind(kind: Kind, on: Boolean) {
        val hidden = _state.value.save.geoHidden.let { if (on) it - kind else it + kind }
        if (hidden.size < Kind.entries.size) refilter { it.copy(geoHidden = hidden) }
    }

    /** Coche ou décoche une source du mélange (il en reste toujours une). */
    fun setMixSource(source: Mode, on: Boolean) {
        val sources = _state.value.save.mixSources.let { if (on) it + source else it - source }
        if (sources.isNotEmpty()) refilter { it.copy(mixSources = sources) }
    }

    /** Change la sélection ; la question en cours n'est remplacée que si elle n'a plus lieu d'être. */
    private fun refilter(change: (SaveData) -> SaveData) {
        val s = _state.value
        if (!s.loaded) return
        val filtered = s.copy(save = change(s.save))
        val keep = s.current?.let { s.answer != null || (it.code in filtered.byCode && filtered.playable(it)) } ?: false
        val next = if (keep) filtered else resume(filtered, LocalDate.now().toEpochDay())
        _state.value = next
        persist(next.save)
    }

    fun setMapView(view: MapView) {
        _state.update { it.copy(save = it.save.copy(mapView = view)) }
        persist(_state.value.save)
    }

    fun setShowMastered(show: Boolean) {
        _state.update { it.copy(save = it.save.copy(showMastered = show)) }
        persist(_state.value.save)
    }

    /** Efface la progression du mode actif seulement (le mélange n'en a pas), et les [marks] demandées. */
    fun resetProgress(marks: Set<Mark>) {
        val s = _state.value
        if (s.mode == Mode.MIX) return
        val fresh = s.save.reset(s.mode, marks)
        val next = resume(s.copy(save = fresh), LocalDate.now().toEpochDay())
        _state.value = next
        persist(next.save)
    }

    /** Recalcule « aujourd'hui » (l'appli peut rester ouverte au passage de minuit). */
    fun refreshDay() {
        val today = LocalDate.now().toEpochDay()
        val s = _state.value
        if (s.today == today || !s.loaded) return
        _state.value = s.copy(today = today)
    }

    private fun persist(save: SaveData) {
        viewModelScope.launch(writer) { store.save(save) }
    }
}
