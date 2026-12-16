// SPDX-License-Identifier: GPL-3.0-only
// ARCH-ICOM macOS port (modified from ARCH-ICOM by BG2GA, 2026-12); see LICENSE and NOTICE.md.
package uk.hamdigital.core

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** A saved direct IC-705 endpoint. Passwords are encrypted before they reach disk. */
data class RadioProfile(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val address: String,
    val user: String,
    val password: String,
    val model: String = RigModels.AUTO,
    val controlPort: Int = 50001,
    val serialPort: Int = 50002,
    val audioPort: Int = 50003,
    val gatewayComPort: Int = 3,
    val useDefaultPorts: Boolean = true,
) {
    fun displayName(): String = name.ifBlank { address.ifBlank { "未命名电台" } }
}

data class RadioProfilesSnapshot(
    val profiles: List<RadioProfile>,
    val unreadableIds: Set<String>,
    val loadFailed: Boolean = false,
)

object RadioProfiles {
    private const val PREFS = "arch705_radio_profiles"
    private const val KEY_LIST = "profiles"
    private const val KEY_LIST_V2 = "profiles_v2"
    private const val KEY_ACTIVE = "active_id"
    private const val KEY_MIGRATED = "passwords_encrypted_v1"

    fun loadSnapshot(): RadioProfilesSnapshot {
        val prefs = PrefsStore.get(PREFS)
        val vault = SecretStore()
        if (!prefs.getBoolean(KEY_MIGRATED, false) && !migrate(prefs, vault)) {
            Log.e("RadioProfiles", "profile migration failed")
            return RadioProfilesSnapshot(emptyList(), emptySet(), loadFailed = true)
        }
        val raw = prefs.getString(KEY_LIST_V2, "[]") ?: "[]"
        return try {
            val array = JSONArray(raw)
            val profiles = ArrayList<RadioProfile>()
            val unreadable = HashSet<String>()
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val id = item.optString("id").ifBlank { UUID.randomUUID().toString() }
                val secret = vault.read(id)
                if (secret.failed) unreadable += id
                profiles += RadioProfile(
                    id = id,
                    name = item.optString("name"),
                    address = item.optString("address"),
                    user = item.optString("user"),
                    password = secret.password,
                    model = item.optString("model", RigModels.AUTO),
                    controlPort = item.optInt("control", 50001),
                    serialPort = item.optInt("serial", 50002),
                    audioPort = item.optInt("audio", 50003),
                    gatewayComPort = item.optInt("gatewayCom", 3).coerceIn(1, 255),
                    useDefaultPorts = item.optBoolean("defaults", true),
                )
            }
            RadioProfilesSnapshot(profiles, unreadable)
        } catch (error: Throwable) {
            Log.e("RadioProfiles", "profile list is corrupt", error)
            RadioProfilesSnapshot(emptyList(), emptySet(), loadFailed = true)
        }
    }

    fun load(): List<RadioProfile> = loadSnapshot().profiles

    fun save(profile: RadioProfile): Boolean {
        val snapshot = loadSnapshot()
        if (snapshot.loadFailed) return false
        if ((snapshot.unreadableIds - profile.id).isNotEmpty()) {
            Log.e("RadioProfiles", "refusing to rewrite profiles because another password cannot be decrypted")
            return false
        }
        if (profile.id in snapshot.unreadableIds) {
            Log.e("RadioProfiles", "refusing to overwrite a profile whose password cannot be decrypted")
            return false
        }
        val list = snapshot.profiles.toMutableList()
        val index = list.indexOfFirst { it.id == profile.id }
        val safe = if (index >= 0 && profile.password.isBlank()) profile.copy(password = list[index].password) else profile
        if (index >= 0) list[index] = safe else list.add(0, safe)
        return write(list, safe.id)
    }

    fun rename(id: String, name: String): Boolean {
        val snapshot = loadSnapshot()
        if (snapshot.loadFailed || id in snapshot.unreadableIds) return false
        val index = snapshot.profiles.indexOfFirst { it.id == id }
        if (index < 0) return false
        val list = snapshot.profiles.toMutableList()
        list[index] = list[index].copy(name = name.trim().ifBlank { list[index].address })
        return write(list, activeId())
    }

    fun delete(id: String): Boolean {
        val snapshot = loadSnapshot()
        if (snapshot.loadFailed) return false
        if ((snapshot.unreadableIds - id).isNotEmpty()) {
            Log.e("RadioProfiles", "refusing to rewrite profiles because another password cannot be decrypted")
            return false
        }
        val list = snapshot.profiles.filterNot { it.id == id }
        val written = write(list, if (activeId() == id) "" else activeId())
        if (written) SecretStore().remove(id)
        return written
    }

    fun markActive(id: String) {
        PrefsStore.get(PREFS).edit().putString(KEY_ACTIVE, id).apply()
    }

    fun activeId(): String =
        PrefsStore.get(PREFS).getString(KEY_ACTIVE, "") ?: ""

    fun active(): RadioProfile? = load().firstOrNull { it.id == activeId() }

    /** Forget saved passwords and the active session without deleting the radio entries. */
    fun clearPasswords(): Boolean {
        val snapshot = loadSnapshot()
        if (snapshot.loadFailed) return false
        val list = snapshot.profiles.map { it.copy(password = "") }
        return write(list, "")
    }

    private fun write(list: List<RadioProfile>, active: String): Boolean {
        val vault = SecretStore()
        val backup = vault.snapshot()
        val array = JSONArray()
        for (item in list) {
            if (!vault.put(item.id, item.password)) {
                Log.e("RadioProfiles", "could not encrypt password for ${item.id}")
                if (!vault.restore(backup)) Log.e("RadioProfiles", "password rollback failed")
                return false
            }
            array.put(JSONObject().apply {
                put("id", item.id)
                put("name", item.name)
                put("address", item.address)
                put("user", item.user)
                put("model", item.model)
                put("control", item.controlPort)
                put("serial", item.serialPort)
                put("audio", item.audioPort)
                put("gatewayCom", item.gatewayComPort)
                put("defaults", item.useDefaultPorts)
            })
        }
        val edit = PrefsStore.get(PREFS).edit()
            .putString(KEY_LIST_V2, array.toString())
            .putString(KEY_LIST, array.toString())
            .putBoolean(KEY_MIGRATED, true)
        if (active.isBlank()) edit.remove(KEY_ACTIVE) else edit.putString(KEY_ACTIVE, active)
        if (edit.commit()) return true
        if (!vault.restore(backup)) Log.e("RadioProfiles", "profile commit failed and password rollback failed")
        return false
    }

    private fun migrate(prefs: DesktopPreferences, vault: SecretStore): Boolean {
        val raw = prefs.getString(KEY_LIST, "[]") ?: "[]"
        val old = try {
            JSONArray(raw)
        } catch (error: Throwable) {
            Log.e("RadioProfiles", "legacy profile list is corrupt", error)
            return false
        }
        val backup = vault.snapshot()
        val list = ArrayList<RadioProfile>()
        for (i in 0 until old.length()) {
            val item = old.optJSONObject(i) ?: continue
            val id = item.optString("id").ifBlank { UUID.randomUUID().toString() }
            val password = item.optString("password")
            if (password.isNotEmpty() && !vault.put(id, password)) {
                if (!vault.restore(backup)) Log.e("RadioProfiles", "migration password rollback failed")
                return false
            }
            list += RadioProfile(
                id = id,
                name = item.optString("name"),
                address = item.optString("address"),
                user = item.optString("user"),
                password = "",
                model = item.optString("model", RigModels.AUTO),
                controlPort = item.optInt("control", 50001),
                serialPort = item.optInt("serial", 50002),
                audioPort = item.optInt("audio", 50003),
                gatewayComPort = item.optInt("gatewayCom", 3).coerceIn(1, 255),
                useDefaultPorts = item.optBoolean("defaults", true),
            )
        }
        val clean = JSONArray()
        list.forEach { item ->
            clean.put(JSONObject().apply {
                put("id", item.id); put("name", item.name); put("address", item.address); put("user", item.user)
                put("model", item.model); put("control", item.controlPort); put("serial", item.serialPort); put("audio", item.audioPort)
                put("gatewayCom", item.gatewayComPort); put("defaults", item.useDefaultPorts)
            })
        }
        val written = prefs.edit().putString(KEY_LIST, clean.toString()).putString(KEY_LIST_V2, clean.toString())
            .putBoolean(KEY_MIGRATED, true).commit()
        if (!written && !vault.restore(backup)) Log.e("RadioProfiles", "migration commit failed and rollback failed")
        return written
    }
}

fun RadioProfile.applyTo(s: Settings): Settings = s.copy(
    wifiIp = address, wifiUser = user, wifiPass = "",
    rigModel = model, wifiPort = controlPort, wifiCivPort = serialPort, wifiAudioPort = audioPort,
    useDefaultPorts = useDefaultPorts, gatewayComPort = gatewayComPort, audio = AudioChoice.WIFI,
)
