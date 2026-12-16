// SPDX-License-Identifier: GPL-3.0-only
// ARCH-ICOM macOS port (modified from ARCH-ICOM by BG2GA, 2026-12); see LICENSE and NOTICE.md.
// JavaSound helpers replacing Android's AudioRecord / AudioTrack on macOS.
package uk.hamdigital.audio

import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.DataLine
import javax.sound.sampled.Mixer
import javax.sound.sampled.SourceDataLine
import javax.sound.sampled.TargetDataLine
import uk.hamdigital.core.PrefsStore

internal object DesktopAudio {
    fun format(rate: Int, channels: Int = 1): AudioFormat = AudioFormat(rate.toFloat(), 16, channels, true, false)

    private fun supports(info: Mixer.Info, lineClass: Class<*>): Boolean = runCatching {
        val mixer = AudioSystem.getMixer(info)
        // JavaSound: TargetDataLine (capture) is listed in getTargetLineInfo(), SourceDataLine in getSourceLineInfo().
        (mixer.sourceLineInfo + mixer.targetLineInfo).any { it.lineClass == lineClass }
    }.getOrDefault(false)

    /** Capture (input) devices: mixers offering a TargetDataLine (Default + each hardware/virtual input). */
    fun inputMixers(): List<Mixer.Info> =
        AudioSystem.getMixerInfo().filter { supports(it, TargetDataLine::class.java) }

    /** Playback devices: mixers offering a SourceDataLine. */
    fun outputMixers(): List<Mixer.Info> =
        AudioSystem.getMixerInfo().filter { supports(it, SourceDataLine::class.java) }

    /** Names of selectable capture devices (deduplicated, without the "Port ..." control-only mixers). */
    fun inputDeviceNames(): List<String> =
        inputMixers().map { it.name }.filter { !it.startsWith("Port ") }.distinct()

    private const val PREFS = "arch_desktop_audio"
    private const val KEY_INPUT = "input_device"

    /** User-selected input device name, or "" for the macOS system default input. */
    fun selectedInputDevice(): String = PrefsStore.get(PREFS).getString(KEY_INPUT, "") ?: ""

    fun selectInputDevice(name: String) {
        PrefsStore.get(PREFS).edit().putString(KEY_INPUT, name).commit()
    }

    /** The chosen input mixer, or null to use the system default input. */
    fun selectedInputMixer(): Mixer.Info? {
        val wanted = selectedInputDevice()
        if (wanted.isBlank()) return null
        return inputMixers().firstOrNull { it.name == wanted }
    }

    private fun looksLikeRadio(name: String): Boolean {
        val n = name.lowercase()
        return n.contains("usb") || n.contains("ic-705") || n.contains("ic705") ||
            n.contains("icom") || n.contains("codec")
    }

    fun usbInput(): Mixer.Info? = inputMixers().firstOrNull { looksLikeRadio(it.name) }

    fun usbOutput(): Mixer.Info? = outputMixers().firstOrNull { looksLikeRadio(it.name) }

    data class Opened<T>(val line: T, val rate: Int)

    /** Opens a capture line, preferring [requestedRate]; falls back to 48/44.1/16/12 kHz. */
    fun openInput(requestedRate: Int, mixer: Mixer.Info? = null): Opened<TargetDataLine> {
        var last: Exception? = null
        for (rate in listOf(requestedRate, 48000, 44100, 16000, 12000, 8000).distinct()) {
            try {
                val fmt = format(rate)
                val info = DataLine.Info(TargetDataLine::class.java, fmt)
                val line = if (mixer != null && AudioSystem.getMixer(mixer).isLineSupported(info)) {
                    AudioSystem.getMixer(mixer).getLine(info) as TargetDataLine
                } else {
                    AudioSystem.getLine(info) as TargetDataLine
                }
                line.open(fmt, maxOf(rate / 5 * 2, 4096))
                line.start()
                return Opened(line, rate)
            } catch (e: Exception) {
                last = e
            }
        }
        throw IllegalStateException("无法打开音频输入：${last?.message ?: "没有可用的输入设备"}")
    }

    /** Opens a playback line at one of the common rates (48, 44.1, 24 or 12 kHz). */
    fun openOutput(mixer: Mixer.Info? = null): Opened<SourceDataLine> {
        var last: Exception? = null
        for (rate in listOf(48000, 44100, 24000, 12000)) {
            try {
                val fmt = format(rate)
                val info = DataLine.Info(SourceDataLine::class.java, fmt)
                val line = if (mixer != null && AudioSystem.getMixer(mixer).isLineSupported(info)) {
                    AudioSystem.getMixer(mixer).getLine(info) as SourceDataLine
                } else {
                    AudioSystem.getLine(info) as SourceDataLine
                }
                line.open(fmt, maxOf(rate / 5 * 2, 4096))
                line.start()
                return Opened(line, rate)
            } catch (e: Exception) {
                last = e
            }
        }
        throw IllegalStateException("没有可用的音频输出设备：${last?.message ?: ""}")
    }

    fun shortsToBytes(samples: ShortArray, count: Int): ByteArray {
        val out = ByteArray(count * 2)
        for (i in 0 until count) {
            val v = samples[i].toInt()
            out[2 * i] = (v and 0xFF).toByte()
            out[2 * i + 1] = ((v shr 8) and 0xFF).toByte()
        }
        return out
    }

    fun bytesToShorts(data: ByteArray, samples: Int): ShortArray {
        val out = ShortArray(samples)
        for (i in 0 until samples) {
            out[i] = (((data[2 * i].toInt() and 0xFF) or (data[2 * i + 1].toInt() shl 8))).toShort()
        }
        return out
    }

    /** Linear resampling from one rate to another (used for device rates the capture line actually supports). */
    fun resampleLinear(src: ShortArray, n: Int, fromRate: Int, toRate: Int): ShortArray {
        if (n <= 0) return ShortArray(0)
        if (fromRate == toRate) return src.copyOf(n)
        val outN = maxOf(1, (n.toLong() * toRate / fromRate).toInt())
        val out = ShortArray(outN)
        val step = fromRate.toDouble() / toRate
        for (i in 0 until outN) {
            val pos = i * step
            val a = pos.toInt().coerceIn(0, n - 1)
            val b = (a + 1).coerceIn(0, n - 1)
            val f = pos - a
            out[i] = (src[a] + (src[b] - src[a]) * f).toInt().toShort()
        }
        return out
    }

    /**
     * Reads exactly [samples] 16-bit samples from the capture line; returns how many were read (blocking).
     * A line that repeatedly returns 0 bytes (stalled Bluetooth/HFP switch, closed device, ...) must not busy-spin:
     * after ~20 ms without data this returns 0 so the caller can re-check its stop/session flag.
     */
    fun readShorts(line: TargetDataLine, buf: ShortArray, samples: Int = buf.size): Int {
        val bytes = ByteArray(samples * 2)
        var got = 0
        var idle = 0
        while (got < bytes.size) {
            val n = line.read(bytes, got, bytes.size - got)
            if (n < 0) return if (got > 0) got / 2 else n
            if (n == 0) {
                if (++idle > 20) return 0
                try {
                    Thread.sleep(1)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    return 0
                }
                continue
            }
            idle = 0
            got += n
        }
        val s = bytesToShorts(bytes, got / 2)
        System.arraycopy(s, 0, buf, 0, s.size)
        return s.size
    }
}
