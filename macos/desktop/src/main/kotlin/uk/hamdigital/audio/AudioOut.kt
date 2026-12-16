// SPDX-License-Identifier: GPL-3.0-only
// ARCH-ICOM macOS port (modified from ARCH-ICOM by BG2GA, 2026-12); see LICENSE and NOTICE.md.
package uk.hamdigital.audio

import javax.sound.sampled.SourceDataLine
import kotlinx.coroutines.flow.MutableStateFlow
import uk.hamdigital.core.Log

/** Plays the radio's receive stream (protocol PCM, typically 12 kHz) through the Mac's audio output. */
object AudioOut {
    private const val TAG = "AudioOut"
    val error = MutableStateFlow<String?>(null)
    @Volatile private var line: SourceDataLine? = null
    @Volatile private var outputRate = 0
    @Volatile private var inputRate = 0
    @Volatile private var paused = false
    private val owners = mutableSetOf<Any>()
    private var resamplePos = 0.0
    private var previous = 0

    @Synchronized
    fun open(owner: Any? = null): String? {
        if (owner != null) owners.add(owner)
        if (line != null) {
            if (paused) {
                runCatching { line?.start() }
                paused = false
            }
            return null
        }
        val opened = try {
            DesktopAudio.openOutput()
        } catch (e: Exception) {
            error.value = "音频输出打开失败：${e.message ?: "没有可用的输出设备"}"
            Log.w(TAG, error.value!!)
            return error.value
        }
        line = opened.line
        outputRate = opened.rate
        inputRate = 0
        paused = false
        resamplePos = 0.0
        previous = 0
        error.value = null
        Log.i(TAG, "音频输出已打开：${opened.rate} Hz")
        return null
    }

    @Synchronized
    fun close(owner: Any? = null) {
        if (owner != null) {
            owners.remove(owner)
            if (owners.isNotEmpty()) return
        } else owners.clear()
        releaseLine()
        error.value = null
    }

    private fun releaseLine() {
        val l = line
        line = null
        outputRate = 0
        inputRate = 0
        paused = false
        resamplePos = 0.0
        previous = 0
        if (l != null) {
            runCatching { l.stop() }
            runCatching { l.flush() }
            runCatching { l.close() }
        }
    }

    /** Pause playback while the app is hidden. */
    @Synchronized
    fun pause() {
        paused = true
        runCatching { line?.stop() }
    }

    /** Resume playback when the app returns. */
    @Synchronized
    fun resume() {
        if (line == null) { open(); return }
        if (paused) {
            val result = runCatching { line?.start() }
            if (result.isSuccess && line?.isRunning == true) {
                paused = false
            } else {
                error.value = "音频输出恢复失败：" + (result.exceptionOrNull()?.message ?: "播放器未进入播放状态")
            }
        }
    }

    /** Accepts protocol receive PCM at its native rate and converts it to the device's working rate. */
    @Synchronized
    fun writePcm(samples: ShortArray, count: Int, sampleRate: Int) {
        if (paused) return
        val out = line ?: return
        if (count <= 0 || outputRate <= 0 || sampleRate <= 0) return
        if (inputRate != sampleRate) {
            inputRate = sampleRate
            resamplePos = 0.0
            previous = 0
        }
        try {
            if (outputRate == sampleRate) {
                writeAvailable(out, samples, count)
                return
            }
            val step = sampleRate.toDouble() / outputRate
            val target = (count / step).toInt() + 1
            val converted = ShortArray(target)
            var at = 0
            var generated = 0
            while (at < count && generated < converted.size) {
                val i = at.coerceAtMost(count - 1)
                val fraction = (resamplePos - at).coerceIn(0.0, 1.0)
                val a = if (at == 0) previous else samples[at - 1].toInt()
                val b = samples[i].toInt()
                converted[generated++] = (a + (b - a) * fraction).toInt().toShort()
                resamplePos += step
                at = resamplePos.toInt()
            }
            resamplePos -= count
            previous = samples[count - 1].toInt()
            writeAvailable(out, converted, generated)
        } catch (e: Exception) {
            error.value = "音频输出异常：${e.message ?: "未知错误"}"
            Log.w(TAG, error.value!!)
            releaseLine()
        }
    }

    fun write12k(samples: ShortArray, count: Int) = writePcm(samples, count, 12000)

    private fun writeAvailable(out: SourceDataLine, data: ShortArray, count: Int) {
        if (!out.isOpen) {
            fail("音频输出已关闭")
            return
        }
        var offsetSamples = 0
        while (offsetSamples < count) {
            val availableBytes = out.available()
            if (availableBytes < 2) break               // buffer full: drop the rest (like the Android non-blocking write)
            val canWriteSamples = minOf(availableBytes / 2, count - offsetSamples)
            val bytes = DesktopAudio.shortsToBytes(data.copyOfRange(offsetSamples, offsetSamples + canWriteSamples), canWriteSamples)
            val written = try {
                out.write(bytes, 0, bytes.size)
            } catch (e: Exception) {
                fail("音频写入失败：${e.message}")
                return
            }
            if (written < 0) { fail("音频写入失败（$written）"); return }
            if (written == 0) break
            offsetSamples += written / 2
        }
    }

    private fun fail(message: String) {
        releaseLine()
        error.value = message
        Log.w(TAG, message)
    }
}
