// SPDX-License-Identifier: GPL-3.0-only
// ARCH-ICOM macOS port (modified from ARCH-ICOM by BG2GA, 2026-12); see LICENSE and NOTICE.md.
package uk.hamdigital.ui

internal fun beginMomentaryPtt(start: () -> Boolean, currentSession: () -> Long): Long =
    if (start()) currentSession() else 0L
