// SPDX-License-Identifier: GPL-3.0-only
// ARCH-ICOM macOS port (modified from ARCH-ICOM by BG2GA, 2026-12); see LICENSE and NOTICE.md.
package uk.hamdigital.core

import java.io.File
import java.nio.file.Files
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import uk.hamdigital.ui.ChatRow
import uk.hamdigital.ui.buildChatRows

class AudioChatTest {
    private fun tone(amp: Int, n: Int = 960) = ShortArray(n) { amp.toShort() }

    private fun segmenter(
        clips: MutableList<PcmClip>,
        maxMs: Int = 30_000,
        minMs: Int = 800,
        silenceMs: Int = 1_200,
    ) = AudioChatSegmenter(outputRate = 16_000, maxClipMs = maxMs, minClipMs = minMs, silenceMs = silenceMs) { clips += it }

    @Test fun resamplerConverts48kTo16kAcrossBlocks() {
        val r = Pcm16Resampler(16_000)
        val a = r.process(tone(1000, 960), 960, 48_000)
        val b = r.process(tone(1000, 960), 960, 48_000)
        assertEquals(320, a.size)
        assertEquals(320, b.size)
        assertTrue(a.all { it.toInt() == 1000 })
        assertTrue(b.all { it.toInt() == 1000 })
        val direct = Pcm16Resampler(16_000).process(tone(1000, 480), 480, 16_000)
        assertEquals(480, direct.size)
    }

    @Test fun silenceAndQuietNoiseProduceNoClip() {
        val clips = mutableListOf<PcmClip>()
        val seg = segmenter(clips)
        var t = 1_000L
        repeat(50) { seg.feed(tone(0), 960, 48_000, t); t += 20 }   // 1 s silence (warms up the noise floor)
        repeat(100) { seg.feed(tone(0), 960, 48_000, t); t += 20 }  // 2 s more silence
        assertTrue(clips.isEmpty())
        assertFalse(seg.isRecording)
        // Steady loud-ish noise (amp 900 ≈ 0.027 full scale): learned as floor, must not start a recording.
        val noisy = AudioChatSegmenter(outputRate = 16_000) { clips += it }
        t = 1_000L
        repeat(150) { noisy.feed(tone(900), 960, 48_000, t); t += 20 }
        assertTrue(clips.isEmpty())
        assertFalse(noisy.isRecording)
    }

    @Test fun speechBurstBecomesOneClipWithTimestampAndDuration() {
        val clips = mutableListOf<PcmClip>()
        val seg = segmenter(clips)
        var t = 10_000L
        repeat(50) { seg.feed(tone(0), 960, 48_000, t); t += 20 }     // 1 s silence
        val burstStart = t
        repeat(100) { seg.feed(tone(4000), 960, 48_000, t); t += 20 } // 2 s speech
        assertTrue(seg.isRecording)
        repeat(100) { seg.feed(tone(0), 960, 48_000, t); t += 20 }    // 2 s silence ends the clip
        assertFalse(seg.isRecording)
        assertEquals(1, clips.size)
        val c = clips[0]
        assertEquals(burstStart, c.startedAtMs)
        assertEquals(16_000, c.sampleRate)
        val dur = c.pcm.size * 1000L / c.sampleRate
        assertTrue("duration $dur", dur in 2_000..2_300)
    }

    @Test fun twoBurstsSeparatedBySilenceBecomeTwoClips() {
        val clips = mutableListOf<PcmClip>()
        val seg = segmenter(clips)
        var t = 1_000L
        repeat(50) { seg.feed(tone(0), 960, 48_000, t); t += 20 }
        repeat(50) { seg.feed(tone(4000), 960, 48_000, t); t += 20 }  // 1 s speech
        repeat(90) { seg.feed(tone(0), 960, 48_000, t); t += 20 }     // 1.8 s silence ends it
        val secondStart = t
        repeat(60) { seg.feed(tone(4000), 960, 48_000, t); t += 20 }  // 1.2 s speech
        repeat(90) { seg.feed(tone(0), 960, 48_000, t); t += 20 }
        assertEquals(2, clips.size)
        assertEquals(secondStart, clips[1].startedAtMs)
    }

    @Test fun longContinuousAudioIsSplitAtMaxLength() {
        val clips = mutableListOf<PcmClip>()
        val seg = segmenter(clips, maxMs = 5_000, minMs = 800)
        var t = 1_000L
        repeat(50) { seg.feed(tone(0), 960, 48_000, t); t += 20 }
        repeat(500) { seg.feed(tone(4000), 960, 48_000, t); t += 20 } // 10 s continuous speech
        assertTrue(clips.size >= 2)
        assertTrue(clips.all { it.pcm.size * 1000L / it.sampleRate <= 5_050L })
        seg.flush()
        assertFalse(seg.isRecording)
    }

    @Test fun veryShortSpikeIsDiscardedAndFlushKeepsLongEnoughPartial() {
        val clips = mutableListOf<PcmClip>()
        val seg = segmenter(clips)
        var t = 1_000L
        repeat(50) { seg.feed(tone(0), 960, 48_000, t); t += 20 }
        repeat(10) { seg.feed(tone(4000), 960, 48_000, t); t += 20 }  // 200 ms spike
        repeat(90) { seg.feed(tone(0), 960, 48_000, t); t += 20 }
        assertTrue(clips.isEmpty())
        // 1.5 s speech, then flush: saved without waiting for the silence timeout.
        repeat(75) { seg.feed(tone(4000), 960, 48_000, t); t += 20 }
        seg.flush()
        assertEquals(1, clips.size)
        val dur = clips[0].pcm.size * 1000L / clips[0].sampleRate
        assertTrue("duration $dur", dur in 1_400..1_700)
    }

    @Test fun wavHeaderAndDataAreValidPcm16Mono() {
        val samples = shortArrayOf(0, 1, -1, 32767, -32768, 1234)
        val wav = WavPcm16.bytes(samples, samples.size, 16_000)
        assertEquals(44 + samples.size * 2, wav.size)
        assertEquals("RIFF", String(wav, 0, 4, Charsets.US_ASCII))
        assertEquals("WAVE", String(wav, 8, 4, Charsets.US_ASCII))
        assertEquals("fmt ", String(wav, 12, 4, Charsets.US_ASCII))
        assertEquals("data", String(wav, 36, 4, Charsets.US_ASCII))
        fun le32(off: Int) = (wav[off].toInt() and 0xFF) or ((wav[off + 1].toInt() and 0xFF) shl 8) or
            ((wav[off + 2].toInt() and 0xFF) shl 16) or ((wav[off + 3].toInt() and 0xFF) shl 24)
        fun le16(off: Int) = (wav[off].toInt() and 0xFF) or ((wav[off + 1].toInt() and 0xFF) shl 8)
        assertEquals(36 + samples.size * 2, le32(4))
        assertEquals(1, le16(20))      // PCM
        assertEquals(1, le16(22))      // mono
        assertEquals(16_000, le32(24))
        assertEquals(32_000, le32(28)) // byte rate
        assertEquals(2, le16(32))      // block align
        assertEquals(16, le16(34))     // bits
        assertEquals(samples.size * 2, le32(40))
        assertEquals(32767, le16(44 + 6))
        assertEquals(0x8000, le16(44 + 8)) // -32768 as unsigned LE
        val dir = Files.createTempDirectory("wavtest").toFile()
        val f = File(dir, "a.wav")
        assertEquals(wav.size.toLong(), WavPcm16.write(f, samples, samples.size, 16_000))
        assertEquals(wav.size.toLong(), f.length())
        dir.deleteRecursively()
    }

    @Test fun indexRoundTripsAndRetentionDropsOldest() {
        val clips = listOf(
            AudioClip(2, "b.wav", 2_000, 1_500, 16_000, 14_074_000, "USB", played = true, sizeBytes = 100),
            AudioClip(1, "a.wav", 1_000, 2_000, 16_000, 7_074_000, "LSB-D", played = false, sizeBytes = 100),
            AudioClip(3, "c.wav", 3_000, 1_000, 16_000, 0, "USB\tX", played = false, sizeBytes = 500),
        )
        val decoded = AudioChatIndex.decode(AudioChatIndex.encode(clips))
        assertEquals(3, decoded.size)
        assertEquals(1L, decoded[0].id)
        assertEquals(true, decoded[1].played)
        assertEquals(2_000L, decoded[0].durationMs)
        assertEquals(100L, decoded[0].sizeBytes)
        assertFalse(decoded[2].mode.contains('\t'))
        // Retention: max 2 clips -> the oldest goes.
        val (kept, removed) = retainClips(clips, maxClips = 2, maxBytes = 10_000)
        assertEquals(listOf(2L, 3L), kept.map { it.id })
        assertEquals(listOf(1L), removed.map { it.id })
        // Byte cap: 700 bytes total with a 650 byte budget -> oldest (100) removed.
        val (k2, r2) = retainClips(clips, maxClips = 99, maxBytes = 650)
        assertEquals(listOf(1L), r2.map { it.id })
        assertEquals(600L, k2.sumOf { it.sizeBytes })
    }

    @Test fun chatRowsAddDaySeparators() {
        val zone = ZoneId.of("UTC")
        val day = LocalDate.of(2026, 12, 16)
        fun at(d: LocalDate, hour: Int, minute: Int) = d.atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()
        val yesterday = day.minusDays(1)
        val clips = listOf(
            AudioClip(1, "a.wav", at(yesterday, 23, 0), 1_000, 16_000, 0, "USB"),
            AudioClip(2, "b.wav", at(day, 9, 0), 1_000, 16_000, 0, "USB"),
            AudioClip(3, "c.wav", at(day, 9, 5), 1_000, 16_000, 0, "USB"),
        )
        val rows = buildChatRows(clips, nowMs = at(day, 12, 0), zone = zone)
        assertEquals(5, rows.size)
        assertEquals("昨天", (rows[0] as ChatRow.Day).label)
        assertEquals("今天", (rows[2] as ChatRow.Day).label)
        assertEquals(listOf(1L, 2L, 3L), rows.filterIsInstance<ChatRow.Bubble>().map { it.clip.id })
    }
}
