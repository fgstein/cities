package com.cities

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.cities.data.City
import com.cities.data.Kind
import com.cities.data.MapStyle
import com.cities.data.Mode
import com.cities.data.ModeData
import com.cities.data.ProgressStore
import com.cities.data.SaveData
import com.cities.data.loadCities
import com.cities.learn.Scheduler
import com.cities.learn.Status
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
    val loaded: Boolean get() = datasets.isNotEmpty()
    /** Ville objectif (communes et agglomérations). */
    val goal: City? get() = byCode[data.goalCode]

    /** Éléments d'un mode : catégories cochées en géographie physique, sources alternées dans le mélange. */
    fun list(m: Mode): List<City> = when (m) {
        Mode.GEO -> datasets[m]?.cities.orEmpty().let { all ->
            if (save.geoHidden.isEmpty()) all else all.filter { it.kind !in save.geoHidden }
        }
        Mode.MIX -> interleave(mixSources().map(::list))
        else -> datasets[m]?.cities.orEmpty()
    }

    /** Sources du mélange ; la géographie sépare les deux listes de villes, qui se ressemblent. */
    fun mixSources(): List<Mode> = listOf(Mode.AGGLOS, Mode.GEO, Mode.COMMUNES).filter { it in save.mixSources }

    /** Éléments comptant pour l'objectif d'un mode ; dans le mélange, ceux de toutes les sources réunies. */
    fun goalScope(m: Mode = mode): List<City> = when (m) {
        Mode.MIX -> mixSources().flatMap { goalScope(it) }
        Mode.GEO -> goalLevel.let { level -> list(m).filter { it.level <= level } }
        else -> datasets[m]?.let { ds -> ds.byCode[save.data(m).goalCode]?.let { ds.cities.take(it.rank) } }.orEmpty()
    }

    /** Niveau d'importance visé en géographie physique (1 à 3). */
    val goalLevel: Int get() = save.geo.goalCode.removePrefix("N").toIntOrNull() ?: 1
    /** Série de révision en cours : la ville affichée en fait partie tant que [ModeData.reviewTotal] > 0. */
    val reviewing: Boolean get() = data.reviewTotal > 0
}

/** Un élément de chaque liste à tour de rôle. */
fun <T> interleave(lists: List<List<T>>): List<T> =
    (0 until (lists.maxOfOrNull { it.size } ?: 0)).flatMap { i -> lists.mapNotNull { it.getOrNull(i) } }

/** Prochaine ville d'une série de révision : encore proposée, et toujours « à réviser ». */
fun UiState.nextQueued(d: ModeData): City? =
    d.reviewQueue.firstNotNullOfOrNull { c -> byCode[c]?.takeIf { Scheduler.status(d.progress[c]) == Status.TO_REVIEW } }

/** Prochaine question hors série de révision. */
fun UiState.pickNext(d: ModeData, today: Long, exclude: String?): City? {
    val codes = if (mode != Mode.MIX) cities.map { it.code } else {
        // Les nouveautés alternent entre les sources, même si l'une est bien plus avancée que l'autre :
        // on commence par la source qui suit celle de la dernière question.
        val sources = mixSources()
        val start = exclude?.let { sources.indexOf(Mode.ofCode(it)) + 1 } ?: (d.days[today]?.answered ?: 0)
        val turn = sources.indices.map { sources[(start + it) % sources.size] }
        val (fresh, seen) = turn.map { m -> list(m).map { it.code }.partition { (d.progress[it]?.seen ?: 0) == 0 } }.unzip()
        interleave(seen) + interleave(fresh)
    }
    return Scheduler.next(codes, d.progress, today, exclude)?.let { byCode[it] }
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

    /** Reprend la ville en attente du mode actif, ou en choisit une nouvelle. */
    private fun resume(s: UiState, today: Long): UiState {
        var d = s.data
        val pending = d.currentCode?.let { s.byCode[it] }
            ?.takeIf { d.reviewTotal > 0 || d.progress[it.code]?.lastDay != today }
        val current = pending ?: run {
            // Série de révision interrompue entre deux villes : on la reprend.
            val queued = s.nextQueued(d)
            if (queued != null) {
                d = d.copy(reviewQueue = d.reviewQueue.dropWhile { it != queued.code }.drop(1))
                queued
            } else {
                d = d.copy(reviewQueue = emptyList(), reviewTotal = 0)
                s.pickNext(d, today, null)
            }
        }
        return s.copy(save = s.save.with(s.mode, d.copy(currentCode = current?.code)), current = current, answer = null, today = today)
    }

    private fun record(lat: Double, lon: Double, gaveUp: Boolean) {
        val s = _state.value
        val city = s.current ?: return
        if (s.answer != null) return
        val today = LocalDate.now().toEpochDay()
        val distance = city.distanceKm(lat, lon)
        val correct = !gaveUp && city.accepts(distance)
        val save = s.save.recorded(city.code, correct, today)
        _state.value = s.copy(save = save, answer = Answer(lat, lon, correct, distance, gaveUp), today = today)
        persist(save)
    }

    /** Valide la position du réticule pour la ville courante. */
    fun submit(lat: Double, lon: Double) = record(lat, lon, gaveUp = false)

    /** « Je ne sais pas » : compte comme une erreur, la ville est montrée. */
    fun giveUp(lat: Double, lon: Double) = record(lat, lon, gaveUp = true)

    fun next() {
        val s = _state.value
        val today = LocalDate.now().toEpochDay()
        val d = s.data
        val queued = s.nextQueued(d)
        val nd = if (queued != null) {
            d.copy(currentCode = queued.code, reviewQueue = d.reviewQueue.dropWhile { it != queued.code }.drop(1))
        } else {
            // Fin de série (ou pas de série) : retour au rythme normal.
            d.copy(currentCode = s.pickNext(d, today, s.current?.code)?.code, reviewQueue = emptyList(), reviewTotal = 0)
        }
        val save = s.save.with(s.mode, nd)
        _state.value = s.copy(current = nd.currentCode?.let { s.byCode[it] }, answer = null, save = save, today = today)
        persist(save)
    }

    /**
     * Relance une série avec toutes les villes ratées (statut « à réviser »), même déjà vues
     * aujourd'hui, dans l'ordre de population. Les villes réussies ne sont pas reproposées.
     */
    fun startReview() {
        val s = _state.value
        val missed = s.cities.filter { Scheduler.status(s.data.progress[it.code]) == Status.TO_REVIEW }.map { it.code }
        if (missed.isEmpty()) return
        val today = LocalDate.now().toEpochDay()
        val nd = s.data.copy(currentCode = missed.first(), reviewQueue = missed.drop(1), reviewTotal = missed.size)
        val save = s.save.with(s.mode, nd)
        _state.value = s.copy(current = s.byCode[missed.first()], answer = null, save = save, today = today)
        persist(save)
    }

    /** Abandonne la série en cours et reprend le rythme normal. */
    fun stopReview() {
        val s = _state.value
        val today = LocalDate.now().toEpochDay()
        val d = s.data.copy(reviewQueue = emptyList(), reviewTotal = 0)
        val current = s.pickNext(d, today, null)
        val save = s.save.with(s.mode, d.copy(currentCode = current?.code))
        _state.value = s.copy(current = current, answer = null, save = save, today = today)
        persist(save)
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

    /** Change la sélection ; la question en cours n'est remplacée que si elle n'en fait plus partie. */
    private fun refilter(change: (SaveData) -> SaveData) {
        val s = _state.value
        if (!s.loaded) return
        val filtered = s.copy(save = change(s.save))
        val next = if (s.current?.code in filtered.byCode) filtered else resume(filtered, LocalDate.now().toEpochDay())
        _state.value = next
        persist(next.save)
    }

    fun setMapStyle(style: MapStyle) {
        _state.update { it.copy(save = it.save.copy(mapStyle = style)) }
        persist(_state.value.save)
    }

    fun setShowMastered(show: Boolean) {
        _state.update { it.copy(save = it.save.copy(showMastered = show)) }
        persist(_state.value.save)
    }

    /** Efface la progression du mode actif seulement (le mélange n'en a pas). */
    fun resetProgress() {
        val s = _state.value
        if (s.mode == Mode.MIX) return
        val fresh = s.save.with(s.mode, ModeData(goalCode = SaveData.defaultGoal(s.mode)))
        val next = resume(s.copy(save = fresh), LocalDate.now().toEpochDay())
        _state.value = next
        persist(next.save)
    }

    /** Recalcule « aujourd'hui » (l'appli peut rester ouverte au passage de minuit). */
    fun refreshDay() {
        val today = LocalDate.now().toEpochDay()
        val s = _state.value
        if (s.today == today || !s.loaded) return
        _state.value = if (s.current == null) resume(s, today) else s.copy(today = today)
    }

    private fun persist(save: SaveData) {
        viewModelScope.launch(writer) { store.save(save) }
    }
}
