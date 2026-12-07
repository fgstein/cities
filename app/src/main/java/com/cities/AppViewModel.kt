package com.cities

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.cities.data.City
import com.cities.data.DayCount
import com.cities.data.ProgressStore
import com.cities.data.SaveData
import com.cities.data.loadCities
import com.cities.learn.Scheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

data class Answer(val lat: Double, val lon: Double, val correct: Boolean, val distanceKm: Double, val gaveUp: Boolean = false)

data class UiState(
    val cities: List<City> = emptyList(),
    val byCode: Map<String, City> = emptyMap(),
    val save: SaveData = SaveData(),
    val current: City? = null,
    val answer: Answer? = null,
    val today: Long = LocalDate.now().toEpochDay(),
) {
    val loaded: Boolean get() = cities.isNotEmpty()
    val goal: City? get() = byCode[save.goalCode]
}

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val store = ProgressStore(app.filesDir)
    /** Écritures sérialisées : une seule à la fois, dans l'ordre. */
    private val writer = Dispatchers.IO.limitedParallelism(1)
    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state

    init {
        viewModelScope.launch {
            val (cities, save) = withContext(Dispatchers.IO) {
                app.assets.open("cities.json").use { loadCities(it) } to store.load()
            }
            val byCode = cities.associateBy { it.code }
            val today = LocalDate.now().toEpochDay()
            val save2 = if (save.goalCode in byCode) save else save.copy(goalCode = SaveData.CHARTRES)
            val current = save2.currentCode?.let { byCode[it] }
                ?.takeIf { save2.progress[it.code]?.lastDay != today }
                ?: pickNext(cities, save2, today, null)
            _state.value = UiState(cities, byCode, save2.copy(currentCode = current?.code), current, null, today)
        }
    }

    private fun pickNext(cities: List<City>, save: SaveData, today: Long, exclude: String?): City? {
        val code = Scheduler.next(cities.map { it.code }, save.progress, today, exclude)
        return cities.firstOrNull { it.code == code }
    }

    /** Valide la position du réticule pour la ville courante. */
    fun submit(lat: Double, lon: Double) {
        val s = _state.value
        val city = s.current ?: return
        if (s.answer != null) return
        val today = LocalDate.now().toEpochDay()
        val distance = city.distanceKm(lat, lon)
        val correct = distance == 0.0
        val progress = s.save.progress + (city.code to Scheduler.answer(s.save.progress[city.code], correct, today))
        val day = s.save.days[today] ?: DayCount()
        val days = s.save.days + (today to DayCount(day.answered + 1, day.correct + if (correct) 1 else 0))
        val save = s.save.copy(progress = progress, days = days, currentCode = null)
        _state.value = s.copy(save = save, answer = Answer(lat, lon, correct, distance), today = today)
        persist(save)
    }

    /** « Je ne sais pas » : compte comme une erreur, la ville est montrée. */
    fun giveUp(lat: Double, lon: Double) {
        val s = _state.value
        val city = s.current ?: return
        if (s.answer != null) return
        val today = LocalDate.now().toEpochDay()
        val progress = s.save.progress + (city.code to Scheduler.answer(s.save.progress[city.code], false, today))
        val day = s.save.days[today] ?: DayCount()
        val days = s.save.days + (today to DayCount(day.answered + 1, day.correct))
        val save = s.save.copy(progress = progress, days = days, currentCode = null)
        _state.value = s.copy(save = save, answer = Answer(lat, lon, false, city.distanceKm(lat, lon), gaveUp = true), today = today)
        persist(save)
    }

    fun next() {
        val s = _state.value
        val today = LocalDate.now().toEpochDay()
        val current = pickNext(s.cities, s.save, today, s.current?.code)
        val save = s.save.copy(currentCode = current?.code)
        _state.value = s.copy(current = current, answer = null, save = save, today = today)
        persist(save)
    }

    fun setGoal(code: String) {
        _state.update { it.copy(save = it.save.copy(goalCode = code)) }
        persist(_state.value.save)
    }

    fun setShowMastered(show: Boolean) {
        _state.update { it.copy(save = it.save.copy(showMastered = show)) }
        persist(_state.value.save)
    }

    fun resetProgress() {
        val s = _state.value
        val today = LocalDate.now().toEpochDay()
        val fresh = SaveData(goalCode = SaveData.CHARTRES, showMastered = s.save.showMastered)
        val current = pickNext(s.cities, fresh, today, null)
        val save = fresh.copy(currentCode = current?.code)
        _state.value = s.copy(save = save, current = current, answer = null, today = today)
        persist(save)
    }

    /** Recalcule « aujourd'hui » (l'appli peut rester ouverte au passage de minuit). */
    fun refreshDay() {
        val today = LocalDate.now().toEpochDay()
        val s = _state.value
        if (s.today == today) return
        val current = if (s.current == null && s.loaded) pickNext(s.cities, s.save, today, null) else s.current
        _state.value = s.copy(today = today, current = current, save = s.save.copy(currentCode = current?.code))
    }

    private fun persist(save: SaveData) {
        viewModelScope.launch(writer) { store.save(save) }
    }
}
