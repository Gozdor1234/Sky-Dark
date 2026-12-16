package com.nate.skydark

import android.graphics.BitmapFactory
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Turns a radar tile into an intensity tile for the radar page:
 * 1. Reads each pixel's NWS-scale color back into a reflectivity value (dBZ).
 * 2. Softens the grid with a blur sized to the data's native cell (~1 km NEXRAD, ~3 km HRRR).
 * 3. Stores dBZ x 3 as one byte per pixel; the page colors it on the GPU.
 * Raw bytes (not PNG) so neither side spends time encoding and decoding images.
 */
object RadarPaint {
    const val SIZE = 256

    // Standard NWS reflectivity colors, 5 dBZ apart starting at 5 dBZ. Tile colors sit on or between these.
    private val ref = intArrayOf(
        0x04E9E7, 0x019FF4, 0x0300F4, 0x02FD02, 0x01C501, 0x008E00, 0xFDF802, 0xE5BC00,
        0xFD9500, 0xFD0000, 0xD40000, 0xBC0000, 0xF800FD, 0x9854C6,
    )
    private const val MAX_DIST_SQ = 45f * 45f

    private val dbzCache = ConcurrentHashMap<Int, Float>()

    /** Reflectivity for an opaque RGB; off-scale grays (clutter) come back as 0. */
    private fun dbz(rgb: Int): Float = dbzCache.getOrPut(rgb) {
        val r = (rgb shr 16 and 255).toFloat()
        val g = (rgb shr 8 and 255).toFloat()
        val b = (rgb and 255).toFloat()
        var best = Float.MAX_VALUE
        var bestDbz = 0f
        for (i in 0 until ref.size - 1) {
            val ar = (ref[i] shr 16 and 255).toFloat(); val ag = (ref[i] shr 8 and 255).toFloat(); val ab = (ref[i] and 255).toFloat()
            val dr = (ref[i + 1] shr 16 and 255) - ar; val dg = (ref[i + 1] shr 8 and 255) - ag; val db = (ref[i + 1] and 255) - ab
            val len = dr * dr + dg * dg + db * db
            val t = if (len == 0f) 0f else (((r - ar) * dr + (g - ag) * dg + (b - ab) * db) / len).coerceIn(0f, 1f)
            val er = r - (ar + t * dr); val eg = g - (ag + t * dg); val eb = b - (ab + t * db)
            val d = er * er + eg * eg + eb * eb
            if (d < best) {
                best = d
                bestDbz = 5f + 5f * (i + t)
            }
        }
        when {
            best <= MAX_DIST_SQ -> bestDbz
            // Off-scale bluish/lavender tints mark very light returns (drizzle, flurries).
            b > r + 20f && b > g -> 10f
            else -> 0f // gray clutter or anything else off the scale
        }
    }

    /** Two box-blur passes in each direction (close to a Gaussian), clamping at the tile edge. */
    private fun blur(src: FloatArray, w: Int, h: Int, r: Int): FloatArray {
        if (r <= 0) return src
        var a = src
        var b = FloatArray(w * h)
        val span = 2 * r + 1
        repeat(2) {
            for (y in 0 until h) {
                val row = y * w
                var sum = 0f
                for (k in -r..r) sum += a[row + k.coerceIn(0, w - 1)]
                for (x in 0 until w) {
                    b[row + x] = sum / span
                    sum += a[row + (x + r + 1).coerceAtMost(w - 1)] - a[row + (x - r).coerceAtLeast(0)]
                }
            }
            var t = a; a = b; b = t
            for (x in 0 until w) {
                var sum = 0f
                for (k in -r..r) sum += a[k.coerceIn(0, h - 1) * w + x]
                for (y in 0 until h) {
                    b[y * w + x] = sum / span
                    sum += a[(y + r + 1).coerceAtMost(h - 1) * w + x] - a[(y - r).coerceAtLeast(0) * w + x]
                }
            }
            t = a; a = b; b = t
        }
        return a
    }

    /**
     * @param zoom tile zoom level, used to size the blur to the data's native resolution
     * @param model true for HRRR forecast tiles (~3 km cells), false for NEXRAD (~1 km)
     * @return SIZE x SIZE bytes (dBZ x 3), or null if the tile couldn't be decoded
     */
    fun intensity(png: ByteArray, zoom: Int, model: Boolean): ByteArray? {
        val src = BitmapFactory.decodeByteArray(png, 0, png.size) ?: return null
        val w = src.width
        val h = src.height
        if (w != SIZE || h != SIZE) { src.recycle(); return null }
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)
        src.recycle()

        // Neighboring pixels are usually the same color, so reuse the last lookup.
        val v = FloatArray(w * h)
        var lastC = px[0]
        var lastV = if ((lastC ushr 24) < 128) 0f else dbz(lastC and 0xFFFFFF)
        for (i in px.indices) {
            val c = px[i]
            if (c != lastC) {
                lastC = c
                lastV = if ((c ushr 24) < 128) 0f else dbz(c and 0xFFFFFF)
            }
            v[i] = lastV
        }
        // Native cell size in tile pixels at this zoom (tile ~ 31,000 km / 2^z wide at mid-latitudes over 256 px).
        val kmPerPx = 120.0 / (1 shl zoom.coerceIn(0, 20))
        val cellPx = (if (model) 3.0 else 1.0) / kmPerPx
        val radius = max(1, (cellPx * 0.6).roundToInt()).coerceAtMost(12)
        val smooth = blur(v, w, h, radius)
        val out = ByteArray(w * h)
        for (i in out.indices) out[i] = (smooth[i] * 3f).roundToInt().coerceIn(0, 255).toByte()
        return out
    }

    /** One quarter of a parent tile ([qx], [qy] = 0 or 1) enlarged to a full tile, smoothly (bilinear). */
    fun quadrant(parent: ByteArray, qx: Int, qy: Int): ByteArray {
        val out = ByteArray(SIZE * SIZE)
        val half = SIZE / 2
        fun at(x: Int, y: Int) = parent[y * SIZE + x].toInt() and 255
        for (y in 0 until SIZE) {
            val sy = (qy * half + (y + 0.5f) / 2f - 0.5f).coerceIn(0f, SIZE - 1f)
            val y0 = sy.toInt(); val y1 = (y0 + 1).coerceAtMost(SIZE - 1); val fy = sy - y0
            for (x in 0 until SIZE) {
                val sx = (qx * half + (x + 0.5f) / 2f - 0.5f).coerceIn(0f, SIZE - 1f)
                val x0 = sx.toInt(); val x1 = (x0 + 1).coerceAtMost(SIZE - 1); val fx = sx - x0
                val top = at(x0, y0) + (at(x1, y0) - at(x0, y0)) * fx
                val bot = at(x0, y1) + (at(x1, y1) - at(x0, y1)) * fx
                out[y * SIZE + x] = (top + (bot - top) * fy).roundToInt().toByte()
            }
        }
        return out
    }
}
