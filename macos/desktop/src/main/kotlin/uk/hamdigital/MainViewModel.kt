// SPDX-License-Identifier: GPL-3.0-only
// ARCH-ICOM macOS port (modified from ARCH-ICOM by BG2GA, 2026-12); see LICENSE and NOTICE.md.
package uk.hamdigital

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uk.hamdigital.core.RadioProfile
import uk.hamdigital.core.RadioProfiles
import uk.hamdigital.core.Settings
import uk.hamdigital.core.SettingsStore
import uk.hamdigital.rig.Ic705

sealed interface Screen {
    data object Connect : Screen
    data object Control : Screen
    data object SettingsPage : Screen
    data object Guide : Screen
    data object Log : Screen
    data object AudioChat : Screen
}

/** Desktop replacement for the Android ViewModel: plain class with a Main-dispatcher CoroutineScope. */
class MainViewModel(private val store: SettingsStore, private val holdScreen: Boolean = false) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    val settings: StateFlow<Settings> = store.flow.stateIn(scope, SharingStarted.Eagerly, store.flow.value)
    val settingsReady = MutableStateFlow(false)
    val screen = MutableStateFlow<Screen>(
        if (uk.hamdigital.rig.IcomNet.loginState.value) Screen.Control else Screen.Connect,
    )

    init {
        // Follow login/logout transitions only, so the sidebar's page choice is never fought by polling.
        if (!holdScreen) scope.launch {
            var wasAuthenticated = uk.hamdigital.rig.IcomNet.loginState.value
            while (true) {
                val authenticated = uk.hamdigital.rig.IcomNet.loginState.value
                if (authenticated != wasAuthenticated) {
                    if (authenticated && screen.value == Screen.Connect) screen.value = Screen.Control
                    if (!authenticated && screen.value == Screen.Control) screen.value = Screen.Connect
                    wasAuthenticated = authenticated
                }
                kotlinx.coroutines.delay(300)
            }
        }
        scope.launch {
            var legacyMigrated = true
            try {
                withContext(Dispatchers.IO) {
                    store.legacySettingsWithPassword()?.let { old ->
                        val profiles = RadioProfiles.load()
                        val existing = profiles.firstOrNull { it.address == old.wifiIp && it.user == old.wifiUser }
                        val migratedProfile = if (existing == null) {
                            RadioProfile(
                                name = old.wifiIp,
                                address = old.wifiIp,
                                user = old.wifiUser,
                                password = old.wifiPass,
                                model = old.rigModel,
                                controlPort = old.wifiPort,
                                serialPort = old.wifiCivPort,
                                audioPort = old.wifiAudioPort,
                                gatewayComPort = old.gatewayComPort,
                                useDefaultPorts = old.useDefaultPorts,
                            )
                        } else {
                            existing.copy(
                                password = existing.password.ifBlank { old.wifiPass },
                                model = if (existing.model == uk.hamdigital.core.RigModels.AUTO && old.rigModel != uk.hamdigital.core.RigModels.AUTO) old.rigModel else existing.model,
                                gatewayComPort = if (existing.gatewayComPort == 3) old.gatewayComPort else existing.gatewayComPort,
                            )
                        }
                        legacyMigrated = RadioProfiles.save(migratedProfile)
                    }
                }
            } finally {
                if (legacyMigrated) runCatching { store.scrubLegacyPassword() }
                settingsReady.value = true
            }
        }
        var appliedRigModel: String? = null
        var appliedCivAddress = Int.MIN_VALUE
        scope.launch {
            settings.collect {
                if (it.rigModel != appliedRigModel || it.civAddr != appliedCivAddress) {
                    Ic705.configureModel(it.rigModel, it.civAddr)
                    appliedRigModel = it.rigModel
                    appliedCivAddress = it.civAddr
                }
                uk.hamdigital.core.TxControl.licensed = it.txOk
                uk.hamdigital.core.TxControl.txLevel = it.txLevel / 100f
                uk.hamdigital.core.AudioChat.setAutoRecord(it.audioChatEnabled)
            }
        }
    }

    fun show(s: Screen) { screen.value = s }

    fun back(): Boolean {
        when (screen.value) {
            Screen.Connect, Screen.Control -> return false
            Screen.SettingsPage -> screen.value = if (Ic705.net) Screen.Control else Screen.Connect
            Screen.Guide, Screen.Log -> screen.value = Screen.SettingsPage
            Screen.AudioChat -> screen.value = Screen.Control
        }
        return true
    }

    fun updateSettings(f: (Settings) -> Settings) { scope.launch { store.update(f) } }

    fun close() { scope.cancel() }
}
