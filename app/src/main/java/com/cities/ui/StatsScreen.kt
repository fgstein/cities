package com.cities.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.cities.UiState
import com.cities.data.City
import com.cities.data.Kind
import com.cities.data.Mode
import com.cities.learn.CityProgress
import com.cities.learn.Scheduler
import com.cities.learn.Status

private enum class Filter(val label: String) {
    TO_REVIEW("À réviser"), LEARNING("En cours"), MASTERED("Maîtrisés"), ALL("Vus")
}

@Composable
fun StatsScreen(
    state: UiState,
    onGoal: (String) -> Unit,
    onReset: () -> Unit,
    onShowMastered: (Boolean) -> Unit = {},
    onMode: (Mode) -> Unit = {},
    onReviewMissed: () -> Unit = {},
    onGeoKind: (Kind, Boolean) -> Unit = { _, _ -> },
    onMixSource: (Mode, Boolean) -> Unit = { _, _ -> },
) {
    val progress = state.data.progress
    val statuses = remember(progress, state.cities) { state.cities.associate { it.code to Scheduler.status(progress[it.code]) } }
    val counts = statuses.values.groupingBy { it }.eachCount()
    var filter by rememberSaveable { mutableStateOf(Filter.TO_REVIEW) }
    var pickGoal by rememberSaveable { mutableStateOf(false) }
    var confirmReset by rememberSaveable { mutableStateOf(false) }

    val listed = remember(statuses, filter) {
        state.cities.filter { c ->
            val st = statuses[c.code]
            when (filter) {
                Filter.TO_REVIEW -> st == Status.TO_REVIEW
                Filter.LEARNING -> st == Status.LEARNING
                Filter.MASTERED -> st == Status.MASTERED
                Filter.ALL -> st != Status.NEW
            }
        }
    }

    LazyColumn(
        Modifier.fillMaxSize().background(Palette.Background).statusBarsPadding(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 20.dp, vertical = 16.dp),
    ) {
        item {
            Text("Progression", color = Palette.Text, fontSize = 26.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(12.dp))
            ModeSwitch(state.mode, onMode)
            Spacer(Modifier.height(12.dp))
            if (state.mode == Mode.MIX) {
                ChoiceCard("Sources du mélange", Mode.sources, { it.label }, { it in state.save.mixSources }, onMixSource)
                Spacer(Modifier.height(12.dp))
            }
            if (state.mode == Mode.GEO || (state.mode == Mode.MIX && Mode.GEO in state.save.mixSources)) {
                ChoiceCard("Catégories de géographie physique", Kind.entries, { it.label }, { it !in state.save.geoHidden }, onGeoKind)
                Spacer(Modifier.height(12.dp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Tile(if (state.mode.feminine) "Maîtrisées" else "Maîtrisés", counts[Status.MASTERED] ?: 0, Palette.Good, Modifier.weight(1f))
                Tile("En cours", counts[Status.LEARNING] ?: 0, Palette.Warm, Modifier.weight(1f))
                Tile("À réviser", counts[Status.TO_REVIEW] ?: 0, Palette.Bad, Modifier.weight(1f))
            }
            ReviewMissedButton(state, counts[Status.TO_REVIEW] ?: 0, onReviewMissed)
            Spacer(Modifier.height(10.dp))
            TodayCard(state)
            Spacer(Modifier.height(10.dp))
            GoalCard(state, statuses, onChange = { pickGoal = true })
            Spacer(Modifier.height(10.dp))
            OptionsCard(state.save.showMastered, onShowMastered)
            Spacer(Modifier.height(22.dp))
            FilterRow(filter, counts) { filter = it }
            Spacer(Modifier.height(6.dp))
        }
        if (listed.isEmpty()) {
            item {
                Text(
                    "Rien ici pour l'instant.",
                    color = Palette.Muted, fontSize = 14.sp, modifier = Modifier.padding(vertical = 20.dp),
                )
            }
        }
        items(listed, key = { it.code }) { c ->
            CityRow(c, progress[c.code], state.today, showType = state.mode == Mode.MIX)
            HorizontalDivider(color = Palette.Line, thickness = 0.5.dp)
        }
        item {
            Spacer(Modifier.height(28.dp))
            if (state.mode == Mode.MIX) {
                Text("La progression du mélange est celle des modes cochés.", color = Palette.Muted, fontSize = 12.sp)
            } else TextButton(onClick = { confirmReset = true }) {
                Text("Réinitialiser la progression", color = Palette.Muted, fontSize = 13.sp)
            }
            Spacer(Modifier.height(12.dp))
        }
    }

    if (pickGoal && state.mode == Mode.GEO) {
        LevelPicker(state, onPick = { onGoal("N$it"); pickGoal = false }, onDismiss = { pickGoal = false })
    } else if (pickGoal && state.mode != Mode.MIX) {
        GoalPicker(state, onPick = { onGoal(it); pickGoal = false }, onDismiss = { pickGoal = false })
    }
    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            containerColor = Palette.Surface,
            title = { Text("Tout effacer ?", color = Palette.Text) },
            text = {
                Text(
                    "La progression du mode « ${state.mode.label} » sera perdue. Les autres modes ne sont pas touchés.",
                    color = Palette.Muted,
                )
            },
            confirmButton = {
                TextButton(onClick = { confirmReset = false; onReset() }) { Text("Effacer", color = Palette.Bad) }
            },
            dismissButton = {
                TextButton(onClick = { confirmReset = false }) { Text("Annuler", color = Palette.Text) }
            },
        )
    }
}

@Composable
private fun Card(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), color = Palette.Surface) {
        Box(Modifier.padding(16.dp)) { content() }
    }
}

@Composable
private fun Tile(label: String, value: Int, color: Color, modifier: Modifier) {
    Surface(modifier, shape = RoundedCornerShape(14.dp), color = Palette.Surface) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Text(formatInt(value), color = Palette.Text, fontSize = 24.sp, fontWeight = FontWeight.Medium)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(6.dp).clip(CircleShape).background(color))
                Spacer(Modifier.width(6.dp))
                Text(label, color = Palette.Muted, fontSize = 12.sp, maxLines = 1)
            }
        }
    }
}

@Composable
private fun TodayCard(state: UiState) {
    val day = state.data.days[state.today]
    val answered = day?.answered ?: 0
    val correct = day?.correct ?: 0
    val progress = state.data.progress.filterKeys { it in state.byCode } // sans les catégories décochées
    val due = Scheduler.dueCount(progress, state.today)
    val seen = progress.values.count { it.seen > 0 }
    Card {
        Column {
            Text("Aujourd'hui", color = Palette.Muted, fontSize = 12.sp)
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth()) {
                Metric("Réponses", formatInt(answered), Modifier.weight(1f))
                Metric("Justes", if (answered == 0) "–" else "${correct * 100 / answered} %", Modifier.weight(1f))
                Metric("Révisions dues", formatInt(due), Modifier.weight(1f))
            }
            Spacer(Modifier.height(10.dp))
            Text(
                "${formatInt(seen)} ${state.mode.unit} ${if (state.mode.feminine) "vues" else "vus"} sur ${formatInt(state.cities.size)}",
                color = Palette.Muted, fontSize = 12.sp,
            )
        }
    }
}

@Composable
private fun Metric(label: String, value: String, modifier: Modifier) {
    Column(modifier) {
        Text(value, color = Palette.Text, fontSize = 18.sp, fontWeight = FontWeight.Medium)
        Text(label, color = Palette.Muted, fontSize = 12.sp)
    }
}

@Composable
private fun GoalCard(state: UiState, statuses: Map<String, Status>, onChange: () -> Unit) {
    val scope = remember(state.cities, state.save) { state.goalScope() }
    if (scope.isEmpty()) return
    val title = when (state.mode) {
        Mode.MIX -> "Objectifs réunis des sources"
        Mode.GEO -> LEVELS[state.goalLevel - 1]
        else -> state.goal?.let { "Jusqu'à ${it.name} (n° ${it.rank})" }.orEmpty()
    }
    val mastered = scope.count { statuses[it.code] == Status.MASTERED }
    val seen = scope.count { statuses[it.code] != Status.NEW }
    val pct = if (scope.isEmpty()) 0 else mastered * 100 / scope.size
    val reached = mastered == scope.size
    Card {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Objectif", color = Palette.Muted, fontSize = 12.sp)
                    Text(
                        title,
                        color = Palette.Text, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                Text("$pct %", color = Palette.Text, fontSize = 30.sp, fontWeight = FontWeight.Medium)
            }
            Spacer(Modifier.height(12.dp))
            Bar(mastered.toFloat() / scope.size, seen.toFloat() / scope.size)
            Spacer(Modifier.height(8.dp))
            Text(
                "${formatInt(mastered)} ${if (state.mode.feminine) "maîtrisées" else "maîtrisés"} · " +
                    "${formatInt(seen)} ${if (state.mode.feminine) "vues" else "vus"} · ${formatInt(scope.size)} ${state.mode.unit}",
                color = Palette.Muted, fontSize = 12.sp,
            )
            Spacer(Modifier.height(4.dp))
            if (reached) {
                Text("Objectif atteint.", color = Palette.Good, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
                if (state.mode != Mode.MIX) Surface(
                    onClick = onChange, shape = RoundedCornerShape(10.dp), color = Palette.Accent,
                    modifier = Modifier.padding(top = 10.dp),
                ) {
                    Text(
                        "Choisir un nouvel objectif", color = Palette.OnAccent, fontSize = 14.sp,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                    )
                }
            } else if (state.mode != Mode.MIX) {
                TextButton(onClick = onChange, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
                    Text("Changer d'objectif", color = Palette.Accent, fontSize = 13.sp)
                }
            }
        }
    }
}

/** Relance toutes les villes ratées (même vues aujourd'hui) ; les villes réussies ne reviennent pas. */
@Composable
private fun ReviewMissedButton(state: UiState, missed: Int, onClick: () -> Unit) {
    if (missed == 0 && !state.reviewing) return
    Spacer(Modifier.height(8.dp))
    val label = if (state.reviewing) {
        val left = state.data.reviewQueue.size
        "Série de révision en cours · ${if (left == 0) "dernière" else "$left restante${if (left > 1) "s" else ""}"}"
    } else {
        "Revoir les $missed ${if (missed > 1) state.mode.unit else state.mode.unit.removeSuffix("s")} " +
            "raté${if (state.mode.feminine) "e" else ""}${if (missed > 1) "s" else ""}"
    }
    Surface(
        onClick = onClick,
        enabled = !state.reviewing,
        shape = RoundedCornerShape(12.dp),
        color = Palette.Surface,
        modifier = Modifier.fillMaxWidth().border(0.5.dp, Palette.Bad.copy(alpha = 0.5f), RoundedCornerShape(12.dp)),
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = if (state.reviewing) Palette.Muted else Palette.Text, fontSize = 14.sp, modifier = Modifier.weight(1f))
            if (!state.reviewing) Text("→", color = Palette.Bad, fontSize = 16.sp)
        }
    }
}

/** Noms des niveaux d'objectif en géographie physique. */
private val LEVELS = listOf("Grands noms", "Grands noms et intermédiaires", "Tous les éléments")

/** Cases à cocher présentées en pastilles ; la dernière cochée ne peut pas être décochée. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> ChoiceCard(title: String, options: List<T>, label: (T) -> String, checked: (T) -> Boolean, onChange: (T, Boolean) -> Unit) {
    Card {
        Column {
            Text(title, color = Palette.Muted, fontSize = 12.sp)
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                options.forEach { o ->
                    val on = checked(o)
                    Text(
                        (if (on) "✓ " else "") + label(o),
                        color = if (on) Palette.Text else Palette.Muted, fontSize = 13.sp, maxLines = 1,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .then(
                                if (on) Modifier.background(Palette.Accent.copy(alpha = 0.28f))
                                else Modifier.border(0.5.dp, Palette.Line, RoundedCornerShape(50))
                            )
                            .toggleable(value = on, role = Role.Checkbox) { onChange(o, it) }
                            .padding(horizontal = 11.dp, vertical = 7.dp),
                    )
                }
            }
        }
    }
}

/** Choix de l'objectif en géographie physique : un niveau d'importance. */
@Composable
private fun LevelPicker(state: UiState, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Palette.Surface,
        title = { Text("Nouvel objectif", color = Palette.Text) },
        text = {
            Column {
                LEVELS.forEachIndexed { i, name ->
                    val n = state.cities.count { it.level <= i + 1 }
                    Text(
                        "$name ($n)",
                        color = if (state.goalLevel == i + 1) Palette.Accent else Palette.Text, fontSize = 15.sp,
                        modifier = Modifier.fillMaxWidth().clickable { onPick(i + 1) }.padding(vertical = 11.dp),
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Fermer", color = Palette.Text) } },
    )
}

/** Sélecteur de mode, deux par ligne. */
@Composable
private fun ModeSwitch(mode: Mode, onMode: (Mode) -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Palette.Surface).padding(3.dp),
    ) {
        Mode.entries.chunked(2).forEach { row ->
            Row {
                row.forEach { m ->
                    val on = m == mode
                    Box(
                        Modifier.weight(1f).clip(RoundedCornerShape(9.dp))
                            .then(if (on) Modifier.background(Palette.SurfaceHigh) else Modifier)
                            .clickable { onMode(m) }
                            .padding(vertical = 9.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(m.label, color = if (on) Palette.Text else Palette.Muted, fontSize = 14.sp, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun OptionsCard(showMastered: Boolean, onShowMastered: (Boolean) -> Unit) {
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Repères maîtrisés sur la carte", color = Palette.Text, fontSize = 15.sp)
                Text("Marques discrètes, sans nom, pour s'orienter", color = Palette.Muted, fontSize = 12.sp)
            }
            Switch(
                checked = showMastered,
                onCheckedChange = onShowMastered,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Palette.OnAccent, checkedTrackColor = Palette.Accent,
                    uncheckedThumbColor = Palette.Muted, uncheckedTrackColor = Palette.SurfaceHigh,
                    uncheckedBorderColor = Palette.Line,
                ),
            )
        }
    }
}

/** Barre de progression fine : maîtrisées (plein) devant vues (atténué). */
@Composable
private fun Bar(main: Float, secondary: Float) {
    Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(Palette.SurfaceHigh)) {
        Box(Modifier.fillMaxWidth(secondary.coerceIn(0f, 1f)).fillMaxHeight().background(Palette.Accent.copy(alpha = 0.25f)))
        Box(Modifier.fillMaxWidth(main.coerceIn(0f, 1f)).fillMaxHeight().background(Palette.Accent))
    }
}

@Composable
private fun FilterRow(selected: Filter, counts: Map<Status, Int>, onSelect: (Filter) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Filter.entries.forEach { f ->
            val on = f == selected
            Text(
                f.label,
                color = if (on) Palette.Text else Palette.Muted,
                fontSize = 13.sp,
                maxLines = 1,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .then(
                        if (on) Modifier.background(Palette.SurfaceHigh)
                        else Modifier.border(0.5.dp, Palette.Line, RoundedCornerShape(50))
                    )
                    .clickable { onSelect(f) }
                    .padding(horizontal = 11.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun CityRow(c: City, p: CityProgress?, today: Long, showType: Boolean) {
    Row(Modifier.fillMaxWidth().padding(vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("${c.rank}", color = Palette.Muted, fontSize = 13.sp, modifier = Modifier.width(40.dp))
        Column(Modifier.weight(1f)) {
            Text(c.name, color = Palette.Text, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                when {
                    c.kind != null -> "${c.type} · ${c.departmentName}"
                    showType -> "${c.type} · ${c.departmentName} (${c.department})"
                    else -> "${c.departmentName} (${c.department})"
                },
                color = Palette.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        if (p != null) {
            Column(horizontalAlignment = Alignment.End) {
                Row {
                    Text("${p.correct}", color = Palette.Good, fontSize = 13.sp)
                    Text(" / ", color = Palette.Muted, fontSize = 13.sp)
                    Text("${p.wrong}", color = Palette.Bad, fontSize = 13.sp)
                }
                Text(dueLabel(p, today), color = Palette.Muted, fontSize = 11.sp)
            }
        }
    }
}

private fun dueLabel(p: CityProgress, today: Long): String {
    val d = p.dueDay - today
    return when {
        p.lastDay == today && d <= 1 -> "demain"
        d <= 0 -> "à revoir"
        d == 1L -> "demain"
        else -> "dans $d j"
    }
}

@Composable
private fun GoalPicker(state: UiState, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    var query by remember { mutableStateOf("") }
    val q = normalize(query.trim())
    val list = remember(q) { if (q.isEmpty()) state.cities else state.cities.filter { normalize(it.name).contains(q) } }
    val goalRank = state.goal?.rank ?: 1
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (goalRank - 3).coerceAtLeast(0))
    LaunchedEffect(q) { if (q.isNotEmpty()) listState.scrollToItem(0) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            Modifier.fillMaxWidth(0.92f).fillMaxHeight(0.8f),
            shape = RoundedCornerShape(18.dp), color = Palette.Surface,
        ) {
            Column(Modifier.padding(16.dp)) {
                Text("Nouvel objectif", color = Palette.Text, fontSize = 18.sp, fontWeight = FontWeight.Medium)
                Text(
                    "Les villes jusqu'à celle-ci (incluse) comptent pour l'objectif.",
                    color = Palette.Muted, fontSize = 12.sp,
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = query, onValueChange = { query = it },
                    placeholder = { Text("Rechercher une ville", color = Palette.Muted) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Palette.Accent, unfocusedBorderColor = Palette.Line,
                        focusedTextColor = Palette.Text, unfocusedTextColor = Palette.Text, cursorColor = Palette.Accent,
                    ),
                )
                Spacer(Modifier.height(6.dp))
                LazyColumn(Modifier.weight(1f), state = listState) {
                    items(list, key = { it.code }) { c ->
                        val current = c.code == state.data.goalCode
                        Row(
                            Modifier.fillMaxWidth().clickable { onPick(c.code) }.padding(vertical = 10.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("${c.rank}", color = Palette.Muted, fontSize = 13.sp, modifier = Modifier.width(40.dp))
                            Text(
                                c.name, color = if (current) Palette.Accent else Palette.Text, fontSize = 15.sp,
                                modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                            Text("(${c.department})", color = Palette.Muted, fontSize = 12.sp)
                        }
                    }
                }
                TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) {
                    Text("Fermer", color = Palette.Text)
                }
            }
        }
    }
}
