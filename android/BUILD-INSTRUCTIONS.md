# 构建说明

## 环境

- JDK 17
- Android SDK Platform 37（`compileSdk = 37`）
- Android SDK Build-Tools 36 / 37（Gradle/AGP 自动选择）
- Gradle Wrapper 9.8.0（Android Gradle Plugin 9.4.1，Kotlin 2.4.20）

本机 SDK 路径写入 `local.properties`（`sdk.dir=...`），该文件不提交到仓库。

## 构建

```bash
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

- 单元测试：`./gradlew :app:testDebugUnitTest`
- Debug APK：`./gradlew :app:assembleDebug` → `app/build/outputs/apk/debug/app-debug.apk`
- Release（需要正式签名环境）：`./gradlew :app:assembleRelease`

## 签名

正式签名密钥不包含在仓库中。仅在本地提供 `keystore.properties` 或对应环境变量
（`IC705_KEYSTORE`、`IC705_KEYSTORE_PASSWORD`、`IC705_KEY_ALIAS`、`IC705_KEY_PASSWORD`）时启用正式签名。

不得提交 `*.jks`、`*.keystore`、`keystore.properties`、`local.properties`、APK、AAB 或构建缓存。
