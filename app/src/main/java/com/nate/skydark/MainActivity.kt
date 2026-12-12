package com.nate.skydark

import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.Density
import androidx.compose.ui.platform.LocalDensity
import android.graphics.Color as AndroidColor
import androidx.compose.runtime.LaunchedEffect
import androidx.activity.SystemBarStyle
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import android.Manifest
import android.net.http.HttpResponseCache
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationBarItemColors
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import java.io.File

class MainActivity : ComponentActivity() {
    private val vm: WeatherViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Disk cache for map/radar tiles fetched through the radar tab's tile proxy.
        if (HttpResponseCache.getInstalled() == null) {
            runCatching { HttpResponseCache.install(File(cacheDir, "http"), 50L * 1024 * 1024) }
        }
        enableEdgeToEdge()
        setContent {
            SkyTheme(
                vm.themeMode,
                vm.modern,
                phoneColors = vm.matchPhoneColors,
                custom = if (vm.customColorsOn) vm.customColors else emptyMap(),
            ) {
                // UI scale from Settings: grows or shrinks every size and font together.
                val d = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(d.density * vm.uiScale, d.fontScale * vm.uiScale)) {
                    App(vm)
                }
            }
        }
    }
}

private enum class Screen { FORECAST, RADAR, LOCATIONS, SETTINGS, DETAIL }

@Composable
private fun App(vm: WeatherViewModel) {
    var screen by rememberSaveable { mutableStateOf(Screen.FORECAST) }
    var detail by rememberSaveable { mutableStateOf(DetailKind.WIND) }
    // Keeps each screen's scroll position, so coming back from a detail page lands where you left off.
    val saved = rememberSaveableStateHolder()
    val askLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (result.values.any { it }) vm.permissionGranted()
    }
    val requestPermission = {
        askLocation.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION))
    }

    // Refresh whenever the app comes back to the foreground (skipped if the data is under 10 min old).
    LifecycleResumeEffect(Unit) {
        vm.refresh(force = false)
        onPauseOrDispose { }
    }

    BackHandler(enabled = screen != Screen.FORECAST) { screen = Screen.FORECAST }

    // Live weather background on the Forecast and Radar tabs: animated sky behind everything, frosted cards on top.
    val scene = vm.forecast?.takeIf { vm.liveSky && (screen == Screen.FORECAST || screen == Screen.RADAR || screen == Screen.DETAIL) }?.let { sceneFor(it) }
    val pageDark = LocalLook.current.dark
    val activity = LocalContext.current as? ComponentActivity
    LaunchedEffect(scene != null, pageDark, activity) {
        // White status bar icons over the sky; otherwise back to the theme's.
        val dark = scene != null || pageDark
        val style = if (dark) SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        else SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
        activity?.enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
    }
    Box(Modifier.fillMaxSize()) {
    if (scene != null) LiveSkyBackground(scene, Modifier.fillMaxSize())

    Surface(Modifier.fillMaxSize(), color = if (scene != null) Color.Transparent else MaterialTheme.colorScheme.background) {
      LiveSkyColors(scene) {
        Column(Modifier.fillMaxSize().systemBarsPadding()) {
            Box(Modifier.weight(1f)) {
                saved.SaveableStateProvider(if (screen == Screen.DETAIL) "detail-$detail" else screen.name) {
                when (screen) {
                    Screen.FORECAST -> ForecastScreen(
                        vm,
                        onLocations = { screen = Screen.LOCATIONS },
                        onSettings = { screen = Screen.SETTINGS },
                        onRequestPermission = requestPermission,
                        onDetail = { detail = it; screen = Screen.DETAIL },
                    )
                    Screen.DETAIL -> DetailScreen(vm, detail, onBack = { screen = Screen.FORECAST }, onRadar = { screen = Screen.RADAR })
                    Screen.RADAR -> RadarScreen(vm)
                    Screen.LOCATIONS -> LocationsScreen(
                        vm,
                        onBack = { screen = Screen.FORECAST },
                        onRequestPermission = requestPermission,
                    )
                    Screen.SETTINGS -> SettingsScreen(vm, onBack = { screen = Screen.FORECAST })
                }
                }
            }
            if (screen == Screen.FORECAST || screen == Screen.RADAR) {
                BottomBar(screen) { screen = it }
            }
        }
      }
    }
    }
}

@Composable
private fun BottomBar(current: Screen, onSelect: (Screen) -> Unit) {
    val tabs = listOf(
        Triple(Screen.FORECAST, "Forecast", R.drawable.ic_nav_forecast),
        Triple(Screen.RADAR, "Radar", R.drawable.ic_nav_radar),
    )
    LocalFrost.current?.let { frost ->
        // Floating frosted bar over the live weather background.
        val shape = RoundedCornerShape(26.dp)
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 10.dp)
                .height(68.dp)
                .clip(shape)
                .background(frost.card)
                .border(1.dp, frost.border, shape)
                .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            tabs.forEach { (tab, label, icon) ->
                val sel = current == tab
                val tint = if (sel) frost.text else frost.subText
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(18.dp))
                        .background(if (sel) frost.pill else Color.Transparent)
                        .clickable { onSelect(tab) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(painterResource(icon), contentDescription = null, tint = tint)
                    Text(label, fontSize = 12.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium, color = tint)
                }
            }
        }
        return
    }
    if (LocalModern.current) {
        // Floating raised glass bar with the selected tab pressed in.
        val bar = LocalExtraColors.current.bar
        val p = modernPalette.let { if (bar != null) it.copy(glass = bar.copy(alpha = 0.92f)) else it }
        val cs = MaterialTheme.colorScheme
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 10.dp)
                .height(68.dp)
                .neuRaised(p, 26.dp)
                .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            tabs.forEach { (tab, label, icon) ->
                val sel = current == tab
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .then(if (sel) Modifier.neuInset(p, 18.dp) else Modifier)
                        .clip(RoundedCornerShape(18.dp))
                        .clickable { onSelect(tab) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    val onBar = bar?.let { Color(ColorMath.onColorFor(it.toArgb())) }
                    val tint = when {
                        sel -> if (bar != null && onBar != null && ColorMath.contrast(cs.primary.toArgb(), bar.toArgb()) < 3.0) onBar else cs.primary
                        onBar != null -> onBar.copy(alpha = 0.7f)
                        else -> cs.onSurfaceVariant
                    }
                    Icon(painterResource(icon), contentDescription = null, tint = tint)
                    Text(label, fontSize = 12.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium, color = tint)
                }
            }
        }
    } else {
        NavigationBar(
            containerColor = LocalExtraColors.current.bar ?: MaterialTheme.colorScheme.surface,
            tonalElevation = 0.dp,
            windowInsets = WindowInsets(0, 0, 0, 0),
        ) {
            tabs.forEach { (tab, label, icon) ->
                NavigationBarItem(
                    selected = current == tab,
                    onClick = { onSelect(tab) },
                    icon = { Icon(painterResource(icon), contentDescription = null) },
                    label = { Text(label) },
                    colors = barItemColors(),
                )
            }
        }
    }
}

/** On a custom bar color, labels switch to black or white (whichever reads) so they stay legible. */
@Composable
private fun barItemColors(): NavigationBarItemColors {
    val bar = LocalExtraColors.current.bar ?: return NavigationBarItemDefaults.colors()
    val on = Color(ColorMath.onColorFor(bar.toArgb()))
    return NavigationBarItemDefaults.colors(
        selectedTextColor = on,
        unselectedIconColor = on.copy(alpha = 0.7f),
        unselectedTextColor = on.copy(alpha = 0.7f),
    )
}
