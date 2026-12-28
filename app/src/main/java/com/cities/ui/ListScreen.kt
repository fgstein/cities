package com.cities.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cities.UiState
import com.cities.data.City
import com.cities.data.Kind
import com.cities.data.Mode
import com.cities.learn.CityProgress
import com.cities.learn.Mark

/** Types de lieux : les deux listes de villes, puis les catégories de géographie physique. */
private val TYPES: List<String> = listOf(Mode.COMMUNES.label, Mode.AGGLOS.label) + Kind.entries.map { it.label }

private fun typeOf(c: City): String = c.kind?.label ?: Mode.ofCode(c.code).label

enum class Sort(val label: String) { LAST_SEEN("Dernière vue"), NAME("A → Z") }

/** Les écartés n'apparaissent que sous leur propre filtre. */
enum class Show(val label: String, val keeps: (CityProgress) -> Boolean) {
    ALL("Tous", { !it.excluded }),
    UNKNOWN("Non connus", { !it.excluded && !it.known }),
    KNOWN("Connus", { it.known }),
    ALWAYS("Toujours connus", { it.mark == Mark.ALWAYS }),
    EXCLUDED("Écartés", { it.excluded }),
}

private val NEVER_SEEN = CityProgress()

/** Filtre et trie la liste ; en « dernière vue », les jamais vus suivent, par importance. */
fun placeList(all: List<City>, progress: Map<String, CityProgress>, query: String, type: String?, show: Show, sort: Sort): List<City> {
    val q = normalize(query.trim())
    val kept = all.filter { c ->
        (type == null || typeOf(c) == type) &&
            show.keeps(progress[c.code] ?: NEVER_SEEN) &&
            (q.isEmpty() || normalize(c.name).contains(q))
    }
    return when (sort) {
        Sort.NAME -> kept.map { normalize(it.name) to it }.sortedBy { it.first }.map { it.second }
        Sort.LAST_SEEN -> kept.sortedWith(
            compareByDescending<City> { progress[it.code]?.lastDay ?: Long.MIN_VALUE }.thenByDescending { progress[it.code]?.lastAt ?: 0L },
        )
    }
}

/** Tous les lieux de tous les modes ; l'interrupteur dit s'ils sont connus, le menu pose les marques. */
@Composable
fun ListScreen(state: UiState, onKnown: (String, Boolean) -> Unit, onMark: (String, Mark?) -> Unit) {
    var query by remember { mutableStateOf("") }
    var type by rememberSaveable { mutableStateOf<String?>(null) }
    var show by rememberSaveable { mutableStateOf(Show.ALL) }
    var sort by rememberSaveable { mutableStateOf(Sort.LAST_SEEN) }
    val all = remember(state.datasets) { state.everything }
    val save = state.save
    val progress = remember(save.progress, save.agglo, save.geo) { save.progress + save.agglo.progress + save.geo.progress }
    val list = remember(all, progress, query, type, show, sort) { placeList(all, progress, query, type, show, sort) }
    val scroll = remember(query, type, show, sort) { LazyListState() } // retour en haut à chaque changement

    Column(Modifier.fillMaxSize().background(Palette.Background).statusBarsPadding().padding(top = 16.dp)) {
        Column(Modifier.padding(horizontal = 20.dp)) {
            Text("Liste", color = Palette.Text, fontSize = 26.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = query, onValueChange = { query = it },
                placeholder = { Text("Rechercher un nom", color = Palette.Muted) },
                trailingIcon = if (query.isEmpty()) null else ({
                    IconButton(onClick = { query = "" }) { Icon(Icons.Rounded.Close, "Effacer", tint = Palette.Muted) }
                }),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = fieldColors(),
            )
        }
        Spacer(Modifier.height(10.dp))
        Chips(listOf(null) + TYPES, type, { it ?: "Tous les types" }) { type = it }
        Spacer(Modifier.height(8.dp))
        Chips(Show.entries, show, { it.label }) { show = it }
        Row(Modifier.padding(start = 20.dp, end = 12.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${formatInt(list.size)} lieu${if (list.size > 1) "x" else ""}", color = Palette.Muted, fontSize = 12.sp, modifier = Modifier.weight(1f))
            Sort.entries.forEach { s ->
                Text(
                    s.label, color = if (s == sort) Palette.Accent else Palette.Muted, fontSize = 13.sp,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { sort = s }.padding(horizontal = 8.dp, vertical = 8.dp),
                )
            }
        }
        HorizontalDivider(color = Palette.Line, thickness = 0.5.dp)
        LazyColumn(Modifier.weight(1f), state = scroll) {
            items(list, key = { it.code }) { c ->
                PlaceRow(c, progress[c.code] ?: NEVER_SEEN, state.today, { onKnown(c.code, it) }, { onMark(c.code, it) })
                HorizontalDivider(Modifier.padding(horizontal = 20.dp), color = Palette.Line, thickness = 0.5.dp)
            }
        }
    }
}

@Composable
private fun PlaceRow(c: City, p: CityProgress, today: Long, onKnown: (Boolean) -> Unit, onMark: (Mark?) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        // Une marque l'emporte sur connu / non connu : l'interrupteur est alors bloqué.
        Row(
            Modifier.weight(1f).toggleable(p.known, enabled = p.mark == null, role = Role.Switch, onValueChange = onKnown)
                .padding(start = 20.dp, top = 9.dp, bottom = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(c.name, color = Palette.Text, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${c.type} · ${seenLabel(p, today)} · ${c.departmentName}",
                    color = Palette.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(12.dp))
            val mark = p.mark
            if (mark == null) Switch(checked = p.known, onCheckedChange = null, colors = switchColors())
            else Text(mark.label, color = if (mark == Mark.ALWAYS) Palette.Good else Palette.Bad, fontSize = 13.sp)
        }
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "Marquer ${c.name}", tint = Palette.Muted) }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, containerColor = Palette.SurfaceHigh) {
                Mark.entries.forEach { m ->
                    DropdownMenuItem(
                        text = { Text(m.label, color = Palette.Text, fontSize = 15.sp) },
                        leadingIcon = { Checkbox(p.mark == m, onCheckedChange = null) },
                        onClick = { menu = false; onMark(if (p.mark == m) null else m) },
                    )
                }
            }
        }
    }
}

private fun seenLabel(p: CityProgress, today: Long): String = when {
    p.seen == 0 -> "jamais vu"
    p.lastDay >= today -> "vu aujourd'hui"
    p.lastDay == today - 1 -> "vu hier"
    else -> "vu il y a ${today - p.lastDay} j"
}

/** Pastilles à choix unique, sur une ligne qui défile. */
@Composable
private fun <T> Chips(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { o ->
            val on = o == selected
            Text(
                label(o),
                color = if (on) Palette.Text else Palette.Muted, fontSize = 13.sp, maxLines = 1,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .then(
                        if (on) Modifier.background(Palette.Accent.copy(alpha = 0.28f))
                        else Modifier.border(0.5.dp, Palette.Line, RoundedCornerShape(50))
                    )
                    .clickable { onSelect(o) }
                    .padding(horizontal = 11.dp, vertical = 7.dp),
            )
        }
    }
}

@Composable
internal fun switchColors() = SwitchDefaults.colors(
    checkedThumbColor = Palette.OnAccent, checkedTrackColor = Palette.Accent,
    uncheckedThumbColor = Palette.Muted, uncheckedTrackColor = Palette.SurfaceHigh, uncheckedBorderColor = Palette.Line,
)

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = Palette.Accent, unfocusedBorderColor = Palette.Line,
    focusedTextColor = Palette.Text, unfocusedTextColor = Palette.Text, cursorColor = Palette.Accent,
)
