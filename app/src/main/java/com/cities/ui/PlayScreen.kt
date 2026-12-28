package com.cities.ui

import android.graphics.PointF
import android.view.Gravity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.FilterCenterFocus
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.QuestionMark
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Checkbox
import androidx.compose.material3.RadioButton
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cities.Answer
import com.cities.UiState
import com.cities.map.MAX_ZOOM
import com.cities.map.MIN_ZOOM
import com.cities.map.MapHandle
import com.cities.map.MapLibreView
import com.cities.map.PAN_BOUNDS
import com.cities.map.centerLatLng
import com.cities.map.frameAnswer
import com.cities.map.frameFrance
import com.cities.map.BaseStyle
import com.cities.map.showBackground
import com.cities.map.showAnswer
import com.cities.map.showMastered
import com.cities.data.MapBase
import com.cities.data.MapOverlay
import com.cities.data.MapView
import com.cities.data.Mode
import com.cities.learn.Scheduler
import com.cities.learn.Status
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.Style

@Composable
fun PlayScreen(
    state: UiState,
    onSubmit: (Double, Double) -> Unit,
    onGiveUp: (Double, Double) -> Unit,
    onNext: () -> Unit,
    onStopReview: () -> Unit = {},
    onMapView: (MapView) -> Unit = {},
    /** Pour les tests : remplace la carte MapLibre (code natif, absent hors appareil). */
    mapOverride: (@Composable () -> Unit)? = null,
) {
    var handle by remember { mutableStateOf<MapHandle?>(null) }
    val density = LocalDensity.current
    val context = LocalContext.current
    val base = remember { BaseStyle(context.assets.open("style.json").bufferedReader().use { it.readText() }) }
    fun px(dp: Dp) = with(density) { dp.roundToPx() }
    // Marges (gauche, haut, droite, bas) pour cadrer sans passer sous le bandeau ni les boutons.
    val framePadding = intArrayOf(px(8.dp), px(110.dp), px(8.dp), px(110.dp))
    val answerPadding = intArrayOf(px(80.dp), px(200.dp), px(80.dp), px(200.dp))

    val city = state.current
    val answer = state.answer

    Box(Modifier.fillMaxSize()) {
        if (mapOverride != null) mapOverride() else MapLibreView(
            style = remember { Style.Builder().fromJson(base.json) },
            modifier = Modifier.fillMaxSize(),
        ) { h ->
            h.map.uiSettings.apply {
                isRotateGesturesEnabled = false
                isTiltGesturesEnabled = false
                isCompassEnabled = false
                isLogoEnabled = false
                attributionGravity = Gravity.BOTTOM or Gravity.START
                setAttributionMargins(px(8.dp), 0, 0, px(6.dp))
                setAttributionTintColor(0x668E8C87)
            }
            // Pincement et double tap zooment sur le réticule (centre de la vue), pas entre les doigts.
            fun centerFocal() {
                h.map.uiSettings.focalPoint = PointF(h.view.width / 2f, h.view.height / 2f)
            }
            centerFocal()
            h.view.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> centerFocal() }
            h.map.setMinZoomPreference(MIN_ZOOM)
            h.map.setMaxZoomPreference(MAX_ZOOM)
            h.map.setLatLngBoundsForCameraTarget(PAN_BOUNDS)
            h.map.frameFrance(framePadding, animate = false)
            handle = h
        }

        LaunchedEffect(handle, state.save.mapView, state.loaded) {
            if (state.loaded) handle?.style?.showBackground(state.save.mapView, base.tints)
        }

        // Nouvelle ville : retour sur la France entière. Réponse : contour de la commune.
        LaunchedEffect(handle, city?.code, answer) {
            val h = handle ?: return@LaunchedEffect
            if (answer != null && city != null) {
                val guess = LatLng(answer.lat, answer.lon)
                h.style.showAnswer(city, guess)
                h.map.frameAnswer(city, guess, answerPadding)
            } else {
                h.style.showAnswer(null, null)
                h.map.frameFrance(framePadding, animate = true)
            }
        }

        // Éléments maîtrisés (option), sauf celui demandé (et son homonyme : commune et agglomération
        // de même nom dans le mélange) pour ne pas donner la réponse.
        val mastered = remember(state.cities, state.data.progress, state.save.showMastered, city?.code) {
            if (!state.save.showMastered) emptyList()
            else state.cities.filter { it.name != city?.name && it.code != city?.code && Scheduler.status(state.data.progress[it.code]) == Status.MASTERED }
        }
        LaunchedEffect(handle, mastered) { handle?.style?.showMastered(mastered) }

        AnimatedVisibility(
            visible = answer == null && city != null,
            enter = fadeIn(), exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center),
        ) { Reticle() }

        Banner(state, Modifier.align(Alignment.TopCenter), onStopReview)

        MapPicker(state.save.mapView, onMapView, Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = 14.dp))

        fun target(): LatLng? = handle?.centerLatLng()

        Column(
            Modifier.align(Alignment.CenterEnd).padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (city != null && answer == null) {
                RoundButton(Icons.Rounded.FilterCenterFocus, "Recentrer sur la France", 40.dp) {
                    handle?.map?.frameFrance(framePadding, animate = true)
                }
                RoundButton(Icons.Rounded.QuestionMark, "Je ne sais pas", 40.dp) {
                    target()?.let { onGiveUp(it.latitude, it.longitude) }
                }
                Spacer(Modifier.height(6.dp))
                RoundButton(Icons.Rounded.Check, "Valider", 50.dp, accent = true) {
                    target()?.let { onSubmit(it.latitude, it.longitude) }
                }
            } else if (answer != null) {
                RoundButton(Icons.AutoMirrored.Rounded.ArrowForward, "Suivant", 50.dp, accent = true, onClick = onNext)
            }
        }
    }
}

/** Choix du fond de carte et des calques ; le menu reste ouvert pour en cocher plusieurs. */
@Composable
private fun MapPicker(view: MapView, onChange: (MapView) -> Unit, modifier: Modifier) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        RoundButton(Icons.Rounded.Layers, "Fond de carte", 40.dp) { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = Palette.Surface) {
            MapMenu(view, onChange)
        }
    }
}

@Composable
internal fun MapMenu(view: MapView, onChange: (MapView) -> Unit) {
    MenuTitle("Fond")
    MapBase.entries.forEach { b ->
        MenuRow(b.label, b == view.base, Role.RadioButton, { RadioButton(b == view.base, onClick = null) }) { onChange(view.copy(base = b)) }
    }
    MenuTitle("Afficher par-dessus")
    MapOverlay.entries.forEach { o ->
        val on = o in view.overlays
        MenuRow(o.label, on, Role.Checkbox, { Checkbox(on, onCheckedChange = null) }) { onChange(view.toggle(o)) }
    }
}

@Composable
private fun MenuTitle(text: String) =
    Text(text, color = Palette.Muted, fontSize = 12.sp, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 2.dp))

@Composable
private fun MenuRow(label: String, on: Boolean, role: Role, mark: @Composable () -> Unit, onClick: () -> Unit) {
    Row(
        Modifier.width(230.dp).selectable(on, role = role, onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        mark()
        Spacer(Modifier.width(12.dp))
        Text(label, color = Palette.Text, fontSize = 15.sp)
    }
}

@Composable
private fun Banner(state: UiState, modifier: Modifier, onStopReview: () -> Unit) {
    val city = state.current
    Surface(
        modifier = modifier.statusBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp).fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = Palette.Background.copy(alpha = 0.86f),
    ) {
        Column(
            Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            when {
                !state.loaded -> Text("Chargement…", color = Palette.Muted, fontSize = 15.sp)
                city == null -> {
                    Text("C'est tout pour aujourd'hui", color = Palette.Text, fontSize = 18.sp, fontWeight = FontWeight.Medium)
                    Text(
                        "Tout a déjà été vu aujourd'hui. Revenez demain.",
                        color = Palette.Muted, fontSize = 13.sp, textAlign = TextAlign.Center,
                    )
                }
                else -> {
                    if (state.reviewing) ReviewLine(state, onStopReview)
                    if (state.mode != Mode.COMMUNES) {
                        Text(city.type, color = Palette.Muted, fontSize = 11.sp, letterSpacing = 1.sp)
                    }
                    Text(
                        city.name, color = Palette.Text, fontSize = 24.sp, fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center, lineHeight = 28.sp,
                    )
                    Spacer(Modifier.height(2.dp))
                    val sub = buildString {
                        if (city.kind != null) {
                            // Géographie physique : l'altitude et les départements ne sont donnés qu'après la réponse.
                            if (state.answer != null) {
                                city.altitude?.let { append("${formatInt(it)} m · ") }
                                append(city.departmentName)
                            }
                            return@buildString
                        }
                        append("n° ${city.rank} · ${formatInt(city.population)} hab.")
                        if (city.communeCount > 1) append(" · ${city.communeCount} communes")
                        if (state.answer != null) append(" · ${city.departmentName} (${city.department})")
                    }
                    if (sub.isNotEmpty()) Text(sub, color = Palette.Muted, fontSize = 13.sp, textAlign = TextAlign.Center)
                    state.answer?.let { ResultLine(it) }
                }
            }
        }
    }
}

/** Série « villes ratées » : avancement et lien pour l'arrêter. */
@Composable
private fun ReviewLine(state: UiState, onStop: () -> Unit) {
    val total = state.data.reviewTotal
    val position = (total - state.data.reviewQueue.size).coerceIn(1, total)
    Row(
        Modifier.fillMaxWidth().padding(bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(Palette.Bad))
        Spacer(Modifier.width(7.dp))
        Text("${if (state.mode.feminine) "Villes ratées" else "Éléments ratés"} · $position / $total", color = Palette.Muted, fontSize = 12.sp, modifier = Modifier.weight(1f))
        Text(
            "Arrêter", color = Palette.Accent, fontSize = 12.sp,
            modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable(onClick = onStop).padding(horizontal = 6.dp, vertical = 3.dp),
        )
    }
}

@Composable
private fun ResultLine(answer: Answer) {
    val (color, text) = when {
        // Juste grâce à la marge de tolérance : on indique quand même l'écart.
        answer.correct -> Palette.Good to if (answer.distanceKm > 0) "Trouvé · à ${formatKm(answer.distanceKm)}" else "Trouvé"
        answer.gaveUp -> Palette.Bad to "Passé"
        else -> Palette.Bad to "Manqué · à ${formatKm(answer.distanceKm)}"
    }
    Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(8.dp))
        Text(text, color = color, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}

/** Petit réticule : traits fins clairs, doublés d'une ombre pour rester lisibles sur toute image. */
@Composable
private fun Reticle() {
    Canvas(Modifier.size(44.dp)) {
        val c = Offset(size.width / 2, size.height / 2)
        val arm = size.width / 2
        val gap = 6.dp.toPx()
        fun lines(color: Color, w: Float) {
            drawLine(color, Offset(c.x, c.y - arm), Offset(c.x, c.y - gap), w, StrokeCap.Round)
            drawLine(color, Offset(c.x, c.y + gap), Offset(c.x, c.y + arm), w, StrokeCap.Round)
            drawLine(color, Offset(c.x - arm, c.y), Offset(c.x - gap, c.y), w, StrokeCap.Round)
            drawLine(color, Offset(c.x + gap, c.y), Offset(c.x + arm, c.y), w, StrokeCap.Round)
        }
        val shadow = Color.Black.copy(alpha = 0.55f)
        lines(shadow, 3.5.dp.toPx())
        drawCircle(shadow, 2.2.dp.toPx(), c)
        lines(Color(0xFFF2F0EA), 1.5.dp.toPx())
        drawCircle(Color(0xFFF2F0EA), 1.3.dp.toPx(), c)
        drawCircle(shadow, arm * 0.62f, c, style = Stroke(2.5.dp.toPx()))
        drawCircle(Color(0xFFF2F0EA).copy(alpha = 0.8f), arm * 0.62f, c, style = Stroke(1.dp.toPx()))
    }
}

@Composable
private fun RoundButton(
    icon: ImageVector,
    description: String,
    size: Dp,
    accent: Boolean = false,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (accent) Palette.Accent else Palette.Background.copy(alpha = 0.82f),
        contentColor = if (accent) Palette.OnAccent else Palette.Text,
        modifier = Modifier.size(size),
        shadowElevation = 2.dp,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = description, modifier = Modifier.size(size * 0.46f))
        }
    }
}
