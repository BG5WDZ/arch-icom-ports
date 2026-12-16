// SPDX-License-Identifier: GPL-3.0-only
// ARCH-ICOM macOS port (modified from ARCH-ICOM by BG2GA, 2026-12); see LICENSE and NOTICE.md.
package uk.hamdigital

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import java.awt.Dimension
import uk.hamdigital.audio.AudioIn
import uk.hamdigital.audio.AudioOut
import uk.hamdigital.audio.Transmitter
import uk.hamdigital.core.AppEnv
import uk.hamdigital.core.Cty
import uk.hamdigital.core.Logbook
import uk.hamdigital.core.PttLock
import uk.hamdigital.core.SettingsStore
import uk.hamdigital.core.TxControl
import uk.hamdigital.rig.Ic705
import uk.hamdigital.rig.IcomNet
import uk.hamdigital.ui.AppScreens
import uk.hamdigital.ui.HamDigitalTheme

/** macOS desktop entry point (Compose Multiplatform / JVM). */
fun main() {
    // ARCH_ICOM_DATA_DIR lets dev/test runs use a separate data directory (keeps the real recordings untouched).
    val dataDirOverride = System.getenv("ARCH_ICOM_DATA_DIR")?.takeIf { it.isNotBlank() }
    if (dataDirOverride != null) AppEnv.init(java.io.File(dataDirOverride)) else AppEnv.init()
    uk.hamdigital.core.AudioChat.init()
    val store = SettingsStore()
    Logbook.init()
    Thread({ Cty.prepare() }, "cty").start()
    IcomNet.allowAutoLogin()
    val startScreen = System.getenv("ARCH_ICOM_START")?.lowercase()
    val vm = MainViewModel(store, holdScreen = startScreen == "control")
    // Optional startup screen override for development / UI checks (ARCH_ICOM_START=settings|control|log|guide).
    when (startScreen) {
        "settings" -> vm.show(Screen.SettingsPage)
        "control" -> vm.show(Screen.Control)
        "log" -> vm.show(Screen.Log)
        "guide" -> vm.show(Screen.Guide)
        "audiochat" -> vm.show(Screen.AudioChat)
    }

    // Development check for microphone capture / permission (ARCH_ICOM_MIC_TEST=1, logs peak levels to a cache file).
    if (System.getenv("ARCH_ICOM_MIC_TEST") == "1") {
        val logFile = java.io.File(uk.hamdigital.core.AppEnv.cacheDir, "mic_test.log")
        runCatching { logFile.writeText("") }
        uk.hamdigital.audio.MicMonitor.start()
        Thread({
            repeat(20) {
                Thread.sleep(1000)
                val line = "MIC_TEST level=${"%.4f".format(uk.hamdigital.audio.MicMonitor.level.value)} " +
                    "running=${uk.hamdigital.audio.MicMonitor.running.value} " +
                    "device=${uk.hamdigital.audio.MicMonitor.deviceName.value} error=${uk.hamdigital.audio.MicMonitor.error.value}"
                println(line)
                runCatching { logFile.appendText(line + "\n") }
            }
            uk.hamdigital.audio.MicMonitor.stop()
        }, "mic-test").start()
    }

    // Development-only synthetic spectrum (ARCH_ICOM_SCOPE_DEMO=1) so the scope can be inspected without a radio.
    if (System.getenv("ARCH_ICOM_SCOPE_DEMO") == "1") {
        Thread({
            val random = java.util.Random(7)
            var t = 0.0
            while (true) {
                val start = 14.0 + kotlin.math.sin(t / 90.0) * 0.003
                val centers = doubleArrayOf(88.0, 205.0, 262.0, 330.0)
                val amps = IntArray(475) { i ->
                    var v = 20 + (random.nextDouble() * 7).toInt()
                    for ((idx, center) in centers.withIndex()) {
                        val c = center + kotlin.math.sin(t / 25.0 + idx * 1.7) * 5
                        val dist = i - c
                        val width = 2.2 + idx * 0.8
                        v += (78 * kotlin.math.exp(-(dist * dist) / (2 * width * width))).toInt()
                    }
                    val wide = i - (380 + kotlin.math.sin(t / 40.0) * 8)
                    if (kotlin.math.abs(wide) < 28) v += (34 * kotlin.math.exp(-(wide * wide) / (2 * 18.0 * 18.0))).toInt()
                    (v + (random.nextGaussian() * 2.5).toInt()).coerceIn(0, 160)
                }
                uk.hamdigital.rig.IcomNet.scope.value =
                    uk.hamdigital.icom.IcomScopeAssembler.Frame(amps, start, start + 0.1, 0)
                t += 0.07
                Thread.sleep(70)
            }
        }, "scope-demo").apply { isDaemon = true; start() }
    }

    // Development-only synthetic recordings (ARCH_ICOM_AUDIOCHAT_DEMO=1) so the chat page can be inspected without a radio.
    if (System.getenv("ARCH_ICOM_AUDIOCHAT_DEMO") == "1") {
        Thread({
            val silence = ShortArray(960)
            fun tone(freq: Double) = ShortArray(960) { i -> (6000 * kotlin.math.sin(2 * Math.PI * freq * i / 48000.0)).toInt().toShort() }
            try {
                listOf(520.0, 740.0, 880.0).forEach { freq ->
                    repeat(50) { uk.hamdigital.core.AudioChat.onReceivedPcm(silence, 960, 48_000) }
                    repeat(55) { uk.hamdigital.core.AudioChat.onReceivedPcm(tone(freq), 960, 48_000) }
                    repeat(80) { uk.hamdigital.core.AudioChat.onReceivedPcm(silence, 960, 48_000) }
                    Thread.sleep(200)
                }
            } catch (_: Throwable) { }
        }, "audiochat-demo").apply { isDaemon = true; start() }
    }

    application {
        val state = rememberWindowState(width = 1360.dp, height = 880.dp)
        Window(
            onCloseRequest = {
                // Stop transmitting, log out of the radio session and release audio before exiting.
                runCatching { PttLock.lock() }
                runCatching { uk.hamdigital.audio.VoiceTx.stop() }
                runCatching { Transmitter.halt() }
                runCatching { TxControl.stopAll() }
                runCatching { IcomNet.forceUnkey() }
                runCatching { Ic705.ptt(false) }
                runCatching { IcomNet.disconnect() }
                runCatching { Thread.sleep(700) } // give the logout packets a moment to leave
                runCatching { uk.hamdigital.core.AudioChat.flush() }
                runCatching { uk.hamdigital.core.AudioChatPlayer.stop() }
                runCatching { AudioIn.shutdown() }
                runCatching { AudioOut.close() }
                runCatching { vm.close() }
                exitApplication()
            },
            state = state,
            title = "ARCH-ICOM",
        ) {
            LaunchedEffect(Unit) {
                window.minimumSize = Dimension(1100, 700)
                window.setLocationRelativeTo(null)
            }
            HamDigitalTheme {
                AppScreens(vm)
            }
        }
    }
}
