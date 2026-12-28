package com.cities.data

import com.cities.learn.CityProgress
import com.cities.learn.Mark
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class DayCount(val answered: Int = 0, val correct: Int = 0)

/** Ce qui est révisé. [MIX] n'a pas de données propres : il pioche dans les autres modes ([sources]). */
enum class Mode(val label: String, val asset: String?, val unit: String, val feminine: Boolean) {
    COMMUNES("Communes", "cities.json", "villes", true),
    AGGLOS("Agglomérations", "agglos.json", "agglomérations", true),
    GEO("Géographie physique", "geo.json", "éléments", false),
    MIX("Mélange", null, "éléments", false);

    companion object {
        /** Modes ayant leurs propres données et leur propre progression. */
        val sources: List<Mode> = listOf(COMMUNES, AGGLOS, GEO)

        /** Mode auquel appartient un code (« 28085 », « UU28501 », « geo:river:seine »). */
        fun ofCode(code: String): Mode = when {
            code.startsWith("geo:") -> GEO
            code.startsWith("UU") -> AGGLOS
            else -> COMMUNES
        }
    }
}

/** Fond de carte. [layers] : calques de data/style.json propres à ce fond. */
enum class MapBase(val label: String, val layers: Set<String>) {
    SATELLITE("Satellite", setOf("ortho")),
    ALTITUDES("Couleurs d'altitude", setOf("tint-large", "tint-france", "base-sea", "base-lake", "base-border")),
}

/** Calques à superposer au fond, cumulables. */
enum class MapOverlay(val label: String) {
    SHADING("Ombres du relief"),
    CONTOURS("Courbes de niveau"),
    RIVERS("Cours d'eau"),
    CITIES("Villes (points)"),
    /** Découpage des régions naturelles, sans les noms : il ne reste qu'à choisir la bonne. */
    REGIONS("Régions naturelles");

    fun layers(base: MapBase): Set<String> = when (this) {
        // Le masque cache l'ombrage des fonds marins ; sur les altitudes, la mer est déjà dessinée.
        SHADING -> if (base == MapBase.SATELLITE) setOf("shade-satellite", "shade-satellite-near", "sea-mask")
        else setOf("shade-relief", "shade-relief-near")
        CONTOURS -> setOf("contours", "contours-mid", "contours-fine", "contours-near", "contours-ign")
        RIVERS -> setOf("hydro", "base-river")
        CITIES -> setOf("base-city-1", "base-city-2", "base-city-3", "base-city-4")
        REGIONS -> setOf("region-hover", "region-casing", "region-line")
    }
}

/** Fond et calques choisis ; chaque fond garde ses propres calques. */
@Serializable
data class MapView(
    val base: MapBase = MapBase.SATELLITE,
    val onSatellite: Set<MapOverlay> = setOf(MapOverlay.SHADING),
    val onAltitudes: Set<MapOverlay> = setOf(MapOverlay.SHADING, MapOverlay.RIVERS, MapOverlay.CITIES),
) {
    val overlays: Set<MapOverlay> get() = if (base == MapBase.SATELLITE) onSatellite else onAltitudes
    val layers: Set<String> get() = base.layers + overlays.flatMap { it.layers(base) }

    fun toggle(o: MapOverlay): MapView {
        val new = if (o in overlays) overlays - o else overlays + o
        return if (base == MapBase.SATELLITE) copy(onSatellite = new) else copy(onAltitudes = new)
    }

    companion object {
        /** Tous les calques qui dépendent du choix. */
        val allLayers: Set<String> = MapBase.entries.flatMap { b -> b.layers + MapOverlay.entries.flatMap { it.layers(b) } }.toSet()
    }
}

/** Progression propre à un mode. */
@Serializable
data class ModeData(
    val progress: Map<String, CityProgress> = emptyMap(),
    /** Code de la ville objectif, ou niveau (« N1 » à « N3 ») en géographie physique. */
    val goalCode: String,
    /** Réponses par jour (epoch day). */
    val days: Map<Long, DayCount> = emptyMap(),
    /** Ville affichée et pas encore répondue, pour la retrouver au prochain lancement. */
    val currentCode: String? = null,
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
    /** Option : marquer les lieux connus sur la carte. */
    val showMastered: Boolean = true,
    val mode: Mode = Mode.COMMUNES,
    val mapView: MapView = MapView(),
    val agglo: ModeData = ModeData(goalCode = CHARTRES_UU),
    val geo: ModeData = ModeData(goalCode = GEO_LEVEL),
    /** Mélange : seulement la question en cours ; la progression est celle des sources. */
    val mix: ModeData = ModeData(goalCode = ""),
    /** Sources cochées du mélange. */
    val mixSources: Set<Mode> = setOf(Mode.AGGLOS, Mode.GEO),
    /** Catégories de géographie physique décochées. */
    val geoHidden: Set<Kind> = emptySet(),
) {
    fun data(m: Mode): ModeData = when (m) {
        Mode.COMMUNES -> ModeData(progress, goalCode, days, currentCode)
        Mode.AGGLOS -> agglo
        Mode.GEO -> geo
        Mode.MIX -> {
            val parts = Mode.sources.filter { it in mixSources }.map(::data)
            val days = HashMap<Long, DayCount>()
            for (p in parts) for ((day, c) in p.days) {
                val o = days[day] ?: DayCount()
                days[day] = DayCount(o.answered + c.answered, o.correct + c.correct)
            }
            mix.copy(progress = parts.fold(emptyMap()) { acc, p -> acc + p.progress }, days = days)
        }
    }

    fun with(m: Mode, d: ModeData): SaveData = when (m) {
        Mode.COMMUNES -> copy(
            progress = d.progress, goalCode = d.goalCode, days = d.days, currentCode = d.currentCode,
        )
        Mode.AGGLOS -> copy(agglo = d)
        Mode.GEO -> copy(geo = d)
        Mode.MIX -> copy(mix = d.copy(progress = emptyMap(), days = emptyMap()))
    }

    /**
     * Enregistre une réponse dans le mode d'origine de [code], même si elle est donnée dans le mélange.
     * La question est retirée de tous les modes où elle était en attente.
     */
    fun recorded(code: String, correct: Boolean, today: Long, now: Long = System.currentTimeMillis()): SaveData {
        val source = Mode.ofCode(code)
        val d = data(source)
        val day = d.days[today] ?: DayCount()
        var out = with(source, d.copy(
            progress = d.progress + (code to (d.progress[code] ?: CityProgress()).answered(correct, today, now)),
            days = d.days + (today to DayCount(day.answered + 1, day.correct + if (correct) 1 else 0)),
        ))
        for (m in Mode.entries) {
            val o = out.data(m)
            if (o.currentCode == code) out = out.with(m, o.copy(currentCode = null))
        }
        return out
    }

    /** Modifie la progression d'un lieu, dans son mode d'origine. */
    fun edited(code: String, change: (CityProgress) -> CityProgress): SaveData {
        val source = Mode.ofCode(code)
        val d = data(source)
        return with(source, d.copy(progress = d.progress + (code to change(d.progress[code] ?: CityProgress()))))
    }

    /** Remet en jeu les lieux ratés du mode [m] (de ses sources pour le mélange). */
    fun putBack(m: Mode): SaveData = (if (m == Mode.MIX) mixSources else setOf(m)).fold(this) { s, source ->
        val d = s.data(source)
        s.with(source, d.copy(progress = d.progress.mapValues { (_, p) -> if (p.missed) p.copy(missed = false) else p }))
    }

    /** Efface la progression du mode [m], en gardant les marques qui ne sont pas dans [marks]. */
    fun reset(m: Mode, marks: Set<Mark> = emptySet()): SaveData = with(m, ModeData(
        progress = data(m).progress.filterValues { it.mark != null && it.mark !in marks }.mapValues { (_, p) -> CityProgress(mark = p.mark) },
        goalCode = defaultGoal(m),
    ))

    companion object {
        const val CHARTRES = "28085"
        /** Unité urbaine de Chartres. */
        const val CHARTRES_UU = "UU28501"

        /** Objectif par défaut en géographie physique : les grands noms. */
        const val GEO_LEVEL = "N1"

        fun defaultGoal(m: Mode) = when (m) {
            Mode.COMMUNES -> CHARTRES
            Mode.AGGLOS -> CHARTRES_UU
            Mode.GEO -> GEO_LEVEL
            Mode.MIX -> ""
        }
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
