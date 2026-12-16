import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    kotlin("jvm")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.compose")
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.runtime)
    implementation(compose.foundation)
    implementation(compose.ui)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.9.0")
    implementation("org.json:json:20250517")
    testImplementation("junit:junit:4.13.2")
}

compose.desktop {
    application {
        mainClass = "uk.hamdigital.MainKt"
        nativeDistributions {
            targetFormats(TargetFormat.AppImage, TargetFormat.Dmg)
            packageName = "ARCH-ICOM"
            packageVersion = "1.2.22"
            description = "ARCH-ICOM direct remote control for Icom radios (macOS port)"
            macOS {
                bundleID = "uk.hamdigital.archicom"
                dockName = "ARCH-ICOM"
                // macOS requires a usage description before an app may access the microphone (TCC prompt).
                infoPlist {
                    extraKeysRawXml = """
                        <key>NSMicrophoneUsageDescription</key>
                        <string>ARCH-ICOM 需要使用麦克风采集语音并发送到电台（语音发射 / 麦克风测试）。</string>
                    """.trimIndent()
                }
                // Hardened runtime (jpackage default) blocks microphone access unless this entitlement is present.
                entitlementsFile.set(file("entitlements.plist"))
                runtimeEntitlementsFile.set(file("entitlements.plist"))
            }
        }
    }
}

tasks.withType<Test>().configureEach {
    testLogging {
        events("passed", "failed", "skipped")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}
