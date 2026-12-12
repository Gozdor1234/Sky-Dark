package com.nate.skydark

import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.Image
import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.material3.TextButton
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

@Composable
fun SubBar(title: String, onBack: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
        }
        Text(title, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun PlaceRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
    onDelete: (() -> Unit)? = null,
) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = if (selected) cs.primary else cs.onSurfaceVariant)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 16.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
            if (subtitle.isNotBlank()) Text(subtitle, fontSize = 13.sp, color = cs.onSurfaceVariant)
        }
        if (selected) Icon(Icons.Default.Check, contentDescription = "Selected", tint = cs.primary)
        if (onDelete != null) {
            IconButton(onClick = onDelete) {
                Icon(Icons.Default.Delete, contentDescription = "Remove $title", tint = cs.onSurfaceVariant)
            }
        }
    }
}

@Composable
fun LocationsScreen(vm: WeatherViewModel, onBack: () -> Unit, onRequestPermission: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val keyboard = LocalSoftwareKeyboardController.current
    val ctx = LocalContext.current
    fun runSearch() {
        keyboard?.hide()
        vm.search(query)
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        SubBar("Locations") {
            vm.clearSearch()
            onBack()
        }
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Search for a city") },
                    singleLine = true,
                    trailingIcon = {
                        IconButton(onClick = { runSearch() }) { Icon(Icons.Default.Search, contentDescription = "Search") }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { runSearch() }),
                )
            }
            if (vm.searching) item { LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 8.dp)) }
            vm.searchError?.let { msg ->
                item { Text(msg, modifier = Modifier.padding(8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            items(vm.searchResults, key = { "r" + it.id }) { p ->
                PlaceRow(Icons.Default.Add, p.name, p.region, selected = false, onClick = {
                    vm.addPlace(p)
                    vm.clearSearch()
                    query = ""
                    onBack()
                })
            }
            item {
                Column(Modifier.padding(top = 12.dp, bottom = 4.dp)) { SectionTitle("Your places") }
            }
            item {
                val gps = vm.gpsPlace
                PlaceRow(
                    Icons.Default.LocationOn,
                    "Current Location",
                    gps?.name ?: "Uses your phone's location",
                    selected = vm.selected == GPS,
                    onClick = {
                        vm.select(GPS)
                        if (!Locate.hasPermission(ctx)) onRequestPermission()
                        onBack()
                    },
                )
            }
            items(vm.places, key = { it.id }) { p ->
                Column {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                PlaceRow(
                    Icons.Default.Place,
                    p.name,
                    p.region,
                    selected = vm.selected == p.id,
                    onClick = {
                        vm.select(p.id)
                        onBack()
                    },
                    onDelete = { vm.removePlace(p.id) },
                )
                }
            }
        }
    }
}

@Composable
fun SettingsScreen(vm: WeatherViewModel, onBack: () -> Unit) {
    var key by rememberSaveable { mutableStateOf(vm.apiKey) }
    val uri = LocalUriHandler.current
    val keyboard = LocalSoftwareKeyboardController.current
    val cs = MaterialTheme.colorScheme
    val ctx = LocalContext.current
    var editing by remember { mutableStateOf<ColorSlot?>(null) }

    // What each area looks like right now (theme color, or the custom one), for swatches and checks.
    val extra = LocalExtraColors.current
    val cardColor = extra.cards ?: cs.surface
    val shown: Map<ColorSlot, Color> = mapOf(
        ColorSlot.Background to cs.background,
        ColorSlot.Cards to cardColor,
        ColorSlot.Accent to cs.primary,
        ColorSlot.Text to cs.onSurface,
        ColorSlot.SubText to cs.onSurfaceVariant,
        ColorSlot.Lines to cs.outlineVariant,
        ColorSlot.Bars to (extra.bar ?: cs.surface),
    )
    val issues = if (!vm.customColorsOn) emptyList() else ContrastCheck.issues(
        listOf(
            Triple("Main text on Background", cs.onSurface.toArgb() to cs.background.toArgb(), 4.5),
            Triple("Main text on Cards", cs.onSurface.toArgb() to cardColor.toArgb(), 4.5),
            Triple("Secondary text on Cards", cs.onSurfaceVariant.toArgb() to cardColor.toArgb(), 3.0),
            Triple("Accent on Background", cs.primary.toArgb() to cs.background.toArgb(), 3.0),
        ),
    )

    editing?.let { slot ->
        // key(): a fresh picker (and fresh starting color) for each area.
        key(slot) {
            ColorPickerDialog(
                title = slot.label,
                initial = (shown[slot] ?: Color.Gray).toArgb(),
                isCustom = slot in vm.customColors,
                onApply = { vm.changeCustomColor(slot, it); editing = null },
                onReset = { vm.changeCustomColor(slot, null); editing = null },
                onDismiss = { editing = null },
            )
        }
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        SubBar("Settings", onBack)
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(if (LocalModern.current) 18.dp else 12.dp),
        ) {
            item {
                Panel {
                    SectionTitle("Pirate Weather API key")
                    Text(
                        "Forecasts come from Pirate Weather. Their free plan covers personal use; sign up, " +
                            "subscribe to the free tier, and paste your key here.",
                        fontSize = 14.sp,
                    )
                    Text(
                        "Get a free key",
                        color = cs.primary,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickable { runCatching { uri.openUri(PirateWeather.SIGNUP_URL) } },
                    )
                    OutlinedTextField(
                        value = key,
                        onValueChange = { key = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("API key") },
                        singleLine = true,
                    )
                    Button(
                        onClick = {
                            keyboard?.hide()
                            vm.saveApiKey(key)
                            onBack()
                        },
                        enabled = key.trim() != vm.apiKey && key.isNotBlank(),
                    ) { Text("Save key") }
                }
            }
            item {
                Panel {
                    SectionTitle("Appearance")
                    Text("Theme", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    ChipRow {
                        ThemeMode.entries.forEach { m ->
                            Chip(m.label, vm.themeMode == m) { vm.changeThemeMode(m) }
                        }
                    }
                    Text(
                        "System follows your phone's light/dark setting. AMOLED is dark mode with pure black backgrounds.",
                        fontSize = 13.sp,
                        color = cs.onSurfaceVariant,
                    )
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { vm.changeModern(!vm.modern) }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Modern style", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                            Text("Glass panels with soft raised and pressed-in shadows", fontSize = 13.sp, color = cs.onSurfaceVariant)
                        }
                        Switch(checked = vm.modern, onCheckedChange = { vm.changeModern(it) })
                    }
                    // Applied when the slider is let go, so the screen doesn't resize under your finger.
                    var scale by remember(vm.uiScale) { mutableStateOf(vm.uiScale) }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("App size", fontSize = 15.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                        Text("${(scale * 100).roundToInt()}%", fontSize = 15.sp, color = cs.onSurfaceVariant)
                    }
                    Slider(
                        value = scale,
                        onValueChange = { scale = it },
                        onValueChangeFinished = { vm.changeUiScale(scale) },
                        valueRange = 0.75f..1.25f,
                        steps = 9,
                    )
                    if (vm.uiScale != 1f) {
                        TextButton(onClick = { vm.changeUiScale(1f) }) { Text("Reset to 100%") }
                    }
                    SwitchRow(
                        "Live weather background",
                        "An animated sky behind the forecast that matches the current weather, with frosted cards.",
                        vm.liveSky,
                    ) { vm.changeLiveSky(it) }
                    SwitchRow(
                        "Match my phone's colors",
                        if (supportsPhoneColors) "Uses the color palette from your phone's wallpaper and style settings. Turn off for the app's own colors."
                        else "Matching phone colors needs Android 12 or newer.",
                        vm.matchPhoneColors && supportsPhoneColors,
                        enabled = supportsPhoneColors,
                    ) { vm.changeMatchPhoneColors(it) }
                }
            }
            item {
                Panel {
                    SectionTitle("App icon")
                    Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        AppIcon.entries.forEach { icon ->
                            IconChoice(icon, selected = vm.appIcon == icon) { vm.changeAppIcon(icon) }
                        }
                    }
                    Text(
                        "Your launcher may take a moment to update, and you may need to re-add the icon to your home screen.",
                        fontSize = 13.sp,
                        color = cs.onSurfaceVariant,
                    )
                }
            }
            item {
                Panel {
                    SectionTitle("Custom colors")
                    SwitchRow(
                        "Use custom colors",
                        "Pick your own color for each part of the app. Custom colors sit on top of the theme above; " +
                            "anything left on Default keeps the theme's color. Turning this off keeps your picks for later.",
                        vm.customColorsOn,
                    ) { vm.changeCustomColorsOn(it) }
                    if (vm.customColorsOn) {
                        ColorSlot.entries.forEach { slot ->
                            ColorSlotRow(slot, shown[slot] ?: Color.Gray, isCustom = slot in vm.customColors) { editing = slot }
                        }
                        if (issues.isNotEmpty()) {
                            Text("Hard to read", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = cs.error)
                            issues.forEach { i ->
                                Text(
                                    "${i.message}: contrast ${"%.1f".format(i.ratio)}:1 (aim for at least 4.5:1 for text)",
                                    fontSize = 12.sp,
                                    color = cs.error,
                                )
                            }
                        }
                        if (vm.customColors.isNotEmpty()) {
                            TextButton(onClick = { vm.resetCustomColors() }) { Text("Reset all colors to default") }
                        }
                    }
                }
            }
            item {
                Panel {
                    SectionTitle("Home screen widget")
                    Text("Background", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    ChipRow {
                        listOf("match" to "Match app", "dark" to "Dark", "light" to "Light").forEach { (key, label) ->
                            Chip(label, vm.widgetTone == key) { vm.changeWidgetTone(key) }
                        }
                    }
                    val opacity = vm.effectiveWidgetOpacity(LocalLook.current.dark)
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("Opacity", fontSize = 15.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                        Text("$opacity%", fontSize = 15.sp, color = cs.onSurfaceVariant)
                    }
                    Slider(
                        value = opacity.toFloat(),
                        onValueChange = { vm.changeWidgetOpacity(it.roundToInt(), redraw = false) },
                        onValueChangeFinished = { vm.changeWidgetOpacity(vm.widgetOpacity, redraw = true) },
                        valueRange = 0f..100f,
                        steps = 19,
                    )
                    Text(
                        "Dark is a neutral charcoal like home screen folders; lower the opacity to let your wallpaper show through.",
                        fontSize = 13.sp,
                        color = cs.onSurfaceVariant,
                    )
                }
            }
            item {
                Panel {
                    SectionTitle("Units")
                    Units.entries.forEach { u ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { vm.changeUnits(u) },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = vm.units == u, onClick = { vm.changeUnits(u) })
                            Text(u.label, fontSize = 15.sp)
                        }
                    }
                }
            }
            item {
                Panel {
                    SectionTitle("About")
                    Text("WeatherCast ${appVersion(ctx)}", fontWeight = FontWeight.SemiBold)
                    Text("Built by ChickenMyBobbers. No ads, no accounts, no tracking.", fontSize = 14.sp)
                    Text(
                        "Forecast data: Pirate Weather (built on NOAA and other public weather models). " +
                            "City search: Open-Meteo geocoding, GeoNames data.",
                        fontSize = 13.sp,
                        color = cs.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** Icon preview (background plus artwork, cropped like a launcher would) with its name. */
@Composable
private fun IconChoice(icon: AppIcon, selected: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val bg = when (icon) {
        AppIcon.SKY -> Brush.verticalGradient(listOf(Color(0xFF3E8ED6), Color(0xFF80B8E6)))
        AppIcon.FROST -> SolidColor(Color.Transparent)   // its background is an image, drawn below
        AppIcon.CLASSIC -> SolidColor(colorResource(R.color.icon_bg))
    }
    val fg = when (icon) {
        AppIcon.SKY -> R.drawable.ic_launcher_sky_fg
        AppIcon.FROST -> R.drawable.ic_launcher_frost_fg
        AppIcon.CLASSIC -> R.drawable.ic_launcher_fg
    }
    Column(
        Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            Modifier
                .border(2.dp, if (selected) cs.primary else Color.Transparent, RoundedCornerShape(22.dp))
                .padding(4.dp)
                .size(60.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(bg),
            contentAlignment = Alignment.Center,
        ) {
            // The artwork canvas is 108 units with the visible part in the middle 72, so draw it 1.5x and let the clip crop it.
            if (icon == AppIcon.FROST) {
                Image(painterResource(R.drawable.ic_launcher_frost_bg), contentDescription = null, modifier = Modifier.requiredSize(90.dp))
            }
            Image(painterResource(fg), contentDescription = null, modifier = Modifier.requiredSize(90.dp))
        }
        Text(icon.label, fontSize = 13.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
    }
}

@Composable
private fun SwitchRow(title: String, hint: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
            .clickable(enabled = enabled) { onChange(!checked) }.padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = if (enabled) cs.onSurface else cs.onSurfaceVariant)
            Text(hint, fontSize = 13.sp, color = cs.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}

@Suppress("DEPRECATION")
private fun appVersion(ctx: Context): String =
    runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: ""
