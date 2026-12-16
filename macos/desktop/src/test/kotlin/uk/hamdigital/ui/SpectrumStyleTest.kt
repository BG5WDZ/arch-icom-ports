// SPDX-License-Identifier: GPL-3.0-only
// ARCH-ICOM macOS port (modified from ARCH-ICOM by BG2GA, 2026-12); see LICENSE and NOTICE.md.
package uk.hamdigital.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpectrumStyleTest {
    @Test fun everyPaletteHasACompleteLookupTable() {
        for (palette in ScopePalette.entries) {
            val style = SpectrumStyle.of(palette)
            assertEquals(256, style.waterfallLut.size)
            assertEquals(161, style.amplitudeLut.size)
            assertEquals(0, style.amplitudeLut.first())
            assertEquals(255, style.amplitudeLut.last())
            assertTrue((1 until style.amplitudeLut.size).all { i -> style.amplitudeLut[i - 1] <= style.amplitudeLut[i] })
            assertTrue(style.waterfallLut.all { (it ushr 24) == 0xFF })
        }
        assertEquals(ScopePalette.CLASSIC, ScopePalette.fromId("classic"))
        assertEquals(ScopePalette.TURBO, ScopePalette.fromId("turbo"))
        assertEquals(ScopePalette.CLASSIC, ScopePalette.fromId("nonsense"))
    }

    @Test fun relativeDbMatchesFullScaleAndKnownPoints() {
        assertEquals(0f, relativeDb(160), 0.01f)
        assertEquals(-20f, relativeDb(16), 0.2f)
        assertEquals(160, amplitudeForDb(0f))
        assertEquals(16, amplitudeForDb(-20f))
        assertEquals(0, amplitudeForDb(-80f))
    }

    @Test fun smoothingRemovesSpikesAndLevelZeroIsPassThrough() {
        val raw = intArrayOf(10, 10, 120, 10, 10)
        assertEquals(raw.toList(), smoothAmplitudes(raw, null, 0).toList())
        val low = smoothAmplitudes(raw, null, 1)
        assertTrue(low[2] < 120)
        assertTrue(low[2] > 10)
        // Temporal smoothing lags behind a sudden step.
        val first = smoothAmplitudes(raw, null, 2)
        val second = smoothAmplitudes(intArrayOf(10, 10, 10, 10, 10), first, 2)
        assertTrue(second[2] < first[2])
    }

    @Test fun peakHoldKeepsMaximumAndDecays() {
        val first = updatePeak(intArrayOf(10, 80, 30), null, decay = 2)
        assertEquals(listOf(10, 80, 30), first.toList())
        val second = updatePeak(intArrayOf(20, 60, 10), first, decay = 2)
        assertEquals(listOf(20, 78, 28), second.toList())
        val third = updatePeak(intArrayOf(0, 0, 0), second, decay = 100)
        assertEquals(listOf(0, 0, 0), third.toList())
    }
}
