package com.cities.data

import com.cities.learn.CityProgress
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class DayCount(val answered: Int = 0, val correct: Int = 0)

/** Ce qui est révisé : les communes seules, ou les agglomérations (unités urbaines INSEE). */
enum class Mode(val label: String, val asset: String, val unit: String) {
    COMMUNES("Communes", "cities.json", "villes"),
    AGGLOS("Agglomérations", "agglos.json", "agglomérations"),
}

/** Progression propre à un mode. */
@Serializable
data class ModeData(
    val progress: Map<String, CityProgress> = emptyMap(),
    /** Code de la ville objectif. */
    val goalCode: String,
    /** Réponses par jour (epoch day). */
    val days: Map<Long, DayCount> = emptyMap(),
    /** Ville affichée et pas encore répondue, pour la retrouver au prochain lancement. */
    val currentCode: String? = null,
    /** Série « revoir les villes ratées » en cours : villes restantes, et taille de la série. */
    val reviewQueue: List<String> = emptyList(),
    val reviewTotal: Int = 0,
)

/**
 * Tout ce que l'appli conserve d'une session à l'autre. La progression du mode communes reste
 * à la racine (format des premières versions, pour relire les anciennes sauvegardes).
 */
@Serializable
data class SaveData(
    val progress: Map<String, CityProgress> = emptyMap(),
    val goalCode: String = CHARTRES,
    val days: Map<Long, DayCount> = emptyMap(),
    val currentCode: String? = null,
    val reviewQueue: List<String> = emptyList(),
    val reviewTotal: Int = 0,
    /** Option : marquer les villes maîtrisées sur la carte. */
    val showMastered: Boolean = true,
    val mode: Mode = Mode.COMMUNES,
    val agglo: ModeData = ModeData(goalCode = CHARTRES_UU),
) {
    fun data(m: Mode): ModeData = when (m) {
        Mode.COMMUNES -> ModeData(progress, goalCode, days, currentCode, reviewQueue, reviewTotal)
        Mode.AGGLOS -> agglo
    }

    fun with(m: Mode, d: ModeData): SaveData = when (m) {
        Mode.COMMUNES -> copy(
            progress = d.progress, goalCode = d.goalCode, days = d.days, currentCode = d.currentCode,
            reviewQueue = d.reviewQueue, reviewTotal = d.reviewTotal,
        )
        Mode.AGGLOS -> copy(agglo = d)
    }

    companion object {
        const val CHARTRES = "28085"
        /** Unité urbaine de Chartres. */
        const val CHARTRES_UU = "UU28501"

        fun defaultGoal(m: Mode) = if (m == Mode.AGGLOS) CHARTRES_UU else CHARTRES
    }
}

/** Sauvegarde JSON dans un fichier privé, écrite de façon atomique. */
class ProgressStore(dir: File) {
    private val file = File(dir, "progress.json")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }

    fun load(): SaveData = runCatching {
        if (file.exists()) json.decodeFromString<SaveData>(file.readText()) else SaveData()
    }.getOrDefault(SaveData())

    fun save(data: SaveData) {
        val tmp = File(file.parentFile, "progress.json.tmp")
        tmp.writeText(json.encodeToString(SaveData.serializer(), data))
        if (!tmp.renameTo(file)) {
            file.delete()
            tmp.renameTo(file)
        }
    }
}
