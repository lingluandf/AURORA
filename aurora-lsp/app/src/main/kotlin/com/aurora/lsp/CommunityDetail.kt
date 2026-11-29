package com.aurora.lsp

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * One shared preset, opened: the curve itself, whether you like it, and what people said.
 *
 * <p>Saving is the primary action - the point of the community is to end up owning the curve,
 * not to admire it through a list.
 */
@Composable
internal fun CommunityDetailPanel(
    item: Community.Item,
    community: CommunityState,
    state: AuroraState,
    dark: Boolean,
    scope: CoroutineScope,
    onNeedLogin: () -> Unit,
    onDeleted: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = MiuixTheme.colorScheme
    val ink = colors.onSurface
    val muted = colors.onSurfaceVariantSummary
    val accent = colors.primary

    var current by remember { mutableStateOf(item) }
    var comments by remember { mutableStateOf<List<Community.Comment>>(emptyList()) }
    var input by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    var saveNote by remember { mutableStateOf<String?>(null) }
    var savedBluetoothId by remember(item.id) { mutableStateOf<String?>(null) }
    var sending by remember { mutableStateOf(false) }
    var confirmingDelete by remember { mutableStateOf(false) }

    LaunchedEffect(item.id) {
        when (val result = Community.detail(item.id, community.token)) {
            is Community.Result.Ok -> {
                current = result.value.first
                comments = result.value.second
            }
            else -> Unit
        }
    }

    PanelScaffold(
        dark = dark,
        title = current.name,
        subtitle = current.nickname + " · " + current.deviceLabel +
            publishInfo(current),
        onBack = onDismiss,
        actions = {
            PanelButton(
                label = (if (current.liked) "已喜欢 · " else "喜欢 · ") + current.likes,
                dark = dark,
                primary = false,
                modifier = Modifier.weight(1f),
                onClick = {
                    if (!community.auth.loggedIn) {
                        onNeedLogin()
                    } else {
                        scope.launch {
                            if (community.toggleLike(current)) {
                                current = current.copy(
                                    liked = !current.liked,
                                    likes = (current.likes + if (!current.liked) 1 else -1).coerceAtLeast(0)
                                )
                            }
                        }
                    }
                }
            )
            PanelButton(
                label = when {
                    saving -> "保存中…"
                    current.output == "bt" && savedBluetoothId != null -> "用于蓝牙"
                    current.output == "bt" -> "保存并用于蓝牙"
                    else -> "保存到我的预设"
                },
                dark = dark,
                primary = true,
                modifier = Modifier.weight(1f),
                enabled = !saving,
                onClick = {
                    scope.launch {
                        saving = true
                        if (current.output == "bt") {
                            // A Bluetooth curve belongs to the Bluetooth config. Saving it the way a
                            // speaker curve is saved would write this curve into the speaker preset
                            // and force the strength to 100 - a change nobody asked for, on a curve
                            // they were only looking at.
                            val id = savedBluetoothId ?: state.savePreset(current.name, current.curve)
                            if (id == null) {
                                saveNote = state.error ?: "保存失败。"
                            } else {
                                savedBluetoothId = id
                                saveNote = if (state.updateBluetoothPreset(id)) {
                                    "已保存，并设为蓝牙路由使用的曲线。"
                                } else {
                                    "预设已保存，蓝牙应用失败。" + state.error.orEmpty()
                                }
                            }
                        } else {
                            // Save only, and only the curve. savePreset does not switch what is
                            // playing, so forcing the strength to 100 here changed the curve the
                            // user was actually listening to - while the curve they asked for was
                            // merely filed away.
                            val id = state.savePreset(current.name, current.curve)
                            saveNote = if (id == null) {
                                state.error ?: "保存失败。"
                            } else {
                                "已保存到「我的预设」，可在均衡页换上。"
                            }
                        }
                        saving = false
                    }
                }
            )
        }
    ) {
        PanelCard(dark) {
            CurvePreview(current.curve, accent, muted, showScale = false)
            Spacer(Modifier.height(10.dp))
            // Band readings with the publisher's real band table.
            val bandHz = parseBandHz(current.bandHz)
            val labels = bandHz ?: AudioEq.BAND_HZ
            Row(Modifier.fillMaxWidth()) {
                labels.forEachIndexed { index, hz ->
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(bandLabel(hz), fontSize = 10.sp, color = muted)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            (if (current.curve.getOrNull(index) ?: 0f >= 0f) "+" else "") +
                                String.format(java.util.Locale.US, "%.1f", current.curve.getOrNull(index) ?: 0f),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = ink
                        )
                    }
                }
            }
            if (bandHz != null) {
                Spacer(Modifier.height(8.dp))
                Text(
                    "这条曲线来自 " + current.deviceLabel + " 的兼容频点表（250 Hz–6.3 kHz），在你的设备上会有差别。",
                    fontSize = 11.sp,
                    lineHeight = 17.sp,
                    color = muted
                )
            }
            saveNote?.let { note ->
                Spacer(Modifier.height(8.dp))
                Text(note, fontSize = 12.sp, lineHeight = 18.sp, color = accent)
            }
        }

        if (current.mine || community.auth.isAdmin) {
            PanelCard(dark) {
                if (!confirmingDelete) {
                    Text(
                        if (current.mine) "删除这条曲线" else "删除这条曲线（管理）",
                        fontSize = 13.sp,
                        color = colors.error,
                        modifier = Modifier
                            .clickable { confirmingDelete = true }
                            .padding(vertical = 6.dp)
                    )
                } else {
                    Text(
                        "删除后别人也看不到，评论和喜欢会一起删掉。",
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        color = muted
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text(
                            "取消",
                            fontSize = 13.sp,
                            color = muted,
                            modifier = Modifier
                                .clickable { confirmingDelete = false }
                                .padding(vertical = 4.dp)
                        )
                        Text(
                            "确认删除",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.error,
                            modifier = Modifier
                                .clickable {
                                    scope.launch {
                                        if (community.deletePost(current)) {
                                            onDeleted()
                                            onDismiss()
                                        } else {
                                            confirmingDelete = false
                                        }
                                    }
                                }
                                .padding(vertical = 4.dp)
                        )
                    }
                }
            }
        }

        PanelCard(dark) {
            Text("评论 " + comments.size, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = ink)
            Spacer(Modifier.height(8.dp))
            if (comments.isEmpty()) {
                Text("还没有评论。", fontSize = 12.sp, lineHeight = 18.sp, color = muted)
            } else {
                comments.forEachIndexed { index, comment ->
                    if (index > 0) {
                        Spacer(Modifier.height(10.dp))
                        RowDivider(startInset = 0.dp)
                        Spacer(Modifier.height(10.dp))
                    }
                    Row(verticalAlignment = Alignment.Top) {
                        AvatarBadge(comment.avatar, 22.dp)
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(comment.nickname, fontSize = 11.sp, color = muted)
                                if (comment.mine || community.auth.isAdmin) {
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        "删除",
                                        fontSize = 11.sp,
                                        color = colors.error,
                                        modifier = Modifier
                                            .clickable {
                                                scope.launch {
                                                    if (community.deleteComment(comment)) {
                                                        val refreshed = Community.detail(current.id, community.token)
                                                        if (refreshed is Community.Result.Ok) {
                                                            current = refreshed.value.first
                                                            comments = refreshed.value.second
                                                        }
                                                    }
                                                }
                                            }
                                            .padding(vertical = 2.dp, horizontal = 2.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.height(2.dp))
                            Text(comment.body, fontSize = 13.sp, lineHeight = 19.sp, color = ink)
                        }
                    }
                }
            }
        }

        PanelCard(dark) {
            TextField(
                value = input,
                onValueChange = { if (it.length <= 140) input = it },
                modifier = Modifier.fillMaxWidth(),
                minLines = 3,
                maxLines = 5,
                label = "说点什么（最多 140 字）",
                useLabelAsPlaceholder = true,
                cornerRadius = 12.dp,
                textStyle = androidx.compose.ui.text.TextStyle(fontFamily = MiSans,
                    fontSize = 14.sp,
                    color = ink,
                    lineHeight = 20.sp
                )
            )
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                val sendable = input.isNotBlank() && !sending && community.auth.loggedIn
                Text(
                    when {
                        sending -> "发送中…"
                        !community.auth.loggedIn -> "登录后可以评论"
                        else -> "发送评论"
                    },
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (sendable) accent else muted,
                    modifier = Modifier
                        .padding(vertical = 4.dp, horizontal = 2.dp)
                        .then(
                            if (sendable) {
                                Modifier.clickable {
                                    scope.launch {
                                        sending = true
                                        val result = community.addComment(current.id, input.trim())
                                        if (result is Community.Result.Ok) {
                                            val refreshed = Community.detail(current.id, community.token)
                                            if (refreshed is Community.Result.Ok) {
                                                current = refreshed.value.first
                                                comments = refreshed.value.second
                                            }
                                            input = ""
                                        } else if (result is Community.Result.Denied && result.code == 401) {
                                            onNeedLogin()
                                        }
                                        sending = false
                                    }
                                }
                            } else Modifier
                        )
                )
            }
        }
    }
}

/** " · 基于 柏林之声 · 强度 80%", or nothing when the publisher's app did not say. */
private fun publishInfo(item: Community.Item): String {
    // Posts published before the preset trim carry keys that no longer exist. They still have a
    // closest survivor, so the line stays instead of vanishing from old posts.
    val key = Presets.migrate(item.preset)
    val presetName = when {
        item.preset.isEmpty() -> return ""
        item.preset == "custom" -> "自定义曲线"
        Presets.hasKey(key) -> Presets.NAMES[Presets.indexOf(key)]
        else -> return ""
    }
    val strength = if (item.strength in 1..100) " · 强度 ${item.strength}%" else ""
    return " · 基于 $presetName$strength"
}

/** "250,500,1000,2000,4000,6300" -> floats; anything else -> null (use the default table). */
private fun parseBandHz(raw: String): FloatArray? {
    if (raw.isBlank()) return null
    val parts = raw.split(',').mapNotNull { it.trim().toFloatOrNull() }
    if (parts.size != AudioEq.BANDS) return null
    // Posts published before 1.6.0 carried the engine's decibel-style report, which is ten times
    // the real frequency (800 Hz instead of 80). No speaker band sits above 20 kHz, so a table
    // that does was written by that bug and is scaled back here rather than shown as nonsense.
    val scale = if (parts.max() > 20_000f) 0.1f else 1f
    val table = FloatArray(AudioEq.BANDS) { parts[it] * scale }
    val isDefault = table.indices.all { Math.abs(table[it] - AudioEq.BAND_HZ[it]) < 0.5f }
    return if (isDefault) null else table
}
