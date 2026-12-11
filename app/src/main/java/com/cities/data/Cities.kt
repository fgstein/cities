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
    val pop: Int,
    /** Nombre de communes (agglomérations). */
    val n: Int = 1,
    val lat: Double,
    val lon: Double,
    val polys: List<List<List<Double>>>,
)

/**
 * Une commune. [rank] est son rang par population municipale (1 = Paris).
 * [polygons] : contour, liste de polygones [extérieur, trous…] ; chaque anneau est
 * `lon0, lat0, lon1, lat1, …` (non fermé).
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
) {
    val rings: List<DoubleArray> = polygons.flatten()

    val minLon: Double = rings.minOf { r -> (0 until r.size / 2).minOf { r[2 * it] } }
    val maxLon: Double = rings.maxOf { r -> (0 until r.size / 2).maxOf { r[2 * it] } }
    val minLat: Double = rings.minOf { r -> (0 until r.size / 2).minOf { r[2 * it + 1] } }
    val maxLat: Double = rings.maxOf { r -> (0 until r.size / 2).maxOf { r[2 * it + 1] } }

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

    /** Distance en km du point à la commune (0 s'il est dedans). Projection locale, suffisante à cette échelle. */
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

/** Lit la liste (déjà triée par population décroissante) produite par tools/build_cities.py. */
fun loadCities(input: InputStream): List<City> {
    val file = json.decodeFromString<CityFile>(input.bufferedReader(Charsets.UTF_8).readText())
    return file.cities.mapIndexed { i, c ->
        City(c.code, c.name, c.dep, c.depName, c.pop, i + 1, c.n, c.lat, c.lon, c.polys.map { p -> p.map { it.toDoubleArray() } })
    }
}
