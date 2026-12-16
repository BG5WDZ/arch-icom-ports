// SPDX-License-Identifier: GPL-3.0-only
// ARCH-ICOM Android (modified from ARCH-ICOM by BG2GA, 2026-12); see LICENSE and NOTICE.md.
// Voice recordings: incoming radio audio (IcomNet -> AudioIn.netAudio) is split into speech segments by
// AudioChatSegmenter, saved as 16 kHz mono WAV files in the app's private storage, and listed in a chat-style page
// (AudioChatScreen). The segmenter / WAV / index logic itself lives in AudioChatCore.kt (pure Kotlin, unit-tested).
package uk.hamdigital.core

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import java.io.File
import java.util.concurrent.Executors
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

    /** Prepare storage and load the saved index. Call once from Application.onCreate(). */
    fun init(ctx: Context) {
        if (baseDir != null) return
        val app = ctx.applicationContext
        val dir = File(app.filesDir, "audio_chat")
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

    /**
     * Feed received radio audio (mono PCM16). Called from AudioIn.netAudio on the network thread; no file IO happens
     * here - finished segments are handed to the writer executor.
     */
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
                android.util.Log.w("AudioChat", "could not save clip: ${e.message}")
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

/** Plays saved clips through MediaPlayer (speech usage), one at a time. */
object AudioChatPlayer {
    private val _playingId = MutableStateFlow<Long?>(null)
    val playingId: StateFlow<Long?> = _playingId
    private val _positionMs = MutableStateFlow(0L)
    val positionMs: StateFlow<Long> = _positionMs
    val error = MutableStateFlow("")

    private val lock = Any()
    private var player: MediaPlayer? = null
    private var ticker: Thread? = null

    /** Tap the same clip again to stop it; tapping another clip switches playback. */
    fun toggle(clip: AudioClip, file: File) {
        synchronized(lock) {
            if (_playingId.value == clip.id) { stopLocked(); return }
            stopLocked()
            error.value = ""
            if (!file.isFile) { error.value = "录音文件不存在"; return }
            try {
                val mp = MediaPlayer()
                mp.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                mp.setDataSource(file.absolutePath)
                mp.prepare()
                mp.setOnCompletionListener {
                    if (player === mp) synchronized(lock) { if (player === mp) stopLocked() }
                }
                mp.setOnErrorListener { _, what, extra ->
                    error.value = "播放失败（$what/$extra）"
                    if (player === mp) synchronized(lock) { if (player === mp) stopLocked() }
                    true
                }
                mp.start()
                player = mp
                _playingId.value = clip.id
                _positionMs.value = 0L
                ticker = Thread({
                    try {
                        while (true) {
                            Thread.sleep(200)
                            val p = synchronized(lock) { if (player === mp) mp else null } ?: break
                            _positionMs.value = runCatching { p.currentPosition.toLong() }.getOrDefault(0L)
                        }
                    } catch (_: InterruptedException) { }
                }, "audio-chat-tick").apply { isDaemon = true; start() }
            } catch (e: Exception) {
                error.value = "无法播放：${e.message ?: "文件损坏"}"
                stopLocked()
            }
        }
    }

    fun stop() { synchronized(lock) { stopLocked() } }

    private fun stopLocked() {
        ticker?.interrupt(); ticker = null
        val p = player
        player = null
        if (p != null) {
            runCatching { if (p.isPlaying) p.stop() }
            runCatching { p.release() }
        }
        _playingId.value = null
        _positionMs.value = 0L
    }
}
