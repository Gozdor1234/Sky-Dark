package com.nate.skydark

import androidx.compose.ui.graphics.Shadow
import androidx.compose.material3.Typography
import androidx.compose.foundation.Canvas
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import kotlin.math.sin
import kotlin.random.Random

/** What the live background shows: the current conditions, day or night. */
/** [accent] colors buttons and highlights (e.g. the radar controls) to match the scene. */
enum class SkyScene(val top: Long, val bottom: Long, val darkCards: Boolean, val accent: Long) {
    CLEAR_DAY(0xFF3F8EDB, 0xFF8EC5F0, false, 0xFF1F6FB8),
    PARTLY_DAY(0xFF4F95D6, 0xFF9CC6EC, false, 0xFF2A73B0),
    CLOUDY_DAY(0xFF6A8099, 0xFF9DADC0, false, 0xFF4E6A86),
    RAIN_DAY(0xFF4A5A70, 0xFF7D8DA2, false, 0xFF3B5674),
    SNOW_DAY(0xFF6F98C4, 0xFFB9CDE3, false, 0xFF3D79B0),
    FOG_DAY(0xFF6E7C8C, 0xFF98A3B0, false, 0xFF5D6B7B),
    CLEAR_NIGHT(0xFF0B1630, 0xFF27385E, true, 0xFF4A6FC4),
    CLOUDY_NIGHT(0xFF1A2333, 0xFF3A4659, true, 0xFF5A7090),
    RAIN_NIGHT(0xFF161E2B, 0xFF333E50, true, 0xFF4F6A8E),
    SNOW_NIGHT(0xFF24344F, 0xFF4A5B76, true, 0xFF5B86C0),
    FOG_NIGHT(0xFF262E3A, 0xFF46505E, true, 0xFF66768A),
    STORM(0xFF23263B, 0xFF46475F, true, 0xFF7A5FC0),
}

/** Scene for the current conditions; night uses the icon, else today's sunrise and sunset. */
fun sceneFor(f: Forecast): SkyScene {
    val c = f.current
    val today = f.daily.firstOrNull()
    val now = System.currentTimeMillis() / 1000
    val night = when {
        c.icon.endsWith("night") -> true
        c.icon.endsWith("day") -> false
        today != null && today.sunrise > 0 && today.sunset > 0 -> now < today.sunrise || now > today.sunset
        else -> false
    }
    return when (c.sky()) {
        Sky.STORM -> SkyScene.STORM
        Sky.DRIZZLE, Sky.LIGHT_RAIN, Sky.RAIN, Sky.HEAVY_RAIN, Sky.SLEET -> if (night) SkyScene.RAIN_NIGHT else SkyScene.RAIN_DAY
        Sky.LIGHT_SNOW, Sky.SNOW, Sky.HEAVY_SNOW -> if (night) SkyScene.SNOW_NIGHT else SkyScene.SNOW_DAY
        Sky.FOG -> if (night) SkyScene.FOG_NIGHT else SkyScene.FOG_DAY
        Sky.MOSTLY, Sky.OVERCAST -> if (night) SkyScene.CLOUDY_NIGHT else SkyScene.CLOUDY_DAY
        Sky.PARTLY -> if (night) SkyScene.CLOUDY_NIGHT else SkyScene.PARTLY_DAY
        Sky.CLEAR, Sky.WINDY -> if (night) SkyScene.CLEAR_NIGHT else SkyScene.CLEAR_DAY
    }
}

/** Frosted card colors used on top of the live background (null = normal theme panels). */
data class Frost(val card: Color, val border: Color, val text: Color, val subText: Color, val pill: Color, val dark: Boolean)

val LocalFrost = staticCompositionLocalOf<Frost?> { null }

private fun frostFor(scene: SkyScene) = if (scene.darkCards) {
    Frost(
        card = Color(0xFF0E1626).copy(alpha = 0.42f),
        border = Color.White.copy(alpha = 0.14f),
        text = Color.White,
        subText = Color.White.copy(alpha = 0.72f),
        pill = Color.White.copy(alpha = 0.09f),
        dark = true,
    )
} else {
    Frost(
        card = Color.White.copy(alpha = 0.58f),
        border = Color.White.copy(alpha = 0.55f),
        text = Color(0xFF1B2230),
        subText = Color(0xFF4A5568),
        pill = Color.White.copy(alpha = 0.55f),
        dark = false,
    )
}

/**
 * Screen-level colors over the live sky: white text on the sky, frosted cards (see [Panel]).
 * With [scene] null, [content] is shown unchanged.
 */
@Composable
fun LiveSkyColors(scene: SkyScene?, content: @Composable () -> Unit) {
    if (scene == null) return content()
    val base = MaterialTheme.colorScheme
    val onSky = base.copy(
        background = Color.Transparent,
        surface = Color.Transparent,
        onBackground = Color.White,
        onSurface = Color.White,
        onSurfaceVariant = Color.White.copy(alpha = 0.85f),
        outlineVariant = Color.White.copy(alpha = 0.3f),
        surfaceVariant = Color.White.copy(alpha = 0.18f),
    )
    CompositionLocalProvider(
        LocalFrost provides frostFor(scene),
        LocalModern provides false,
        LocalLook provides Look(scene.darkCards, false, false),
        LocalContentColor provides Color.White,
    ) {
        // A soft shadow under all text on the sky, so white text still reads over bright clouds and snow.
        MaterialTheme(colorScheme = onSky, typography = MaterialTheme.typography.withShadow(SkyTextShadow), content = content)
    }
}

private val SkyTextShadow = Shadow(Color.Black.copy(alpha = 0.4f), Offset(0f, 1f), 6f)

/** Every text style with [shadow] (null removes it). */
private fun Typography.withShadow(shadow: Shadow?) = Typography(
    displayLarge = displayLarge.copy(shadow = shadow), displayMedium = displayMedium.copy(shadow = shadow),
    displaySmall = displaySmall.copy(shadow = shadow), headlineLarge = headlineLarge.copy(shadow = shadow),
    headlineMedium = headlineMedium.copy(shadow = shadow), headlineSmall = headlineSmall.copy(shadow = shadow),
    titleLarge = titleLarge.copy(shadow = shadow), titleMedium = titleMedium.copy(shadow = shadow),
    titleSmall = titleSmall.copy(shadow = shadow), bodyLarge = bodyLarge.copy(shadow = shadow),
    bodyMedium = bodyMedium.copy(shadow = shadow), bodySmall = bodySmall.copy(shadow = shadow),
    labelLarge = labelLarge.copy(shadow = shadow), labelMedium = labelMedium.copy(shadow = shadow),
    labelSmall = labelSmall.copy(shadow = shadow),
)

/** Colors for content inside a frosted card: dark text on light frost, white on dark frost. */
@Composable
fun FrostCardColors(frost: Frost, content: @Composable () -> Unit) {
    val s = MaterialTheme.colorScheme.copy(
        onBackground = frost.text,
        onSurface = frost.text,
        onSurfaceVariant = frost.subText,
        outlineVariant = frost.text.copy(alpha = 0.15f),
        outline = frost.text.copy(alpha = 0.4f),
        surfaceVariant = frost.text.copy(alpha = 0.1f),
    )
    CompositionLocalProvider(LocalContentColor provides frost.text, LocalLook provides Look(frost.dark, false, false)) {
        // Cards have their own solid-enough background: no text shadow inside them.
        MaterialTheme(colorScheme = s, typography = MaterialTheme.typography.withShadow(null), content = content)
    }
}

// Fixed random layout per scene, so clouds and particles don't jump on recomposition.
private class Puff(val x: Float, val y: Float, val r: Float)
private class Cloud(val x: Float, val y: Float, val size: Float, val speed: Float, val puffs: List<Puff>)
private class Particle(val x: Float, val y: Float, val speed: Float, val size: Float, val phase: Float)

private fun makeClouds(rnd: Random, count: Int, low: Boolean): List<Cloud> = List(count) {
    Cloud(
        x = rnd.nextFloat(),
        y = if (low) 0.05f + rnd.nextFloat() * 0.9f else rnd.nextFloat() * 0.55f,
        size = 0.35f + rnd.nextFloat() * 0.35f,
        speed = 0.004f + rnd.nextFloat() * 0.006f,
        puffs = List(5) { Puff(rnd.nextFloat() * 0.9f - 0.45f, rnd.nextFloat() * 0.25f - 0.12f, 0.22f + rnd.nextFloat() * 0.18f) },
    )
}

/** Animated sky for the current conditions: gradient, drifting soft clouds, and rain, snow, stars or lightning. */
@Composable
fun LiveSkyBackground(scene: SkyScene, modifier: Modifier = Modifier) {
    val time by produceState(0f) {
        val start = withFrameNanos { it }
        while (true) withFrameNanos { value = (it - start) / 1_000_000_000f }
    }
    val layout = remember(scene) {
        val rnd = Random(scene.ordinal * 31 + 7)
        val clouds = when (scene) {
            SkyScene.CLEAR_DAY -> makeClouds(rnd, 2, false)
            SkyScene.CLEAR_NIGHT -> makeClouds(rnd, 1, false)
            SkyScene.PARTLY_DAY -> makeClouds(rnd, 5, false)
            SkyScene.FOG_DAY, SkyScene.FOG_NIGHT -> makeClouds(rnd, 10, true)
            else -> makeClouds(rnd, 8, true)
        }
        val particles = when (scene) {
            SkyScene.RAIN_DAY, SkyScene.RAIN_NIGHT, SkyScene.STORM -> List(110) {
                Particle(rnd.nextFloat(), rnd.nextFloat(), 0.9f + rnd.nextFloat() * 0.5f, 0.02f + rnd.nextFloat() * 0.02f, 0f)
            }
            SkyScene.SNOW_DAY, SkyScene.SNOW_NIGHT -> List(90) {
                Particle(rnd.nextFloat(), rnd.nextFloat(), 0.04f + rnd.nextFloat() * 0.05f, 1.5f + rnd.nextFloat() * 2.5f, rnd.nextFloat() * 6.28f)
            }
            SkyScene.CLEAR_NIGHT, SkyScene.CLOUDY_NIGHT -> List(70) {
                Particle(rnd.nextFloat(), rnd.nextFloat() * 0.6f, 0f, 0.8f + rnd.nextFloat() * 1.4f, rnd.nextFloat() * 6.28f)
            }
            else -> List(0) { Particle(0f, 0f, 0f, 0f, 0f) }
        }
        clouds to particles
    }
    val (clouds, particles) = layout

    Canvas(modifier) {
        drawRect(Brush.verticalGradient(listOf(Color(scene.top), Color(scene.bottom))))
        when (scene) {
            SkyScene.CLEAR_DAY, SkyScene.PARTLY_DAY -> sunGlow()
            SkyScene.CLEAR_NIGHT, SkyScene.CLOUDY_NIGHT -> stars(particles, time)
            else -> {}
        }
        val cloudColor = when (scene) {
            SkyScene.CLEAR_DAY, SkyScene.PARTLY_DAY, SkyScene.SNOW_DAY -> Color.White.copy(alpha = 0.5f)
            SkyScene.CLOUDY_DAY, SkyScene.FOG_DAY -> Color(0xFFE6ECF2).copy(alpha = 0.4f)
            SkyScene.RAIN_DAY -> Color(0xFFB8C2CF).copy(alpha = 0.35f)
            else -> Color(0xFF8A97AB).copy(alpha = 0.22f)
        }
        clouds.forEach { cloud(it, time, cloudColor) }
        when (scene) {
            SkyScene.RAIN_DAY, SkyScene.RAIN_NIGHT, SkyScene.STORM -> rain(particles, time)
            SkyScene.SNOW_DAY, SkyScene.SNOW_NIGHT -> snow(particles, time)
            else -> {}
        }
        if (scene == SkyScene.STORM) lightning(time)
    }
}

private fun DrawScope.sunGlow() {
    val c = Offset(size.width * 0.15f, size.height * 0.05f)
    drawCircle(
        Brush.radialGradient(listOf(Color.White.copy(alpha = 0.35f), Color.Transparent), c, size.width * 0.7f),
        size.width * 0.7f,
        c,
    )
}

private fun DrawScope.cloud(c: Cloud, t: Float, color: Color) {
    val w = size.width
    val span = w * (1f + c.size * 2f)
    // Drift right and wrap around, starting fully off-screen on the left.
    val cx = ((c.x * span + t * c.speed * w) % span) - w * c.size
    val cy = c.y * size.height
    c.puffs.forEach { p ->
        val r = p.r * c.size * w * 1.4f
        val center = Offset(cx + p.x * c.size * w, cy + p.y * c.size * w)
        drawCircle(Brush.radialGradient(listOf(color, color.copy(alpha = 0f)), center, r), r, center)
    }
}

private fun DrawScope.stars(ps: List<Particle>, t: Float) {
    ps.forEach { p ->
        val a = 0.35f + 0.45f * (0.5f + 0.5f * sin(t * 1.3f + p.phase))
        drawCircle(Color.White.copy(alpha = a), p.size, Offset(p.x * size.width, p.y * size.height))
    }
}

private fun DrawScope.rain(ps: List<Particle>, t: Float) {
    val h = size.height
    ps.forEach { p ->
        val y = ((p.y + t * p.speed) % 1f) * (h * 1.1f) - h * 0.05f
        val x = p.x * size.width - (y / h) * size.width * 0.06f
        val len = p.size * h
        drawLine(
            Color.White.copy(alpha = 0.35f),
            Offset(x, y),
            Offset(x - len * 0.12f, y + len),
            strokeWidth = 2.2f,
            cap = StrokeCap.Round,
        )
    }
}

private fun DrawScope.snow(ps: List<Particle>, t: Float) {
    val h = size.height
    ps.forEach { p ->
        val y = ((p.y + t * p.speed) % 1f) * h
        val x = p.x * size.width + sin(t * 0.8f + p.phase) * 14f
        drawCircle(Color.White.copy(alpha = 0.8f), p.size * density / 1.5f, Offset(x, y))
    }
}

/** A brief flash roughly every 9 seconds. */
private fun DrawScope.lightning(t: Float) {
    val k = t % 9f
    val a = when {
        k < 0.08f -> 0.35f
        k < 0.16f -> 0.05f
        k < 0.24f -> 0.25f
        k < 0.6f -> 0.25f * (1f - (k - 0.24f) / 0.36f)
        else -> 0f
    }
    if (a > 0f) drawRect(Color.White.copy(alpha = a))
}
