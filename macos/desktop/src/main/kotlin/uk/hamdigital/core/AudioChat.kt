// SPDX-License-Identifier: GPL-3.0-only
// ARCH-ICOM macOS port (modified from ARCH-ICOM by BG2GA, 2026-12); see LICENSE and NOTICE.md.
// Voice recordings (macOS port): incoming radio audio (IcomNet -> AudioIn.netAudio) is split into speech segments by
// AudioChatSegmenter, saved as 16 kHz mono WAV files in the app data directory, and shown in a WeChat-style page
// (AudioChatScreen). The pure segmenter / WAV / index logic lives in AudioChatCore.kt (shared with Android).
package uk.hamdigital.core

import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import uk.hamdigital.rig.Ic705

object AudioChat {
    const val OUTPUT_RATE = 16_000
    private const val MAX_CLIPS = 300
    private const val MAX_BYTES = 300L * 1024 * 1024

    private val writer = Executors.newSingleThreadExecutor { r -> Thread(r, "audio-chat-writer").apply { isDaemon = true } }
    private val segmentLock = Any()

    private val _clips = MutableStateFlow<List<AudioClip>>(emptyList())
    val clips: StateFlow<List<AudioClip>> = _clips
    private val _recording = MutableStateFlow(false)
    val recording: StateFlow<Boolean> = _recording

    @Volatile private var baseDir: File? = null
    @Volatile private var clipsDir: File? = null
    @Volatile private var indexFile: File? = null
    @Volatile private var autoRecord = true
    @Volatile private var nextId = 1L
    private var segmenter: AudioChatSegmenter? = null
    private var lastReportedRecording = false

    /** Prepare storage under <data>/audio_chat and load the saved index. Call once at startup. */
    fun init() {
        if (baseDir != null) return
        val dir = AppEnv.file("audio_chat")
        val clips = File(dir, "clips").apply { mkdirs() }
        baseDir = dir
        clipsDir = clips
        indexFile = File(dir, "index.tsv")
        val loaded = runCatching {
            val f = indexFile
            if (f != null && f.isFile) AudioChatIndex.decode(f.readText()) else emptyList()
        }.getOrDefault(emptyList())
        val existing = loaded.filter { File(clips, it.file).isFile }.sortedBy { it.startedAt }
        _clips.value = existing
        nextId = (existing.maxOfOrNull { it.id } ?: 0L) + 1L
        synchronized(segmentLock) {
            segmenter = AudioChatSegmenter(outputRate = OUTPUT_RATE, onClip = { clip -> onClipReady(clip) })
        }
    }

    /** Turns automatic recording of incoming radio audio on/off. Switching it off saves the current segment first. */
    fun setAutoRecord(enabled: Boolean) {
        if (enabled == autoRecord) return
        if (!enabled) flush()
        autoRecord = enabled
    }

    /** Finish the segment in progress (if any) and save it. */
    fun flush() {
        synchronized(segmentLock) {
            segmenter?.flush()
            lastReportedRecording = false
            _recording.value = false
        }
    }

    /** Feed received radio audio (mono PCM16). Called from AudioIn.netAudio on the network thread; no file IO here. */
    fun onReceivedPcm(samples: ShortArray, n: Int, sampleRate: Int = 48_000) {
        if (!autoRecord || baseDir == null || n <= 0) return
        synchronized(segmentLock) {
            val seg = segmenter ?: return
            try {
                seg.feed(samples, n, sampleRate, System.currentTimeMillis())
            } catch (_: Throwable) {
                return
            }
            val rec = seg.isRecording
            if (rec != lastReportedRecording) {
                lastReportedRecording = rec
                _recording.value = rec
            }
        }
    }

    private fun onClipReady(clip: PcmClip) {
        val dir = clipsDir ?: return
        val id = nextId++
        val state = Ic705.state.value
        val freq = state.freqHz
        val mode = state.modeText.ifBlank { state.mode }
        val startedAt = clip.startedAtMs
        writer.execute {
            try {
                dir.mkdirs()
                val name = "clip_${startedAt}_${id}.wav"
                val file = File(dir, name)
                val size = WavPcm16.write(file, clip.pcm, clip.pcm.size, clip.sampleRate)
                val entry = AudioClip(
                    id = id, file = name, startedAt = startedAt,
                    durationMs = clip.pcm.size * 1000L / clip.sampleRate,
                    sampleRate = clip.sampleRate, freqHz = freq, mode = mode,
                    played = false, sizeBytes = size,
                )
                val (kept, removed) = retainClips(_clips.value + entry, MAX_CLIPS, MAX_BYTES)
                removed.forEach { runCatching { File(dir, it.file).delete() } }
                _clips.value = kept.sortedBy { it.startedAt }
                saveIndex()
            } catch (e: Exception) {
                Log.w("AudioChat", "could not save clip: ${e.message}")
            }
        }
    }

    fun fileFor(clip: AudioClip): File = File(clipsDir ?: File(""), clip.file)

    fun totalBytes(): Long = _clips.value.sumOf { it.sizeBytes }

    fun setPlayed(id: Long) {
        if (_clips.value.none { it.id == id && !it.played }) return
        writer.execute {
            _clips.value = _clips.value.map { if (it.id == id && !it.played) it.copy(played = true) else it }
            saveIndex()
        }
    }

    fun delete(id: Long) {
        writer.execute {
            val clip = _clips.value.firstOrNull { it.id == id } ?: return@execute
            runCatching { File(clipsDir, clip.file).delete() }
            _clips.value = _clips.value.filterNot { it.id == id }
            saveIndex()
        }
    }

    fun deleteAll() {
        writer.execute {
            val dir = clipsDir
            _clips.value.forEach { c -> runCatching { File(dir, c.file).delete() } }
            _clips.value = emptyList()
            saveIndex()
        }
    }

    private fun saveIndex() {
        val f = indexFile ?: return
        runCatching {
            f.parentFile?.mkdirs()
            f.writeText(AudioChatIndex.encode(_clips.value))
        }
    }
}

/** Plays saved WAV clips through JavaSound (converted to the default output line's rate), one at a time. */
object AudioChatPlayer {
    private val _playingId = MutableStateFlow<Long?>(null)
    val playingId: StateFlow<Long?> = _playingId
    private val _positionMs = MutableStateFlow(0L)
    val positionMs: StateFlow<Long> = _positionMs
    val error = MutableStateFlow("")

    private val lock = Any()
    private var thread: Thread? = null
    private var currentStop: AtomicBoolean? = null

    /** Tap the same clip again to stop it; tapping another clip switches playback. */
    fun toggle(clip: AudioClip, file: File) {
        synchronized(lock) {
            if (_playingId.value == clip.id) { stopLocked(); return }
            stopLocked()
            error.value = ""
            if (!file.isFile) { error.value = "录音文件不存在"; return }
            try {
                val opened = uk.hamdigital.audio.DesktopAudio.openOutput()
                val line = opened.line
                val raw = AudioSystem.getAudioInputStream(file)
                val target = AudioFormat(opened.rate.toFloat(), 16, 1, true, false)
                val pcm = if (raw.format.matches(target)) raw else AudioSystem.getAudioInputStream(target, raw)
                val stop = AtomicBoolean(false)
                val myId = clip.id
                val totalMs = clip.durationMs.coerceAtLeast(1L)
                _playingId.value = myId
                _positionMs.value = 0L
                currentStop = stop
                val t = Thread({
                    val buf = ByteArray(4096)
                    try {
                        while (!stop.get()) {
                            val n = pcm.read(buf, 0, buf.size)
                            if (n <= 0) break
                            var off = 0
                            while (off < n && !stop.get()) {
                                val w = line.write(buf, off, n - off)
                                if (w <= 0) break
                                off += w
                            }
                            val playedMs = line.longFramePosition * 1000L / opened.rate
                            _positionMs.value = playedMs.coerceIn(0L, totalMs)
                        }
                        if (!stop.get()) runCatching { line.drain() }
                    } catch (_: Exception) {
                    } finally {
                        runCatching { line.stop() }
                        runCatching { line.close() }
                        runCatching { pcm.close() }
                        runCatching { raw.close() }
                        synchronized(lock) {
                            if (currentStop === stop) {
                                currentStop = null
                                thread = null
                                _playingId.value = null
                                _positionMs.value = 0L
                            }
                        }
                    }
                }, "audio-chat-play").apply { isDaemon = true; start() }
                thread = t
            } catch (e: Exception) {
                error.value = "无法播放：${e.message ?: "文件损坏"}"
                stopLocked()
            }
        }
    }

    fun stop() { synchronized(lock) { stopLocked() } }

    private fun stopLocked() {
        currentStop?.set(true)
        currentStop = null
        val t = thread
        thread = null
        _playingId.value = null
        _positionMs.value = 0L
        if (t != null && t !== Thread.currentThread()) runCatching { t.join(400) }
    }
}
