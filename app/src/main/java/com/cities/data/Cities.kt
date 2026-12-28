package com.cities.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.InputStream
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

@Serializable
private data class CityFile(val cities: List<CityJson>)

@Serializable
private data class CityJson(
    val code: String,
    val name: String,
    val dep: String,
    val depName: String = "",
    val pop: Int = 0,
    /** Nombre de communes (agglomérations). */
    val n: Int = 1,
    val lat: Double,
    val lon: Double,
    val polys: List<List<List<Double>>> = emptyList(),
    // Mode « Géographie physique » seulement :
    val kind: Kind? = null,
    val type: String = "",
    val level: Int = 0,
    val tol: Double = 0.0,
    val alt: Int? = null,
    val approx: Boolean = false,
    val cell: Boolean = false,
    val lines: List<List<Double>> = emptyList(),
)

/** Catégories du mode « Géographie physique ». */
enum class Kind(val label: String) {
    REGION("Régions naturelles"),
    MASSIF("Massifs et plateaux"),
    HISTORIC("Régions historiques"),
    RIVER("Cours d'eau"),
    SUMMIT("Sommets et cols"),
    FOREST("Forêts"),
    COAST("Littoral et lacs"),
}

/**
 * Un élément à placer : commune, agglomération ou élément de géographie physique. [rank] est son rang par population municipale (1 = Paris).
 * [polygons] : contour, liste de polygones [extérieur, trous…] ; chaque anneau est
 * `lon0, lat0, lon1, lat1, …` (non fermé).
 * [lines] : tracés ouverts, même format (cours d'eau), ou un point seul (sommets, caps).
 * La réponse est juste à moins de [toleranceKm] du contour ou du tracé (0 : il faut être dedans).
 */
class City(
    val code: String,
    val name: String,
    val department: String,
    val departmentName: String,
    val population: Int,
    val rank: Int,
    /** Nombre de communes regroupées (1 pour une commune seule). */
    val communeCount: Int,
    val lat: Double,
    val lon: Double,
    val polygons: List<List<DoubleArray>>,
    val lines: List<DoubleArray> = emptyList(),
    /** Catégorie de géographie physique, null pour une ville. */
    val kind: Kind? = null,
    /** Type affiché avec le nom : « Commune », « Cours d'eau », « Cap »… */
    val type: String = "Commune",
    /** 1 = grands noms, 2 = intermédiaires, 3 = plus petits (0 pour une ville). */
    val level: Int = 0,
    val toleranceKm: Double = 0.0,
    val altitude: Int? = null,
    /** Contour tracé approximativement. */
    val approximate: Boolean = false,
    /** Fait partie du découpage montré par le calque « Régions naturelles ». */
    val cell: Boolean = false,
) {
    /** Élément ponctuel (sommet, cap) : montré par un cercle de rayon [toleranceKm]. */
    val isPoint: Boolean = polygons.isEmpty() && lines.size == 1 && lines[0].size == 2

    val rings: List<DoubleArray> = polygons.flatten()

    private val shapes = rings + lines
    val minLon: Double = shapes.minOf { r -> (0 until r.size / 2).minOf { r[2 * it] } }
    val maxLon: Double = shapes.maxOf { r -> (0 until r.size / 2).maxOf { r[2 * it] } }
    val minLat: Double = shapes.minOf { r -> (0 until r.size / 2).minOf { r[2 * it + 1] } }
    val maxLat: Double = shapes.maxOf { r -> (0 until r.size / 2).maxOf { r[2 * it + 1] } }

    /** Le point (lat, lon) est-il dans la commune ? Règle pair-impair sur tous les anneaux (trous compris). */
    fun contains(lat: Double, lon: Double): Boolean {
        if (lat < minLat || lat > maxLat || lon < minLon || lon > maxLon) return false
        var inside = false
        for (r in rings) {
            val n = r.size / 2
            var j = n - 1
            for (i in 0 until n) {
                val xi = r[2 * i]; val yi = r[2 * i + 1]
                val xj = r[2 * j]; val yj = r[2 * j + 1]
                if ((yi > lat) != (yj > lat) && lon < (xj - xi) * (lat - yi) / (yj - yi) + xi) inside = !inside
                j = i
            }
        }
        return inside
    }

    /** Une réponse à [distanceKm] km est-elle juste ? */
    fun accepts(distanceKm: Double): Boolean = distanceKm <= toleranceKm

    /** Distance en km du point au contour (0 s'il est dedans) ou au tracé. Projection locale, suffisante à cette échelle. */
    fun distanceKm(lat: Double, lon: Double): Double {
        if (contains(lat, lon)) return 0.0
        val kx = 111.32 * cos(Math.toRadians(lat))
        val ky = 110.57
        var best = Double.MAX_VALUE
        for (r in rings) {
            val n = r.size / 2
            for (i in 0 until n) {
                val j = (i + 1) % n
                val ax = (r[2 * i] - lon) * kx; val ay = (r[2 * i + 1] - lat) * ky
                val bx = (r[2 * j] - lon) * kx; val by = (r[2 * j + 1] - lat) * ky
                best = min(best, segmentDistance(ax, ay, bx, by))
            }
        }
        for (l in lines) {
            val n = l.size / 2
            for (i in 0 until n) {
                val j = minOf(i + 1, n - 1) // tracé ouvert ; un point seul donne un segment nul
                val ax = (l[2 * i] - lon) * kx; val ay = (l[2 * i + 1] - lat) * ky
                val bx = (l[2 * j] - lon) * kx; val by = (l[2 * j + 1] - lat) * ky
                best = min(best, segmentDistance(ax, ay, bx, by))
            }
        }
        return best
    }
}

/** Distance de l'origine au segment [A, B]. */
private fun segmentDistance(ax: Double, ay: Double, bx: Double, by: Double): Double {
    val dx = bx - ax; val dy = by - ay
    val len2 = dx * dx + dy * dy
    val t = if (len2 == 0.0) 0.0 else max(0.0, min(1.0, -(ax * dx + ay * dy) / len2))
    val px = ax + t * dx; val py = ay + t * dy
    return sqrt(px * px + py * py)
}

private val json = Json { ignoreUnknownKeys = true }

/** Lit une liste déjà triée (population décroissante ou importance) produite par les scripts de tools/. */
fun loadCities(input: InputStream): List<City> {
    val file = json.decodeFromString<CityFile>(input.bufferedReader(Charsets.UTF_8).readText())
    return file.cities.mapIndexed { i, c ->
        City(
            c.code, c.name, c.dep, c.depName, c.pop, i + 1, c.n, c.lat, c.lon,
            c.polys.map { p -> p.map { it.toDoubleArray() } },
            lines = c.lines.map { it.toDoubleArray() },
            kind = c.kind,
            type = c.type.ifEmpty { if (Mode.ofCode(c.code) == Mode.AGGLOS) "Agglomération" else "Commune" },
            level = c.level, toleranceKm = c.tol, altitude = c.alt, approximate = c.approx, cell = c.cell,
        )
    }
}
