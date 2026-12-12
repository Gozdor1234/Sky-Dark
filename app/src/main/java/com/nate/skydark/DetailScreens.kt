package com.nate.skydark

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.roundToInt

/** The detail pages opened from the "Right now" items and the sunrise/sunset card. */
enum class DetailKind(val title: String) {
    WIND("Wind"),
    HUMIDITY("Humidity"),
    UV("UV Index"),
    VISIBILITY("Visibility"),
    PRESSURE("Pressure"),
    CLOUD("Cloud Cover"),
    SUN("Sunrise & Sunset"),
    STORM("Nearest Storm"),
}

private val WindBlue = Color(0xFF7CC4F8)
private val HumidCyan = Color(0xFF4FC3F7)
private val PressureViolet = Color(0xFFA9A6F5)
private val CloudGray = Color(0xFFB0BCCB)
private val VisBlue = Color(0xFF64B5F6)

@Composable
fun DetailScreen(vm: WeatherViewModel, kind: DetailKind, onBack: () -> Unit, onRadar: () -> Unit) {
    val f = vm.forecast
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 12.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)),
            ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
            Spacer(Modifier.width(14.dp))
            Column {
                Text(kind.title, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text(vm.placeName, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (f == null) {
            Text("The forecast hasn't loaded yet.", Modifier.padding(24.dp))
            return@Column
        }
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (kind) {
                DetailKind.WIND -> windPage(f)
                DetailKind.HUMIDITY -> humidityPage(f)
                DetailKind.UV -> uvPage(f)
                DetailKind.VISIBILITY -> visibilityPage(f)
                DetailKind.PRESSURE -> pressurePage(f)
                DetailKind.CLOUD -> cloudPage(f)
                DetailKind.SUN -> sunPage(f)
                DetailKind.STORM -> stormPage(f, onRadar)
            }
            item { SourceCard(f, kind) }
        }
    }
}

// ---- Data helpers --------------------------------------------------------------------------

/** Next 24 hours, with the first entry swapped for the current conditions (same as the home page). */
private fun Forecast.next24(): List<Hour> =
    upcoming(24).let { if (it.isEmpty()) it else listOf(current.copy(time = it[0].time)) + it.drop(1) }

/** The hourly forecast entries that fall on day [i]. */
private fun Forecast.dayHours(i: Int): List<Hour> {
    val start = daily[i].time
    val end = daily.getOrNull(i + 1)?.time ?: (start + 86_400)
    return hourly.filter { it.time in start until end }
}

private fun dayName(f: Forecast, i: Int): String = when (i) {
    0 -> "Today"
    1 -> "Tomorrow"
    else -> dowLabel(f.daily[i].time, f.zone)
}

private fun List<Double>.okMax() = filter { !it.isNaN() }.maxOrNull()
private fun List<Double>.okMin() = filter { !it.isNaN() }.minOrNull()
private fun Double.r() = if (isNaN()) "--" else roundToInt().toString()

private fun mph(speed: Double, u: Units) = if (u.windUnit == "km/h") speed / 1.609344 else speed
private fun miles(dist: Double, u: Units) = if (u.distUnit == "km") dist / 1.609344 else dist

// ---- Shared pieces -------------------------------------------------------------------------

@Composable
private fun Hero(value: String, unit: String, chip: String?, chipColor: Color, caption: String?, extra: @Composable () -> Unit = {}) {
    Panel {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            extra()
            Row(verticalAlignment = Alignment.Bottom) {
                Text(value, fontSize = 56.sp, fontWeight = FontWeight.Bold, fontFamily = TempFont)
                if (unit.isNotEmpty()) {
                    Spacer(Modifier.width(4.dp))
                    Text(unit, fontSize = 18.sp, modifier = Modifier.padding(bottom = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (chip != null) {
                Spacer(Modifier.height(6.dp))
                Text(
                    chip,
                    Modifier.clip(CircleShape).background(chipColor.copy(alpha = 0.25f)).padding(horizontal = 16.dp, vertical = 6.dp),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            if (caption != null) {
                Spacer(Modifier.height(10.dp))
                Text(caption, fontSize = 15.sp, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Sideways-scrolling vertical bars, one per hour. */
@Composable
private fun HourBars(
    hours: List<Hour>,
    zone: ZoneId,
    frac: (Hour) -> Float,
    color: (Hour) -> Color,
    label: (Hour) -> String,
    below: (@Composable (Hour) -> Unit)? = null,
) {
    val track = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)
    LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        itemsIndexed(hours) { i, h ->
            Column(Modifier.width(52.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(if (i == 0) "Now" else hourLabel(h.time, zone), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                Box(Modifier.width(12.dp).height(96.dp).clip(CircleShape).background(track)) {
                    val v = frac(h)
                    if (!v.isNaN()) {
                        Box(
                            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                                .fillMaxHeight(v.coerceIn(0.08f, 1f)).clip(CircleShape).background(color(h)),
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(label(h), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                below?.invoke(h)
            }
        }
    }
}

/** One row of a 7-day list: day name, optional middle content, a range bar, and value text. */
@Composable
private fun DayRow(
    name: String,
    from: Float,
    to: Float,
    color: Color,
    value: String,
    sub: String? = null,
    middle: (@Composable () -> Unit)? = null,
) {
    val track = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(name, Modifier.width(88.dp), fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        if (middle != null) {
            Box(Modifier.width(64.dp)) { middle() }
        }
        Canvas(Modifier.weight(1f).height(8.dp)) {
            drawRoundRect(track, cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2))
            fun clean(v: Float) = if (v.isNaN()) 0f else v.coerceIn(0f, 1f)
            val a = clean(from) * size.width
            val b = maxOf(clean(to) * size.width, a + size.height)
            drawRoundRect(
                color,
                topLeft = Offset(a, 0f),
                size = Size(b - a, size.height),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2),
            )
        }
        Column(Modifier.width(86.dp), horizontalAlignment = Alignment.End) {
            Text(value, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            if (sub != null) Text(sub, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

@Composable
private fun InfoRows(rows: List<Pair<String, String>>) {
    rows.forEach { (title, body) ->
        Column(Modifier.padding(vertical = 4.dp)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(body, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Arrow pointing the way the wind is blowing (bearing is where it comes from). */
@Composable
private fun WindArrow(bearing: Double, color: Color, size: Int = 18) {
    if (bearing.isNaN()) return
    Canvas(Modifier.size(size.dp).rotate((bearing + 180).toFloat())) {
        val w = this.size.width
        val stroke = w * 0.11f
        drawLine(color, Offset(w / 2, w * 0.88f), Offset(w / 2, w * 0.14f), stroke, StrokeCap.Round)
        val head = Path().apply {
            moveTo(w * 0.24f, w * 0.38f)
            lineTo(w / 2, w * 0.1f)
            lineTo(w * 0.76f, w * 0.38f)
        }
        drawPath(head, color, style = Stroke(stroke, cap = StrokeCap.Round))
    }
}

@Composable
private fun SourceCard(f: Forecast, kind: DetailKind) {
    Panel {
        SectionTitle("Data source")
        val note = when (kind) {
            DetailKind.SUN -> "Sunrise and sunset times come from the Pirate Weather daily forecast."
            DetailKind.STORM -> "Distance and direction come from Pirate Weather's current conditions."
            else -> "Current and hourly values come from the Pirate Weather forecast. Daily ranges are worked out from its hourly forecast."
        }
        Text(note, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("Updated ${clockLabel(f.fetchedAt / 1000, f.zone)}", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ---- Wind ----------------------------------------------------------------------------------

private data class Beaufort(val force: Int, val name: String, val effect: String)

/** Beaufort force from a speed in mph, with the usual description of its effects on land. */
private fun beaufort(speedMph: Double): Beaufort {
    val tops = listOf(1, 4, 8, 13, 19, 25, 32, 39, 47, 55, 64, 73)
    val force = tops.indexOfFirst { speedMph < it }.let { if (it == -1) 12 else it }
    val names = listOf(
        "Calm", "Light air", "Light breeze", "Gentle breeze", "Moderate breeze", "Fresh breeze", "Strong breeze",
        "Near gale", "Gale", "Strong gale", "Storm", "Violent storm", "Hurricane force",
    )
    val effects = listOf(
        "Smoke rises straight up.",
        "Smoke drifts with the wind; wind vanes don't move.",
        "Wind felt on the face; leaves rustle; wind vanes begin to move.",
        "Leaves and small twigs in constant motion; light flags extend.",
        "Dust, loose paper and small branches move.",
        "Small trees in leaf begin to sway.",
        "Large branches move; umbrellas are hard to use.",
        "Whole trees move; walking into the wind is difficult.",
        "Twigs break off trees; walking is generally impeded.",
        "Slight structural damage.",
        "Trees uprooted; considerable structural damage.",
        "Widespread damage.",
        "Severe, widespread damage.",
    )
    return Beaufort(force, names[force], effects[force])
}

private fun LazyListScope.windPage(f: Forecast) {
    val c = f.current
    val u = f.units
    val hours = f.next24()
    item {
        val b = beaufort(mph(c.wind, u))
        Hero(
            value = c.wind.r(),
            unit = u.windUnit,
            chip = b.name,
            chipColor = WindBlue,
            caption = buildString {
                if (!c.bearing.isNaN()) append("From the ${compass(c.bearing)}")
                if (!c.gust.isNaN()) append(if (isEmpty()) "Gusts to ${c.gust.r()} ${u.windUnit}" else " · gusts to ${c.gust.r()} ${u.windUnit}")
            }.ifEmpty { null },
            extra = { WindArrow(c.bearing, WindBlue, 36) },
        )
    }
    item {
        Panel {
            SectionTitle("Next 24 hours")
            val top = (hours.map { it.wind } + hours.map { it.gust }).okMax()?.coerceAtLeast(10.0) ?: 10.0
            val peak = hours.filter { !it.gust.isNaN() }.maxByOrNull { it.gust }
            if (peak != null) {
                Text(
                    "Strongest gust ${peak.gust.r()} ${u.windUnit} around ${hourLabel(peak.time, f.zone)}",
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            HourBars(
                hours, f.zone,
                frac = { (it.wind / top).toFloat() },
                color = { WindBlue },
                label = { it.wind.r() },
                below = { Box(Modifier.padding(top = 4.dp)) { WindArrow(it.bearing, MaterialTheme.colorScheme.onSurfaceVariant) } },
            )
        }
    }
    item {
        Panel {
            SectionTitle("7-day wind")
            val days = f.daily.indices.map { it to f.dayHours(it) }.filter { it.second.isNotEmpty() }
            val top = days.flatMap { (_, h) -> h.map { it.gust } + h.map { it.wind } }.okMax()?.coerceAtLeast(10.0) ?: 10.0
            days.forEach { (i, h) ->
                val lo = h.map { it.wind }.okMin() ?: Double.NaN
                val hi = h.map { it.wind }.okMax() ?: Double.NaN
                val gust = h.map { it.gust }.okMax()
                val strongest = h.filter { !it.wind.isNaN() }.maxByOrNull { it.wind }
                DayRow(
                    dayName(f, i),
                    (lo / top).toFloat(), (hi / top).toFloat(), WindBlue,
                    value = "${lo.r()}–${hi.r()}",
                    sub = gust?.let { "gusts ${it.r()}" },
                    middle = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            WindArrow(strongest?.bearing ?: Double.NaN, MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.width(4.dp))
                            Text(strongest?.let { compass(it.bearing) } ?: "", fontSize = 13.sp)
                        }
                    },
                )
            }
        }
    }
    item {
        Panel {
            val b = beaufort(mph(c.wind, u))
            SectionTitle("Beaufort scale")
            Text("Force ${b.force} of 12 · ${b.name}", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            DayBarOnly(b.force / 12f, WindBlue)
            Text(b.effect, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun DayBarOnly(frac: Float, color: Color) {
    val track = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)
    Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(track)) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(frac.coerceIn(0.03f, 1f)).clip(CircleShape).background(color))
    }
}

// ---- Humidity ------------------------------------------------------------------------------

/** How humid it feels, judged by dew point (°F). */
private fun dewFeel(dewF: Double): String = when {
    dewF.isNaN() -> "--"
    dewF < 40 -> "Dry"
    dewF < 55 -> "Comfortable"
    dewF < 65 -> "Humid"
    else -> "Muggy"
}

private fun LazyListScope.humidityPage(f: Forecast) {
    val c = f.current
    val u = f.units
    val hours = f.next24()
    item {
        Hero(
            value = if (c.humidity.isNaN()) "--" else (c.humidity * 100).roundToInt().toString(),
            unit = "%",
            chip = dewFeel(toFahrenheit(c.dewPoint, u)),
            chipColor = HumidCyan,
            caption = "Dew point ${deg(c.dewPoint)}",
        )
    }
    item {
        Panel {
            SectionTitle("Next 24 hours")
            HourBars(hours, f.zone, frac = { it.humidity.toFloat() }, color = { HumidCyan }, label = { pct(it.humidity) })
        }
    }
    item {
        Panel {
            SectionTitle("7-day humidity")
            f.daily.indices.forEach { i ->
                val d = f.daily[i]
                val dews = f.dayHours(i).map { it.dewPoint }
                val lo = dews.okMin()
                val hi = dews.okMax()
                DayRow(
                    dayName(f, i), 0f, d.humidity.toFloat(), HumidCyan,
                    value = pct(d.humidity),
                    sub = if (lo != null && hi != null) "dew ${deg(lo)}–${deg(hi)}" else null,
                )
            }
        }
    }
    item {
        Panel {
            SectionTitle("About humidity")
            InfoRows(
                listOf(
                    "Relative humidity" to "How much moisture the air holds compared with the most it could hold at that temperature.",
                    "Dew point" to "The temperature the air would have to cool to for dew to form. It's a better guide to how humid it feels: the higher it is, the muggier.",
                ),
            )
        }
    }
}

// ---- UV ------------------------------------------------------------------------------------

private data class UvBand(val name: String, val color: Color, val advice: String)

/** UV index categories, colored the way UV index charts usually are. */
private fun uvBand(uv: Double): UvBand = when {
    uv.isNaN() || uv < 3 -> UvBand("Low", Color(0xFF4CD18A), "Little protection needed. Wear sunglasses on bright days.")
    uv < 6 -> UvBand("Moderate", Color(0xFFF2D04B), "Stay in the shade near midday. Wear sunscreen, a hat and sunglasses.")
    uv < 8 -> UvBand("High", Color(0xFFF59B42), "Cut back time in the sun from late morning to mid-afternoon. Sunscreen, hat, sunglasses and shade.")
    uv < 11 -> UvBand("Very high", Color(0xFFE5534B), "Extra protection needed: unprotected skin burns quickly. Avoid midday sun where you can.")
    else -> UvBand("Extreme", Color(0xFFA66BD8), "Take every precaution. Unprotected skin can burn in minutes; avoid midday sun.")
}

private fun LazyListScope.uvPage(f: Forecast) {
    val c = f.current
    val hours = f.next24()
    item {
        val b = uvBand(c.uv)
        val today = f.daily.firstOrNull()
        Hero(
            value = c.uv.r(),
            unit = "",
            chip = b.name,
            chipColor = b.color,
            caption = today?.let { if (it.uv.isNaN()) null else "Today's peak: UV ${it.uv.r()} (${uvBand(it.uv).name.lowercase()})" },
        )
    }
    item {
        Panel {
            SectionTitle("Next 24 hours")
            HourBars(hours, f.zone, frac = { (it.uv / 11).toFloat() }, color = { uvBand(it.uv).color }, label = { it.uv.r() })
        }
    }
    item {
        Panel {
            SectionTitle("7-day peak UV")
            f.daily.indices.forEach { i ->
                val uv = f.daily[i].uv
                DayRow(dayName(f, i), 0f, (uv / 11).toFloat(), uvBand(uv).color, value = "UV ${uv.r()}", sub = uvBand(uv).name)
            }
        }
    }
    item {
        Panel {
            SectionTitle("Sun protection")
            InfoRows(
                listOf(
                    "Right now: ${uvBand(c.uv).name}" to uvBand(c.uv).advice,
                    "UV index scale" to "0–2 Low · 3–5 Moderate · 6–7 High · 8–10 Very high · 11+ Extreme",
                ),
            )
        }
    }
}

// ---- Visibility ----------------------------------------------------------------------------

private data class VisBand(val name: String, val text: String)

/** Plain-language visibility bands (judged in miles). */
private fun visBand(mi: Double): VisBand = when {
    mi.isNaN() -> VisBand("--", "")
    mi >= 10 -> VisBand("Excellent", "Clear view to the horizon.")
    mi >= 5 -> VisBand("Good", "Normal visibility for driving and getting around.")
    mi >= 2 -> VisBand("Moderate", "Distant views softened by haze, mist or precipitation.")
    mi >= 0.5 -> VisBand("Poor", "Fog, heavy rain or snow. Slow down and use low beams when driving.")
    else -> VisBand("Very poor", "Dense fog or heavy precipitation. Driving can be dangerous.")
}

private fun LazyListScope.visibilityPage(f: Forecast) {
    val c = f.current
    val u = f.units
    val hours = f.next24()
    val full = if (u.distUnit == "km") 16.0 else 10.0
    item {
        val b = visBand(miles(c.visibility, u))
        Hero(value = c.visibility.r(), unit = u.distUnit, chip = b.name, chipColor = VisBlue, caption = b.text.ifEmpty { null })
    }
    item {
        Panel {
            SectionTitle("Next 24 hours")
            HourBars(hours, f.zone, frac = { (it.visibility / full).toFloat() }, color = { VisBlue }, label = { it.visibility.r() })
        }
    }
    item {
        Panel {
            SectionTitle("7-day lowest visibility")
            f.daily.indices.forEach { i ->
                val lo = f.dayHours(i).map { it.visibility }.okMin() ?: return@forEach
                DayRow(dayName(f, i), 0f, (lo / full).toFloat(), VisBlue, value = "${lo.r()} ${u.distUnit}", sub = visBand(miles(lo, u)).name)
            }
        }
    }
    item {
        Panel {
            SectionTitle("What the levels mean")
            val unit = u.distUnit
            val k = if (unit == "km") 1.609344 else 1.0
            fun d(mi: Double) = if (k == 1.0) mi.toString().removeSuffix(".0") else (mi * k).roundToInt().toString()
            InfoRows(
                listOf(
                    "Excellent · ${d(10.0)}+ $unit" to visBand(10.0).text,
                    "Good · ${d(5.0)}–${d(10.0)} $unit" to visBand(5.0).text,
                    "Moderate · ${d(2.0)}–${d(5.0)} $unit" to visBand(2.0).text,
                    "Poor · under ${d(2.0)} $unit" to visBand(1.0).text,
                ),
            )
        }
    }
}

// ---- Pressure ------------------------------------------------------------------------------

private fun LazyListScope.pressurePage(f: Forecast) {
    val c = f.current
    val u = f.units
    val hours = f.next24()
    // Change over the next 3 hours, from the hourly forecast.
    val later = hours.getOrNull(3)?.pressure ?: Double.NaN
    val change = later - c.pressure
    val trend = when {
        change.isNaN() -> null
        change >= 1 -> "Rising"
        change <= -1 -> "Falling"
        else -> "Steady"
    }
    item {
        Hero(
            value = c.pressure.r(),
            unit = "hPa",
            chip = trend,
            chipColor = PressureViolet,
            caption = buildList {
                if (u == Units.US && !c.pressure.isNaN()) add("%.2f inHg".format(c.pressure * 0.02953))
                if (!change.isNaN()) add("%+.1f hPa over the next 3 hours".format(change))
            }.joinToString(" · ").ifEmpty { null },
            extra = { PressureGauge(c.pressure) },
        )
    }
    item {
        Panel {
            SectionTitle("Next 24 hours")
            val lo = (hours.map { it.pressure }.okMin() ?: 1000.0) - 2
            val hi = (hours.map { it.pressure }.okMax() ?: 1020.0) + 2
            HourBars(
                hours, f.zone,
                frac = { ((it.pressure - lo) / (hi - lo)).toFloat() },
                color = { PressureViolet },
                label = { it.pressure.r() },
            )
        }
    }
    item {
        Panel {
            SectionTitle("7-day range")
            val days = f.daily.indices.map { it to f.dayHours(it).map { h -> h.pressure } }.filter { it.second.okMin() != null }
            val lo = days.mapNotNull { it.second.okMin() }.minOrNull() ?: 0.0
            val hi = days.mapNotNull { it.second.okMax() }.maxOrNull() ?: 1.0
            val span = (hi - lo).coerceAtLeast(1.0)
            days.forEach { (i, p) ->
                val a = p.okMin()!!
                val b = p.okMax()!!
                DayRow(dayName(f, i), ((a - lo) / span).toFloat(), ((b - lo) / span).toFloat(), PressureViolet, value = "${a.r()}–${b.r()}", sub = "hPa")
            }
        }
    }
    item {
        Panel {
            SectionTitle("About pressure")
            InfoRows(
                listOf(
                    "Average" to "Average sea-level pressure is 1013.25 hPa (29.92 inHg).",
                    "Trend" to "Rising pressure usually means settling, drier weather. Falling pressure often comes ahead of clouds, wind and precipitation.",
                ),
            )
        }
    }
}

/** 270° gauge from 960 to 1050 hPa. */
@Composable
private fun PressureGauge(hpa: Double) {
    val track = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
    val frac = if (hpa.isNaN()) 0f else ((hpa - 960) / 90).toFloat().coerceIn(0f, 1f)
    Canvas(Modifier.size(150.dp).padding(8.dp)) {
        val w = 14.dp.toPx()
        val arc = Size(size.width - w, size.height - w)
        val tl = Offset(w / 2, w / 2)
        drawArc(track, 135f, 270f, false, tl, arc, style = Stroke(w, cap = StrokeCap.Round))
        drawArc(PressureViolet, 135f, 270f * frac, false, tl, arc, style = Stroke(w, cap = StrokeCap.Round))
    }
}

// ---- Cloud cover ---------------------------------------------------------------------------

private fun cloudName(v: Double): String = when {
    v.isNaN() -> "--"
    v < 0.1 -> "Clear"
    v < 0.3 -> "Mostly clear"
    v < 0.6 -> "Partly cloudy"
    v < 0.9 -> "Mostly cloudy"
    else -> "Overcast"
}

private fun LazyListScope.cloudPage(f: Forecast) {
    val c = f.current
    val hours = f.next24()
    item {
        Hero(
            value = if (c.cloud.isNaN()) "--" else (c.cloud * 100).roundToInt().toString(),
            unit = "%",
            chip = cloudName(c.cloud),
            chipColor = CloudGray,
            caption = "Share of the sky covered by cloud",
        )
    }
    item {
        Panel {
            SectionTitle("Next 24 hours")
            HourBars(hours, f.zone, frac = { it.cloud.toFloat() }, color = { CloudGray }, label = { pct(it.cloud) })
        }
    }
    item {
        Panel {
            SectionTitle("7-day average cloud cover")
            f.daily.indices.forEach { i ->
                val v = f.dayHours(i).map { it.cloud }.filter { !it.isNaN() }
                if (v.isEmpty()) return@forEach
                val avg = v.average()
                DayRow(dayName(f, i), 0f, avg.toFloat(), CloudGray, value = pct(avg), sub = cloudName(avg))
            }
        }
    }
}

// ---- Sun -----------------------------------------------------------------------------------

private fun daylight(d: Day): String {
    if (d.sunrise <= 0 || d.sunset <= 0) return "--"
    val m = ((d.sunset - d.sunrise) / 60).toInt()
    return "${m / 60}h ${m % 60}m"
}

private fun LazyListScope.sunPage(f: Forecast) {
    item { SunCard(f) }
    val today = f.daily.firstOrNull()
    val tomorrow = f.daily.getOrNull(1)
    if (today != null) {
        item {
            Panel {
                SectionTitle("Today")
                Row(Modifier.fillMaxWidth()) {
                    listOf("Sunrise" to clockLabel(today.sunrise, f.zone), "Sunset" to clockLabel(today.sunset, f.zone), "Daylight" to daylight(today))
                        .forEach { (k, v) ->
                            Column(Modifier.weight(1f)) {
                                Text(k, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(v, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                }
                if (tomorrow != null && today.sunrise > 0 && tomorrow.sunrise > 0) {
                    val diff = ((tomorrow.sunset - tomorrow.sunrise) - (today.sunset - today.sunrise)) / 60.0
                    val mins = abs(diff).roundToInt()
                    Text(
                        when {
                            mins == 0 -> "About the same amount of daylight tomorrow."
                            diff > 0 -> "Tomorrow: $mins min more daylight."
                            else -> "Tomorrow: $mins min less daylight."
                        },
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
    item {
        Panel {
            SectionTitle("Sun schedule")
            f.daily.indices.forEach { i ->
                val d = f.daily[i]
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(dayName(f, i), Modifier.weight(1.2f), fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                        DetailGlyph(DetailIcon.SUNRISE, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(clockLabel(d.sunrise, f.zone), fontSize = 14.sp)
                    }
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                        DetailGlyph(DetailIcon.SUNSET, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(clockLabel(d.sunset, f.zone), fontSize = 14.sp)
                    }
                    Text(daylight(d), Modifier.weight(0.8f), fontSize = 13.sp, textAlign = TextAlign.End, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

// ---- Nearest storm -------------------------------------------------------------------------

private fun LazyListScope.stormPage(f: Forecast, onRadar: () -> Unit) {
    val c = f.current
    val u = f.units
    val known = !c.stormDist.isNaN() && c.stormDist > 0
    item {
        Hero(
            value = if (known) c.stormDist.r() else "--",
            unit = if (known) u.distUnit else "",
            chip = if (known && !c.stormBearing.isNaN()) "To the ${compass(c.stormBearing)}" else null,
            chipColor = Color(0xFFF2D04B),
            caption = if (known) "Approximate distance to the nearest storm" else "No nearby storm distance is reported right now.",
        )
    }
    item {
        Panel {
            SectionTitle("See it on radar")
            Text("Open the radar to see where rain and storms are and which way they're moving.", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(onClick = onRadar) { Text("Open radar") }
        }
    }
}
