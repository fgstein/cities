package com.cities

import android.graphics.Color
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cities.data.Kind
import com.cities.data.MapView
import com.cities.data.Mode
import com.cities.learn.Mark
import com.cities.ui.CitiesTheme
import com.cities.ui.ListScreen
import com.cities.ui.Palette
import com.cities.ui.PlayScreen
import com.cities.ui.StatsScreen
import org.maplibre.android.MapLibre

class MainActivity : ComponentActivity() {
    private val viewModel: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MapLibre.getInstance(this)
        // Barres système toujours claires sur fond sombre, quel que soit le thème du téléphone.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        setContent {
            CitiesTheme {
                Surface(Modifier.fillMaxSize(), color = Palette.Background) { App(viewModel) }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshDay()
    }
}

enum class Tab(val label: String, val icon: ImageVector) {
    PLAY("Jouer", Icons.Outlined.Explore), LIST("Liste", Icons.AutoMirrored.Outlined.List), STATS("Stats", Icons.Outlined.BarChart)
}

@Composable
private fun App(vm: AppViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(Tab.PLAY) }
    AppContent(
        state, tab, onTab = { tab = it },
        onSubmit = vm::submit, onGiveUp = vm::giveUp, onNext = vm::next,
        onGoal = vm::setGoal, onReset = vm::resetProgress, onShowMastered = vm::setShowMastered, onMode = vm::setMode,
        onPutBack = { vm.putBack(); tab = Tab.PLAY }, onKnown = vm::setKnown, onMark = vm::setMark,
        onGeoKind = vm::setGeoKind, onMixSource = vm::setMixSource, onMapView = vm::setMapView,
    )
}

@Composable
fun AppContent(
    state: UiState,
    tab: Tab,
    onTab: (Tab) -> Unit,
    onSubmit: (Double, Double) -> Unit,
    onGiveUp: (Double, Double) -> Unit,
    onNext: () -> Unit,
    onGoal: (String) -> Unit,
    onReset: (Set<Mark>) -> Unit,
    onShowMastered: (Boolean) -> Unit = {},
    onMode: (Mode) -> Unit = {},
    onPutBack: () -> Unit = {},
    onKnown: (String, Boolean) -> Unit = { _, _ -> },
    onMark: (String, Mark?) -> Unit = { _, _ -> },
    onGeoKind: (Kind, Boolean) -> Unit = { _, _ -> },
    onMixSource: (Mode, Boolean) -> Unit = { _, _ -> },
    onMapView: (MapView) -> Unit = {},
    mapOverride: (@Composable () -> Unit)? = null,
) {
    val saved = rememberSaveableStateHolder()
    Column(Modifier.fillMaxSize().background(Palette.Background)) {
        // La carte reste composée sous l'onglet Stats : on retrouve la vue telle qu'on l'a laissée.
        Box(Modifier.weight(1f).fillMaxWidth()) {
            PlayScreen(state, onSubmit, onGiveUp, onNext, onPutBack, onMapView, onMark, mapOverride)
            if (tab != Tab.PLAY) BackHandler { onTab(Tab.PLAY) }
            // Le tri et les filtres de la liste sont retrouvés en revenant sur l'onglet.
            if (tab == Tab.LIST) saved.SaveableStateProvider(tab) { ListScreen(state, onKnown, onMark) }
            if (tab == Tab.STATS) {
                StatsScreen(state, onGoal = onGoal, onReset = onReset, onShowMastered = onShowMastered, onMode = onMode,
                    onPutBack = onPutBack, onGeoKind = onGeoKind, onMixSource = onMixSource,
                )
            }
        }
        HorizontalDivider(color = Palette.Line, thickness = 0.5.dp)
        Row(
            Modifier.fillMaxWidth().background(Palette.Background).navigationBarsPadding().height(58.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            Tab.entries.forEach { t ->
                val on = t == tab
                Column(
                    Modifier.weight(1f).clickable { onTab(t) }.padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(t.icon, contentDescription = null, tint = if (on) Palette.Text else Palette.Muted, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.height(2.dp))
                    Text(t.label, color = if (on) Palette.Text else Palette.Muted, fontSize = 11.sp)
                }
            }
        }
    }
}
