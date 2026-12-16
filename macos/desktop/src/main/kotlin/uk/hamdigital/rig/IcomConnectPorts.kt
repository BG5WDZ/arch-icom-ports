// SPDX-License-Identifier: GPL-3.0-only
// ARCH-ICOM macOS port (modified from ARCH-ICOM by BG2GA, 2026-12); see LICENSE and NOTICE.md.
package uk.hamdigital.rig

import uk.hamdigital.core.RigModels

internal data class IcomConnectPorts(val control: Int, val serial: Int, val audio: Int)

internal fun requiresIcomGateway(modelId: String): Boolean = RigModels.byId(modelId)?.hasLan == false

internal fun effectiveIcomPorts(modelId: String, control: Int, serial: Int, audio: Int): IcomConnectPorts =
    if (requiresIcomGateway(modelId)) {
        IcomConnectPorts(50001, 50002, 50003)
    } else {
        IcomConnectPorts(control, serial, audio)
    }
