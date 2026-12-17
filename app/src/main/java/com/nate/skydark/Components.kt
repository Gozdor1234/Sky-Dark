package com.nate.skydark

import androidx.compose.material3.LocalTextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.ZoneId
import kotlin.math.roundToInt

/** What the right-hand column of the timeline shows. */
enum class Metric(val label: String) {
    TEMP("Temp"),
    FEELS("Feels Like"),
    PRECIP("Precip"),
    WIND("Wind"),
    HUMIDITY("Humidity"),
    UV("UV Index");

    fun value(h: Hour): Double = when (this) {
        TEMP -> h.temp
        FEELS -> h.feels
        PRECIP -> h.prob
        WIND -> h.wind
        HUMIDITY -> h.humidity
        UV -> h.uv
    }

    fun format(v: Double, u: Units): String = if (v.isNaN()) "--" else when (this) {
        TEMP, FEELS -> "${v.roundToInt()}°"
        PRECIP, HUMIDITY -> "${(v * 100).roundToInt()}%"
        WIND -> "${v.roundToInt()} ${u.windUnit}"
        UV -> "${v.roundToInt()}"
    }

}

@Composable
fun MetricChips(selected: Metric, onSelect: (Metric) -> Unit) {
    ChipRow {
        Metric.entries.forEach { m -> Chip(m.label, m == selected) { onSelect(m) } }
    }
}

/** Horizontally scrolling row of chips, with room for Modern-style shadows. */
@Composable
fun ChipRow(content: @Composable () -> Unit) {
    val modern = LocalModern.current
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(vertical = if (modern) 6.dp else 0.dp, horizontal = if (modern) 4.dp else 0.dp),
        horizontalArrangement = Arrangement.spacedBy(if (modern) 10.dp else 8.dp),
    ) { content() }
}

/** Pill toggle. Standard: filled accent when on. Modern: raised glass pill, pressed in (accent text) when on. */
@Composable
fun Chip(label: String, on: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    if (LocalModern.current) {
        val p = modernPalette
        Box(
            Modifier
                .then(if (on) Modifier.neuInset(p, 18.dp) else Modifier.neuRaised(p, 18.dp, 3.dp, 6.dp))
                .clip(CircleShape)
                .clickable(onClick = onClick)
                .padding(horizontal = 14.dp, vertical = 8.dp),
        ) {
            Text(
                label,
                fontSize = 13.sp,
                fontWeight = if (on) FontWeight.Bold else FontWeight.Medium,
                color = if (on) cs.primary else cs.onSurfaceVariant,
            )
        }
    } else {
        Box(
            Modifier
                .clip(CircleShape)
                .background(if (on) cs.primary else cs.surfaceVariant)
                .clickable(onClick = onClick)
                .padding(horizontal = 14.dp, vertical = 7.dp),
        ) {
            Text(
                label,
                fontSize = 13.sp,
                fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                color = if (on) cs.onPrimary else cs.onSurfaceVariant,
            )
        }
    }
}

/** Week-row temperature span: one shared scale across the week so days compare at a glance. */
@Composable
fun RangeBar(low: Double, high: Double, weekLow: Double, weekHigh: Double, units: Units, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    BoxWithConstraints(modifier.height(28.dp)) {
        val labelW = 38.dp
        val track = (maxWidth - labelW * 2).coerceAtLeast(0.dp)
        val span = (weekHigh - weekLow).takeIf { it > 0 } ?: 1.0
        val l = if (low.isNaN()) 0f else ((low - weekLow) / span).toFloat().coerceIn(0f, 1f)
        val r = if (high.isNaN()) 1f else ((high - weekLow) / span).toFloat().coerceIn(l, 1f)
        val barW = (track * (r - l)).coerceAtLeast(8.dp)
        val lowColor = SkyColors.temp(toFahrenheit(low, units))
        val highColor = SkyColors.temp(toFahrenheit(high, units))

        Box(
            Modifier
                .offset(x = labelW + track * l)
                .align(Alignment.CenterStart)
                .width(barW)
                .height(6.dp)
                .clip(CircleShape)
                .background(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(lowColor, highColor))),
        )
        Box(Modifier.offset(x = track * l).width(labelW).fillMaxHeight(), contentAlignment = Alignment.CenterEnd) {
            Text(deg(low), modifier = Modifier.padding(end = 6.dp), fontSize = 14.sp, color = cs.onSurfaceVariant)
        }
        Box(Modifier.offset(x = labelW + track * l + barW).width(labelW).fillMaxHeight(), contentAlignment = Alignment.CenterStart) {
            Text(deg(high), modifier = Modifier.padding(start = 6.dp), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = cs.onSurface)
        }
    }
}

@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    // Over the live weather background: a frosted, see-through card with its own text colors.
    LocalFrost.current?.let { frost ->
        Column(
            modifier.fillMaxWidth().clip(shape).background(frost.card).border(1.dp, frost.border, shape).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) { FrostCardColors(frost) { content() } }
        return
    }
    val surface = if (LocalModern.current) {
        // Raised glass panel with soft shadows (Modern style)
        Modifier.neuRaised(modernPalette, 18.dp).clip(shape)
    } else {
        Modifier.clip(shape).background(MaterialTheme.colorScheme.surface)
    }
    Column(
        modifier.fillMaxWidth().then(surface).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) { content() }
}

@Composable
fun SectionTitle(text: String) {
    Text(
        text.uppercase(),
        fontSize = 12.sp,
        letterSpacing = 1.sp,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
fun SmallIcon(icon: String, size: Int = 26) {
    WeatherIcon(icon, Modifier.size(size.dp))
}

/**
 * Compact version of the 24-hour temperature timeline for the header: Now plus the next three
 * hours, each a time label and a tinted pill whose position tracks the temperature.
 */
@Composable
fun MiniTempTimeline(points: List<Pair<String, Double>>, units: Units, modifier: Modifier = Modifier) {
    if (points.isEmpty()) return
    val cs = MaterialTheme.colorScheme
    val ok = points.map { it.second }.filter { !it.isNaN() }
    val lo = ok.minOrNull() ?: 0.0
    // At least a 6-degree span, so a 1-degree change doesn't swing the pills across the track.
    val hi = maxOf(ok.maxOrNull() ?: 1.0, lo + 6.0)
    val frost = LocalFrost.current != null
    // Text boxes trimmed to the glyphs, so labels and numbers sit exactly on the row's center line.
    // (Merged into the current style so the text shadow over the live sky carries through.)
    val tight = LocalTextStyle.current.merge(
        TextStyle(lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both)),
    )
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        points.forEach { (label, v) ->
            Row(Modifier.fillMaxWidth().height(24.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    label,
                    modifier = Modifier.width(40.dp),
                    style = tight,
                    fontSize = 11.sp,
                    lineHeight = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    color = cs.onSurfaceVariant,
                )
                BoxWithConstraints(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.CenterStart) {
                    val pillW = 42.dp
                    val track = (maxWidth - pillW).coerceAtLeast(0.dp)
                    val frac = if (v.isNaN()) 0f else ((v - lo) / (hi - lo)).toFloat().coerceIn(0f, 1f)
                    // Guide line runs from the label to the pill's left edge, on the row's center line.
                    Box(
                        Modifier
                            .width(track * frac)
                            .height(1.dp)
                            .background(cs.outlineVariant),
                    )
                    Box(
                        Modifier
                            .offset(x = track * frac)
                            .size(width = pillW, height = 22.dp)
                            .clip(CircleShape)
                            .background(
                                // Frosted over the live sky; temperature-tinted on the normal themes.
                                // A light dark tint, so the pill shows against white clouds as well as blue sky.
                                if (frost) Color(0xFF0E1626).copy(alpha = 0.22f)
                                else SkyColors.temp(toFahrenheit(v, units)).copy(alpha = 0.25f),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            deg(v),
                            style = tight,
                            fontSize = 12.sp,
                            lineHeight = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            textAlign = TextAlign.Center,
                            color = cs.onSurface,
                        )
                    }
                }
            }
        }
    }
}

/** Next 24 hours as a sideways-scrolling row of hour cards: time, icon, the chosen measure, and chance of precipitation. */
@Composable
fun HourStrip(hours: List<Hour>, zone: ZoneId, units: Units, metric: Metric, firstIsNow: Boolean = true) {
    val cs = MaterialTheme.colorScheme
    val pill = LocalFrost.current?.pill ?: cs.onSurface.copy(alpha = 0.06f)
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        itemsIndexed(hours) { i, h ->
            Column(
                Modifier.width(62.dp).clip(RoundedCornerShape(31.dp)).background(pill).padding(vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(if (i == 0 && firstIsNow) "Now" else hourLabel(h.time, zone), fontSize = 12.sp, fontWeight = FontWeight.Medium, color = cs.onSurfaceVariant)
                WeatherIcon(h.icon, Modifier.size(28.dp), bg = Color.Transparent)
                Text(metric.format(metric.value(h), units), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Canvas(Modifier.size(width = 7.dp, height = 10.dp)) {
                        val w = size.width
                        val drop = Path().apply {
                            moveTo(w / 2f, 0f)
                            cubicTo(w * 0.9f, size.height * 0.45f, w, size.height * 0.6f, w, size.height * 0.68f)
                            cubicTo(w, size.height * 0.9f, w * 0.78f, size.height, w / 2f, size.height)
                            cubicTo(w * 0.22f, size.height, 0f, size.height * 0.9f, 0f, size.height * 0.68f)
                            cubicTo(0f, size.height * 0.6f, w * 0.1f, size.height * 0.45f, w / 2f, 0f)
                            close()
                        }
                        drawPath(drop, SkyColors.rain)
                    }
                    Spacer(Modifier.width(3.dp))
                    Text(
                        if (h.prob.isNaN()) "--" else "${(h.prob * 100).roundToInt()}%",
                        fontSize = 11.sp,
                        color = cs.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
