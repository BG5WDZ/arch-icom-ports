// SPDX-License-Identifier: GPL-3.0-only
// ARCH-ICOM macOS port (modified from ARCH-ICOM by BG2GA, 2026-12); see LICENSE and NOTICE.md.
// Voice recordings page (macOS): a WeChat-style chat list of automatically recorded radio audio segments.
// Incoming audio is split and saved by AudioChat (core/AudioChat.kt); this page shows one voice-message bubble per
// segment (date separators, duration, frequency/mode, unplayed red dot). Left click plays/stops; right click deletes.
package uk.hamdigital.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import uk.hamdigital.MainViewModel
import uk.hamdigital.core.AudioChat
import uk.hamdigital.core.AudioChatPlayer
import uk.hamdigital.core.AudioClip

private val CHAT_DAY = DateTimeFormatter.ofPattern("yyyy-MM-dd")
private val CHAT_TIME = DateTimeFormatter.ofPattern("HH:mm")

internal sealed interface ChatRow {
    data class Day(val label: String, val key: String) : ChatRow
    data class Bubble(val clip: AudioClip, val dayKey: String) : ChatRow
}

/** Groups clips (oldest first) into day separators ("今天" / "昨天" / yyyy-MM-dd) + voice bubbles. */
internal fun buildChatRows(clips: List<AudioClip>, nowMs: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): List<ChatRow> {
    val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
    val yesterday = today.minusDays(1)
    val rows = ArrayList<ChatRow>()
    var lastDay = ""
    for (clip in clips.sortedBy { it.startedAt }) {
        val date = Instant.ofEpochMilli(clip.startedAt).atZone(zone).toLocalDate()
        val key = CHAT_DAY.format(date)
        if (key != lastDay) {
            val label = when (date) {
                today -> "今天"
                yesterday -> "昨天"
                else -> key
            }
            rows += ChatRow.Day(label, key)
            lastDay = key
        }
        rows += ChatRow.Bubble(clip, key)
    }
    return rows
}

private fun fmtFreq(hz: Long): String = if (hz <= 0) "—" else "%.3f MHz".format(Locale.ROOT, hz / 1_000_000.0)
private fun fmtSeconds(ms: Long): String = "%.1f".format(Locale.ROOT, ms.coerceAtLeast(0L) / 1000.0)
private fun fmtTime(ms: Long): String = CHAT_TIME.format(Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()))
private fun fmtDay(ms: Long): String = CHAT_DAY.format(Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()))

@Composable
fun AudioChatScreen(vm: MainViewModel) {
    val s by vm.settings.collectAsState()
    val clips by AudioChat.clips.collectAsState()
    val recording by AudioChat.recording.collectAsState()
    val playingId by AudioChatPlayer.playingId.collectAsState()
    val positionMs by AudioChatPlayer.positionMs.collectAsState()
    val playerError by AudioChatPlayer.error.collectAsState()
    var pendingDelete by remember { mutableStateOf<AudioClip?>(null) }
    val listState = rememberLazyListState()
    val rows = remember(clips) { buildChatRows(clips) }
    val totalMb = AudioChat.totalBytes() / 1024f / 1024f

    DisposableEffect(Unit) { onDispose { AudioChatPlayer.stop() } }
    LaunchedEffect(rows.size) { if (rows.isNotEmpty()) listState.animateScrollToItem(rows.lastIndex) }

    ModeFrame(
        title = "语音记录",
        onBack = { vm.back() },
        showBack = false,
        subtitle = "自动录制电台接收音频 · 点击气泡回放",
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 860.dp).fillMaxWidth().fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ArchCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)) {
                    Column {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(Pal.Accent.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center,
                            ) { Icon(Icons.Filled.GraphicEq, null, tint = Pal.Cyan, modifier = Modifier.size(20.dp)) }
                            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                uk.hamdigital.ui.Text("自动录制电台语音", color = Pal.Text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                uk.hamdigital.ui.Text("收到电台音频时自动分段保存（每段最长 30 秒，16 kHz WAV）", color = Pal.Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 2.dp))
                            }
                            Switch(
                                checked = s.audioChatEnabled,
                                onCheckedChange = { enabled -> vm.updateSettings { it.copy(audioChatEnabled = enabled) } },
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ChatStatChip("共 ${clips.size} 条", Pal.Text2)
                            ChatStatChip("%.1f MB".format(Locale.ROOT, totalMb), Pal.Text2)
                            when {
                                recording -> ChatStatChip("● 正在录音…", Pal.Green)
                                playingId != null -> ChatStatChip("正在播放", Pal.Cyan)
                            }
                            Spacer(Modifier.weight(1f))
                            uk.hamdigital.ui.Text("左键播放 / 停止 · 右键删除", color = Pal.Dim, fontSize = 10.sp, maxLines = 1)
                        }
                    }
                }
                if (playerError.isNotBlank()) {
                    uk.hamdigital.ui.Text(playerError, color = Pal.Red, fontSize = 11.sp, modifier = Modifier.padding(start = 4.dp))
                }
                Box(Modifier.fillMaxWidth().weight(1f)) {
                    if (rows.isEmpty()) {
                        ArchCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(vertical = 48.dp, horizontal = 24.dp)) {
                            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(
                                    Modifier.size(54.dp).clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.05f)),
                                    contentAlignment = Alignment.Center,
                                ) { Icon(Icons.AutoMirrored.Filled.VolumeUp, null, tint = Pal.Dim, modifier = Modifier.size(26.dp)) }
                                Spacer(Modifier.height(12.dp))
                                uk.hamdigital.ui.Text("还没有语音记录", color = Pal.Text2, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                uk.hamdigital.ui.Text(
                                    if (s.audioChatEnabled) "连接电台并接收音频后，新的语音会自动出现在这里。"
                                    else "自动录制已关闭；打开上方开关即可自动记录电台语音。",
                                    color = Pal.Muted, fontSize = 11.sp, textAlign = TextAlign.Center, lineHeight = 17.sp,
                                    modifier = Modifier.padding(top = 5.dp),
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            Modifier.fillMaxSize(),
                            state = listState,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            contentPadding = PaddingValues(top = 2.dp, bottom = 20.dp),
                        ) {
                            items(rows, key = { row ->
                                when (row) {
                                    is ChatRow.Day -> "day-${row.key}"
                                    is ChatRow.Bubble -> "clip-${row.clip.id}"
                                }
                            }) { row ->
                                when (row) {
                                    is ChatRow.Day -> Box(Modifier.fillMaxWidth().padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
                                        Box(Modifier.clip(ArchPillShape).background(Color.White.copy(alpha = 0.05f)).padding(horizontal = 12.dp, vertical = 4.dp)) {
                                            uk.hamdigital.ui.Text(row.label, color = Pal.Muted, fontSize = 10.sp)
                                        }
                                    }
                                    is ChatRow.Bubble -> AudioBubble(
                                        clip = row.clip,
                                        playing = playingId == row.clip.id,
                                        positionMs = positionMs,
                                        onPlay = {
                                            AudioChat.setPlayed(row.clip.id)
                                            AudioChatPlayer.toggle(row.clip, AudioChat.fileFor(row.clip))
                                        },
                                        onDelete = { pendingDelete = row.clip },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    pendingDelete?.let { clip ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { uk.hamdigital.ui.Text("删除这条语音记录？") },
            text = {
                uk.hamdigital.ui.Text(
                    "${fmtFreq(clip.freqHz)} · ${clip.mode.ifBlank { "—" }} · ${fmtSeconds(clip.durationMs)} 秒\n" +
                        "${fmtDay(clip.startedAt)} ${fmtTime(clip.startedAt)}\n删除后不可恢复。"
                )
            },
            confirmButton = {
                TextButton({
                    val target = pendingDelete
                    pendingDelete = null
                    if (target != null) {
                        if (playingId == target.id) AudioChatPlayer.stop()
                        AudioChat.delete(target.id)
                    }
                }) { uk.hamdigital.ui.Text("删除", color = Pal.Red) }
            },
            dismissButton = { TextButton({ pendingDelete = null }) { uk.hamdigital.ui.Text("取消") } },
        )
    }
}

@Composable
private fun ChatStatChip(text: String, color: Color) {
    Box(
        Modifier.clip(ArchPillShape).background(Color.White.copy(alpha = 0.05f))
            .border(1.dp, Color.White.copy(alpha = 0.07f), ArchPillShape)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) { uk.hamdigital.ui.Text(text, color = color, fontSize = 10.sp, fontWeight = FontWeight.Medium, maxLines = 1) }
}

@Composable
private fun AudioBubble(clip: AudioClip, playing: Boolean, positionMs: Long, onPlay: () -> Unit, onDelete: () -> Unit) {
    val seconds = clip.durationMs.coerceAtLeast(0L) / 1000.0
    // Like WeChat voice messages: longer recordings get a wider bubble.
    val bubbleWidth = 140.dp + 180.dp * (clip.durationMs.coerceIn(0L, 30_000L) / 30_000f)
    val rightClick = Modifier.pointerInput(clip.id) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent()
                if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed) {
                    event.changes.forEach { it.consume() }
                    onDelete()
                }
            }
        }
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.Top) {
        Box(
            Modifier.size(40.dp).clip(CircleShape)
                .background(Pal.IcomBlue.copy(alpha = 0.35f))
                .border(1.dp, Pal.IcomBlue.copy(alpha = 0.5f), CircleShape),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Filled.GraphicEq, null, tint = Pal.Cyan, modifier = Modifier.size(19.dp)) }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            val meta = buildString {
                if (clip.freqHz > 0) { append(fmtFreq(clip.freqHz)); append(" · ") }
                if (clip.mode.isNotBlank()) { append(clip.mode); append(" · ") }
                append(fmtTime(clip.startedAt))
            }
            uk.hamdigital.ui.Text(meta, color = Pal.Muted, fontSize = 10.sp, maxLines = 1, modifier = Modifier.padding(start = 2.dp, bottom = 4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.width(bubbleWidth).clip(RoundedCornerShape(16.dp))
                        .background(if (playing) Pal.Accent.copy(alpha = 0.30f) else Pal.IcomBlue.copy(alpha = 0.26f))
                        .border(1.dp, if (playing) Pal.Accent.copy(alpha = 0.75f) else Color.White.copy(alpha = 0.11f), RoundedCornerShape(16.dp))
                        .then(rightClick)
                        .clickable(onClick = onPlay)
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                ) {
                    Column {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                if (playing) "停止" else "播放",
                                tint = if (playing) Pal.Accent else Pal.Cyan,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            uk.hamdigital.ui.Text(
                                if (seconds >= 10) "${seconds.toInt()}″" else "%.1f″".format(Locale.ROOT, seconds),
                                color = Pal.Text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                                fontFamily = FontFamily.Monospace, modifier = Modifier.weight(1f),
                            )
                            Icon(Icons.AutoMirrored.Filled.VolumeUp, null, tint = if (playing) Pal.Accent else Pal.Text2, modifier = Modifier.size(16.dp))
                        }
                        if (playing && clip.durationMs > 0) {
                            Spacer(Modifier.height(4.dp))
                            val frac = (positionMs.toFloat() / clip.durationMs).coerceIn(0f, 1f)
                            Box(Modifier.fillMaxWidth().height(2.dp).clip(RoundedCornerShape(1.dp)).background(Color.White.copy(alpha = 0.15f))) {
                                Box(Modifier.fillMaxHeight().fillMaxWidth(frac).background(Pal.Accent))
                            }
                        } else {
                            // Static voice bars (like a WeChat voice message), varied per clip.
                            Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                val seed = (clip.id * 31 + clip.durationMs / 1000L).toInt()
                                for (i in 0 until 8) {
                                    val h = (5 + ((i * 37 + seed) % 9)).dp
                                    Box(Modifier.width(2.dp).height(h).clip(RoundedCornerShape(1.dp)).background(Pal.Cyan.copy(alpha = 0.55f)))
                                }
                            }
                        }
                    }
                }
                if (!clip.played) {
                    Spacer(Modifier.width(8.dp))
                    Box(Modifier.size(7.dp).clip(CircleShape).background(Pal.Red))
                }
            }
        }
    }
}
