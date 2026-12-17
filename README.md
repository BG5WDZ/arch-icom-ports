> **本仓库已拆分并归档（2026-12-17）**
>
> - **macOS 版**：https://github.com/BG5WDZ/ARCH-ICOM-macOS
> - **Android 版**：https://github.com/BG5WDZ/ARCH-ICOM-Android
>
> 本项目原来把 macOS 与 Android 移植代码放在同一个仓库；现已拆分为两个独立仓库，
> 本仓库仅保留历史提交与旧版 Release，不再继续更新。请前往对应平台的新仓库查看最新源码、说明与 Release。

# ARCH-ICOM 跨平台移植版（macOS + Android）

本项目是 [bg2ga/ARCH-ICOM](https://github.com/bg2ga/ARCH-ICOM)（作者 **BG2GA**，GPL-3.0）的**修改版 / 移植仓库**：
在基础版（`main` 分支 1.2.22）基础上增加 macOS 原生版本，并把新做的 **SDR 风格频谱/瀑布** 与
**语音记录（微信式聊天界面）** 功能同步到了 Android 基础版。

> 原项目版权归原作者所有；本仓库的修改同样按 **GNU GPL v3.0** 发布。
> 详见 [LICENSE](LICENSE)、[NOTICE.md](NOTICE.md)、[THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。
> 本项目与 Icom Inc. 及其他设备厂商无隶属、赞助或授权关系。

## 目录

| 目录 | 说明 |
| --- | --- |
| [`macos/`](macos/) | Apple Silicon (arm64) macOS 原生版（Compose Multiplatform Desktop / Kotlin 2.4 / JDK 17），说明见 [macos/README.md](macos/README.md) |
| [`android/`](android/) | 在上游 ARCH-ICOM 基础版（`main` 1.2.22）上修改的 Android 工程（Kotlin + Jetpack Compose） |
| [`docs/screenshots/`](docs/screenshots/) | 界面预览截图 |
| [`licenses/`](licenses/) | 额外的字体许可文本（Orbitron，SIL OFL 1.1） |

## 功能与改动

### macOS 端（新增）

- 直连 IC-705 / IC-7300MK2 / IC-9700 及 RS-BA1 网关机型等（沿用原版 LAN/UDP 协议层 `IcomNet` / `icom/*.java`），
  支持多电台档案与自动连接；控制台提供频率/VFO A/B、模式/滤波、S 表与各电平表、PTT、RF 增益/SQL/功率、
  AGC/NB/NR/ATT/PRE、ATU、中继哑音、频道存储、卫星模式等 CI-V 控制。
- **桌面化界面布局**：持久 macOS 风格侧栏（电台状态/延迟、分组导航、未听语音角标）与统一桌面页头；
  连接页双栏（已保存电台 + 登录），控制台双栏仪表盘（频谱主卡、VFO A/B 卡片、电平、PTT、波段 + 右侧功能/信道轨），
  设置双栏分类导航，语音记录居中聊天列，日志与指南居中阅读栏；窗口默认 1360×880（最小 1100×700）。
- **SDR 风格频谱/瀑布**：平滑轨迹 + 渐变填充 + 辉光、峰值保持、相对 dB 网格、对齐 MHz 频率刻度、
  4 套调色板（经典/Turbo/绿色/紫色）、平滑档位（关/低/中/高）。
- **语音记录（微信式聊天界面）**：电台接收音频自动按语音/静音分段录为 16 kHz WAV；
  日期分隔 + 语音气泡（时长、波形、未听红点），左键播放/停止、右键删除，顶部可关闭自动录制。
- 音频 I/O 改用 JavaSound（`javax.sound.sampled`）；支持本机麦克风设备选择与电平测试，
  并处理了蓝牙耳机 HFP 切换时采集返回空数据导致的忙等问题。
- 设置/日志存储改为 App 数据目录（`~/Library/Application Support/ARCH-ICOM/`），密码用 macOS Keychain + AES-256-GCM 加密；
  ADIF 日志导入导出改用系统文件对话框。
- 已裁剪 Android 专属能力：USB 串口 CI-V、悬浮 PTT、外部硬件 PTT、后台服务/通知、应用内更新等。

### Android 端（修改自上游 main 1.2.22）

- 保留基础版原有全部功能；频谱/瀑布改为与 macOS 同款的 **SDR 风格**
  （`ui/SpectrumStyle.kt`、`ui/WaterfallImage.kt`、重写 `ui/IcomScopeView.kt`），并新增配色/峰值保持/平滑设置项。
- 新增 **语音记录**：自动录制电台接收音频、按语音分段保存 WAV、索引与微信式聊天界面
  （`core/AudioChatCore.kt`、`core/AudioChat.kt`、`ui/AudioChatScreen.kt`），控制台顶部新增「语音」入口。
- 新增单元测试 `AudioChatTest`、`SpectrumStyleTest`。

### 截图

![语音记录](docs/screenshots/voice-records.png)

![频谱与瀑布](docs/screenshots/spectrum.png)

### macOS 桌面化界面截图

![连接电台](docs/screenshots/macos-connect.png)

![控制台](docs/screenshots/macos-control.png)

![语音记录](docs/screenshots/macos-voice-records.png)

![设置](docs/screenshots/macos-settings.png)

## 构建

### macOS（需要 JDK 17）

```bash
cd macos
./gradlew :desktop:test        # 98 个单元测试
./gradlew :desktop:run         # 直接运行
./scripts/package.sh           # 生成 ../dist/ARCH-ICOM.app
# 或：./gradlew :desktop:createDistributable
#     -> desktop/build/compose/binaries/main/app/ARCH-ICOM.app
```

应用自带裁剪过的 Java 运行时，不需要系统 JDK；默认未签名/未公证，首次打开如被 Gatekeeper 拦截请右键 → 打开，
或执行 `xattr -dr com.apple.quarantine ARCH-ICOM.app`。更多细节（音频、麦克风权限、调试入口）见 [macos/README.md](macos/README.md)。

### Android（需要 JDK 17 + Android SDK）

工程配置：`compileSdk 37`、AGP 9.4.1、Gradle 9.8.0 Wrapper、Kotlin 2.4.20；需要 Android SDK Platform 37 与 Build-Tools 36/37。

```bash
cd android
printf 'sdk.dir=/path/to/android-sdk\n' > local.properties   # 本机 SDK 路径，不提交
./gradlew :app:testDebugUnitTest   # 90 个单元测试
./gradlew :app:assembleDebug       # app/build/outputs/apk/debug/app-debug.apk
```

发布签名沿用原项目方式（通过环境变量 `IC705_KEYSTORE` 等提供）；**请勿**把密钥、签名文件、APK/AAB 提交到仓库
（见 [SECURITY.md](SECURITY.md)）。

## 数据与隐私

- Android：电台档案、加密密码（Android Keystore）、日志、语音记录（`filesDir/audio_chat/`）仅保存在本机。
- macOS：数据位于 `~/Library/Application Support/ARCH-ICOM/`，密码密钥保存在 macOS Keychain；
  除原版已有的 `cty.dat` 下载与更新检查外，不会主动上传数据。
- 请勿在公开 issue 中粘贴密钥、公网地址或个人隐私信息（见 [SECURITY.md](SECURITY.md)）。

## 许可证与来源

- 本仓库整体按 **GNU General Public License v3.0** 发布（SPDX：`GPL-3.0-only`），完整条款见 [LICENSE](LICENSE)。
- 上游项目：[ARCH-ICOM](https://github.com/bg2ga/ARCH-ICOM)（作者 BG2GA），本仓库基于其 `main` 分支提交
  `cc91021484`（v1.2.22 / versionCode 34，2026-12-12）修改。
- 修改内容、日期与声明见 [NOTICE.md](NOTICE.md)；第三方组件许可见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)
  及各源码目录内保留的许可证文件。
- 如再分发本作品的二进制（APK / `.app` 等），请按 GPL-3.0 同时提供对应源代码及修改声明，并保留所有许可证与声明文件。

## 免责声明

本软件为业余无线电远程控制工具，按“现状”提供，不附带任何明示或默示担保。使用者须自行遵守所在国家/地区的无线电法规、
频率与功率限制及执照要求；远程发射必须在电台端启用 TX Time-out Timer、确认天线或假负载与 SWR，并保持有人值守。
作者、贡献者、分发者及原上游作者不对因使用本软件产生的任何直接、间接或后果性损失承担责任。
