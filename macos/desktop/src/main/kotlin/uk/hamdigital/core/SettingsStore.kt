// SPDX-License-Identifier: GPL-3.0-only
// ARCH-ICOM macOS port (modified from ARCH-ICOM by BG2GA, 2026-12); see LICENSE and NOTICE.md.
package uk.hamdigital.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class AudioChoice(val label: String) {
    AUTO("自动：电台 USB 优先"),
    USB("仅电台 USB"),
    MIC("本机麦克风"),
    WIFI("电台网络直连"),
}

data class Settings(
    val callsign: String = "",
    val locator: String = "",
    val audio: AudioChoice = AudioChoice.WIFI,
    val rigModel: String = RigModels.AUTO,
    val civAddr: Int = 0xA4,
    val txLevel: Int = 30,
    val txOk: Boolean = false,
    val pttMode: String = "hold",
    val wifiIp: String = "",
    val wifiPort: Int = 50001,
    val wifiCivPort: Int = 50002,
    val wifiAudioPort: Int = 50003,
    val gatewayComPort: Int = 3,
    val useDefaultPorts: Boolean = true,
    val autoConnect: Boolean = false,
    val wifiUser: String = "",
    val wifiPass: String = "",
    val wsprUpload: Boolean = false,
    val wsprDbm: Int = 37,
    val scopeRefreshFps: Int = 30,
    val scopePalette: String = "classic",
    val scopePeakHold: Boolean = true,
    val scopeSmoothing: Int = 2,
    val audioChatEnabled: Boolean = true,
    val savedChannels: String = "",
    val floatingPtt: Boolean = false,
    val bandMemory: String = "",
    val frequencyStepHz: Int = 1000,
    val backgroundKeepAlive: Boolean = true,
    val backgroundAudio: Boolean = true,
    val externalPttEnabled: Boolean = false,
    val externalPttKeyCode: Int = 0,
    val externalPttKeyName: String = "",
    val externalPttReleaseKeyCode: Int = 0,
    val externalPttReleaseKeyName: String = "",
    val externalPttKeyMode: String = "hold",
    val externalPttBackground: Boolean = false,
    val externalPttA11yFallback: Boolean = true,
    val externalPttBroadcastEnabled: Boolean = false,
    val externalPttBroadcastPackage: String = "",
)

/**
 * Desktop settings store: file-backed properties with a reactive [StateFlow].
 * API-compatible with the Android DataStore implementation (flow / save / update / legacy*).
 */
class SettingsStore(prefs: DesktopPreferences = DesktopPreferences(AppEnv.file("settings.properties"))) {
    private val prefs = prefs
    private val lock = Any()
    private val state = MutableStateFlow(read())

    val flow: StateFlow<Settings> = state

    private fun read(): Settings = Settings(
        callsign = prefs.getString("callsign") ?: "",
        locator = prefs.getString("locator") ?: "",
        audio = AudioChoice.WIFI,
        rigModel = prefs.getString("rig_model") ?: RigModels.AUTO,
        civAddr = prefs.getInt("civ_address", 0xA4),
        txLevel = prefs.getInt("tx_level", 30),
        txOk = prefs.getBoolean("tx_ok", false),
        pttMode = if ((prefs.getString("ptt_mode") ?: "hold") == "toggle") "toggle" else "hold",
        wifiIp = prefs.getString("wifi_ip") ?: "",
        wifiPort = prefs.getInt("wifi_port", 50001),
        wifiCivPort = prefs.getInt("wifi_civ_port", 50002),
        wifiAudioPort = prefs.getInt("wifi_audio_port", 50003),
        gatewayComPort = prefs.getInt("gateway_com_port", 3).coerceIn(1, 255),
        useDefaultPorts = prefs.getBoolean("wifi_default_ports", true),
        autoConnect = prefs.getBoolean("auto_connect", false),
        wifiUser = prefs.getString("wifi_user") ?: "",
        wifiPass = "",
        wsprUpload = prefs.getBoolean("wspr_upload", false),
        wsprDbm = prefs.getInt("wspr_dbm", 37),
        scopeRefreshFps = prefs.getInt("scope_refresh_fps", 30).coerceIn(5, 30),
        scopePalette = prefs.getString("scope_palette") ?: "classic",
        scopePeakHold = prefs.getBoolean("scope_peak_hold", true),
        scopeSmoothing = prefs.getInt("scope_smoothing", 2).coerceIn(0, 3),
        audioChatEnabled = prefs.getBoolean("audio_chat_enabled", true),
        savedChannels = prefs.getString("saved_channels") ?: "",
        floatingPtt = prefs.getBoolean("floating_ptt", false),
        bandMemory = prefs.getString("band_memory") ?: "",
        frequencyStepHz = prefs.getInt("frequency_step_hz", 1000).coerceIn(1, 25_000),
        backgroundKeepAlive = prefs.getBoolean("background_keep_alive", true),
        backgroundAudio = prefs.getBoolean("background_audio", true),
        externalPttEnabled = prefs.getBoolean("external_ptt_enabled", false),
        externalPttKeyCode = prefs.getInt("external_ptt_key_code", 0),
        externalPttKeyName = prefs.getString("external_ptt_key_name") ?: "",
        externalPttReleaseKeyCode = prefs.getInt("external_ptt_release_key_code", 0),
        externalPttReleaseKeyName = prefs.getString("external_ptt_release_key_name") ?: "",
        externalPttKeyMode = prefs.getString("external_ptt_key_mode") ?: "hold",
        externalPttBackground = prefs.getBoolean("external_ptt_background", false),
        externalPttA11yFallback = prefs.getBoolean("external_ptt_a11y_fallback", true),
        externalPttBroadcastEnabled = prefs.getBoolean("external_ptt_broadcast_enabled", false),
        externalPttBroadcastPackage = prefs.getString("external_ptt_broadcast_package") ?: "",
    )

    private fun write(s: Settings) {
        prefs.edit()
            .putString("callsign", s.callsign.trim().uppercase())
            .putString("locator", s.locator.trim().let {
                if (it.length >= 4) it.take(2).uppercase() + it.drop(2).take(2) + it.drop(4).lowercase() else it.uppercase()
            })
            .putString("audio", AudioChoice.WIFI.name)
            .putString("rig_model", s.rigModel)
            .putInt("civ_address", s.civAddr)
            .putInt("tx_level", s.txLevel)
            .putBoolean("tx_ok", s.txOk)
            .putString("ptt_mode", if (s.pttMode == "toggle") "toggle" else "hold")
            .putString("wifi_ip", s.wifiIp.trim())
            .putInt("wifi_port", s.wifiPort)
            .putInt("wifi_civ_port", s.wifiCivPort)
            .putInt("wifi_audio_port", s.wifiAudioPort)
            .putInt("gateway_com_port", s.gatewayComPort.coerceIn(1, 255))
            .putBoolean("wifi_default_ports", s.useDefaultPorts)
            .putBoolean("auto_connect", s.autoConnect)
            .putString("wifi_user", s.wifiUser)
            .remove("wifi_pass")
            .putBoolean("wspr_upload", s.wsprUpload)
            .putInt("wspr_dbm", s.wsprDbm)
            .putInt("scope_refresh_fps", s.scopeRefreshFps.coerceIn(5, 30))
            .putString("scope_palette", s.scopePalette)
            .putBoolean("scope_peak_hold", s.scopePeakHold)
            .putInt("scope_smoothing", s.scopeSmoothing.coerceIn(0, 3))
            .putBoolean("audio_chat_enabled", s.audioChatEnabled)
            .putString("saved_channels", s.savedChannels)
            .putBoolean("floating_ptt", s.floatingPtt)
            .putString("band_memory", s.bandMemory)
            .putInt("frequency_step_hz", s.frequencyStepHz.coerceIn(1, 25_000))
            .putBoolean("background_keep_alive", s.backgroundKeepAlive)
            .putBoolean("background_audio", s.backgroundAudio)
            .putBoolean("external_ptt_enabled", s.externalPttEnabled)
            .putInt("external_ptt_key_code", s.externalPttKeyCode)
            .putString("external_ptt_key_name", s.externalPttKeyName)
            .putInt("external_ptt_release_key_code", s.externalPttReleaseKeyCode)
            .putString("external_ptt_release_key_name", s.externalPttReleaseKeyName)
            .putString("external_ptt_key_mode", if (s.externalPttKeyMode == "toggle") "toggle" else "hold")
            .putBoolean("external_ptt_background", s.externalPttBackground)
            .putBoolean("external_ptt_a11y_fallback", s.externalPttA11yFallback)
            .putBoolean("external_ptt_broadcast_enabled", s.externalPttBroadcastEnabled)
            .putString("external_ptt_broadcast_package", s.externalPttBroadcastPackage.trim())
            .commit()
    }

    /** One-time bridge for builds that stored the WiFi password in settings before RadioProfiles existed. */
    suspend fun legacySettingsWithPassword(): Settings? {
        val password = prefs.getString("wifi_pass") ?: return null
        if (password.isBlank()) return null
        val s = read()
        return s.takeIf { it.wifiIp.isNotBlank() && it.wifiUser.isNotBlank() }?.copy(wifiPass = password)
    }

    suspend fun scrubLegacyPassword() {
        synchronized(lock) { prefs.edit().remove("wifi_pass").commit() }
    }

    suspend fun save(s: Settings) {
        synchronized(lock) {
            write(s)
            state.value = read()
        }
    }

    suspend fun update(transform: (Settings) -> Settings) {
        synchronized(lock) {
            write(transform(state.value))
            state.value = read()
        }
    }
}
