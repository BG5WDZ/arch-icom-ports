# NOTICE — 修改声明（GPL-3.0）

本仓库是 **ARCH-ICOM** 的修改版本（modified version）。原项目信息：

- 名称：ARCH-ICOM（ARCH-705 基础版）
- 上游地址：https://github.com/bg2ga/ARCH-ICOM
- 原作者：BG2GA
- 上游版本：`main` 分支提交 `cc91021484`（v1.2.22 / versionCode 34，2026-12-12）
- 许可证：GNU General Public License v3.0（`GPL-3.0-only`）

修改时间：**2026 年 12 月**。修改内容：

1. **新增 `macos/` 目录**：Apple Silicon (arm64) macOS 桌面移植版（Compose Multiplatform Desktop / Kotlin/JVM 17），
   复用上游 UI 结构与 Icom LAN/UDP 协议代码（`rig/`、`icom/`、`core/` 等），替换 Android 平台层
   （DataStore/SharedPreferences/Android Keystore/AudioRecord/AudioTrack/界面资源等）为桌面实现。
   同时加入 SDR 风格频谱/瀑布与语音记录（自动录音 + 聊天式回放）功能。新增的 macOS 文件按 GPL-3.0-only 发布。
2. **修改 `android/` 目录**（上游 `main` 分支基础版）：
   - 频谱/瀑布改为 SDR 风格（平滑曲线 + 渐变填充 + 峰值保持 + dB/频率网格 + 4 套调色板 + 平滑设置）；
     对应新增 `ui/SpectrumStyle.kt`、`ui/WaterfallImage.kt`，重写 `ui/IcomScopeView.kt`，
     并调整 `core/SettingsStore.kt`、`ui/ControlScreen.kt`、`ui/SettingsScreen.kt`。
   - 新增语音记录功能：自动录制电台接收音频、按语音分段保存 16 kHz WAV、索引与微信式聊天界面；
     新增 `core/AudioChatCore.kt`、`core/AudioChat.kt`、`ui/AudioChatScreen.kt`，并接入
     `audio/AudioIn.kt`、`HamDigitalApp.kt`、`MainActivity.kt`、`MainViewModel.kt`、`ui/AppScreens.kt`、
     `ui/ControlScreen.kt`、`core/SettingsStore.kt`。
   - 新增单元测试 `core/AudioChatTest.kt`、`ui/SpectrumStyleTest.kt`，并更新构建/源码说明文档。
3. **新增仓库级说明与合规文件**：`README.md`、`NOTICE.md`、`THIRD_PARTY_NOTICES.md`、`SECURITY.md`、`.gitignore`、
   `licenses/Orbitron-OFL.txt`（Orbitron 字体许可）。

除上述修改外，上游代码的版权归原作者及其他权利人所有。所有修改后的文件及本衍生作品继续按
**GNU GPL v3.0（`GPL-3.0-only`）** 分发，完整许可证见根目录 [LICENSE](LICENSE)。
如再分发本作品的二进制形式（APK、`.app` 等），请按 GPL-3.0 第 6 条同时提供对应源代码（本仓库相应版本）
及本修改声明，并不得移除任何许可证、版权与第三方声明文件。

本仓库与 Icom Inc. 及其他设备厂商没有隶属、赞助、认证或授权关系。
