// SPDX-License-Identifier: GPL-3.0-only
// ARCH-ICOM macOS port (modified from ARCH-ICOM by BG2GA, 2026-12); see LICENSE and NOTICE.md.
package uk.hamdigital.core

import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermission
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

internal data class SecretRead(val password: String, val failed: Boolean)

/**
 * Encrypted storage for saved radio passwords (AES-256-GCM).
 * The key is kept in the macOS Keychain via the `security` CLI when possible; otherwise in a
 * 0600-permission key file under the app data directory.
 */
internal class SecretStore {
    private val prefs = PrefsStore.get(PREFS)

    fun read(profileId: String): SecretRead {
        val encoded = prefs.getString(key(profileId)) ?: return SecretRead("", false)
        return try {
            val packed = Base64.getDecoder().decode(encoded)
            require(packed.size >= 13) { "encrypted password is truncated" }
            val iv = packed.copyOfRange(0, 12)
            val payload = packed.copyOfRange(12, packed.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, iv))
            SecretRead(String(cipher.doFinal(payload), StandardCharsets.UTF_8), false)
        } catch (error: Throwable) {
            Log.e(TAG, "password decrypt failed", error)
            SecretRead("", true)
        }
    }

    fun put(profileId: String, password: String): Boolean {
        if (profileId.isBlank()) return false
        if (password.isEmpty()) { remove(profileId); return true }
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key())
            val packed = cipher.iv + cipher.doFinal(password.toByteArray(StandardCharsets.UTF_8))
            prefs.edit().putString(key(profileId), Base64.getEncoder().encodeToString(packed)).commit()
        } catch (error: Throwable) {
            Log.e(TAG, "password encrypt failed", error)
            false
        }
    }

    fun remove(profileId: String) { prefs.edit().remove(key(profileId)).commit() }

    fun clear() { prefs.edit().clear().commit() }

    fun snapshot(): Map<String, String?> = prefs.all()
        .filterKeys { it.startsWith("password_") }
        .mapValues { (_, value) -> value }

    fun restore(snapshot: Map<String, String?>): Boolean {
        val edit = prefs.edit().clear()
        snapshot.forEach { (key, value) -> if (value != null) edit.putString(key, value) }
        return edit.commit()
    }

    private fun key(profileId: String) = "password_$profileId"

    private fun key(): SecretKey {
        cached?.let { return it }
        synchronized(SecretStore::class.java) {
            cached?.let { return it }
            val raw = KeychainKey.getOrCreate() ?: fileKey()
            val k = SecretKeySpec(raw, "AES")
            cached = k
            return k
        }
    }

    private fun fileKey(): ByteArray {
        val file = AppEnv.file(".secret.key")
        runCatching {
            if (file.isFile) {
                val decoded = Base64.getDecoder().decode(file.readText().trim())
                if (decoded.size == 32) return decoded
            }
        }
        val random = ByteArray(32).also { SecureRandom().nextBytes(it) }
        runCatching {
            file.parentFile?.mkdirs()
            file.writeText(Base64.getEncoder().encodeToString(random))
            Files.setPosixFilePermissions(
                file.toPath(),
                setOf(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE),
            )
        }
        return random
    }

    private object KeychainKey {
        const val SERVICE = "uk.hamdigital.archicom.passwords"
        const val ACCOUNT = "arch705-profile-passwords-v1"

        fun getOrCreate(): ByteArray? {
            runCatching { read() }.getOrNull()?.let { return it }
            val candidate = ByteArray(32).also { SecureRandom().nextBytes(it) }
            val stored = runCatching { write(candidate) }.getOrDefault(false)
            return if (stored) candidate else null
        }

        private fun read(): ByteArray? {
            val p = ProcessBuilder("security", "find-generic-password", "-s", SERVICE, "-a", ACCOUNT, "-w")
                .redirectErrorStream(true).start()
            val out = p.inputStream.bufferedReader().readText().trim()
            if (p.waitFor() != 0 || out.isEmpty()) return null
            val decoded = Base64.getDecoder().decode(out)
            return decoded.takeIf { it.size == 32 }
        }

        private fun write(key: ByteArray): Boolean {
            val encoded = Base64.getEncoder().encodeToString(key)
            val p = ProcessBuilder("security", "add-generic-password", "-U", "-A", "-s", SERVICE, "-a", ACCOUNT, "-w", encoded)
                .redirectErrorStream(true).start()
            p.inputStream.readBytes()
            return p.waitFor() == 0
        }
    }

    private companion object {
        const val PREFS = "arch705_radio_secrets"
        const val TAG = "SecretStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val TAG_BITS = 128
        @Volatile var cached: SecretKey? = null
    }
}
