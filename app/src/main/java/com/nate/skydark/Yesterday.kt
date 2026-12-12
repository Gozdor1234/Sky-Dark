package com.nate.skydark

import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.roundToInt

/** Yesterday's temperature at this same time of day, and yesterday's high, for the "vs yesterday" lines. */
data class Yesterday(val tempThen: Double, val high: Double) {
    /** One short line comparing today with yesterday, e.g. "3° colder than this time yesterday · high 4° warmer". */
    fun line(f: Forecast): String? {
        val parts = mutableListOf<String>()
        val d = f.current.temp - tempThen
        if (!d.isNaN()) {
            val n = abs(d).roundToInt()
            parts += when {
                n == 0 -> "Same as this time yesterday"
                d > 0 -> "$n° warmer than this time yesterday"
                else -> "$n° colder than this time yesterday"
            }
        }
        val dh = (f.daily.firstOrNull()?.high ?: Double.NaN) - high
        if (!dh.isNaN()) {
            val n = abs(dh).roundToInt()
            parts += when {
                n == 0 -> "same high"
                dh > 0 -> "high $n° warmer"
                else -> "high $n° colder"
            }
        }
        return parts.joinToString(" · ").replaceFirstChar { it.uppercase() }.ifEmpty { null }
    }

    companion object {
        /** From a Pirate Weather Time Machine reply for yesterday; null if it doesn't hold what's needed. */
        fun from(json: String, units: Units): Yesterday? = runCatching {
            val y = PirateWeather.parse(JSONObject(json), units, 0L)
            val target = System.currentTimeMillis() / 1000 - 86_400
            // The hour nearest this time yesterday (only if it's actually close).
            val then = y.hourly.filter { !it.temp.isNaN() }.minByOrNull { abs(it.time - target) }
                ?.takeIf { abs(it.time - target) <= 2 * 3600 }?.temp ?: Double.NaN
            val high = y.daily.firstOrNull()?.high ?: Double.NaN
            if (then.isNaN() && high.isNaN()) null else Yesterday(then, high)
        }.getOrNull()
    }
}
