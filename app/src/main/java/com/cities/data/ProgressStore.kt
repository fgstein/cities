package com.cities.data

import com.cities.learn.CityProgress
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class DayCount(val answered: Int = 0, val correct: Int = 0)

/** Tout ce que l'appli conserve d'une session à l'autre. */
@Serializable
data class SaveData(
    val progress: Map<String, CityProgress> = emptyMap(),
    /** Code INSEE de la ville objectif (Chartres par défaut). */
    val goalCode: String = CHARTRES,
    /** Réponses par jour (epoch day). */
    val days: Map<Long, DayCount> = emptyMap(),
    /** Ville affichée et pas encore répondue, pour la retrouver au prochain lancement. */
    val currentCode: String? = null,
    /** Option : marquer les villes maîtrisées sur la carte. */
    val showMastered: Boolean = true,
) {
    companion object {
        const val CHARTRES = "28085"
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
