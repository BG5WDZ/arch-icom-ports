// SPDX-License-Identifier: GPL-3.0-only
// ARCH-ICOM macOS port (modified from ARCH-ICOM by BG2GA, 2026-12); see LICENSE and NOTICE.md.
// SDR-style colour palettes and pure helpers for the spectrum / waterfall views.
// Palettes follow the conventions of SDR++ / SDR# / OpenWebRX: dark noise floor, blue→cyan→green→yellow→red→white.
package uk.hamdigital.ui

import androidx.compose.ui.graphics.Color
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

enum class ScopePalette(val id: String, val label: String) {
    CLASSIC("classic", "经典"),
    TURBO("turbo", "Turbo"),
    GREEN("green", "绿色"),
    VIOLET("violet", "紫色");

    companion object {
        fun fromId(id: String?): ScopePalette = entries.firstOrNull { it.id == id } ?: CLASSIC
    }
}

/** Lookup tables and colours for one palette (cached; rebuilt only when the user changes the palette). */
class SpectrumStyle private constructor(
    val palette: ScopePalette,
    /** 256 ARGB colours, index 0 = noise floor, 255 = strongest signal. */
    val waterfallLut: IntArray,
    /** 161 entries: Icom amplitude 0..160 → index into [waterfallLut]. */
    val amplitudeLut: IntArray,
    val traceColor: Color,
) {
    val fillTop: Color get() = traceColor.copy(alpha = 0.55f)
    val fillMid: Color get() = traceColor.copy(alpha = 0.13f)

    companion object {
        private val cache = ConcurrentHashMap<ScopePalette, SpectrumStyle>()

        fun of(palette: ScopePalette): SpectrumStyle = cache.computeIfAbsent(palette) { build(it) }

        private fun build(palette: ScopePalette): SpectrumStyle {
            val stops = when (palette) {
                ScopePalette.CLASSIC -> listOf(
                    0.00f to 0xFF02040A.toInt(), 0.08f to 0xFF000027.toInt(), 0.18f to 0xFF001C66.toInt(),
                    0.30f to 0xFF0047B3.toInt(), 0.42f to 0xFF0080D9.toInt(), 0.53f to 0xFF00C8E6.toInt(),
                    0.64f to 0xFF00E6A0.toInt(), 0.74f to 0xFF7CE64B.toInt(), 0.83f to 0xFFFFD200.toInt(),
                    0.90f to 0xFFFF7A00.toInt(), 0.96f to 0xFFFF1E00.toInt(), 1.00f to 0xFFFFFFFF.toInt(),
                )
                ScopePalette.TURBO -> listOf(
                    0.00f to 0xFF30123B.toInt(), 0.10f to 0xFF4145AB.toInt(), 0.22f to 0xFF4675ED.toInt(),
                    0.34f to 0xFF39A2FC.toInt(), 0.45f to 0xFF1BCFD4.toInt(), 0.56f to 0xFF24ECA6.toInt(),
                    0.67f to 0xFF61FC6C.toInt(), 0.76f to 0xFFA4FC3B.toInt(), 0.84f to 0xFFD1E834.toInt(),
                    0.91f to 0xFFF3C63A.toInt(), 0.96f to 0xFFFE9B2D.toInt(), 1.00f to 0xFFE34A33.toInt(),
                )
                ScopePalette.GREEN -> listOf(
                    0.00f to 0xFF000000.toInt(), 0.20f to 0xFF001A00.toInt(), 0.40f to 0xFF003D00.toInt(),
                    0.60f to 0xFF007A00.toInt(), 0.72f to 0xFF00C400.toInt(), 0.82f to 0xFF33FF33.toInt(),
                    0.92f to 0xFFAAFFAA.toInt(), 1.00f to 0xFFFFFFFF.toInt(),
                )
                ScopePalette.VIOLET -> listOf(
                    0.00f to 0xFF05000A.toInt(), 0.18f to 0xFF1A0033.toInt(), 0.36f to 0xFF3D0066.toInt(),
                    0.55f to 0xFF7B1FD1.toInt(), 0.72f to 0xFFB84DFF.toInt(), 0.86f to 0xFFE066FF.toInt(),
                    1.00f to 0xFFFFE6FF.toInt(),
                )
            }
            val lut = IntArray(256)
            for (i in 0 until 256) {
                val k = i / 255f
                var a = stops.first()
                var b = stops.last()
                for (j in 0 until stops.size - 1) {
                    if (k >= stops[j].first && k <= stops[j + 1].first) {
                        a = stops[j]; b = stops[j + 1]
                        break
                    }
                }
                val f = if (b.first > a.first) (k - a.first) / (b.first - a.first) else 0f
                lut[i] = lerpArgb(a.second, b.second, f)
            }
            val amplitudeLut = IntArray(161) { amp ->
                (255f * (amp / 160f).coerceIn(0f, 1f).pow(1.20f)).roundToInt().coerceIn(0, 255)
            }
            val trace = when (palette) {
                ScopePalette.CLASSIC -> Color(0xFF8FE9FF)
                ScopePalette.TURBO -> Color(0xFFFFFFFF)
                ScopePalette.GREEN -> Color(0xFF7CFF9A)
                ScopePalette.VIOLET -> Color(0xFFE6B3FF)
            }
            return SpectrumStyle(palette, lut, amplitudeLut, trace)
        }

        private fun lerpArgb(a: Int, b: Int, f: Float): Int {
            val ar = (a shr 16) and 0xFF; val ag = (a shr 8) and 0xFF; val ab = a and 0xFF; val aa = (a ushr 24) and 0xFF
            val br = (b shr 16) and 0xFF; val bg = (b shr 8) and 0xFF; val bb = b and 0xFF; val ba = (b ushr 24) and 0xFF
            val r = (ar + (br - ar) * f).roundToInt().coerceIn(0, 255)
            val g = (ag + (bg - ag) * f).roundToInt().coerceIn(0, 255)
            val bl = (ab + (bb - ab) * f).roundToInt().coerceIn(0, 255)
            val al = (aa + (ba - aa) * f).roundToInt().coerceIn(0, 255)
            return (al shl 24) or (r shl 16) or (g shl 8) or bl
        }
    }
}

/** Relative dB for an Icom scope amplitude (0..160); the radio reports amplitudes, not calibrated dBm. */
fun relativeDb(amplitude: Int): Float = 20f * log10((amplitude.coerceIn(0, 160) / 160f).coerceAtLeast(1e-4f))

/** The amplitude (0..160) for a relative dB value (0 dB = full scale). */
fun amplitudeForDb(db: Float): Int = (160f * 10f.pow(db / 20f)).roundToInt().coerceIn(0, 160)

/**
 * Smoothes one spectrum frame. [level]: 0 = off, 1 = 3-tap only, 2/3 = 3-tap + temporal EMA.
 * [previous] must be the result of the previous call (null on the first frame / after a disconnect).
 */
fun smoothAmplitudes(src: IntArray, previous: IntArray?, level: Int): IntArray {
    if (level <= 0) return src.copyOf()
    val n = src.size
    val tap = IntArray(n)
    for (i in 0 until n) {
        val a = src[max(0, i - 1)]
        val b = src[i]
        val c = src[min(n - 1, i + 1)]
        tap[i] = (a + 2 * b + c) / 4
    }
    if (level == 1 || previous == null || previous.size != n) return tap
    val factor = if (level == 2) 0.55f else 0.32f
    return IntArray(n) { i -> (previous[i] + (tap[i] - previous[i]) * factor).roundToInt() }
}

/** Peak-hold: keep the previous maximum, decaying by [decay] amplitude units per frame. */
fun updatePeak(current: IntArray, previous: IntArray?, decay: Int = 2): IntArray {
    val n = current.size
    return IntArray(n) { i -> max(current[i], (previous?.getOrNull(i) ?: 0) - decay) }
}
