// SPDX-License-Identifier: GPL-3.0-only
// ARCH-ICOM macOS port (modified from ARCH-ICOM by BG2GA, 2026-12); see LICENSE and NOTICE.md.
package uk.hamdigital.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TxSafetyTest {
    @Test fun onlyNormalAudioModeAllowsTransmit() {
        assertFalse(TxSafety.blocksMode(0))
        assertTrue(TxSafety.blocksMode(2))
        assertFalse(TxSafety.blocksMode(3))
        assertFalse(TxSafety.blocksMode(1))
    }
}
