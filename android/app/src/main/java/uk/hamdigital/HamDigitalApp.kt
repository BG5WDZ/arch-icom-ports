// SPDX-License-Identifier: GPL-3.0-only
// ARCH-ICOM Android (modified from ARCH-ICOM by BG2GA, 2026-12); see LICENSE and NOTICE.md.
// The application: creates the long-lived parts once (settings, the logbook, the callsign -> country list) for every screen to share.
package uk.hamdigital

import android.app.Application
import uk.hamdigital.core.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collect

class HamDigitalApp : Application() {
    lateinit var settings: SettingsStore              // user settings
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()                              // Android's part
        settings = SettingsStore(this)
        uk.hamdigital.core.AudioChat.init(this)       // voice recordings: storage + index for the chat-style page
        uk.hamdigital.core.TxSafety.configure(this) {
            ExternalPtt.stop("通话或通信音频模式，已停止发射")
            uk.hamdigital.audio.VoiceTx.stop()
            uk.hamdigital.core.TxControl.stopAll()
            uk.hamdigital.rig.IcomNet.forceUnkey()
            uk.hamdigital.rig.Ic705.ptt(false)
        }
        appScope.launch {
            settings.flow.collect {
                ExternalPtt.configure(this@HamDigitalApp, it)
                uk.hamdigital.core.TxControl.licensed = it.txOk
                uk.hamdigital.core.TxControl.txLevel = it.txLevel / 100f
                uk.hamdigital.core.AudioChat.setAutoRecord(it.audioChatEnabled)
            }
        }
        uk.hamdigital.core.Logbook.init(this)         // the log (log.adi), read once
        Thread({ uk.hamdigital.core.Cty.prepare(this) }, "cty").start() // callsign -> country (cty.dat; downloaded monthly) - off the main thread
    }
}
