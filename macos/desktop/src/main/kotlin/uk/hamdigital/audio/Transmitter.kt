// SPDX-License-Identifier: GPL-3.0-only
// ARCH-ICOM macOS port (modified from ARCH-ICOM by BG2GA, 2026-12); see LICENSE and NOTICE.md.
// Transmitting: keys the radio over CI-V (PTT), sends the audio over the network protocol (12 kHz floats), and unkeys
// it. One transmission at a time, on its own thread. Safety: nothing is sent unless the radio's CI-V is connected (so
// PTT can be released), a callsign is set and the transmit licence was confirmed; a watchdog ends any transmission
// after 2 minutes 10 s; Halt stops at once. The link is checked again when keying and all through.
// macOS port: the USB-sound-card transmit path is not available (network transport only).
package uk.hamdigital.audio

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import uk.hamdigital.core.PttLock
import uk.hamdigital.core.TxControl
import uk.hamdigital.rig.Ic705
import uk.hamdigital.rig.IcomNet
import uk.hamdigital.rig.RigState
import javax.sound.sampled.Mixer

object Transmitter {
    private val _on = MutableStateFlow(false)         // transmitting now
    val on: StateFlow<Boolean> = _on
    val lastError = MutableStateFlow("")              // why the last transmission did not happen
    @Volatile private var stop = false                // Halt
    @Volatile private var thread: Thread? = null      // the transmission
    @Volatile var owner = ""; private set             // the mode sending (tag)
    val threadRunning: Boolean get() = thread != null || streamOn
    private const val WATCHDOG_MS = 130_000L          // longest allowed transmission

    /** The radio's (or any) USB sound card's output, if one is plugged in (informational on macOS). */
    fun usbOutput(): Mixer.Info? = DesktopAudio.usbOutput()

    /** Why sending is not possible now, or null if it is. */
    fun blocked(callsign: String): String? = when {
        uk.hamdigital.core.TxSafety.inCommunicationMode() -> "通话中禁止发射"
        PttLock.locked.value -> "PTT 已锁定，请先解锁"
        callsign.isBlank() -> "请先在设置中填写呼号"
        !TxControl.licensed -> "请先在设置中确认发射许可提示"
        Ic705.state.value.link != RigState.Link.CONNECTED -> "${Ic705.model.value.displayName} 控制链路未连接，无法发射"
        !IcomNet.radioStateReady() -> "正在读取电台状态，请稍候"
        !Ic705.model.value.canTransmit(Ic705.state.value.freqHz, Ic705.state.value.mode) -> "当前频率/模式不允许发射"
        !Ic705.net -> "macOS 版需要通过电台网络连接发射"
        !IcomNet.transmitPathReady() -> "${Ic705.model.value.displayName} 音频通道尚未就绪"
        else -> null
    }

    /**
     * Send [audio] ([rate] Hz mono) starting at [startAtMs] (UTC epoch ms; 0 = now): PTT on, the audio, PTT off.
     * [tag] is the mode sending. [onDone] runs afterwards (true if it was all sent). Returns false (with lastError
     * set) if it cannot start.
     */
    fun send(callsign: String, audio: ShortArray, rate: Int, startAtMs: Long = 0, tag: String = "", onDone: (Boolean) -> Unit = {}, expectedGeneration: Long = -1L): Boolean = synchronized(streamLock) {
        blocked(callsign)?.let { lastError.value = it; return false } // safety first
        if (thread != null || streamOn) { lastError.value = "已有发射任务"; return false }
        val txToken = TxControl.beginTxIfCurrent(expectedGeneration) ?: run {
            lastError.value = "发射已取消，未启动"
            return false
        }
        if (!acquireOneShotFocus(txToken)) {
            TxControl.cancelTx()
            lastError.value = "音频通道被其他应用占用，未发射"
            return false
        }
        owner = tag
        startOneShotWatchdog(txToken, maxOf(WATCHDOG_MS, audio.size * 1000L / rate + 10_000L))
        return sendNet(audio, rate, startAtMs, onDone, txToken) // over WiFi / network
    }

    /** Over the network: PTT (which opens the transmit stream), the audio as 12 kHz floats, then PTT off. */
    private fun sendNet(audio: ShortArray, rate: Int, startAtMs: Long, onDone: (Boolean) -> Unit, txToken: Long): Boolean {
        stop = false; lastError.value = ""
        val n = (audio.size.toLong() * 12000 / rate).toInt() // samples at 12 kHz
        val f = FloatArray(n) { i -> val p = i.toDouble() * rate / 12000; val k = p.toInt(); val a = audio[minOf(k, audio.size - 1)]; val b = audio[minOf(k + 1, audio.size - 1)]; ((a + (b - a) * (p - k)) / 32768.0).toFloat() } // resampled
        thread = Thread({
            var ok = false
            try {
                val wait = startAtMs - System.currentTimeMillis() - 60; if (wait > 0) Thread.sleep(wait) // key 60 ms before
                if (stop || !TxControl.isCurrent(txToken)) return@Thread
                val link = IcomNet.rig // the link it goes out on
                if (link == null || !IcomNet.radioStateReady() || !IcomNet.transmitPathReady()) { lastError.value = "${Ic705.model.value.displayName} 参数或音频/控制通道未就绪，未发送"; return@Thread }
                val keyedNow = synchronized(streamLock) {
                    if (stop || PttLock.locked.value || !TxControl.isCurrent(txToken)) false
                    else if (!Ic705.ptt(true)) false else { keyed(true); true }
                }
                if (!keyedNow) { lastError.value = "PTT 已锁定、发射已取消或指令未发送"; return@Thread }
                Thread.sleep(60)
                if (!IcomNet.sendAudio(f)) { lastError.value = "${Ic705.model.value.displayName} 音频通道未就绪，已停止发射"; return@Thread }
                val end = System.currentTimeMillis() + n * 1000L / 12000 + 200
                var lastPackets = IcomNet.oneShotPackets()
                var lastProgressMs = System.currentTimeMillis()
                var dropped = false
                while (!stop && System.currentTimeMillis() < end) {
                    if (!TxControl.isCurrent(txToken) || IcomNet.rig !== link || !IcomNet.txAudioReady()) {
                        dropped = true; lastError.value = "${Ic705.model.value.displayName} 音频链路中断，已停止发射"; break
                    }
                    val now = System.currentTimeMillis()
                    val packets = IcomNet.oneShotPackets()
                    if (packets != lastPackets) { lastPackets = packets; lastProgressMs = now }
                    else if (now - lastProgressMs > 750L) { dropped = true; lastError.value = "${Ic705.model.value.displayName} TX 音频流停滞，已停止发射"; break }
                    if (!IcomNet.oneShotActive() && now < end - 500L) {
                        dropped = true; lastError.value = "${Ic705.model.value.displayName} TX 音频线程提前退出，已停止发射"; break
                    }
                    Thread.sleep(20)
                }
                ok = !stop && !dropped
            } catch (e: Exception) { lastError.value = "发射失败：${e.message ?: "未知错误"}" }
            finally {
                forcePttOff()
                stopOneShotWatchdog()
                releaseOneShotFocus()
                keyed(false); thread = null; onDone(ok)
            }
        }, "tx-net").apply { priority = Thread.MAX_PRIORITY; start() }
        return true
    }

    private val sent = ArrayDeque<LongArray>()        // the last few transmissions: [keyed, unkeyed] UTC ms (unkeyed MAX while on)

    private fun keyed(on: Boolean) {                  // PTT on / off: noted for sentDuring
        synchronized(sent) {
            if (on) { sent.addLast(longArrayOf(System.currentTimeMillis(), Long.MAX_VALUE)); while (sent.size > 8) sent.removeFirst() }
            else sent.lastOrNull()?.let { if (it[1] == Long.MAX_VALUE) it[1] = System.currentTimeMillis() }
        }
        _on.value = on
    }

    /** Whether the app transmitted at any time from [fromMs] to [toMs] (UTC ms). */
    fun sentDuring(fromMs: Long, toMs: Long): Boolean = synchronized(sent) { sent.any { it[0] < toMs && it[1] > fromMs } }

    // ---- A stream: audio made as it goes (voice while the talk button is held) ----
    @Volatile private var streamOn = false            // streaming now
    private var streamRate = 8000                     // the stream's sample rate
    private var rsT = 0.0; private var rsPrev: Short = 0 // resampling to 12 kHz (position, last sample)
    private var streamWatch: java.util.Timer? = null  // the time-out and the link check
    private var oneShotWatch: java.util.Timer? = null
    private const val STREAM_MAX_MS = 120_000L        // longest voice stream (2 minutes): a stuck PTT releases here
    private val streamLock = Any()
    @Volatile private var streamWriteCount = 0L
    @Volatile private var streamSourceToken = 0L

    /** Key the radio for a stream of [rate] Hz audio from mode [tag] (then streamWrite, stopStream). False (with
     *  lastError) if it cannot start - the same checks as send. */
    fun startStream(callsign: String, rate: Int, tag: String, sourceToken: Long = 0L): Boolean = synchronized(streamLock) {
        blocked(callsign)?.let { lastError.value = it; return false }
        if (thread != null || streamOn) { lastError.value = "已有发射任务"; return false }
        if (!IcomNet.streamAvailable()) { lastError.value = "${Ic705.model.value.displayName} 音频/CI-V 通道未就绪"; return false }
        val txToken = TxControl.beginTx()
        if (!acquireStreamFocus(txToken)) {
            TxControl.cancelTx()
            lastError.value = "音频通道被其他应用占用，未发射"
            return false
        }
        owner = tag
        stop = false; lastError.value = ""; streamRate = rate; rsT = 0.0; rsPrev = 0
        streamWriteCount = 0L; streamSourceToken = sourceToken; streamGeneration = txToken
        val link = IcomNet.rig
        try {
            if (PttLock.locked.value || !TxControl.isCurrent(txToken)) throw IllegalStateException("PTT 已锁定")
            if (!IcomNet.streamStart()) throw IllegalStateException("TX 音频流启动失败")
            if (!Ic705.ptt(true)) throw IllegalStateException("PTT 指令未发送")
            if (!IcomNet.streamHealthy()) throw IllegalStateException("TX 音频流未进入运行状态")
            streamOn = true
            keyed(true)
        } catch (e: Exception) {
            streamOn = false
            IcomNet.streamStop(); IcomNet.forceUnkey()
            keyed(false)
            releaseStreamFocus()
            lastError.value = "发射启动失败：" + (e.message ?: "未知错误")
            return false
        }
        val startMs = System.currentTimeMillis()
        var lastTxPackets = -1L
        var lastTxProgressMs = startMs
        var lastWrites = -1L
        var lastWriteProgressMs = startMs
        streamWatch = java.util.Timer("tx-stream", true).apply {
            schedule(object : java.util.TimerTask() { override fun run() {
                val now = System.currentTimeMillis()
                val packets = IcomNet.streamPackets()
                if (packets != lastTxPackets) {
                    lastTxPackets = packets
                    lastTxProgressMs = now
                }
                val writes = streamWriteCount
                if (writes != lastWrites) {
                    lastWrites = writes
                    lastWriteProgressMs = now
                }
                val why = when {
                    now - startMs > STREAM_MAX_MS -> "发射超过 2 分钟，已自动停止"
                    !TxControl.isCurrent(streamGeneration) -> "发射已被安全机制停止"
                    IcomNet.rig !== link || !IcomNet.loggedIn || !IcomNet.streamHealthy() -> "${Ic705.model.value.displayName} TX 音频链路中断，已停止发射"
                    now - lastTxProgressMs > 750L -> "${Ic705.model.value.displayName} TX 音频流停滞，已停止发射"
                    now - lastWriteProgressMs > 750L -> "音频源中断，已停止发射"
                    else -> null
                }
                if (why != null) { lastError.value = why; stopStream() }
            } }, 200, 200)
        }
        true
    }

    /** The stream's next samples (at its rate). */
    fun streamWrite(s: ShortArray, n: Int = s.size) {
        if (!streamOn) return
        streamWriteCount++
        // A 12 kHz stream is already at the ICOM rate: push it without resampling.
        if (streamRate == 12_000) {
            IcomNet.streamPush(s, n)
            return
        }
        val step = streamRate / 12000.0; val out = ShortArray((n / step).toInt() + 2); var m = 0
        for (i in 0 until n) { val cur = s[i]
            while (rsT <= 1.0 && m < out.size) { out[m++] = (rsPrev + (cur - rsPrev) * rsT).toInt().toShort(); rsT += step }
            rsT -= 1.0; rsPrev = cur }
        IcomNet.streamPush(out, m)
    }
    @Volatile private var streamGeneration = 0L

    /** Wait (up to 3 s) until the audio written so far has gone out to the radio - before stopStream. */
    fun drainStream() {
        val until = System.currentTimeMillis() + 3000
        while (streamOn && System.currentTimeMillis() < until) {
            if (IcomNet.streamQueued() <= 0) break
            Thread.sleep(20)
        }
        if (streamOn) Thread.sleep(60)
    }

    /** End the stream: always force PTT off, even if the stream was already marked stopped. */
    fun stopStream(expectedOwner: String? = null, expectedSourceToken: Long? = null) {
        var stopped = false
        var sourceToken = 0L
        synchronized(streamLock) {
            if (expectedOwner != null && owner != expectedOwner) return
            if (expectedSourceToken != null && streamSourceToken != expectedSourceToken) return
            sourceToken = streamSourceToken
            val wasOn = streamOn
            streamOn = false; streamWatch?.cancel(); streamWatch = null
            if (wasOn) IcomNet.streamStop()
            IcomNet.forceUnkey()
            keyed(false)
            releaseStreamFocus()
            streamSourceToken = 0L
            stopped = true
        }
        if (stopped) VoiceTx.cancelCapture(sourceToken)
    }

    // Audio focus is an Android concept; on macOS these are no-ops that always succeed.
    private fun acquireStreamFocus(sourceToken: Long): Boolean = true
    private fun releaseStreamFocus() {}
    private fun acquireOneShotFocus(txToken: Long): Boolean = true
    private fun releaseOneShotFocus() {}

    private fun forcePttOff() {
        if (Ic705.net) IcomNet.forceUnkey() else repeat(2) { Ic705.ptt(false) }
    }
    private fun startOneShotWatchdog(txToken: Long, durationMs: Long) {
        stopOneShotWatchdog()
        oneShotWatch = java.util.Timer("tx-one-shot-watch", true).apply {
            schedule(object : java.util.TimerTask() {
                override fun run() {
                    if (!TxControl.isCurrent(txToken)) return
                    TxControl.cancelTx()
                    stop = true
                    forcePttOff()
                    keyed(false)
                    thread?.interrupt()
                }
            }, maxOf(1_000L, durationMs))
        }
    }

    private fun stopOneShotWatchdog() {
        oneShotWatch?.cancel()
        oneShotWatch = null
    }
    /** Streaming now. */
    val streaming get() = streamOn

    /** Stop transmitting now (and drop a transmission waiting to start, or end a stream). */
    fun halt() {
        var shouldStopStream = false
        synchronized(streamLock) {
            TxControl.cancelTx(); stop = true
            shouldStopStream = streamOn
            forcePttOff()
            releaseOneShotFocus()
            thread?.interrupt()
        }
        if (shouldStopStream) stopStream()
    }
}
