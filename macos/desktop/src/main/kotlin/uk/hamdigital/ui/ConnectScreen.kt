// SPDX-License-Identifier: GPL-3.0-only
// ARCH-ICOM macOS port (modified from ARCH-ICOM by BG2GA, 2026-12); see LICENSE and NOTICE.md.
package uk.hamdigital.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import uk.hamdigital.MainViewModel
import uk.hamdigital.Screen
import uk.hamdigital.core.AudioChoice
import uk.hamdigital.core.RadioProfile
import uk.hamdigital.core.RadioProfiles
import uk.hamdigital.core.RigModels
import uk.hamdigital.rig.Ic705
import uk.hamdigital.rig.IcomNet
import uk.hamdigital.rig.RigState

@Composable
fun ConnectScreen(vm: MainViewModel) {
    val saved by vm.settings.collectAsState()
    val settingsReady by vm.settingsReady.collectAsState()
    var active by remember { mutableStateOf<RadioProfile?>(null) }
    var profiles by remember { mutableStateOf(emptyList<RadioProfile>()) }
    val rig by Ic705.state.collectAsState()
    val status by IcomNet.status.collectAsState()
    val loggedIn by IcomNet.loginState.collectAsState()
    val authAcceptedGeneration by IcomNet.authAcceptedGeneration.collectAsState()
    val authenticatedGeneration by IcomNet.authenticatedGeneration.collectAsState()
    var modelId by rememberSaveable { mutableStateOf(active?.model ?: saved.rigModel) }
    var gatewayCom by rememberSaveable { mutableStateOf((active?.gatewayComPort ?: saved.gatewayComPort).toString()) }
    var address by rememberSaveable { mutableStateOf(active?.address ?: saved.wifiIp) }
    var user by rememberSaveable { mutableStateOf(active?.user ?: saved.wifiUser) }
    var password by remember { mutableStateOf(active?.password ?: "") }
    var defaults by rememberSaveable { mutableStateOf(active?.useDefaultPorts ?: saved.useDefaultPorts) }
    var autoConnect by rememberSaveable { mutableStateOf(saved.autoConnect) }
    var selectedProfileId by rememberSaveable { mutableStateOf(active?.id) }
    LaunchedEffect(saved.autoConnect) { autoConnect = saved.autoConnect }
    var control by rememberSaveable { mutableStateOf((active?.controlPort ?: saved.wifiPort).toString()) }
    var serial by rememberSaveable { mutableStateOf((active?.serialPort ?: saved.wifiCivPort).toString()) }
    var audio by rememberSaveable { mutableStateOf((active?.audioPort ?: saved.wifiAudioPort).toString()) }
    var error by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var pendingProfile by remember { mutableStateOf<RadioProfile?>(null) }
    var pendingGeneration by remember { mutableStateOf(0L) }
    var pendingSavedGeneration by remember { mutableStateOf(0L) }
    var loginStartedMs by remember { mutableLongStateOf(0L) }
    var powerWaitExpired by remember { mutableStateOf(false) }
    var profileSaveFailed by remember { mutableStateOf(false) }
    var profileSaveWarning by remember { mutableStateOf(false) }
    var proceedWithoutSavedProfile by remember { mutableStateOf(false) }
    var suppressAutoNavigation by remember { mutableStateOf(false) }
    var profileMenu by remember { mutableStateOf(false) }

    LaunchedEffect(rig.link, authAcceptedGeneration, authenticatedGeneration, pendingProfile, pendingGeneration, profileSaveFailed, proceedWithoutSavedProfile, suppressAutoNavigation) {
        val pending = pendingProfile
        val detectedModel = Ic705.model.value.id
        val profile = if (pending != null && detectedModel != RigModels.AUTO && detectedModel != pending.model)
            pending.copy(model = detectedModel) else pending
        if (profile != null) {
            modelId = profile.model
            if (saved.rigModel != profile.model) {
                vm.updateSettings { it.copy(rigModel = profile.model) }
            }
        }
        if (profile != null && pendingGeneration > 0L && authAcceptedGeneration == pendingGeneration &&
            pendingSavedGeneration != pendingGeneration) {
            val ok = withContext(Dispatchers.IO) { RadioProfiles.save(profile) }
            profileSaveFailed = !ok
            if (!ok) error = "登录成功，但系统密钥库无法安全保存密码。"
            pendingSavedGeneration = pendingGeneration
        }
        if (rig.link == RigState.Link.CONNECTED && pendingGeneration > 0L &&
            authenticatedGeneration == pendingGeneration) {
            if (profile != null && pendingSavedGeneration != pendingGeneration) {
                val ok = withContext(Dispatchers.IO) { RadioProfiles.save(profile) }
                profileSaveFailed = !ok
                if (!ok) error = "登录成功，但系统密钥库无法安全保存密码。"
            }
            if (profileSaveFailed && !proceedWithoutSavedProfile) {
                busy = false
                profileSaveWarning = true
                return@LaunchedEffect
            }
            if (suppressAutoNavigation) return@LaunchedEffect
            pendingProfile = null
            pendingGeneration = 0L
            pendingSavedGeneration = 0L
            busy = false
            vm.show(Screen.Control)
        }
    }
    LaunchedEffect(loggedIn, pendingGeneration, suppressAutoNavigation) {
        if (!suppressAutoNavigation && loggedIn && pendingGeneration == 0L) {
            busy = false
            vm.show(Screen.Control)
        }
    }
    LaunchedEffect(status, loggedIn) {
        if (busy && !loggedIn && status.isNotBlank()) {
            when {
                status.contains("认证未通过") || status.contains("拒绝用户名或密码") -> {
                    IcomNet.disconnect()
                    busy = false
                    error = "用户名或密码错误，请修改后重新登录。"
                    pendingProfile = null
                    pendingGeneration = 0L
                }
                status.contains("尚未释放") || status.contains("拒绝传输会话") || status.contains("0x50") ->
                    error = "传输会话被拒绝：请检查端口，或等待电台释放上一次异常关闭的会话。正在自动重试。"
                status.contains("网络错误") || status.contains("未建立") || status.contains("连接失败") ->
                    error = "网络暂时不可用，正在自动重试…"
                status.contains("软开机超时") -> {
                    IcomNet.disconnect()
                    busy = false
                    error = status
                    pendingProfile = null
                    pendingGeneration = 0L
                }
            }
        }
    }
    LaunchedEffect(busy, loginStartedMs) {
        if (busy && loginStartedMs > 0L) {
            while (busy && !loggedIn && System.currentTimeMillis() - loginStartedMs < 90_000L) kotlinx.coroutines.delay(1000)
            if (busy && !loggedIn && System.currentTimeMillis() - loginStartedMs >= 90_000L) {
                if (pendingGeneration > 0L && IcomNet.isAuthenticated(pendingGeneration)) {
                    busy = false
                    pendingProfile = null
                    pendingGeneration = 0L
                    vm.show(Screen.Control)
                    return@LaunchedEffect
                }
                IcomNet.disconnect()
                busy = false
                error = "登录或开机超时。可能是用户名/密码错误，也可能是当前电台仍占用上一次异常关闭的会话；请稍后重试。"
                pendingProfile = null
                pendingGeneration = 0L
            }
        }
    }
    LaunchedEffect(busy, powerWaitExpired) {
        if (busy && !powerWaitExpired) {
            kotlinx.coroutines.delay(10_000)
            powerWaitExpired = true
        }
    }

    fun chooseProfile(profile: RadioProfile) {
        active = profile
        selectedProfileId = profile.id
        modelId = profile.model
        gatewayCom = profile.gatewayComPort.toString()
        address = profile.address
        user = profile.user
        password = profile.password
        val fixedGateway = RigModels.requiresGateway(profile.model)
        defaults = fixedGateway || profile.useDefaultPorts
        control = if (fixedGateway) "50001" else profile.controlPort.toString()
        serial = if (fixedGateway) "50002" else profile.serialPort.toString()
        audio = if (fixedGateway) "50003" else profile.audioPort.toString()
        error = ""
        profileMenu = false
    }

    fun connect(wake: Boolean = true, connectModel: String = modelId, connectCom: Int = gatewayCom.toIntOrNull() ?: 0) {
        modelId = connectModel
        gatewayCom = connectCom.toString()
        val gateway = RigModels.requiresGateway(connectModel)
        val cp = if (gateway || defaults) 50001 else control.toIntOrNull() ?: 0
        val sp = if (gateway || defaults) 50002 else serial.toIntOrNull() ?: 0
        val ap = if (gateway || defaults) 50003 else audio.toIntOrNull() ?: 0
        val com = connectCom
        error = when {
            address.isBlank() -> "请输入电台地址。"
            user.isBlank() -> "请输入用户名。"
            password.isBlank() -> "请输入密码。"
            cp !in 1..65535 || sp !in 1..65535 || ap !in 1..65535 -> "端口必须是 1–65535。"
            cp == sp || cp == ap || sp == ap -> "三个端口不能重复。"
            gateway && com !in 1..255 -> "网关 COM 口必须是 1–255。"
            else -> ""
        }
        if (error.isNotEmpty()) return
        busy = true
        loginStartedMs = System.currentTimeMillis()
        powerWaitExpired = false
        error = ""
        profileSaveFailed = false
        profileSaveWarning = false
        proceedWithoutSavedProfile = false
        suppressAutoNavigation = false
        vm.updateSettings {
            it.copy(
                rigModel = connectModel, gatewayComPort = if (gateway) com else 3,
                wifiIp = address.trim(), wifiUser = user.trim(), wifiPass = "",
                wifiPort = cp, wifiCivPort = sp, wifiAudioPort = ap,
                useDefaultPorts = defaults, autoConnect = autoConnect, audio = AudioChoice.WIFI,
            )
        }
        val host = address.trim()
        val name = active?.takeIf { it.address == host && it.user == user.trim() }?.name ?: host
        val existing = profiles.firstOrNull { it.id == selectedProfileId } ?: profiles.firstOrNull { it.address == host && it.user == user.trim() }
        val profile = (existing ?: RadioProfile(name = name, address = host, user = user.trim(), password = password)).copy(
            address = host, user = user.trim(), password = password, model = connectModel,
            controlPort = cp, serialPort = sp, audioPort = ap, gatewayComPort = if (gateway) com else 3,
            useDefaultPorts = if (gateway) true else defaults,
        )
        pendingProfile = profile
        Ic705.configureModel(connectModel, saved.civAddr)
        val generation = IcomNet.connect(
            host, cp, user.trim(), password,
            if (defaults) -1 else sp, if (defaults) -1 else ap,
            powerOn = wake, modelId = connectModel,
        )
        if (generation <= 0L) {
            busy = false
            error = IcomNet.status.value.ifBlank { "连接启动失败，请稍候重试" }
            return
        }
        pendingGeneration = generation
    }

    LaunchedEffect(settingsReady, saved.rigModel, saved.gatewayComPort) {
        if (settingsReady && active == null && !busy && !IcomNet.hasActiveTarget()) {
            modelId = saved.rigModel
            gatewayCom = saved.gatewayComPort.toString()
        }
    }
    LaunchedEffect(settingsReady) {
        if (!settingsReady) return@LaunchedEffect
        val (snapshot, activeId) = withContext(Dispatchers.IO) {
            RadioProfiles.loadSnapshot() to RadioProfiles.activeId()
        }
        if (snapshot.loadFailed) {
            error = "保存的电台档案读取失败，为避免覆盖数据，本次不会自动登录。请重新输入或修复应用存储。"
            return@LaunchedEffect
        }
        profiles = snapshot.profiles
        val activeProfile = snapshot.profiles.firstOrNull { it.id == activeId }
        val activeUnreadable = activeId.isNotBlank() && activeId in snapshot.unreadableIds
        val profile = if (activeUnreadable) activeProfile
            else activeProfile?.takeIf { it.password.isNotBlank() }
                ?: snapshot.profiles.firstOrNull { it.password.isNotBlank() }
                ?: activeProfile
        active = profile
        selectedProfileId = profile?.id
        autoConnect = saved.autoConnect
        if (profile != null) {
            modelId = profile.model
            gatewayCom = profile.gatewayComPort.toString()
            address = profile.address
            user = profile.user
            password = profile.password
            defaults = profile.useDefaultPorts
            control = profile.controlPort.toString()
            serial = profile.serialPort.toString()
            audio = profile.audioPort.toString()
        }
        if (activeUnreadable) {
            password = ""
            error = "已保存的密码无法从系统密钥库解密，请重新输入密码。"
            return@LaunchedEffect
        }
        if (!saved.autoConnect || !IcomNet.autoLoginAllowed()) return@LaunchedEffect
        if (IcomNet.hasActiveTarget()) {
            busy = true
            loginStartedMs = System.currentTimeMillis()
            return@LaunchedEffect
        }
        if (profile != null && profile.address.isNotBlank() && profile.user.isNotBlank() && profile.password.isNotBlank())
            connect(wake = true, connectModel = profile.model, connectCom = profile.gatewayComPort)
    }

    if (profileSaveWarning) AlertDialog(
        onDismissRequest = { },
        title = { uk.hamdigital.ui.Text("密码未保存") },
        text = { uk.hamdigital.ui.Text("本次已经登录，但系统密钥库无法安全保存密码，下一次启动将需要重新输入。可以继续本次控制，或断开后检查设备安全设置。") },
        confirmButton = {
            TextButton({
                profileSaveWarning = false
                proceedWithoutSavedProfile = true
            }) { uk.hamdigital.ui.Text("仅本次继续") }
        },
        dismissButton = {
            TextButton({
                profileSaveWarning = false
                suppressAutoNavigation = true
                busy = false
                pendingProfile = null
                pendingGeneration = 0L
                pendingSavedGeneration = 0L
                IcomNet.disconnect()
            }) { uk.hamdigital.ui.Text("断开连接", color = Pal.Red) }
        },
    )

    val connected = rig.link == RigState.Link.CONNECTED
    ModeFrame(
        title = "连接电台",
        onBack = { vm.back() },
        showBack = false,
        subtitle = "选择已保存的电台，或填写电台网络地址与账号信息",
        titleBadge = if (connected) "已连接" else null,
        actions = {
            if (connected) ArchNavAction("进入控制台") { vm.show(Screen.Control) }
        },
    ) {
        Row(Modifier.fillMaxSize().padding(bottom = 18.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            // ---- Left column: saved radios + connection status + advice ----
            Column(
                Modifier.width(330.dp).fillMaxHeight().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ArchCard(Modifier.fillMaxWidth()) {
                    Column {
                        CardHeading("已保存的电台", trailing = {
                            if (profiles.isNotEmpty()) uk.hamdigital.ui.Text("${profiles.size}", color = Pal.Muted, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                        })
                        if (profiles.isEmpty()) {
                            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.03f)).padding(16.dp)) {
                                uk.hamdigital.ui.Text("还没有保存的电台", color = Pal.Text2, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                uk.hamdigital.ui.Text("在右侧填写地址和账号，登录成功后会自动保存为电台档案。", color = Pal.Muted, fontSize = 11.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 4.dp))
                            }
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                profiles.forEach { profile ->
                                    val selected = active?.id == profile.id
                                    val fixedGateway = RigModels.requiresGateway(profile.model)
                                    Column(
                                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                            .background(if (selected) Pal.Accent.copy(alpha = 0.12f) else Color.White.copy(alpha = 0.03f))
                                            .border(1.dp, if (selected) Pal.Accent.copy(alpha = 0.40f) else Color.White.copy(alpha = 0.07f), RoundedCornerShape(12.dp))
                                            .clickable(enabled = !busy) { chooseProfile(profile) }
                                            .padding(horizontal = 11.dp, vertical = 10.dp),
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Box(Modifier.size(7.dp).clip(CircleShape).background(if (selected) Pal.Cyan else Pal.Dim))
                                            uk.hamdigital.ui.Text(profile.displayName(), color = if (selected) Pal.Text else Pal.Text2, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.padding(start = 8.dp).weight(1f))
                                            if (selected) uk.hamdigital.ui.Text("当前", color = Pal.Cyan, fontSize = 10.sp, fontWeight = FontWeight.Medium)
                                        }
                                        uk.hamdigital.ui.Text(RigModels.displayName(profile.model) + " · " + profile.address, color = Pal.Muted, fontSize = 11.sp, maxLines = 1, modifier = Modifier.padding(top = 4.dp, start = 15.dp))
                                        uk.hamdigital.ui.Text(
                                            if (fixedGateway) "网关 COM ${profile.gatewayComPort} · 端口 50001/50002/50003"
                                            else "控制 ${profile.controlPort} · 串口 ${profile.serialPort} · 音频 ${profile.audioPort}",
                                            color = Pal.Dim, fontSize = 10.sp, fontFamily = FontFamily.Monospace, maxLines = 1, modifier = Modifier.padding(top = 2.dp, start = 15.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                ArchCard(Modifier.fillMaxWidth()) {
                    Column {
                        CardHeading("连接状态")
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(7.dp).clip(CircleShape).background(when { connected -> Pal.Green; busy -> Pal.Amber; else -> Pal.Dim }))
                            uk.hamdigital.ui.Text(if (connected) "已连接当前电台" else if (busy) "正在连接…" else "等待连接", color = if (connected) Pal.Green else Pal.Text2, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 8.dp))
                        }
                        if (status.isNotBlank()) uk.hamdigital.ui.Text(status, color = Pal.Text2, fontSize = 11.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 7.dp))
                    }
                }
                ArchCard(Modifier.fillMaxWidth()) {
                    Column {
                        CardHeading("安全连接提示")
                        uk.hamdigital.ui.Text("直连 UDP 协议本身不提供 TLS/DTLS 加密。不要把 50001–50003 裸露在公网；外网访问请使用 WireGuard、Tailscale 等受保护网络。", color = Pal.Muted, fontSize = 11.sp, lineHeight = 17.sp)
                    }
                }
            }

            // ---- Right column: login form ----
            Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState())) {
                ArchCard(Modifier.widthIn(max = 680.dp).fillMaxWidth(), contentPadding = PaddingValues(18.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        CardHeading("设备与登录信息")
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            DeviceModelField(modelId, !busy && !IcomNet.hasActiveTarget(), Modifier.weight(1f)) { id ->
                                modelId = id
                                vm.updateSettings { it.copy(rigModel = id) }
                                Ic705.configureModel(id, saved.civAddr)
                            }
                            if (RigModels.requiresGateway(modelId)) CompactField(
                                gatewayCom,
                                { gatewayCom = it.filter(Char::isDigit).take(3) },
                                "网关 COM 口",
                                Modifier.weight(1f),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            )
                        }
                        if (modelId == RigModels.AUTO) uk.hamdigital.ui.Text(
                            "需要网关的 USB 机型请在“设备型号”中手动选择。",
                            color = Pal.Amber, fontSize = 11.sp, lineHeight = 16.sp,
                        )
                        Box(Modifier.fillMaxWidth()) {
                            CompactField(address, {
                                address = it.trim()
                                if (active != null && (active?.address != address || active?.user != user)) {
                                    active = null
                                    selectedProfileId = null
                                }
                            }, "地址 / IP 或域名", Modifier.fillMaxWidth(), trailing = {
                                ArchPressable(
                                    onClick = { profileMenu = true },
                                    enabled = profiles.isNotEmpty() && !busy,
                                    modifier = Modifier.height(36.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Box(
                                        Modifier.clip(ArchControlShape)
                                            .background(if (profiles.isEmpty() || busy) Pal.Surface1 else Pal.Accent.copy(alpha = 0.22f))
                                            .padding(horizontal = 12.dp, vertical = 7.dp),
                                        contentAlignment = Alignment.Center,
                                    ) { uk.hamdigital.ui.Text("选择", color = if (profiles.isEmpty() || busy) Pal.Dim else Pal.Cyan, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
                                }
                            })
                            DropdownMenu(expanded = profileMenu, onDismissRequest = { profileMenu = false }) {
                                profiles.forEach { profile ->
                                    DropdownMenuItem(
                                        text = {
                                            Column {
                                                uk.hamdigital.ui.Text(profile.displayName(), color = Pal.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                                uk.hamdigital.ui.Text(RigModels.displayName(profile.model) + " · " + profile.address, color = Pal.Muted, fontSize = 10.sp)
                                            }
                                        },
                                        onClick = { chooseProfile(profile) },
                                    )
                                }
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            CompactField(user, { user = it }, "用户名", Modifier.weight(1f))
                            CompactField(password, { password = it }, "密码", Modifier.weight(1f), password = true)
                        }
                        if (RigModels.requiresGateway(modelId)) {
                            LoginToggle("默认端口", "网关固定使用 50001 / 50002 / 50003", true) { }
                        } else {
                            LoginToggle("默认端口", "50001 / 50002 / 50003", defaults) { defaults = it }
                        }
                        if (!defaults && !RigModels.requiresGateway(modelId)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                PortField("控制", control, { control = it }, Modifier.weight(1f))
                                PortField("串口", serial, { serial = it }, Modifier.weight(1f))
                                PortField("音频", audio, { audio = it }, Modifier.weight(1f))
                            }
                        }
                        LoginToggle("开机自动连接", "启动 APP 后自动连接上次使用的电台", autoConnect) { enabled ->
                            autoConnect = enabled
                            vm.updateSettings { it.copy(autoConnect = enabled) }
                        }
                        if (active != null) uk.hamdigital.ui.Text("已保存电台 · 凭据已安全保存", color = Pal.Green, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                        if (error.isNotEmpty()) uk.hamdigital.ui.Text(error, color = Pal.Red, fontSize = 12.sp, lineHeight = 17.sp)
                        if (busy) uk.hamdigital.ui.Text(
                            if (!powerWaitExpired) "正在软开机，请等待约 10 秒，不要反复按开机键。"
                            else "正在建立远程会话；旧会话释放后会自动重试。",
                            color = if (powerWaitExpired) Pal.Text2 else Pal.Cyan,
                            fontSize = 12.sp, lineHeight = 17.sp,
                        )
                        ArchPressable(onClick = { connect(wake = true) }, enabled = !busy, modifier = Modifier.fillMaxWidth().height(50.dp), contentAlignment = Alignment.Center) {
                            Box(
                                Modifier.fillMaxSize().clip(ArchControlShape)
                                    .background(
                                        Brush.horizontalGradient(
                                            listOf(
                                                if (busy) Pal.Accent.copy(alpha = 0.35f) else Pal.Accent,
                                                if (busy) Pal.Accent.copy(alpha = 0.16f) else Color(0xFF4FC3FF),
                                            ),
                                        ),
                                    ),
                                contentAlignment = Alignment.Center,
                            ) { uk.hamdigital.ui.Text(if (busy && !powerWaitExpired) "请等待约 10 秒，正在开机…" else if (busy) "正在连接或等待旧会话释放…" else "登录并开机", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
                        }
                        if (busy) {
                            ArchPressable(onClick = {
                                IcomNet.disconnect()
                                vm.updateSettings { it.copy(audio = AudioChoice.WIFI) }
                                busy = false
                                pendingProfile = null
                                pendingGeneration = 0L
                                pendingSavedGeneration = 0L
                                error = "已取消连接，请检查地址、端口和 VPN 后重新登录"
                            }, modifier = Modifier.fillMaxWidth().height(34.dp), contentAlignment = Alignment.Center) {
                                uk.hamdigital.ui.Text("取消连接", color = Pal.Amber, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                uk.hamdigital.ui.Text("提示：登录成功后会保存地址与密码（macOS 钥匙串加密）。也可以在侧栏的「设置 → 电台连接」中管理电台档案。", color = Pal.Dim, fontSize = 10.sp, lineHeight = 15.sp, modifier = Modifier.widthIn(max = 680.dp).padding(horizontal = 2.dp))
            }
        }
    }
}


@Composable
private fun LoginToggle(title: String, subtitle: String, checked: Boolean, onChecked: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 1.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            uk.hamdigital.ui.Text(title, color = Pal.Text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            uk.hamdigital.ui.Text(subtitle, color = Pal.Muted, fontSize = 11.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onChecked,
            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = Pal.Green, uncheckedThumbColor = Pal.Text2, uncheckedTrackColor = Pal.Surface3),
        )
    }
}

@Composable
private fun DeviceModelField(modelId: String, enabled: Boolean, modifier: Modifier = Modifier, onChange: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier) {
        CompactField(
            value = RigModels.displayName(modelId),
            onValueChange = {},
            label = "设备型号",
            modifier = Modifier.fillMaxWidth(),
            readOnly = true,
            enabled = enabled,
            trailing = { uk.hamdigital.ui.Text("▾", color = if (enabled) Pal.Cyan else Pal.Dim, fontSize = 18.sp) },
            valueColor = Pal.Cyan,
        )
        Box(
            Modifier.matchParentSize().clickable(enabled = enabled) { expanded = true },
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { uk.hamdigital.ui.Text("自动识别", color = Pal.Text, fontSize = 13.sp) },
                onClick = { expanded = false; onChange(RigModels.AUTO) },
            )
            RigModels.all.forEach { model ->
                DropdownMenuItem(
                    text = { uk.hamdigital.ui.Text(model.displayName, color = Pal.Text, fontSize = 13.sp) },
                    onClick = { expanded = false; onChange(model.id) },
                )
            }
        }
    }
}


@Composable
private fun PortField(label: String, value: String, onChange: (String) -> Unit, modifier: Modifier) {
    CompactField(
        value = value,
        onValueChange = { onChange(it.filter(Char::isDigit).take(5)) },
        label = label,
        modifier = modifier,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
}


