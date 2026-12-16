// SPDX-License-Identifier: GPL-3.0-only
// ARCH-ICOM macOS port (modified from ARCH-ICOM by BG2GA, 2026-12); see LICENSE and NOTICE.md.
package uk.hamdigital.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import uk.hamdigital.MainViewModel
import uk.hamdigital.audio.Transmitter
import uk.hamdigital.audio.VoiceTx
import uk.hamdigital.core.PttLock
import uk.hamdigital.rig.Ic705
import uk.hamdigital.rig.RigState

/** The inline PTT button used on the control page (desktop port: no haptics / runtime permissions). */
@Composable
fun InlinePttButton(vm: MainViewModel, modifier: Modifier = Modifier, height: Dp = 60.dp) {
    VoicePttButton(vm, modifier.fillMaxWidth(), compact = false, buttonHeight = height)
}

@Composable
private fun VoicePttButton(
    vm: MainViewModel,
    modifier: Modifier = Modifier,
    compact: Boolean,
    buttonHeight: Dp,
) {
    val settings by vm.settings.collectAsState()
    val gate = rememberTxGate(vm)
    val rig by Ic705.state.collectAsState()
    val txOn by Transmitter.on.collectAsState()
    val locked by PttLock.locked.collectAsState()
    val active by VoiceTx.active.collectAsState()
    var error by remember { mutableStateOf("") }
    LaunchedEffect(error) {
        if (error == "PTT 已锁定" || error == "PTT 已解锁") {
            delay(1000)
            error = ""
        }
    }

    fun releasePress(pressSession: Long) {
        if (pressSession <= 0L) return
        VoiceTx.release(pressSession)
    }

    fun stopNow() {
        VoiceTx.stop()
    }

    fun start(): Boolean {
        error = ""
        if (locked) { error = "PTT 已锁定，请先点右上角解锁"; return false }
        if (rig.link != RigState.Link.CONNECTED) { error = "电台未连接"; return false }
        if (!VoiceTx.start(settings)) {
            error = VoiceTx.lastError.value.ifBlank { "PTT 启动失败" }
            return false
        }
        return true
    }

    val buttonScale by animateFloatAsState(if (active && txOn) 0.975f else 1f, spring(dampingRatio = 0.68f, stiffness = Spring.StiffnessMediumLow), label = "ptt-scale")
    val buttonColor by animateColorAsState(
        targetValue = if (active && txOn) Pal.Red else if (locked) Color(0xFF2A3038) else Color(0xFF17384A),
        animationSpec = androidx.compose.animation.core.tween(160),
        label = "ptt-color",
    )
    LaunchedEffect(txOn) {
        if (!txOn && VoiceTx.active.value) {
            VoiceTx.stop()
            error = "发射已由安全机制停止"
        }
    }
    DisposableEffect(Unit) { onDispose { VoiceTx.stop() } }

    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        if (error.isNotBlank()) uk.hamdigital.ui.Text(error, color = Pal.Red, fontSize = 10.sp, modifier = Modifier.padding(bottom = 3.dp))
        val buttonSize = Modifier.fillMaxWidth().height(buttonHeight)
        Box(buttonSize) {
            Box(
                Modifier.fillMaxSize().semantics { contentDescription = if (locked) "PTT 已锁定" else if (settings.pttMode == "toggle") "点按发射" else "按住发射" }
                    .graphicsLayer { scaleX = buttonScale; scaleY = buttonScale }
                    .clip(RoundedCornerShape(18.dp))
                    .background(buttonColor)
                    .border(1.dp, if (active && txOn) Color.White.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.12f), RoundedCornerShape(18.dp))
                    .then(if (locked) Modifier else if (settings.pttMode == "toggle") {
                        Modifier.pointerInput(settings.txOk, gate, settings.pttMode) {
                            detectTapGestures {
                                if (VoiceTx.active.value) stopNow()
                                else if (settings.txOk) start()
                                else gate.run { error = "已接受发射许可，请再次点按 PTT" }
                            }
                        }
                    } else {
                        Modifier.pointerInput(settings.txOk, gate, settings.pttMode) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = true)
                                val pressSession = beginMomentaryPtt(
                                    start = {
                                        if (settings.txOk) start()
                                        else {
                                            gate.run { error = "已接受发射许可，请再次按住 PTT" }
                                            false
                                        }
                                    },
                                    currentSession = VoiceTx::currentSession,
                                )
                                try {
                                    while (true) {
                                        val event = awaitPointerEvent(PointerEventPass.Main)
                                        val tracked = event.changes.firstOrNull { it.id == down.id }
                                        if (tracked == null || !tracked.pressed) break
                                    }
                                } finally {
                                    releasePress(pressSession)
                                }
                            }
                        }
                    }),
                contentAlignment = Alignment.Center,
            ) {
                uk.hamdigital.ui.Text(
                    when { active -> if (settings.pttMode == "toggle") "停止" else "发射"; locked -> "已锁定"; settings.pttMode == "toggle" -> "点按发射"; else -> "PTT" },
                    color = when { active -> Color.White; locked -> Pal.Muted; else -> Pal.Amber },
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                )
            }
            Box(
                Modifier.align(Alignment.TopEnd).padding(4.dp).size(30.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (locked) Pal.Amber.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.10f))
                    .border(1.dp, if (locked) Pal.Amber.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.16f), RoundedCornerShape(8.dp))
                    .clickable {
                        if (active) stopNow()
                        PttLock.toggle()
                        error = if (PttLock.locked.value) "PTT 已锁定" else "PTT 已解锁"
                    },
                contentAlignment = Alignment.Center,
            ) { Icon(if (locked) Icons.Filled.Lock else Icons.Filled.LockOpen, null, tint = if (locked) Pal.Amber else Pal.Text2, modifier = Modifier.size(17.dp)) }
        }
    }
}
