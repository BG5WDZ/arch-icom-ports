// SPDX-License-Identifier: GPL-3.0-only
// ARCH-ICOM macOS port (modified from ARCH-ICOM by BG2GA, 2026-12); see LICENSE and NOTICE.md.
package uk.hamdigital.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsDefaultsTest {
    @Test fun connectivityAndAudioDefaultsMatchAdvancedEdition() {
        val settings = Settings()
        assertFalse(settings.autoConnect)
        assertTrue(settings.backgroundKeepAlive)
        assertTrue(settings.backgroundAudio)
        assertFalse(settings.floatingPtt)
        assertFalse(settings.externalPttEnabled)
        assertFalse(settings.externalPttBackground)
        assertFalse(settings.externalPttBroadcastEnabled)
        assertTrue(settings.externalPttBroadcastPackage.isEmpty())
    }
}
