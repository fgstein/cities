package com.cities.map

import android.graphics.PointF
import com.cities.data.City
import com.cities.data.Kind
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory.circleColor
import org.maplibre.android.style.layers.PropertyFactory.circleRadius
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeColor
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth
import org.maplibre.android.style.layers.PropertyFactory.fillColor
import org.maplibre.android.style.layers.PropertyFactory.fillOpacity
import org.maplibre.android.style.layers.PropertyFactory.lineColor
import org.maplibre.android.style.layers.PropertyFactory.lineDasharray
import org.maplibre.android.style.layers.PropertyFactory.lineWidth
import org.maplibre.android.style.layers.PropertyFactory.lineOpacity
import org.maplibre.android.style.layers.PropertyFactory.circleOpacity
import org.maplibre.android.style.expressions.Expression.interpolate
import org.maplibre.android.style.expressions.Expression.linear
import org.maplibre.android.style.expressions.Expression.stop
import org.maplibre.android.style.expressions.Expression.zoom
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Geometry
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point
import org.maplibre.geojson.Polygon
import kotlin.math.cos
import kotlin.math.sin

/**
 * Style satellite sans aucun libellé : orthophotos IGN (Géoplateforme, sans clé, Licence Ouverte),
 * qui couvrent la France en haute résolution et le reste du monde aux petites échelles.
 */
fun satelliteStyleJson(): String = """
    {
      "version": 8,
      "sources": {
        "ortho": {
          "type": "raster",
          "tiles": ["https://data.geopf.fr/wmts?SERVICE=WMTS&REQUEST=GetTile&VERSION=1.0.0&LAYER=ORTHOIMAGERY.ORTHOPHOTOS&STYLE=normal&TILEMATRIXSET=PM&TILEMATRIX={z}&TILEROW={y}&TILECOL={x}&FORMAT=image/jpeg"],
          "tileSize": 256,
          "maxzoom": 19,
          "attribution": "© IGN – Géoplateforme · contours © contributeurs OpenStreetMap"
        }
      },
      "layers": [
        {"id": "bg", "type": "background", "paint": {"background-color": "#0F1012"}},
        {"id": "ortho", "type": "raster", "source": "ortho"}
      ]
    }
""".trimIndent()

/** Emprise de la France métropolitaine (Corse comprise). */
val FRANCE_BOUNDS: LatLngBounds = LatLngBounds.from(51.15, 9.65, 41.3, -5.2)

/** Zone dans laquelle le centre de la carte peut se déplacer. */
val PAN_BOUNDS: LatLngBounds = LatLngBounds.from(56.0, 16.0, 36.0, -11.0)

const val MIN_ZOOM = 4.0
const val MAX_ZOOM = 17.5

private const val CITY_SOURCE = "city"
private const val GUESS_SOURCE = "guess"
/** Contours et tracés de la réponse, à part du remplissage : trait plein, pointillé, cours d'eau, point. */
private const val OUTLINE_SOURCE = "city-outline"
private const val DASH_SOURCE = "city-dash"
private const val RIVER_SOURCE = "city-river"
private const val TARGET_SOURCE = "city-target"

private const val OUTLINE = "#F2F0EA"
private const val FILL = "#F2F0EA"

private const val MASTERED_SOURCE = "mastered"
private const val MASTERED_POINTS = "mastered-points"
private const val MASTERED_AREAS = "mastered-areas"
private const val MASTERED_RIVERS = "mastered-rivers"
/** Points : sable clair, lisible sur la végétation comme sur la mer, sans être vif. */
private const val MASTERED_DOT = "#E6DCC0"

private fun Style.ensureLayers() {
    if (getSource(CITY_SOURCE) != null) return
    // Villes maîtrisées : sous les calques de réponse. Point discret, contour fin à partir du zoom 9.
    addSource(GeoJsonSource(MASTERED_SOURCE))
    addSource(GeoJsonSource(MASTERED_POINTS))
    addSource(GeoJsonSource(MASTERED_AREAS))
    addSource(GeoJsonSource(MASTERED_RIVERS))
    // Géographie physique : grandes régions en trait fin sans voile (elles se recouvrent), cours d'eau à tout zoom.
    addLayer(
        LineLayer("mastered-area", MASTERED_AREAS).withProperties(
            lineColor(MASTERED_DOT), lineOpacity(0.5f), lineWidth(1f),
        ).apply { minZoom = 5.5f }
    )
    addLayer(
        LineLayer("mastered-river", MASTERED_RIVERS).withProperties(
            lineColor(MASTERED_DOT), lineOpacity(0.65f), lineWidth(1.3f),
        )
    )
    // Contours : voile léger, liseré sombre puis trait sable clair, lisibles sur champs comme sur bâti.
    addLayer(
        FillLayer("mastered-fill", MASTERED_SOURCE).withProperties(
            fillColor(MASTERED_DOT), fillOpacity(0.07f),
        ).apply { minZoom = 8f }
    )
    addLayer(
        LineLayer("mastered-casing", MASTERED_SOURCE).withProperties(
            lineColor("#0F1012"), lineOpacity(0.45f),
            lineWidth(interpolate(linear(), zoom(), stop(8, 2.6f), stop(13, 3.6f))),
        ).apply { minZoom = 8f }
    )
    addLayer(
        LineLayer("mastered-line", MASTERED_SOURCE).withProperties(
            lineColor(MASTERED_DOT), lineOpacity(0.9f),
            lineWidth(interpolate(linear(), zoom(), stop(8, 1.2f), stop(13, 1.8f))),
        ).apply { minZoom = 8f }
    )
    addLayer(
        CircleLayer("mastered-dot", MASTERED_POINTS).withProperties(
            circleColor(MASTERED_DOT),
            circleRadius(interpolate(linear(), zoom(), stop(4, 2.2f), stop(8, 3.2f), stop(12, 4f))),
            circleStrokeColor("#0F1012"), circleStrokeWidth(1f), circleOpacity(1f),
        ).apply { maxZoom = 12f }
    )
    addSource(GeoJsonSource(CITY_SOURCE))
    listOf(OUTLINE_SOURCE, DASH_SOURCE, RIVER_SOURCE, TARGET_SOURCE, GUESS_SOURCE).forEach { addSource(GeoJsonSource(it)) }
    addLayer(FillLayer("city-fill", CITY_SOURCE).withProperties(fillColor(FILL), fillOpacity(0.14f)))
    addLayer(LineLayer("city-line", OUTLINE_SOURCE).withProperties(lineColor(OUTLINE), lineWidth(1.6f)))
    addLayer(LineLayer("city-dash", DASH_SOURCE).withProperties(lineColor(OUTLINE), lineWidth(1.6f), lineDasharray(arrayOf(3f, 2f))))
    addLayer(LineLayer("river-casing", RIVER_SOURCE).withProperties(lineColor("#0F1012"), lineOpacity(0.5f), lineWidth(5f)))
    addLayer(LineLayer("river-line", RIVER_SOURCE).withProperties(lineColor(OUTLINE), lineWidth(2.6f)))
    addLayer(CircleLayer("target", TARGET_SOURCE).withProperties(circleColor(OUTLINE), circleRadius(4f)))
    addLayer(
        CircleLayer("guess", GUESS_SOURCE).withProperties(
            circleColor("#0F1012"), circleRadius(4.5f), circleStrokeColor(OUTLINE), circleStrokeWidth(2f),
        )
    )
}

private fun ring(r: DoubleArray): List<Point> {
    val pts = (0 until r.size / 2).map { Point.fromLngLat(r[2 * it], r[2 * it + 1]) }
    return pts + pts.first()
}

/** Tracé ouvert (cours d'eau). */
private fun path(r: DoubleArray): List<Point> = (0 until r.size / 2).map { Point.fromLngLat(r[2 * it], r[2 * it + 1]) }

/** Cercle de [km] kilomètres autour d'un point. */
private fun circle(lat: Double, lon: Double, km: Double): List<Point> = (0..64).map {
    val a = 2 * Math.PI * it / 64
    Point.fromLngLat(lon + km / (111.32 * cos(Math.toRadians(lat))) * cos(a), lat + km / 110.57 * sin(a))
}

private fun Style.setFeatures(source: String, geometries: List<Geometry>) {
    getSourceAs<GeoJsonSource>(source)?.setGeoJson(FeatureCollection.fromFeatures(geometries.map { Feature.fromGeometry(it) }))
}

/** Marque les villes maîtrisées (liste vide pour tout effacer). Aucun texte n'est ajouté. */
fun Style.showMastered(cities: List<City>) {
    ensureLayers()
    val (areas, others) = cities.partition { it.kind == Kind.REGION || it.kind == Kind.MASSIF || it.kind == Kind.HISTORIC }
    val (rivers, places) = others.partition { it.kind == Kind.RIVER }
    setFeatures(MASTERED_SOURCE, places.flatMap { c -> c.polygons.map { p -> Polygon.fromLngLats(p.map(::ring)) } })
    setFeatures(MASTERED_POINTS, places.map { Point.fromLngLat(it.lon, it.lat) })
    setFeatures(MASTERED_AREAS, areas.flatMap { c -> c.rings.map { LineString.fromLngLats(ring(it)) } })
    setFeatures(MASTERED_RIVERS, rivers.flatMap { c -> c.lines.map { LineString.fromLngLats(path(it)) } })
}

/** Montre (ou efface, si [city] est null) le contour, le tracé ou le cercle de la réponse, et le point visé. */
fun Style.showAnswer(city: City?, guess: LatLng?) {
    ensureLayers()
    val point = city?.takeIf { it.isPoint }
    val circle = point?.let { circle(it.lat, it.lon, it.toleranceKm) }
    val outline = city?.rings.orEmpty().map { LineString.fromLngLats(ring(it)) }
    setFeatures(
        CITY_SOURCE,
        city?.polygons.orEmpty().map { p -> Polygon.fromLngLats(p.map(::ring)) } + listOfNotNull(circle?.let { Polygon.fromLngLats(listOf(it)) }),
    )
    setFeatures(OUTLINE_SOURCE, if (city?.approximate == true) emptyList() else outline)
    setFeatures(DASH_SOURCE, (if (city?.approximate == true) outline else emptyList()) + listOfNotNull(circle?.let { LineString.fromLngLats(it) }))
    setFeatures(RIVER_SOURCE, if (city == null || city.isPoint) emptyList() else city.lines.map { LineString.fromLngLats(path(it)) })
    setFeatures(TARGET_SOURCE, listOfNotNull(point?.let { Point.fromLngLat(it.lon, it.lat) }))
    getSourceAs<GeoJsonSource>(GUESS_SOURCE)?.setGeoJson(
        FeatureCollection.fromFeatures(listOfNotNull(guess?.let { Feature.fromGeometry(Point.fromLngLat(it.longitude, it.latitude)) }))
    )
}

/**
 * Cadre [bounds] en réservant [paddingPx] (gauche, haut, droite, bas) pour le zoom, mais sans laisser
 * de padding persistant sur la caméra : le centre de la vue (le réticule) reste le centre de la carte.
 */
private fun MapLibreMap.cameraFor(bounds: LatLngBounds, paddingPx: IntArray): CameraPosition? {
    val cam = getCameraForLatLngBounds(bounds, paddingPx) ?: return null
    return CameraPosition.Builder()
        .target(bounds.center)
        .zoom(cam.zoom.coerceAtMost(13.0))
        .bearing(0.0)
        .tilt(0.0)
        .padding(0.0, 0.0, 0.0, 0.0)
        .build()
}

/** Cadre l'élément (avec son cercle s'il est ponctuel) et le point visé. */
fun MapLibreMap.frameAnswer(city: City, guess: LatLng, paddingPx: IntArray) {
    val dLat = if (city.isPoint) city.toleranceKm / 110.57 else 0.0
    val dLon = dLat / cos(Math.toRadians(city.lat))
    val bounds = LatLngBounds.Builder()
        .include(LatLng(city.minLat - dLat, city.minLon - dLon))
        .include(LatLng(city.maxLat + dLat, city.maxLon + dLon))
        .include(guess)
        .build()
    cameraFor(bounds, paddingPx)?.let { animateCamera(CameraUpdateFactory.newCameraPosition(it), 900) }
}

fun MapLibreMap.frameFrance(paddingPx: IntArray, animate: Boolean) {
    val cam = cameraFor(FRANCE_BOUNDS, paddingPx) ?: return
    val update = CameraUpdateFactory.newCameraPosition(cam)
    if (animate) animateCamera(update, 700) else moveCamera(update)
}

/** Coordonnées sous le centre exact de la vue, c'est-à-dire sous le réticule. */
fun MapHandle.centerLatLng(): LatLng =
    map.projection.fromScreenLocation(PointF(view.width / 2f, view.height / 2f))
