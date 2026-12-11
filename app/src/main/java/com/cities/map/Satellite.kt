package com.cities.map

import android.graphics.PointF
import com.cities.data.City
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
import org.maplibre.geojson.Point
import org.maplibre.geojson.Polygon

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
          "attribution": "© IGN – Géoplateforme"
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

private const val OUTLINE = "#F2F0EA"
private const val FILL = "#F2F0EA"

private const val MASTERED_SOURCE = "mastered"
private const val MASTERED_POINTS = "mastered-points"
/** Points : sable clair, lisible sur la végétation comme sur la mer, sans être vif. */
private const val MASTERED_DOT = "#E6DCC0"

private fun Style.ensureLayers() {
    if (getSource(CITY_SOURCE) != null) return
    // Villes maîtrisées : sous les calques de réponse. Point discret, contour fin à partir du zoom 9.
    addSource(GeoJsonSource(MASTERED_SOURCE))
    addSource(GeoJsonSource(MASTERED_POINTS))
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
    addSource(GeoJsonSource(GUESS_SOURCE))
    addLayer(FillLayer("city-fill", CITY_SOURCE).withProperties(fillColor(FILL), fillOpacity(0.14f)))
    addLayer(LineLayer("city-line", CITY_SOURCE).withProperties(lineColor(OUTLINE), lineWidth(1.6f)))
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

/** Marque les villes maîtrisées (liste vide pour tout effacer). Aucun texte n'est ajouté. */
fun Style.showMastered(cities: List<City>) {
    ensureLayers()
    getSourceAs<GeoJsonSource>(MASTERED_SOURCE)?.setGeoJson(
        FeatureCollection.fromFeatures(cities.flatMap { c -> c.polygons.map { p -> Feature.fromGeometry(Polygon.fromLngLats(p.map(::ring))) } })
    )
    getSourceAs<GeoJsonSource>(MASTERED_POINTS)?.setGeoJson(
        FeatureCollection.fromFeatures(cities.map { Feature.fromGeometry(Point.fromLngLat(it.lon, it.lat)) })
    )
}

/** Montre (ou efface, si [city] est null) le contour de la commune et le point visé. */
fun Style.showAnswer(city: City?, guess: LatLng?) {
    ensureLayers()
    val features = city?.polygons?.map { p -> Feature.fromGeometry(Polygon.fromLngLats(p.map(::ring))) }.orEmpty()
    getSourceAs<GeoJsonSource>(CITY_SOURCE)?.setGeoJson(FeatureCollection.fromFeatures(features))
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

/** Cadre la commune et le point visé. */
fun MapLibreMap.frameAnswer(city: City, guess: LatLng, paddingPx: IntArray) {
    val bounds = LatLngBounds.Builder()
        .include(LatLng(city.minLat, city.minLon))
        .include(LatLng(city.maxLat, city.maxLon))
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
