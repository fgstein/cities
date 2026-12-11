package com.cities

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.cities.data.City
import com.cities.data.DayCount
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
    val codes: List<String> = cities.map { it.code }
}

data class UiState(
    val datasets: Map<Mode, Dataset> = emptyMap(),
    val save: SaveData = SaveData(),
    val current: City? = null,
    val answer: Answer? = null,
    val today: Long = LocalDate.now().toEpochDay(),
) {
    val mode: Mode get() = save.mode
    val cities: List<City> get() = datasets[mode]?.cities.orEmpty()
    val byCode: Map<String, City> get() = datasets[mode]?.byCode.orEmpty()
    /** Progression du mode actif. */
    val data: ModeData get() = save.data(mode)
    val loaded: Boolean get() = cities.isNotEmpty()
    val goal: City? get() = byCode[data.goalCode]
    /** Série de révision en cours : la ville affichée en fait partie tant que [ModeData.reviewTotal] > 0. */
    val reviewing: Boolean get() = data.reviewTotal > 0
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
                Mode.entries.associateWith { m -> Dataset(app.assets.open(m.asset).use { loadCities(it) }) } to store.load()
            }
            var save = loaded
            for (m in Mode.entries) {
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
            val queued = d.reviewQueue.firstNotNullOfOrNull { s.byCode[it] }
            if (queued != null) {
                d = d.copy(reviewQueue = d.reviewQueue.dropWhile { it != queued.code }.drop(1))
                queued
            } else {
                d = d.copy(reviewQueue = emptyList(), reviewTotal = 0)
                pickNext(s, d, today, null)
            }
        }
        return s.copy(save = s.save.with(s.mode, d.copy(currentCode = current?.code)), current = current, answer = null, today = today)
    }

    private fun pickNext(s: UiState, d: ModeData, today: Long, exclude: String?): City? {
        val ds = s.datasets[s.mode] ?: return null
        return Scheduler.next(ds.codes, d.progress, today, exclude)?.let { ds.byCode[it] }
    }

    private fun record(lat: Double, lon: Double, gaveUp: Boolean) {
        val s = _state.value
        val city = s.current ?: return
        if (s.answer != null) return
        val today = LocalDate.now().toEpochDay()
        val distance = city.distanceKm(lat, lon)
        val correct = !gaveUp && distance == 0.0
        val d = s.data
        val day = d.days[today] ?: DayCount()
        val nd = d.copy(
            progress = d.progress + (city.code to Scheduler.answer(d.progress[city.code], correct, today)),
            days = d.days + (today to DayCount(day.answered + 1, day.correct + if (correct) 1 else 0)),
            currentCode = null,
        )
        val save = s.save.with(s.mode, nd)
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
        val queued = d.reviewQueue.firstNotNullOfOrNull { s.byCode[it] }
        val nd = if (queued != null) {
            d.copy(currentCode = queued.code, reviewQueue = d.reviewQueue.dropWhile { it != queued.code }.drop(1))
        } else {
            // Fin de série (ou pas de série) : retour au rythme normal.
            d.copy(currentCode = pickNext(s, d, today, s.current?.code)?.code, reviewQueue = emptyList(), reviewTotal = 0)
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
        val current = pickNext(s, d, today, null)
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

    fun setShowMastered(show: Boolean) {
        _state.update { it.copy(save = it.save.copy(showMastered = show)) }
        persist(_state.value.save)
    }

    /** Efface la progression du mode actif seulement. */
    fun resetProgress() {
        val s = _state.value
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
