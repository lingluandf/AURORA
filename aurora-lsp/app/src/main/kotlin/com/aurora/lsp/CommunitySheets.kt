package com.aurora.lsp

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.RadioButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.abs

/** A curve that never left the factory floor: every band within 0.5 dB of flat. */
internal fun isFlatCurve(curve: FloatArray): Boolean = curve.all { abs(it) <= 0.5f }

/** The two sections a curve can be published to. The server knows these two strings. */
private const val TARGET_SPEAKER = "speaker"
private const val TARGET_BT = "bt"

/**
 * The curve this device actually uses on the Bluetooth route, or null when it follows the speaker
 * curve.
 *
 * <p>Null is the whole point: "follows the main curve" is not a Bluetooth tuning, so publishing it
 * would send the speaker curve under a Bluetooth label. The form refuses instead of guessing.
 */
private fun bluetoothCurve(state: AuroraState): FloatArray? {
    if (state.btPreset.isEmpty()) return null
    state.userPresets.firstOrNull { it.id == state.btPreset }?.let { return it.curve }
    val index = Presets.KEYS.indexOf(state.btPreset)
    return if (index >= 0) Presets.curve(index) else null
}

/**
 * Publishing flow: choose the section, confirm the curve, publish.
 *
 * <p>The section is asked first and answered by the user, not inherited from wherever they tapped:
 * the same tap reaches this form from either section, and a curve filed under the wrong output is
 * wrong for everyone who finds it. The section they came from is shown as a hint only.
 *
 * <p>Two refusals happen before the request is worth sending: a curve that is flat all the way
 * across says nothing to the next person, and the same curve published twice clutters the feed. The
 * server enforces both; this screen says so first so nobody waits on a round trip to find out.
 */
@Composable
internal fun ShareSheet(
    state: AuroraState,
    community: CommunityState,
    scope: CoroutineScope,
    dark: Boolean,
    output: String = TARGET_SPEAKER,
    onDismiss: () -> Unit
) {
    val colors = MiuixTheme.colorScheme
    val ink = colors.onSurface
    val muted = colors.onSurfaceVariantSummary
    val accent = colors.primary

    val deviceLabel = ModelNames.friendly(state.device.model)
    val signedIn = community.auth.loggedIn

    // Nothing is preselected. A prefilled answer is not an answer, and after a detour through the
    // sign-in form the section has to be chosen again rather than remembered for the user.
    var target by remember { mutableStateOf<String?>(null) }
    var name by remember { mutableStateOf("") }
    var editedName by remember { mutableStateOf(false) }
    // A curve the user picked out of their own presets. It replaces whatever the section would
    // have sent: without this the picker only changed the name, and the post carried the curve
    // that happened to be playing - under the other preset's title.
    var picked by remember { mutableStateOf<FloatArray?>(null) }

    val btCurve = bluetoothCurve(state)
    val speakerCurve = state.curve
    // The publisher's own preset key is only meaningful for the speaker route; a Bluetooth choice
    // is named by whatever preset the Bluetooth config points at.
    val btPresetKey = if (state.btPreset in Presets.KEYS) state.btPreset else "custom"

    val chosenCurve: FloatArray? = picked ?: when (target) {
        TARGET_SPEAKER -> speakerCurve
        TARGET_BT -> btCurve
        else -> null
    }
    // A picked curve is one of the user's own, so the built-in key would be a false attribution.
    val chosenPreset = when {
        picked != null -> "custom"
        target == TARGET_BT -> btPresetKey
        else -> state.preset
    }
    // Strength is one number for the install; the Bluetooth section has no separate one. A picked
    // preset is published at its own level, not at whatever happened to be dialled in here.
    val chosenStrength = if (picked != null) 100 else state.strength

    val flat = chosenCurve != null && isFlatCurve(chosenCurve)
    val partition = community.outputSupport
    val bluetoothUnsupported = partition != OutputPartition.Support.Supported
    val bluetoothBlocked = target == TARGET_BT && (btCurve == null || bluetoothUnsupported)

    var publishing by remember { mutableStateOf(false) }
    var published by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }

    fun nameFor(value: String?): String = when (value) {
        TARGET_BT -> state.userPresets.firstOrNull { it.id == state.btPreset }?.name
            ?: Presets.NAMES.getOrNull(Presets.KEYS.indexOf(state.btPreset))
            ?: "蓝牙曲线"
        TARGET_SPEAKER -> if (state.preset == "custom") "我的曲线" else Presets.NAMES[state.presetIndex]
        else -> ""
    }

    fun pickTarget(value: String) {
        target = value
        picked = null
        // The suggestion follows the section until the user writes their own name.
        if (!editedName) name = nameFor(value)
        note = null
    }

    PanelScaffold(
        dark = dark,
        title = "分享到社区",
        subtitle = deviceLabel,
        onBack = onDismiss,
        actions = {
            if (published) {
                PanelButton("完成", dark, true, Modifier.weight(1f), onDismiss)
            } else {
                PanelButton("取消", dark, false, Modifier.weight(1f), onDismiss)
                PanelButton(
                    label = if (publishing) "发布中…" else "发布",
                    dark = dark,
                    primary = true,
                    modifier = Modifier.weight(1f),
                    enabled = !publishing && signedIn && chosenCurve != null &&
                        name.isNotBlank() && !flat && !bluetoothBlocked,
                    onClick = {
                        val curve = chosenCurve
                        if (curve != null) {
                            scope.launch {
                                publishing = true
                                note = null
                                val bandHz = state.engineBandHz
                                    ?.joinToString(",") { Math.round(it).toString() }
                                    .orEmpty()
                                when (val result = community.publish(
                                    name = name.trim(),
                                    curve = curve,
                                    model = state.device.model,
                                    deviceLabel = deviceLabel,
                                    bandHz = bandHz,
                                    preset = chosenPreset,
                                    strength = chosenStrength,
                                    output = target ?: TARGET_SPEAKER
                                )) {
                                    is Community.Result.Ok -> published = true
                                    // The form keeps its name, section and curve, so a retry is one tap.
                                    is Community.Result.Denied -> note = result.message ?: community.error
                                    is Community.Result.Failed -> note = community.error
                                }
                                publishing = false
                            }
                        }
                    }
                )
            }
        }
    ) {
        PanelCard(dark) {
            Text("发布到哪个专区", fontSize = 15.sp, fontWeight = FontWeight.Medium, color = ink)
            Spacer(Modifier.height(4.dp))
            Text(
                "两个专区各用各自的曲线。",
                fontSize = 12.sp,
                lineHeight = 18.sp,
                color = muted
            )
            Spacer(Modifier.height(8.dp))
            TargetRow(
                selected = target == TARGET_SPEAKER,
                title = "扬声器 EQ",
                detail = "外放听感用的那条曲线",
                ink = ink,
                muted = muted,
                onPick = { pickTarget(TARGET_SPEAKER) }
            )
            TargetRow(
                selected = target == TARGET_BT,
                title = "蓝牙 EQ",
                detail = if (btCurve == null) {
                    "还没有蓝牙配置"
                } else {
                    "耳机、蓝牙音箱用的那条曲线"
                },
                ink = ink,
                muted = muted,
                onPick = { pickTarget(TARGET_BT) }
            )
            Spacer(Modifier.height(6.dp))
            val sourceLabel = if (output == TARGET_BT) "蓝牙 EQ" else "扬声器 EQ"
            Text(
                "你从「$sourceLabel」进来，发布位置以上面选中的为准。",
                fontSize = 11.sp,
                lineHeight = 16.sp,
                color = muted
            )
        }

        PanelCard(dark) {
            Text("曲线", fontSize = 15.sp, fontWeight = FontWeight.Medium, color = ink)
            Spacer(Modifier.height(8.dp))
            if (chosenCurve == null) {
                Text(
                    if (target == TARGET_BT) {
                        "蓝牙专区没有独立配置，没有可发布的曲线。"
                    } else {
                        "先选一个专区，这里显示它的曲线。"
                    },
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = muted
                )
            } else {
                CurvePreview(chosenCurve, accent, muted, showScale = true)
                Spacer(Modifier.height(12.dp))
                TextField(
                    value = name,
                    onValueChange = {
                        if (it.length <= 20) {
                            name = it
                            editedName = true
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = "给这条曲线起个名字",
                    useLabelAsPlaceholder = true,
                    cornerRadius = 12.dp,
                    textStyle = TextStyle(fontFamily = MiSans,fontSize = 14.sp, color = ink)
                )
            }
        }

        // The two reasons a Bluetooth post is refused, each with the step that resolves it.
        if (target == TARGET_BT && btCurve == null) {
            PanelCard(dark) {
                Text("还没有蓝牙配置", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = ink)
                Spacer(Modifier.height(4.dp))
                Text(
                    "当前蓝牙路由跟随扬声器曲线，没有单独调过。先去「音效」页给蓝牙挑一条曲线。" +
                        "这里不会用扬声器曲线顶替。",
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = muted
                )
            }
        } else if (target == TARGET_BT && bluetoothUnsupported) {
            PanelCard(dark) {
                Text("这个服务端还不支持蓝牙专区", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = ink)
                Spacer(Modifier.height(4.dp))
                Text(
                    if (partition == OutputPartition.Support.Unsupported) {
                        "接口现在忽略分区参数，蓝牙发布会被记成扬声器。等社区服务升级后再发。"
                    } else {
                        "还没确认服务端的分区能力，先不发。联网后回社区列表重试一次即可确认。"
                    },
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = muted
                )
            }
        }

        if (flat) {
            PanelCard(dark) {
                Text("这条曲线没有改过", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = ink)
                Spacer(Modifier.height(4.dp))
                Text(
                    "六个频段都在 ±0.5 dB 内，等于原厂平直。",
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = muted
                )
            }
        }

        if (!signedIn) {
            PanelCard(dark) {
                Text(
                    "发布需要登录",
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = muted
                )
            }
        }

        if (state.userPresets.isNotEmpty() && target != null) {
            PanelCard(dark) {
                Text("或挑一条已保存的", fontSize = 15.sp, fontWeight = FontWeight.Medium, color = ink)
                Spacer(Modifier.height(4.dp))
                state.userPresets.forEach { preset ->
                    Spacer(Modifier.height(2.dp))
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                // Picking a stored curve is an edit the user made, so the name
                                // follows the choice and does not get overwritten by the section.
                                picked = preset.curve.copyOf()
                                name = preset.name
                                editedName = true
                                note = null
                            }
                            .padding(vertical = 8.dp, horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        EqGlyph(preset.curve, Modifier.width(42.dp), accent, height = 22.dp)
                        Spacer(Modifier.width(10.dp))
                        Text(preset.name, fontSize = 14.sp, color = ink, modifier = Modifier.weight(1f))
                        Text("选用", fontSize = 12.sp, color = accent)
                    }
                }
            }
        }

        if (published) {
            PanelCard(dark) {
                Text("已发布", fontSize = 15.sp, fontWeight = FontWeight.Medium, color = accent)
                Spacer(Modifier.height(4.dp))
                val where = if (target == TARGET_BT) "蓝牙 EQ" else "扬声器 EQ"
                Text(
                    "它会出现在$where 的列表里。改名或删除去「我的发布」。",
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = muted
                )
            }
        }

        note?.let { message ->
            PanelCard(dark) {
                Text(message, fontSize = 12.sp, lineHeight = 18.sp, color = colors.error)
            }
        }
    }
}

/** One choice in the "which section" question: a radio, a name, and what it is for. */
@Composable
private fun TargetRow(
    selected: Boolean,
    title: String,
    detail: String,
    ink: androidx.compose.ui.graphics.Color,
    muted: androidx.compose.ui.graphics.Color,
    onPick: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onPick)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = onPick)
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 14.sp, color = ink)
            Text(detail, fontSize = 11.sp, lineHeight = 16.sp, color = muted)
        }
    }
}

/** Everything the user liked, reachable from Settings and from the community page. */
@Composable
internal fun MyLikesPanel(
    community: CommunityState,
    scope: CoroutineScope,
    dark: Boolean,
    onOpenDetail: (Community.Item) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = MiuixTheme.colorScheme
    val muted = colors.onSurfaceVariantSummary

    androidx.compose.runtime.LaunchedEffect(Unit) { community.refreshLikes() }

    PanelScaffold(
        dark = dark,
        title = "我的喜欢",
        subtitle = "点过喜欢的曲线会留在这里，换设备登录同一邮箱也在。",
        onBack = onDismiss,
        actions = {
            PanelButton("关闭", dark, true, Modifier.weight(1f), onDismiss)
        }
    ) {
        when {
            !community.auth.loggedIn -> PanelCard(dark) {
                Text(
                    "登录后才有「我的喜欢」。",
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = muted
                )
            }
            community.likesStatus == CommunityState.FeedStatus.Loading -> PanelCard(dark) {
                Text("正在加载…", fontSize = 12.sp, color = muted)
            }
            community.likesStatus == CommunityState.FeedStatus.Offline -> PanelCard(dark) {
                Text("连不上社区服务器，稍后再看。", fontSize = 12.sp, color = muted)
            }
            community.myLikes.isEmpty() -> PanelCard(dark) {
                Text(
                    "还没有喜欢的曲线。在社区里点「喜欢」就会出现在这里。",
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = muted
                )
            }
            else -> community.myLikes.forEach { item ->
                PanelCard(dark) {
                    CommunityCard(
                        item = item,
                        onOpen = { onOpenDetail(item) },
                        onLike = { scope.launch { community.toggleLike(item) } }
                    )
                }
            }
        }
    }
}