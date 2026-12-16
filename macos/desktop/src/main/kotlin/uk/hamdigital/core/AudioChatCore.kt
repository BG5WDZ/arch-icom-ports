// SPDX-License-Identifier: GPL-3.0-only
// ARCH-ICOM macOS port (modified from ARCH-ICOM by BG2GA, 2026-12); see LICENSE and NOTICE.md.
// Pure-Kotlin building blocks for the voice-recordings chat page (no Android imports, so they are unit-testable).
// AudioChat (Android wrapper) feeds the received 48 kHz radio audio into AudioChatSegmenter; finished segments are
// written as 16 kHz mono WAV files and listed in the chat-style AudioChatScreen.
package uk.hamdigital.core

/** One saved voice clip shown in the chat-style recorder page. */
data class AudioClip(
    val id: Long,
    val file: String,
    val startedAt: Long,
    val durationMs: Long,
    val sampleRate: Int,
    val freqHz: Long,
    val mode: String,
    val played: Boolean = false,
    val sizeBytes: Long = 0,
)

/** A finished speech segment (PCM16 mono at [sampleRate]) handed to the recorder's writer. */
class PcmClip(val pcm: ShortArray, val startedAtMs: Long, val sampleRate: Int)

/** Streaming mono PCM16 resampler (linear interpolation, state kept across input blocks). */
class Pcm16Resampler(private val toRate: Int) {
    private var fromRate = 0
    private var pos = 0.0
    private var prev: Short = 0

    fun reset(inputRate: Int) {
        fromRate = inputRate
        pos = 0.0
        prev = 0
    }

    fun process(input: ShortArray, n: Int, inputRate: Int): ShortArray {
        if (n <= 0) return ShortArray(0)
        if (inputRate != fromRate) reset(inputRate)
        if (fromRate == toRate) return input.copyOf(n)
        val step = fromRate.toDouble() / toRate
        val cap = ((n - pos).coerceAtLeast(0.0) / step).toInt() + 2
        val out = ShortArray(cap)
        var m = 0
        while (pos < n && m < out.size) {
            val i = pos.toInt()
            val f = pos - i
            val b = input[i.coerceAtMost(n - 1)].toInt()
            val a = if (i <= 0) (if (f > 0.0) prev.toInt() else b) else input[i - 1].toInt()
            out[m++] = (a + (b - a) * f).toInt().toShort()
            pos += step
        }
        pos -= n
        prev = input[n - 1]
        return if (m == out.size) out else out.copyOf(m)
    }
}

/**
 * Splits a continuous mono PCM stream into speech segments using a simple adaptive noise-floor VAD.
 * Feed blocks from one thread; [onClip] is called synchronously when a segment finishes.
 *
 * - Adaptive floor: while quiet, a slow EMA tracks the background noise; speech must rise clearly above it.
 * - A segment starts when a block peak crosses the start threshold.
 * - It ends after [silenceMs] of quiet (trailing silence is trimmed, a short natural tail is kept), or at
 *   [maxClipMs] of continuous audio (which starts a new segment right away).
 * - Segments shorter than [minClipMs] are discarded (clicks, noise spikes).
 */
class AudioChatSegmenter(
    val outputRate: Int = 16_000,
    private val maxClipMs: Int = 30_000,
    private val minClipMs: Int = 800,
    private val silenceMs: Int = 1_200,
    private val onClip: (PcmClip) -> Unit,
) {
    private val resampler = Pcm16Resampler(outputRate)
    private var buffer = ShortArray(outputRate * 4)
    private var count = 0
    private var recording = false
    private var silentOutput = 0
    private var noiseFloor = 0.004f
    private var clipStartMs = 0L
    private var lastNowMs = 0L
    // First ~500 ms of audio is used only to learn the background noise level (so loud steady noise never
    // immediately triggers a recording before the adaptive floor has caught up).
    private var warmRate = 0
    private var warmSamples = 0
    private var warmPeakSum = 0f
    private var warmedUp = false

    val isRecording: Boolean get() = recording

    fun feed(samples: ShortArray, n: Int, inputRate: Int, nowMs: Long) {
        if (n <= 0) return
        lastNowMs = nowMs
        var peak = 0
        for (i in 0 until n) {
            val v = samples[i].toInt()
            val a = if (v < 0) -v else v
            if (a > peak) peak = a
        }
        val level = peak / 32768f
        if (!recording) {
            if (inputRate != warmRate) { warmRate = inputRate; warmSamples = 0; warmPeakSum = 0f; warmedUp = false }
            if (!warmedUp) {
                warmSamples += n
                warmPeakSum += level * n
                if (warmSamples >= inputRate / 2) {
                    noiseFloor = (warmPeakSum / warmSamples).coerceIn(0.001f, 0.03f)
                    warmedUp = true
                }
                return
            }
            if (level < 0.05f) noiseFloor = (noiseFloor * 0.98f + level * 0.02f).coerceIn(0.001f, 0.03f)
            val startThresh = maxOf(0.015f, noiseFloor * 3f)
            if (level >= startThresh) {
                recording = true
                count = 0
                silentOutput = 0
                clipStartMs = nowMs
                resampler.reset(inputRate)
            }
        }
        if (!recording) return
        val out = resampler.process(samples, n, inputRate)
        if (out.isNotEmpty()) append(out, out.size)
        if (out.isNotEmpty()) {
            val stopThresh = maxOf(0.006f, noiseFloor * 1.5f)
            if (level < stopThresh) silentOutput += out.size else silentOutput = 0
        }
        val minSilence = outputRate * silenceMs / 1000
        val maxSamples = outputRate * maxClipMs / 1000
        if (silentOutput >= minSilence) {
            // Trim the long trailing silence but keep 150 ms so the end does not sound cut off.
            val keepTail = outputRate * 150 / 1000
            val trim = (silentOutput - keepTail).coerceIn(0, count)
            count -= trim
            finishClip()
            recording = false
            silentOutput = 0
        } else if (count >= maxSamples) {
            finishClip()
            clipStartMs = nowMs
            silentOutput = 0
        }
    }

    /** End the current segment now (auto-record switched off, app exiting, input rate change). */
    fun flush(nowMs: Long = lastNowMs) {
        if (recording) finishClip()
        recording = false
        silentOutput = 0
        lastNowMs = nowMs
    }

    fun reset() {
        recording = false
        count = 0
        silentOutput = 0
        noiseFloor = 0.004f
        warmRate = 0; warmSamples = 0; warmPeakSum = 0f; warmedUp = false
    }

    private fun append(out: ShortArray, n: Int) {
        if (count + n > buffer.size) {
            var cap = buffer.size * 2
            while (cap < count + n) cap *= 2
            buffer = buffer.copyOf(cap)
        }
        System.arraycopy(out, 0, buffer, count, n)
        count += n
    }

    private fun finishClip() {
        val minSamples = outputRate * minClipMs / 1000
        if (count >= minSamples) {
            onClip(PcmClip(buffer.copyOf(count), clipStartMs, outputRate))
        }
        count = 0
        silentOutput = 0
    }
}

/** 16-bit PCM WAV writer (mono, 16-bit) with a testable byte-array variant. */
object WavPcm16 {
    fun header(sampleRate: Int, dataBytes: Int, channels: Int = 1, bits: Int = 16): ByteArray {
        val byteRate = sampleRate * channels * bits / 8
        val blockAlign = channels * bits / 8
        val out = ByteArray(44)
        fun str(off: Int, text: String) { for (i in text.indices) out[off + i] = text[i].code.toByte() }
        fun le32(off: Int, v: Int) {
            out[off] = (v and 0xFF).toByte(); out[off + 1] = ((v ushr 8) and 0xFF).toByte()
            out[off + 2] = ((v ushr 16) and 0xFF).toByte(); out[off + 3] = ((v ushr 24) and 0xFF).toByte()
        }
        fun le16(off: Int, v: Int) { out[off] = (v and 0xFF).toByte(); out[off + 1] = ((v ushr 8) and 0xFF).toByte() }
        str(0, "RIFF"); le32(4, 36 + dataBytes); str(8, "WAVE"); str(12, "fmt "); le32(16, 16)
        le16(20, 1); le16(22, channels); le32(24, sampleRate); le32(28, byteRate); le16(32, blockAlign); le16(34, bits)
        str(36, "data"); le32(40, dataBytes)
        return out
    }

    fun bytes(samples: ShortArray, count: Int, sampleRate: Int): ByteArray {
        val n = count.coerceIn(0, samples.size)
        val data = ByteArray(n * 2)
        for (i in 0 until n) {
            val v = samples[i].toInt()
            data[2 * i] = (v and 0xFF).toByte()
            data[2 * i + 1] = ((v shr 8) and 0xFF).toByte()
        }
        return header(sampleRate, data.size) + data
    }

    /** Writes the WAV file and returns its size in bytes. */
    fun write(file: java.io.File, samples: ShortArray, count: Int, sampleRate: Int): Long {
        file.parentFile?.mkdirs()
        val bytes = bytes(samples, count, sampleRate)
        file.writeBytes(bytes)
        return bytes.size.toLong()
    }
}

/** Tab-separated index of saved clips (one per line) - simple, fast and unit-testable without org.json. */
object AudioChatIndex {
    fun encode(clips: List<AudioClip>): String = clips.sortedBy { it.startedAt }.joinToString("\n") { c ->
        listOf(c.id, c.file, c.startedAt, c.durationMs, c.sampleRate, c.freqHz, sanitize(c.mode), if (c.played) 1 else 0, c.sizeBytes)
            .joinToString("\t")
    }

    fun decode(text: String): List<AudioClip> = text.lineSequence().mapNotNull { line ->
        if (line.isBlank()) return@mapNotNull null
        val p = line.split('\t')
        if (p.size < 9) return@mapNotNull null
        try {
            AudioClip(
                id = p[0].toLong(), file = p[1], startedAt = p[2].toLong(), durationMs = p[3].toLong(),
                sampleRate = p[4].toInt(), freqHz = p[5].toLong(), mode = p[6], played = p[7] == "1", sizeBytes = p[8].toLong(),
            )
        } catch (_: Exception) { null }
    }.sortedBy { it.startedAt }.toList()

    private fun sanitize(s: String) = s.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ').trim()
}

/**
 * Retention: keep at most [maxClips] and at most [maxBytes] (always keeping at least the newest clip).
 * Returns (kept oldest-first, removed oldest-first).
 */
fun retainClips(clips: List<AudioClip>, maxClips: Int = 300, maxBytes: Long = 300L * 1024 * 1024): Pair<List<AudioClip>, List<AudioClip>> {
    val keep = clips.sortedBy { it.startedAt }.toMutableList()
    val removed = ArrayList<AudioClip>()
    while (keep.size > maxClips || (keep.size > 1 && keep.sumOf { it.sizeBytes } > maxBytes)) {
        removed += keep.removeAt(0)
    }
    return keep to removed
}
