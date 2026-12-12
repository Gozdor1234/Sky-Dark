package com.nate.skydark

import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.roundToInt

/** Yesterday's temperature at this same time of day, and yesterday's high, for the "vs yesterday" lines. */
data class Yesterday(val tempThen: Double, val high: Double) {
    /** One or two short lines comparing today with yesterday. */
    fun lines(f: Forecast): List<String> {
        val out = mutableListOf<String>()
        val d = f.current.temp - tempThen
        if (!d.isNaN()) {
            val n = abs(d).roundToInt()
            out += when {
                n == 0 -> "About the same as this time yesterday."
                d > 0 -> "$n° warmer than this time yesterday."
                else -> "$n° colder than this time yesterday."
            }
        }
        val todayHigh = f.daily.firstOrNull()?.high ?: Double.NaN
        val dh = todayHigh - high
        if (!dh.isNaN()) {
            val n = abs(dh).roundToInt()
            out += when {
                n == 0 -> "Today's high is about the same as yesterday's ${deg(high)}."
                dh > 0 -> "Today's high is $n° warmer than yesterday's ${deg(high)}."
                else -> "Today's high is $n° colder than yesterday's ${deg(high)}."
            }
        }
        return out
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
