// SPDX-License-Identifier: GPL-3.0-only
// ARCH-ICOM macOS port (modified from ARCH-ICOM by BG2GA, 2026-12); see LICENSE and NOTICE.md.
package uk.hamdigital.audio

import javax.sound.sampled.TargetDataLine
import kotlinx.coroutines.flow.MutableStateFlow
import uk.hamdigital.core.Settings
import uk.hamdigital.rig.Ic705

object VoiceTx {
    val active = MutableStateFlow(false)
    val lastError = MutableStateFlow("")

    private val lock = Any()
    private var recorder: TargetDataLine? = null
    private var thread: Thread? = null
    private var session = 0L

    fun start(settings: Settings): Boolean = synchronized(lock) {
        if (active.value) {
            lastError.value = "已有发射任务"
            return false
        }
        lastError.value = ""
        Transmitter.blocked(settings.callsign)?.let { why ->
            lastError.value = why
            return false
        }
        val mySession = ++session
        val capture = TxMic.open()
        val input = capture?.record
        if (capture == null || input == null) {
            lastError.value = TxMic.lastError.ifBlank { "麦克风初始化失败" }
            return false
        }
        if (!Transmitter.startStream(settings.callsign, 12000, "VOICE", mySession) || !Transmitter.streaming) {
            runCatching { input.stop() }
            runCatching { input.close() }
            lastError.value = Transmitter.lastError.value.ifBlank { "PTT 启动失败" }
            return false
        }
        recorder = input
        active.value = true
        thread = Thread({
            val captured = ShortArray(capture.frameSamples)
            try {
                while (active.value && session == mySession) {
                    val n = DesktopAudio.readShorts(input, captured, captured.size)
                    if (n < 0) throw IllegalStateException("AudioInput.read=$n")
                    if (n == 0) { Thread.sleep(2); continue }
                    if (active.value && session == mySession) {
                        val pcm = TxMic.downsampleTo12k(captured, n, capture.profile.rate)
                        val gain = uk.hamdigital.core.TxControl.txLevel.coerceIn(0f, 1f)
                        if (gain < 0.999f) {
                            for (i in pcm.indices) pcm[i] = (pcm[i] * gain).toInt().coerceIn(-32768, 32767).toShort()
                        }
                        Transmitter.streamWrite(pcm, pcm.size)
                    }
                }
            } catch (e: Exception) {
                if (active.value && session == mySession) {
                    lastError.value = "麦克风中断，已停止发射：" + (e.message ?: "未知错误")
                    stopSession(mySession, releaseTransmitter = true)
                }
            }
        }, "arch705-voice-tx").also { it.start() }
        true
    }

    fun stop() {
        val current = synchronized(lock) { session }
        stopSession(current, releaseTransmitter = true)
    }

    internal fun currentSession(): Long = synchronized(lock) { session }

    internal fun owns(expected: Long): Boolean = synchronized(lock) {
        expected > 0L && session == expected && active.value
    }

    internal fun stopOwned(expected: Long) {
        if (expected > 0L) stopSession(expected, releaseTransmitter = true)
    }

    internal fun release(expected: Long) {
        if (expected <= 0L) stop() else stopSession(expected, releaseTransmitter = true)
    }

    internal fun cancelCapture(expected: Long = -1L) {
        if (expected <= 0L) return
        stopSession(expected, releaseTransmitter = false)
    }

    private fun stopSession(expected: Long, releaseTransmitter: Boolean) {
        val input: TargetDataLine?
        val oldThread: Thread?
        var wasStreaming = false
        var stoppedSession = 0L
        synchronized(lock) {
            if (session != expected) return
            active.value = false
            session++
            stoppedSession = session
            input = recorder
            recorder = null
            oldThread = thread
            thread = null
            oldThread?.interrupt()
            wasStreaming = Transmitter.streaming
        }
        runCatching { input?.stop() }
        runCatching { input?.close() }
        if (releaseTransmitter) {
            if (wasStreaming) Transmitter.stopStream("VOICE", expected)
            else if (synchronized(lock) { session == stoppedSession }) {
                if (Ic705.net) uk.hamdigital.rig.IcomNet.forceUnkey() else Ic705.ptt(false)
            }
        }
        if (oldThread !== Thread.currentThread()) runCatching { oldThread?.join(300) }
    }
}
