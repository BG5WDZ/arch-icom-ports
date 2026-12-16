// SPDX-License-Identifier: GPL-3.0-only
// ARCH-ICOM macOS port (modified from ARCH-ICOM by BG2GA, 2026-12); see LICENSE and NOTICE.md.
package uk.hamdigital

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExternalPttBroadcastsTest {
    @Test fun usesExplicitDownUpPairsAndRejectsOpenAppActions() {
        assertEquals(ExternalPttBroadcasts.DOWN, ExternalPttBroadcasts.typeOf("com.zello.ptt.down"))
        assertEquals(ExternalPttBroadcasts.UP, ExternalPttBroadcasts.typeOf("com.zello.ptt.up"))
        assertNull(ExternalPttBroadcasts.typeOf("com.android.action.OPEN_PTT_APPLICATION"))
        assertNull(ExternalPttBroadcasts.typeOf("android.intent.action.GLOBAL_BUTTON"))
        assertTrue(ExternalPttBroadcasts.builtInCount() >= 60)
    }

    @Test fun sonimXpPttBroadcastsAreRecognized() {
        assertEquals(ExternalPttBroadcasts.DOWN, ExternalPttBroadcasts.typeOf("com.sonim.intent.action.PTT_KEY_DOWN"))
        assertEquals(ExternalPttBroadcasts.UP, ExternalPttBroadcasts.typeOf("com.sonim.intent.action.PTT_KEY_UP"))
    }
}
