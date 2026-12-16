# ARCH-ICOM 第三方声明（跨平台移植版）

本仓库基于 [bg2ga/ARCH-ICOM](https://github.com/bg2ga/ARCH-ICOM)（作者 BG2GA，GPL-3.0）修改；
各子目录内保留了原项目的 `LICENSE`、`THIRD_PARTY_NOTICES.md` 与第三方许可文件（如 `icom/LICENSE-FT8CN`、
`ANDROID_CHANGES.txt` 等）。本文件汇总整个仓库使用的开源组件。

## 基础项目与上游

| 组件 | 用途 | 许可证 | 来源 |
| --- | --- | --- | --- |
| ARCH-ICOM | 原始 Android 应用、UI、Icom 直连协议与控制逻辑 | GPL-3.0 | https://github.com/bg2ga/ARCH-ICOM （作者 BG2GA） |
| hamdigital-android | Android UI、音频框架与直接控制基础 | GPL-3.0 | https://github.com/Mark9099/hamdigital-android |
| FT8CN Icom Wi-Fi 协议实现 | IC-705 LAN/UDP 协议参考与适配（`icom/`） | MIT | BGY70Z / FT8CN |
| kappanhang / rsba1-core | Icom RS-BA1 协议研究参考 | MIT | 上游项目 |
| Orbitron 字体（`orbitron.ttf`） | 标题/数字字体（macOS 与 Android 的 `res/font`/`resources/font`） | SIL Open Font License 1.1 | The Orbitron Project Authors，许可全文见 `licenses/Orbitron-OFL.txt` |

## Android 端依赖（`android/`）

| 组件 | 用途 | 许可证 |
| --- | --- | --- |
| Kotlin 标准库 / kotlinx.coroutines | 语言与协程 | Apache-2.0 |
| AndroidX Core / Lifecycle / Activity Compose / DataStore | Android 平台基础库 | Apache-2.0 |
| Jetpack Compose（UI/Foundation/Material3/Material Icons Extended） | Android UI | Apache-2.0 |
| usb-serial-for-android（mik3y） | IC-705 USB 串口 CI-V 控制 | MIT |
| JUnit 4 | 单元测试（仅测试） | EPL-1.0 |

`android/` 基础版不包含 DSD-neo、mbelib-neo、libsndfile、FT8、WSPR、JS8、fldigi、SSTV、FreeDV、Dire Wolf 等
本地 SDR/DSP 解码器（详见 `android/THIRD_PARTY_NOTICES.md`）。

## macOS 端依赖（`macos/`）

| 组件 | 用途 | 许可证 |
| --- | --- | --- |
| Kotlin 2.4 / kotlinx-coroutines（含 -swing） | 语言与协程 | Apache-2.0 |
| Compose Multiplatform / Compose Desktop（含 Skiko、Material3、Material Icons Extended） | macOS 桌面 UI 与渲染 | Apache-2.0 |
| org.json | JSON 解析（电台档案） | JSON License（"The Software shall be used for Good, not Evil"） |
| JUnit 4 | 单元测试（仅测试） | EPL-1.0 |
| OpenJDK (Amazon Corretto 17) | 构建与打包时裁剪的运行库 | GPL-2.0 with Classpath Exception |
| Orbitron 字体 | 界面标题字体 | SIL OFL 1.1（见 `licenses/Orbitron-OFL.txt`） |

## 分发说明

- 本仓库整体按 **GNU GPL v3.0（GPL-3.0-only）** 分发。
- 不得移除本文件、`LICENSE`、`NOTICE.md` 及源码目录中的任何原始许可证/声明文件。
- 分发修改后的二进制（APK、`.app` 等）时，请同时提供对应源码（本仓库）及修改说明。
- 本项目与 Icom Inc. 或其他设备厂商无隶属、授权或认可关系；相关商标归各自权利人所有。
- 开源许可证中的免责与责任限制条款同样适用于相应第三方组件。
