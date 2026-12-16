// SPDX-License-Identifier: GPL-3.0-only
// ARCH-ICOM macOS port (modified from ARCH-ICOM by BG2GA, 2026-12); see LICENSE and NOTICE.md.
// Desktop app shell: persistent macOS-style sidebar (brand, station status, navigation) + page content.
package uk.hamdigital.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ListAlt
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import uk.hamdigital.MainViewModel
import uk.hamdigital.Screen
import uk.hamdigital.core.AudioChat
import uk.hamdigital.core.Settings
import uk.hamdigital.rig.Ic705
import uk.hamdigital.rig.IcomNet
import uk.hamdigital.rig.RigState

@Composable
fun AppShell(vm: MainViewModel, content: @Composable () -> Unit) {
    val settings by vm.settings.collectAsState()
    val screen by vm.screen.collectAsState()
    val rig by Ic705.state.collectAsState()
    val model by Ic705.model.collectAsState()
    val loggedIn by IcomNet.loginState.collectAsState()
    val latency by IcomNet.latencyMs.collectAsState()
    val clips by AudioChat.clips.collectAsState()
    val connected = rig.link == RigState.Link.CONNECTED
    val unplayed = clips.count { !it.played }

    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF090C12), Pal.Bg, Color(0xFF05070B))))) {
        Box(Modifier.fillMaxWidth().height(220.dp).background(Brush.verticalGradient(listOf(Pal.Accent.copy(alpha = 0.06f), Color.Transparent))))
        Row(Modifier.fillMaxSize()) {
            Sidebar(vm, screen, settings, model.displayName, connected, loggedIn, latency, unplayed)
            Box(Modifier.width(1.dp).fillMaxHeight().background(Color.White.copy(alpha = 0.07f)))
            Box(Modifier.weight(1f).fillMaxHeight()) { content() }
        }
    }
}

@Composable
private fun Sidebar(
    vm: MainViewModel,
    screen: Screen,
    settings: Settings,
    modelName: String,
    connected: Boolean,
    loggedIn: Boolean,
    latency: Long,
    unplayed: Int,
) {
    Column(
        Modifier.width(216.dp).fillMaxHeight().background(Color(0xFF0A0D14)).padding(horizontal = 14.dp, vertical = 20.dp),
    ) {
        Column(Modifier.padding(horizontal = 6.dp)) {
            uk.hamdigital.ui.Text("ARCH-ICOM", fontFamily = OrbitronFamily, fontWeight = FontWeight.Bold, fontSize = 21.sp, color = Pal.Text, letterSpacing = (-0.2).sp, maxLines = 1)
            Row(Modifier.padding(top = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(4.dp).clip(CircleShape).background(Pal.Cyan))
                uk.hamdigital.ui.Text("ICOM 电台直连控制台", color = Pal.Cyan.copy(alpha = 0.82f), fontSize = 10.sp, fontWeight = FontWeight.Medium, letterSpacing = 1.0.sp, modifier = Modifier.padding(start = 6.dp), maxLines = 1)
            }
        }
        Spacer(Modifier.height(18.dp))
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.035f))
                .border(1.dp, Color.White.copy(alpha = 0.07f), RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(when { connected -> Pal.Green; loggedIn -> Pal.Amber; else -> Pal.Dim }))
                uk.hamdigital.ui.Text(when { connected -> "已连接"; loggedIn -> "认证中…"; else -> "未连接" }, color = if (connected) Pal.Green else Pal.Text2, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 7.dp))
                Spacer(Modifier.weight(1f))
                uk.hamdigital.ui.Text(modelName, color = Pal.Cyan.copy(alpha = 0.85f), fontSize = 10.sp, fontFamily = FontFamily.Monospace, maxLines = 1)
            }
            uk.hamdigital.ui.Text(
                when {
                    connected -> "延迟 ${if (latency >= 0) "$latency ms" else "—"} · 网络直连"
                    loggedIn -> "正在建立传输通道…"
                    else -> "到「连接电台」登录"
                },
                color = Pal.Muted, fontSize = 10.sp, modifier = Modifier.padding(top = 5.dp), maxLines = 1,
            )
        }
        Spacer(Modifier.height(18.dp))
        NavLabel("主控")
        SidebarNavItem("控制台", Icons.Filled.Tune, screen == Screen.Control) { vm.show(Screen.Control) }
        SidebarNavItem("语音记录", Icons.Filled.GraphicEq, screen == Screen.AudioChat, badge = if (unplayed > 0) unplayed.toString() else null) { vm.show(Screen.AudioChat) }
        SidebarNavItem("通信日志", Icons.AutoMirrored.Filled.ListAlt, screen == Screen.Log) { vm.show(Screen.Log) }
        Spacer(Modifier.height(14.dp))
        NavLabel("系统")
        SidebarNavItem("设置", Icons.Filled.Settings, screen == Screen.SettingsPage) { vm.show(Screen.SettingsPage) }
        SidebarNavItem("使用说明", Icons.AutoMirrored.Filled.MenuBook, screen == Screen.Guide) { vm.show(Screen.Guide) }
        Spacer(Modifier.height(14.dp))
        NavLabel("连接")
        SidebarNavItem("连接电台", Icons.Filled.Wifi, screen == Screen.Connect) { vm.show(Screen.Connect) }
        Spacer(Modifier.weight(1f))
        Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.06f)))
        Column(Modifier.padding(top = 12.dp, start = 4.dp, end = 4.dp)) {
            uk.hamdigital.ui.Text(if (settings.callsign.isNotBlank()) settings.callsign else "未设置呼号", color = Pal.Text2, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            uk.hamdigital.ui.Text(listOfNotNull(settings.locator.ifBlank { null }, "v1.2.22", "GPL-3.0").joinToString("  ·  "), color = Pal.Dim, fontSize = 9.sp, maxLines = 1, modifier = Modifier.padding(top = 3.dp))
        }
    }
}

@Composable
private fun NavLabel(text: String) {
    uk.hamdigital.ui.Text(text, color = Pal.Dim, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.8.sp, modifier = Modifier.padding(start = 12.dp, top = 2.dp, bottom = 6.dp))
}

@Composable
internal fun SidebarNavItem(label: String, icon: ImageVector, active: Boolean, badge: String? = null, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        Modifier.fillMaxWidth().height(38.dp).padding(vertical = 1.dp).clip(RoundedCornerShape(10.dp))
            .background(if (active) Pal.Accent.copy(alpha = 0.16f) else Color.Transparent)
            .then(if (active) Modifier.border(1.dp, Pal.Accent.copy(alpha = 0.32f), RoundedCornerShape(10.dp)) else Modifier)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(3.dp).height(16.dp).clip(RoundedCornerShape(2.dp)).background(if (active) Pal.Cyan else Color.Transparent))
        Icon(icon, null, tint = if (active) Pal.Cyan else Pal.Muted, modifier = Modifier.padding(start = 8.dp).size(17.dp))
        uk.hamdigital.ui.Text(label, color = if (active) Pal.Text else Pal.Text2, fontSize = 13.sp, fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal, modifier = Modifier.padding(start = 10.dp).weight(1f), maxLines = 1)
        if (badge != null) {
            Box(Modifier.clip(ArchPillShape).background(Pal.Red).padding(horizontal = 6.dp, vertical = 1.dp)) {
                uk.hamdigital.ui.Text(badge, color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            }
        }
    }
}
