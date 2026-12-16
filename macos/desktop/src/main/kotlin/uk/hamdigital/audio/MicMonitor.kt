// SPDX-License-Identifier: GPL-3.0-only
// ARCH-ICOM macOS port (modified from ARCH-ICOM by BG2GA, 2026-12); see LICENSE and NOTICE.md.
// Live input-level meter for the Settings page: lets the user check the chosen microphone (e.g. a Bluetooth
// headset) without being connected to a radio, and triggers the macOS microphone permission prompt on first use.
package uk.hamdigital.audio

import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.math.abs

object MicMonitor {
    val level = MutableStateFlow(0f)                  // input peak, 0..1 of full scale (fast up, slow down)
    val error = MutableStateFlow("")
    val running = MutableStateFlow(false)
    val deviceName = MutableStateFlow("")
    @Volatile private var stopFlag = false
    private var thread: Thread? = null

    @Synchronized
    fun start() {
        stopNow()
        error.value = ""
        val mixer = DesktopAudio.selectedInputMixer()
        val opened = try {
            DesktopAudio.openInput(16000, mixer)
        } catch (e: Exception) {
            error.value = e.message ?: "无法打开麦克风输入"
            deviceName.value = ""
            return
        }
        deviceName.value = mixer?.name ?: "系统默认输入"
        stopFlag = false
        running.value = true
        thread = Thread({
            val buf = ShortArray(320) // 20 ms at 16 kHz
            try {
                while (!stopFlag) {
                    val n = DesktopAudio.readShorts(opened.line, buf, buf.size)
                    if (n < 0) { error.value = "麦克风读取失败（$n）"; break }
                    if (n == 0) { Thread.sleep(2); continue }
                    var peak = 0
                    for (i in 0 until n) { val v = abs(buf[i].toInt()); if (v > peak) peak = v }
                    val l = peak / 32768f
                    level.value = if (l > level.value) l else level.value * 0.90f
                }
            } catch (e: Exception) {
                error.value = "麦克风输入异常：${e.message ?: "未知错误"}"
            } finally {
                runCatching { opened.line.stop() }
                runCatching { opened.line.close() }
                running.value = false
                level.value = 0f
            }
        }, "mic-monitor").apply { isDaemon = true; start() }
    }

    @Synchronized
    fun stop() = stopNow()

    private fun stopNow() {
        stopFlag = true
        val old = thread
        thread = null
        if (old != null && old !== Thread.currentThread()) runCatching { old.join(300) }
        running.value = false
        level.value = 0f
    }
}
