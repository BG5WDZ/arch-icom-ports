// SPDX-License-Identifier: GPL-3.0-only
// ARCH-ICOM macOS port (modified from ARCH-ICOM by BG2GA, 2026-12); see LICENSE and NOTICE.md.
package uk.hamdigital.core

/**
 * Desktop stub: macOS has no phone-call audio mode, so blocking never triggers.
 */
object TxSafety {
    fun configure() {}
    fun configure(onBlocked: () -> Unit) { /* no-op on desktop */ }
    fun inCommunicationMode(): Boolean = false

    /** Android AudioManager mode constants: 0 normal, 1 ringtone, 2 in-call, 3 in-communication. */
    fun blocksMode(audioMode: Int): Boolean = audioMode == 2
}
