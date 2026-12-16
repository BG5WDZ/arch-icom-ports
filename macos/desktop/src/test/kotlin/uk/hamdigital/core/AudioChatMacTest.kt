// SPDX-License-Identifier: GPL-3.0-only
// ARCH-ICOM macOS port (modified from ARCH-ICOM by BG2GA, 2026-12); see LICENSE and NOTICE.md.
package uk.hamdigital.core

import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import uk.hamdigital.audio.DesktopAudio

/** End-to-end test of the macOS recorder wrapper, its storage/index and JavaSound playback (no radio needed). */
class AudioChatMacTest {
    private lateinit var dir: File

    @Before fun setUp() {
        dir = Files.createTempDirectory("archicom-chat").toFile()
        AppEnv.init(dir)
        AudioChat.init()
    }

    @After fun tearDown() {
        runCatching { AudioChatPlayer.stop() }
        runCatching { dir.deleteRecursively() }
    }

    @Test fun incomingSpeechIsRecordedSavedIndexedAndPlayable() {
        val before = AudioChat.clips.value.size
        // 1 s silence (warm up noise floor), 1.2 s speech (amplitude 4000), then 1.6 s silence to end the segment.
        val silence = ShortArray(960)
        val speech = ShortArray(960) { 4000 }
        repeat(50) { AudioChat.onReceivedPcm(silence, 960, 48_000) }
        repeat(60) { AudioChat.onReceivedPcm(speech, 960, 48_000) }
        repeat(80) { AudioChat.onReceivedPcm(silence, 960, 48_000) }
        // The writer thread saves the WAV and updates the StateFlow.
        var waited = 0
        while (AudioChat.clips.value.size <= before && waited < 200) { Thread.sleep(25); waited++ }
        assertEquals(before + 1, AudioChat.clips.value.size)
        val clip = AudioChat.clips.value.last()
        assertTrue("duration ${clip.durationMs}", clip.durationMs in 1_100..1_600)
        val file = AudioChat.fileFor(clip)
        assertTrue(file.isFile)
        assertEquals(file.length(), clip.sizeBytes)
        val head = file.inputStream().use { s -> ByteArray(4).also { s.read(it) } }
        assertEquals("RIFF", String(head, Charsets.US_ASCII))
        // Index written to disk.
        val indexFile = File(dir, "audio_chat/index.tsv")
        assertTrue(indexFile.isFile)
        assertTrue(indexFile.readText().contains(clip.file))
        // Mark played -> persists in index.
        AudioChat.setPlayed(clip.id)
        waited = 0
        while (!AudioChat.clips.value.last().played && waited < 100) { Thread.sleep(20); waited++ }
        assertTrue(AudioChat.clips.value.last().played)
        assertTrue(indexFile.readText().contains("\t1\t"))

        // Playback through JavaSound (skip only if this machine has no audio output device at all).
        assumeTrue("no audio output device", DesktopAudio.outputMixers().isNotEmpty())
        AudioChatPlayer.error.value = ""
        AudioChatPlayer.toggle(clip, file)
        waited = 0
        while (AudioChatPlayer.playingId.value != clip.id && waited < 100) { Thread.sleep(20); waited++ }
        assertEquals(clip.id, AudioChatPlayer.playingId.value)
        waited = 0
        while (AudioChatPlayer.playingId.value != null && waited < 300) { Thread.sleep(20); waited++ }
        assertNull(AudioChatPlayer.playingId.value)
        assertEquals("", AudioChatPlayer.error.value)

        // Delete removes the file and the entry.
        AudioChat.delete(clip.id)
        waited = 0
        while (AudioChat.clips.value.any { it.id == clip.id } && waited < 100) { Thread.sleep(20); waited++ }
        assertFalse(AudioChat.clips.value.any { it.id == clip.id })
        assertFalse(file.exists())
    }
}
