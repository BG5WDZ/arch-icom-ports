# ARCH-ICOM macOS 版（Apple Silicon / arm64）

本目录是 [bg2ga/ARCH-ICOM](https://github.com/bg2ga/ARCH-ICOM) **main 分支（基础版 v1.2.22 / versionCode 34）** 的 macOS 桌面移植版（修改声明见 [../NOTICE.md](../NOTICE.md)）。
原项目是 Android（Kotlin + Jetpack Compose）应用；本移植使用 **Compose Multiplatform Desktop 1.13.0 + Kotlin/JVM 17**
复用原有 UI 与 Icom LAN/UDP 协议层，在 macOS 上原生运行（无 Android 模拟器、无原生 C/C++ 引擎，基础版本身没有数字模式）。

> 说明：`advanced` 分支（含 FT8/WSPR/JS8/CW/SSTV/FreeDV 等 C/C++ 解码引擎）不在此次移植范围内，
> 可在本桌面工程基础上继续添加 `cpp/` 原生库与对应页面。

## 运行

- 从源码运行（需要 JDK 17）：

  ```bash
  cd macos
  ./gradlew :desktop:run
  ```

- 打包 `.app`：

  ```bash
  ./scripts/package.sh
  # 输出: ../dist/ARCH-ICOM.app （脚本内部调用 :desktop:createDistributable 后复制）
  # 或直接: ./gradlew :desktop:createDistributable
  # 输出: desktop/build/compose/binaries/main/app/ARCH-ICOM.app
  ```

- 运行打包好的应用：

  ```bash
  open ../dist/ARCH-ICOM.app
  ```

  或把 `ARCH-ICOM.app` 拖进「应用程序」文件夹。

  应用内自带精简 Java 运行时（jlink），不依赖系统 JDK 即可运行。应用未做公证/签名，首次打开如被 Gatekeeper
  拦截，请右键 → 打开，或执行：

  ```bash
  xattr -dr com.apple.quarantine ARCH-ICOM.app
  ```

## 桌面界面布局

- 持久 macOS 风格侧栏（`ui/AppShell.kt`）：Orbitron 字标、电台状态卡（连接状态/机型/延迟）、分组导航
  （控制台、语音记录 + 未听角标、通信日志、设置、使用说明、连接电台）、呼号/网格/版本页脚。
- 每页统一桌面页头（`ui/ModeFrame.kt`）：标题、机器徽章、副标题与右侧状态/操作；不再显示手机式返回箭头。
- 连接页双栏：左栏为已保存电台列表、连接状态与安全连接提示；右栏为设备型号/网关 COM 与登录信息卡片。
- 控制台双栏仪表盘：左主栏为频谱瀑布主卡、VFO A/B 并排卡片、信号与电平、发射控制、波段预设；
  右侧 360dp 控制轨为功能控制 4 列网格与信道存储（2 列，左键切换 / 右键删除）。
- 设置双栏：左侧分类导航（电台连接/我的台站/音频与发射/显示与频谱/机型与固件/检查更新/关于与免责声明，
  以及通联日志快捷入口与退出登录）；右侧内容区最大 760dp 独立滚动。
- 语音记录为居中 860dp 聊天列（顶部自动录制开关与统计卡片）；通信日志居中 1000dp（搜索/波段/模式筛选卡 + 列表卡）；
  使用说明居中 820dp 阅读栏。
- 默认窗口 1360×880，最小 1100×700；侧栏切页不会被连接轮询拉回，仅在登录/断开状态变化时自动切换页面。

## 已移植的功能

- 连接页：保存的电台档案、自动连接、机型选择（自动识别 / 16 个机型档案，含 RS-BA1 网关机型）、默认/自定义端口、
  用户名密码登录、软开机。
- 控制台：频率/VFO A/B（IC-9700 双接收）、模式/滤波、频谱与瀑布（`IcomScopeView`，SDR 风格：平滑曲线 + 渐变填充 + 峰值保持 + dB/频率网格 + 4 套配色）、S 表/功率/SWR/ALC/COMP/电压/电流表、
  波段预设、频道存储、PTT（按住/点按）、RF 增益、SQL、功率、AGC、NB/NR、ATT/PRE、ATU、中继频差/哑音、卫星模式等全部 CI-V 控制。
- 音频：**通过电台网络协议的 WiFi/网络音频收发**（Icom UDP，原样保留 `IcomNet`/`IcomAudioUdp` 逻辑）；
  本机播放接收音频、本机麦克风采集用于语音发射（`VoiceTx`/`Transmitter`）已改用 JavaSound（`javax.sound.sampled`）实现。
- 设置：电台连接、我的台站、音频与发射（PTT 方式、发射电平、发射许可确认）、显示与频谱、机型与固件、关于/免责声明。
- 通信日志：ADIF 记录查看/新增/编辑/删除；导出与导入改为 macOS 文件选择框（`JFileChooser`）。
- 使用指南页、PTT 锁定与发射安全看门狗（与原版一致）。
- 信道存储：左键点击切换已保存信道，**右键点击可删除**（带确认对话框）；macOS 版新增。
- 多电台档案与密码加密存储：原版 Android Keystore 改为 **macOS Keychain**（`security` CLI 保存 AES-256 密钥）+
  AES-GCM；Keychain 不可用时回退到数据目录下 0600 权限的 `.secret.key` 文件。
- 呼号 → DXCC 国家：启动时自动下载 `cty.dat`（与原版一致）。

## 麦克风 / 语音发射（macOS）

- **本机麦克风只用于语音发射**（按住/点按 PTT 说话，`VoiceTx` → 网络 TX 音频）；控制台显示的接收音频/频谱来自电台的
  Icom 网络音频流，不是 Mac 麦克风。未连接电台时按 PTT 不会启动采集。
- 设置 → **音频与发射** 中可：
  - 选择输入设备：`系统默认输入`（跟随 macOS「声音 → 输入」，例如蓝牙耳机）或列表中任一 JavaSound 输入设备
    （实测本机可见：`Default Audio Device`、蓝牙 `HUAWEI FreeClip 2`、`BlackHole 2ch` 等）；
  - 点 **测试麦克风输入** 查看实时电平（dB + 进度条），首次使用会触发 macOS 麦克风授权弹窗。
- `Info.plist` 已包含 `NSMicrophoneUsageDescription`，且 `entitlements.plist` 已加入 `com.apple.security.device.audio-input`
  （jpackage 默认启用 Hardened Runtime，缺这个 entitlement 时 macOS 会静默拒绝麦克风且不会在隐私设置中显示应用）；若之前拒绝过授权，请到
  **系统设置 → 隐私与安全性 → 麦克风** 中允许 `ARCH-ICOM`。
- 蓝牙耳机作为麦克风使用时，macOS 会自动把耳机切到通话（HFP）模式，音质下降且采样率 16 kHz 属正常现象。
- 选择的输入设备保存在 `~/Library/Application Support/ARCH-ICOM/prefs/arch_desktop_audio.properties`。

## 数据位置

- 设置与档案：`~/Library/Application Support/ARCH-ICOM/`
  - `settings.properties`（设置，等价于 Android DataStore）
  - `prefs/*.properties`（电台档案列表、会话恢复、哑音记忆等，等价于 SharedPreferences）
  - `log.adi`（通联日志，ADIF）
  - `cty.dat`（国家/前缀数据缓存）
- 缓存：`~/Library/Caches/ARCH-ICOM/`
- 密钥：macOS Keychain 服务 `uk.hamdigital.archicom.passwords`（账户 `arch705-profile-passwords-v1`）

## 与 Android 版的差异 / 已裁剪的 Android 专属能力

| Android 原功能 | macOS 版处理 |
| --- | --- |
| IC-705 USB 串口 CI-V（usb-serial-for-android） | **移除**；仅保留 LAN/UDP 网络直连（`IcomNet`）。IC-705/IC-7300MK2/IC-9700 等内置 LAN 机型不受影响 |
| 后台常驻前台服务、通知、WakeLock/WiFi 锁 | **移除**；桌面窗口打开期间连接保持，关闭窗口时会先发 PTT off / 退出登录 |
| 系统悬浮 PTT 窗、无障碍服务、外部硬件 PTT 按键/广播 | **移除**；控制台内嵌 PTT 按钮及语音发射保留 |
| 运行时权限（麦克风等） | **移除**；由 macOS 系统隐私设置管理音频输入 |
| 应用内在线升级（Updater） | **移除**；更新请替换 `.app` |
| 分享 Intent / FileProvider / 系统拍照 | 改为复制/保存文件（导出日志使用保存对话框） |
| Android 触觉反馈、相机/相册选择 | 移除 |
| 本地 USB 声卡发送路径（Transmitter 的 AudioTrack 分支） | 简化为仅网络路径（网络直连时与原版 `sendNet` 完全一致） |

## 实现说明（移植层）

- `desktop/src/main/kotlin/uk/hamdigital/core/Platform.kt`：`AppEnv`（数据/缓存目录、资源）、`DesktopPreferences`
  与 `PrefsStore`（`.properties` 文件版 SharedPreferences）、`Log`（替代 `android.util.Log`）。
- `SettingsStore.kt`：去掉 Android DataStore，保留 `Settings` 数据结构与 `flow/save/update/legacy*` 接口。
- `SecretStore.kt`：AES-256-GCM + macOS Keychain 密钥。
- `rig/IcomNet.kt`、`rig/Ic705.kt`、`rig/IcomSessionRecovery.kt`、`icom/*.java`：协议与状态机完整保留；
  删除了 `ConnectivityManager` 网络回调/绑定和 USB 串口代码（`Network` 参数改为占位 `Object`，不绑定网卡，走系统默认路由）。
- `audio/DesktopAudio.kt`、`AudioIn.kt`、`AudioOut.kt`、`TxMic.kt`、`VoiceTx.kt`、`Transmitter.kt`：
  JavaSound `TargetDataLine`/`SourceDataLine` 实现，采样率转换逻辑沿用原版；接收/发射的网络协议路径不变。
- `ui/WaterfallImage.kt`：用 Skia `Bitmap` + Compose `ImageBitmap` 替代 `android.graphics.Bitmap` 绘制瀑布。
- `ui/InlinePtt.kt`：从原 `FloatingPttButton.kt` 提取内嵌 PTT 按钮并去掉 Android 专属依赖。
- `ui/Theme.kt`：`Orbitron` 字体改为从打包资源 `font/orbitron.ttf` 加载（Compose Desktop `LoadedFont`）。
- `Main.kt` / `MainViewModel.kt`：桌面入口（`application { Window(...) }`）与纯 Kotlin `MainViewModel`。

## 开发调试

- 启动时可通过环境变量指定初始页面（仅用于本机验证）：

  ```bash
  ARCH_ICOM_START=settings ./gradlew :desktop:run   # 也可 control / log / guide
  ```

- 单元测试：

  ```bash
  ./gradlew :desktop:test
  ```

  已移植原项目的 21 个测试类（含 Java 测试 `IcomScopeAssemblerTest`）并新增 `PlatformPersistenceTest`、`DesktopAudioTest`，
  共 **98** 个测试全部通过（覆盖 CI-V 编解码、协议包解析、频谱装配、网关音频装配、网络路由/保活判定、
  日志、设置/档案/加密存储持久化等）。

## 频谱样式（macOS 版新增）

- 参考 SDR++ / SDR# / OpenWebRX 的显示风格：去掉原来的拖影，改为平滑轨迹 + 渐变填充，瀑布使用 SDR 调色板。
- 设置 → 显示与频谱 可调：配色（经典 / Turbo / 绿色 / 紫色）、峰值保持开关、平滑（关/低/中/高）、刷新率（5–30 FPS）。
- 开发预览（无需电台，仅用于调试）：

  ```bash
  ARCH_ICOM_START=control ARCH_ICOM_SCOPE_DEMO=1 ./gradlew :desktop:run
  ```

## 语音记录（macOS 版新增，与 Android 同步）

- 电台接收音频（`AudioIn.netAudio`）自动分段录音：自适应底噪 VAD，静音约 1.2 秒切段，每段 0.8–30 秒，
  保存为 16 kHz 单声道 16-bit WAV（`~/Library/Application Support/ARCH-ICOM/audio_chat/clips/`），索引 `index.tsv`，
  保留最多 300 条 / 300 MB。
- 界面：控制台顶部「语音」按钮（有未听录音时带红点）→ 微信聊天式「语音记录」页：
  日期分隔、左侧头像 + 元数据（频率 · 模式 · 时间）+ 时长自适应宽度的语音气泡、播放/暂停与进度条、未听红点。
  **左键点击播放/停止，右键点击删除**（带确认框）；顶部可开关「自动录制电台语音」。
- 播放用 JavaSound（16 kHz WAV 自动转换到输出设备采样率），与 Android 端 `AudioChatCore.kt` 共用同一套分段/WAV/索引逻辑。
- 开发预览（合成录音，使用独立数据目录，不污染真实数据）：

  ```bash
  ARCH_ICOM_DATA_DIR=/tmp/archicom-chat-demo ARCH_ICOM_START=audiochat ARCH_ICOM_AUDIOCHAT_DEMO=1 ./gradlew :desktop:run
  ```

## 性能说明

- 语音发射时若蓝牙耳机在 A2DP/HFP 之间切换，JavaSound 采集偶尔会连续返回 0 字节；已加入退避（约 20 ms 后返回）并在
  `VoiceTx`/`MicMonitor` 中检查会话状态，不会产生忙等线程，也不会累积 CPU 占用。
- 频谱瀑布的 5 条拖影改为每条一个 `Path` 绘制，瀑布位图改为整块内存拷贝；实测空闲约 0.1–1% CPU。
  如连接电台后仍觉得 CPU 偏高，可在 设置 → 显示与频谱 把刷新率从 30 FPS 降到 5–15 FPS。

## 已验证与未验证

**已验证**

- `./gradlew :desktop:test`：98 个测试全部通过。
- `./gradlew :desktop:run` 启动：连接页、设置页、控制台（未连接状态）均正常渲染，无异常日志；JavaSound 打开输出设备
  （48000 Hz）成功；关闭窗口能正常退出。
- `ARCH-ICOM.app`（arm64）打包成功并可独立启动（字体、资源、运行库齐全）。
- 数据持久化：设置/电台档案/加密密码/日志写入 `~/Library/Application Support/ARCH-ICOM/` 并在重启后恢复。

**未验证（受环境限制）**

- 没有真实 IC-705 / IC-7300MK2 / IC-9700 / RS-BA1 网关，因此**未做与真实电台的联机收发**；
  网络协议、UI 控制命令编码和状态机沿用原版代码，仅做了单元测试与逻辑审查。
- 未在真实无线电台上验证网络音频收发与语音 PTT 的实际听感（音频链路代码路径与 Android 网络模式一致）。
- 未验证与 IC-9700 双接收 / 卫星模式等机型的实机交互。

## 许可

GNU GPL v3.0（与本项目一致），见 `LICENSE` 与 `THIRD_PARTY_NOTICES.md`。
