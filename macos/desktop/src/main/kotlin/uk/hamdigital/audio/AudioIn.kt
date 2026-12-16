// SPDX-License-Identifier: GPL-3.0-only
// ARCH-ICOM macOS port (modified from ARCH-ICOM by BG2GA, 2026-12); see LICENSE and NOTICE.md.
// Receive audio for the open page, on its own thread: the radio's audio over WiFi (IcomNet), or a local
// microphone / USB sound card through JavaSound. WiFi audio arrives at 48 kHz and is converted to the rate the
// page asked for. (Desktop port of the Android AudioRecord implementation.)
package uk.hamdigital.audio

import java.util.concurrent.atomic.AtomicBoolean
import javax.sound.sampled.Mixer
import javax.sound.sampled.TargetDataLine
import kotlinx.coroutines.flow.MutableStateFlow
import uk.hamdigital.core.AudioChoice
import kotlin.math.abs

object AudioIn {
    private data class CaptureRequest(
        val who: Any,
        val choice: AudioChoice,
        val sampleRate: Int,
        val block: Int,
        val sink: (ShortArray, Int) -> Unit,
    )
    private var lastCapture: CaptureRequest? = null
    private var backgroundPaused = false
    @Volatile var running = false; private set        // capturing
    @Volatile var level = 0f; private set             // input peak, 0..1 of full scale (fast up, slow down)
    @Volatile var sourceName = ""; private set        // where the audio is from, for the page's status line
    @Volatile var wifi = false; private set           // the audio comes over the WiFi link
    @Volatile var rate = 0; private set               // sample rate now (Hz)
    private var thread: Thread? = null
    @Volatile private var activeRecord: TargetDataLine? = null
    private var activeStop = AtomicBoolean(false)
    @Volatile var owner: Any? = null; private set     // the page that started it (only it stops it)
    val captureError = MutableStateFlow<String?>(null)

    /** Desktop: no runtime microphone permission is needed. */
    fun allowed(): Boolean = true

    /** The radio's (or any) USB sound card's input, if one is plugged in. */
    fun usbInput(): Mixer.Info? = DesktopAudio.usbInput()

    /** A USB device's name ("IC-705" when it is the radio). */
    fun usbName(d: Mixer.Info) = d.name.ifBlank { "USB audio" }

    /**
     * Start capturing [sampleRate] Hz mono 16-bit audio in blocks of [block] samples, each handed to [sink] on the
     * capture thread; [who] is the page asking (see stop). Returns null when running, else what went wrong.
     */
    @Synchronized
    fun start(who: Any, choice: AudioChoice, sampleRate: Int, block: Int, sink: (ShortArray, Int) -> Unit): String? {
        if (!stopNow()) return "上一路音频仍在退出，请稍后重试"
        val useWifi = choice == AudioChoice.WIFI || (choice == AudioChoice.AUTO && uk.hamdigital.rig.IcomNet.loggedIn)
        if (useWifi) {             // the radio's audio over WiFi (IcomNet): no recording here
            lastCapture = null
            backgroundPaused = false
            captureError.value = null
            synchronized(netLock) {
                generation++
                netSink = sink; netBlock = ShortArray(block); netFill = 0; netPos = 0.0; netStep = 48000.0 / sampleRate
                netLast = 0
            }
            sourceName = "${uk.hamdigital.rig.Ic705.model.value.displayName} (WiFi)"; rate = sampleRate; owner = who; running = true; wifi = true
            return null
        }
        wifi = false
        val usb = if (choice == AudioChoice.MIC) null else usbInput() // the radio's sound card?
        if (choice == AudioChoice.USB && usb == null) return "未发现 ${uk.hamdigital.rig.Ic705.model.value.displayName} USB 音频，请连接 USB 线或在设置中选择网络音频"
        val opened = try {
            DesktopAudio.openInput(sampleRate, usb)
        } catch (e: Exception) {
            return e.message ?: "无法打开音频输入"
        }
        val rec = opened.line
        sourceName = if (usb != null) "${usbName(usb)} (USB)" else "本机麦克风" // for the status line
        rate = sampleRate; owner = who; running = true
        lastCapture = CaptureRequest(who, choice, sampleRate, block, sink)
        backgroundPaused = false
        captureError.value = null
        val stopFlag = AtomicBoolean(true)
        activeStop = stopFlag
        activeRecord = rec
        val myGeneration = generation
        thread = Thread({
            val inRate = opened.rate
            val inBlock = if (inRate == sampleRate) block else ((block.toLong() * inRate / sampleRate).toInt()).coerceAtLeast(1)
            val inBuf = ShortArray(inBlock)
            val buf = ShortArray(block)
            try {
                while (stopFlag.get() && generation == myGeneration) {
                    val n = DesktopAudio.readShorts(rec, inBuf, inBlock)
                    if (n < 0) {
                        captureError.value = "音频输入读取失败（$n）"
                        break
                    }
                    if (n == 0 || !stopFlag.get() || generation != myGeneration) continue
                    val out = if (inRate == sampleRate) {
                        System.arraycopy(inBuf, 0, buf, 0, n)
                        n
                    } else {
                        val converted = DesktopAudio.resampleLinear(inBuf, n, inRate, sampleRate)
                        val count = minOf(converted.size, block)
                        System.arraycopy(converted, 0, buf, 0, count)
                        count
                    }
                    var peak = 0
                    for (i in 0 until out) { val v = abs(buf[i].toInt()); if (v > peak) peak = v }
                    val l = peak / 32768f
                    if (generation == myGeneration) level = if (l > level) l else level * 0.95f
                    synchronized(netLock) { if (stopFlag.get() && generation == myGeneration) sink(buf, out) }
                }
            } catch (e: Exception) {
                if (generation == myGeneration) captureError.value = "音频输入异常：${e.message ?: "未知错误"}"
            } finally {
                stopFlag.set(false)
                runCatching { rec.stop() }
                runCatching { rec.close() }
                if (generation == myGeneration) {
                    level = 0f
                    running = false
                }
            }
        }, "audio-in").apply { priority = Thread.MAX_PRIORITY; start() }
        return null
    }

    /** Stop, if [who] started it (a page closing must not stop the next page's capture). */
    @Synchronized
    fun stop(who: Any) {
        if (owner === who || lastCapture?.who === who) {
            lastCapture = null
            backgroundPaused = false
            stopNow()
        }
    }

    /** Stop all receive capture when the user actually exits the app. */
    @Synchronized
    fun shutdown() {
        lastCapture = null
        backgroundPaused = false
        stopNow()
    }

    /** Stop local microphone/USB capture while the app is hidden. WiFi audio is not recorded here. */
    fun pauseForBackground() {
        if (wifi || !running) return
        backgroundPaused = true
        stopNow()
    }

    /** Restart the last local microphone/USB capture after returning. */
    fun resumeAfterBackground() {
        if (!backgroundPaused) return
        val request = lastCapture ?: return
        start(request.who, request.choice, request.sampleRate, request.block, request.sink)
    }

    @Synchronized
    private fun stopNow(): Boolean {
        val rec: TargetDataLine?
        synchronized(netLock) {
            running = false
            generation++
            activeStop.set(false)
            activeStop = AtomicBoolean(false)
            rec = activeRecord
            activeRecord = null
            netSink = null
            netFill = 0
        }
        runCatching { rec?.stop() }
        runCatching { rec?.close() }
        val old = thread
        old?.join(200)
        if (old?.isAlive == true) {
            thread = old
            return false
        }
        thread = null
        owner = null
        level = 0f
        return true
    }

    // ---- WiFi audio (IcomNet hands it in on its network thread): 48 kHz, converted to the page's rate ----
    @Volatile private var netSink: ((ShortArray, Int) -> Unit)? = null // the page's decoder and waterfall
    private val netLock = Any()
    @Volatile private var generation = 0L
    private var netBlock = ShortArray(0); private var netFill = 0      // the block being filled
    private var netPos = 0.0; private var netStep = 1.0                // resampling: position in the input, input samples a output sample
    private var netInputRate = 48000
    private var netLast: Short = 0                                    // the previous input sample (for interpolation across packets)

    /** Receive audio from the radio over WiFi. */
    fun netAudio(s: ShortArray, n: Int, sampleRate: Int = 48000) {
        uk.hamdigital.core.AudioChat.onReceivedPcm(s, n, sampleRate) // save incoming radio speech for the voice-records page
        val sink = netSink ?: return
        val completed = ArrayList<ShortArray>(2)
        synchronized(netLock) {
            if (!running || generation == 0L || n == 0 || netBlock.isEmpty()) return
            if (netInputRate != sampleRate) {
                netInputRate = sampleRate
                netStep = sampleRate.toDouble() / rate.coerceAtLeast(1)
                netPos = 0.0
                netLast = 0
            }
            var peak = 0
            for (i in 0 until n) { val v = abs(s[i].toInt()); if (v > peak) peak = v }
            val l = peak / 32768f
            level = if (l > level) l else level * 0.95f
            while (netPos < n) {
                val i = netPos.toInt()
                val f = netPos - i
                val a = if (i == 0) { if (f > 0.0) netLast.toInt() else s[0].toInt() } else s[i - 1].toInt()
                val b = s[i].toInt()
                netBlock[netFill++] = (a + (b - a) * f).toInt().toShort()
                if (netFill == netBlock.size) {
                    completed.add(netBlock.copyOf())
                    netFill = 0
                }
                netPos += netStep
            }
            netPos -= n
            netLast = s[n - 1]
        }
        completed.forEach { block -> runCatching { sink(block, block.size) } }
    }
}
