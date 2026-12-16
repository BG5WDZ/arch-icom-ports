// SPDX-License-Identifier: GPL-3.0-only
// ARCH-ICOM macOS port (modified from ARCH-ICOM by BG2GA, 2026-12); see LICENSE and NOTICE.md.
package uk.hamdigital.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import uk.hamdigital.MainViewModel
import uk.hamdigital.Screen

@Composable
fun AppScreens(vm: MainViewModel) {
    AppShell(vm) {
        val screen by vm.screen.collectAsState()
        AnimatedContent(
            targetState = screen,
            transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(90)) },
            label = "arch-screen-transition",
        ) { current ->
            when (current) {
                Screen.Connect -> ConnectScreen(vm)
                Screen.Control -> ControlScreen(vm)
                Screen.SettingsPage -> SettingsScreen(vm)
                Screen.Guide -> ChineseGuideScreen { vm.back() }
                Screen.Log -> LogbookScreen(vm)
                Screen.AudioChat -> AudioChatScreen(vm)
            }
        }
    }
}
