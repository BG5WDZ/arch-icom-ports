// SPDX-License-Identifier: GPL-3.0-only
// ARCH-ICOM macOS port (modified from ARCH-ICOM by BG2GA, 2026-12); see LICENSE and NOTICE.md.
package uk.hamdigital.audio

import javax.sound.sampled.TargetDataLine
import kotlin.math.min

/** Local microphone capture for ICOM WLAN transmit audio (JavaSound desktop port). */
internal object TxMic {
    data class Profile(val name: String, val rate: Int)
    data class Capture(val record: TargetDataLine, val profile: Profile) {
        val frameSamples: Int get() = maxOf(1, profile.rate / 50)
    }

    @Volatile var lastError: String = ""

    /** Open the selected input device (or the macOS system default when none is chosen). */
    fun open(): Capture? {
        lastError = ""
        val mixer = DesktopAudio.selectedInputMixer()
        try {
            val opened = DesktopAudio.openInput(48_000, mixer)
            val name = mixer?.name ?: "默认输入"
            return Capture(opened.line, Profile("$name@${opened.rate}", opened.rate))
        } catch (e: Exception) {
            lastError = "麦克风初始化失败（${e.message ?: "没有可用的输入设备"}）"
            return null
        }
    }

    /** Convert a captured frame to the ICOM 12 kHz PCM16 stream. */
    fun downsampleTo12k(input: ShortArray, n: Int, rate: Int): ShortArray {
        if (n <= 0) return ShortArray(0)
        if (rate == 12_000) return input.copyOf(min(n, input.size))
        val step = rate.toDouble() / 12_000.0
        val outN = maxOf(1, (n / step).toInt())
        val out = ShortArray(outN)
        for (i in 0 until outN) {
            val start = (i * step).toInt().coerceIn(0, n - 1)
            val end = ((i + 1) * step).toInt().coerceIn(start + 1, n)
            var sum = 0
            for (j in start until end) sum += input[j]
            out[i] = (sum / (end - start)).toShort()
        }
        return out
    }
}
