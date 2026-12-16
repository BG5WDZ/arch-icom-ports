// SPDX-License-Identifier: GPL-3.0-only
// ARCH-ICOM macOS port (modified from ARCH-ICOM by BG2GA, 2026-12); see LICENSE and NOTICE.md.
package uk.hamdigital.core

import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Verifies the desktop replacements for DataStore / SharedPreferences / Keystore / filesDir. */
class PlatformPersistenceTest {
    private lateinit var dir: File

    @Before fun setUp() {
        dir = Files.createTempDirectory("archicom-test").toFile()
        AppEnv.init(dir)
    }

    @After fun tearDown() {
        dir.deleteRecursively()
    }

    @Test fun settingsRoundTripAndNormalization() = runBlocking {
        val store = SettingsStore()
        store.update {
            it.copy(
                callsign = "bg2ga",
                locator = "pn11aa",
                rigModel = RigModels.IC705.id,
                scopeRefreshFps = 20,
                wifiIp = " 192.168.1.50 ",
                wifiUser = "user1",
            )
        }
        assertEquals("BG2GA", store.flow.value.callsign)
        assertEquals("PN11aa", store.flow.value.locator)
        val reloaded = SettingsStore()
        assertEquals("BG2GA", reloaded.flow.value.callsign)
        assertEquals("PN11aa", reloaded.flow.value.locator)
        assertEquals(RigModels.IC705.id, reloaded.flow.value.rigModel)
        assertEquals(20, reloaded.flow.value.scopeRefreshFps)
        assertEquals("192.168.1.50", reloaded.flow.value.wifiIp)
        assertEquals("user1", reloaded.flow.value.wifiUser)
    }

    @Test fun radioProfilesAndEncryptedSecretsRoundTrip() {
        assertTrue(
            RadioProfiles.save(
                RadioProfile(
                    name = "shack",
                    address = "192.168.1.50",
                    user = "user1",
                    password = "secret-pass",
                    model = RigModels.IC705.id,
                )
            )
        )
        val loaded = RadioProfiles.load()
        assertEquals(1, loaded.size)
        assertEquals("secret-pass", loaded[0].password)
        val id = loaded[0].id
        RadioProfiles.markActive(id)
        assertEquals(id, RadioProfiles.activeId())
        assertTrue(RadioProfiles.rename(id, "den"))
        assertEquals("den", RadioProfiles.load().first().name)

        // Saving with a blank password must keep the previously stored secret.
        assertTrue(RadioProfiles.save(RadioProfiles.load().first().copy(user = "user2", password = "")))
        assertEquals("secret-pass", RadioProfiles.load().first().password)
        assertEquals("user2", RadioProfiles.load().first().user)

        // The password on disk must not be plaintext.
        val raw = File(dir, "prefs/arch705_radio_secrets.properties").readText()
        assertTrue(!raw.contains("secret-pass"))

        assertTrue(RadioProfiles.delete(id))
        assertTrue(RadioProfiles.load().isEmpty())
    }

    @Test fun logbookWritesAdifInDataDir() {
        Logbook.init()
        val now = System.currentTimeMillis()
        Logbook.add(
            Qso(
                call = "W1AW",
                grid = "FN31",
                mode = "FT8",
                rstSent = "-10",
                rstRcvd = "-12",
                startMs = now,
                endMs = now + 15_000,
                freqHz = 14_074_000,
                myCall = "BG2GA",
                myGrid = "PN11aa",
            )
        )
        val file = Logbook.file()
        assertTrue(file.isFile)
        assertTrue(file.readText().contains("W1AW"))
        assertTrue(Logbook.export().contains("W1AW"))
        Logbook.deleteAll()
    }
}
