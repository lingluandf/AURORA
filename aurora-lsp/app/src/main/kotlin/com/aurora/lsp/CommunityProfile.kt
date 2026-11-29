package com.aurora.lsp

import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * The profile step that follows the first sign-in: a name and a face.
 *
 * <p>It is a page of its own rather than a second sheet over the login sheet - two stacked layers
 * is the one pattern this app stays away from, and the login sheet is already closed when this
 * opens. Both ways out are real answers: "稍后再说" is written down per mailbox so the same account
 * is never asked twice, and either exit hands the user back to whatever the login interrupted.
 *
 * <p>The picture is only uploaded on submit, and only when the user actually picked one. Cropping
 * is the same panel the account page uses, so the result is identical.
 */
@Composable
internal fun ProfileSetupPanel(
    auth: AuthState,
    scope: CoroutineScope,
    dark: Boolean,
    onSaved: () -> Unit,
    onSkip: () -> Unit
) {
    val colors = MiuixTheme.colorScheme
    val ink = colors.onSurface
    val muted = colors.onSurfaceVariantSummary
    val accent = colors.primary
    val context = LocalContext.current

    var nickname by remember {
        // A server placeholder is not a name the user typed, so the field starts empty and the
        // preview says "还没有昵称" instead of showing 调音师1234 as if it were a choice.
        mutableStateOf(if (isServerDefaultNickname(auth.nickname)) "" else auth.nickname)
    }
    var draftJpeg by remember { mutableStateOf<ByteArray?>(null) }
    var cropSource by remember { mutableStateOf<Bitmap?>(null) }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    var confirmingLeave by remember { mutableStateOf(false) }

    val draftImage = remember(draftJpeg) {
        draftJpeg?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }
    }
    val typedName = nickname.trim()
    // Unsaved work is a name that would really be sent, or a picture still waiting to upload.
    // Text identical to what the server already has is not a draft - leaving must not stop for it.
    val pendingName = typedName.isNotEmpty() && typedName != auth.nickname
    val dirty = pendingName || draftJpeg != null

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val decoded = decodeForCrop(context, uri)
            if (decoded == null) note = "这张图读不出来，换一张试试。" else cropSource = decoded
        }
    }

    fun leave() {
        if (busy) return
        if (dirty) confirmingLeave = true else onSkip()
    }

    fun save() {
        if (busy) return
        val name = typedName
        val jpeg = draftJpeg
        val renameNeeded = pendingName
        if (!renameNeeded && jpeg == null) return
        scope.launch {
            busy = true
            note = null
            auth.clearError()
            val failures = mutableListOf<String>()
            // Two independent writes. Each reports its own outcome, and whatever did land is not
            // sent again on the retry - "保存失败" over a half-done save would make the user redo
            // work the server already has.
            var nameLanded = false
            if (renameNeeded) {
                // null: the picture was not touched, so this request must not carry the old one.
                if (auth.updateProfile(name, null)) {
                    nameLanded = true
                } else {
                    failures += "昵称没保存（" + failReason(auth.error) + "）"
                }
            }
            var avatarLanded = false
            if (jpeg != null) {
                if (auth.uploadAvatar(jpeg)) {
                    avatarLanded = true
                    draftJpeg = null
                } else {
                    failures += "头像没传上去（" + failReason(auth.error) + "）"
                }
            }
            busy = false
            if (failures.isEmpty()) {
                onSaved()
            } else {
                val landed = buildList {
                    if (nameLanded) add("昵称已保存")
                    if (avatarLanded) add("头像已上传")
                }
                note = if (landed.isEmpty()) {
                    failures.joinToString("\n")
                } else {
                    landed.joinToString("、") + "；" + failures.joinToString("；") +
                        "。再点一次只重试没成功的那项。"
                }
            }
        }
    }

    // The crop panel is hosted after the page below, so it can fade out over it instead of
    // replacing it in one frame.


    // Enabled only when there is something the save would actually send: a dead-looking tap that
    // changes nothing reads as a broken button.
    val canSave = !busy && dirty

    PanelScaffold(
        dark = dark,
        title = "设置社区资料",
        subtitle = "头像和昵称会随你的发布和评论一起公开。",
        onBack = { leave() },
        actions = {
            PanelButton(
                label = "稍后再说",
                dark = dark,
                primary = false,
                modifier = Modifier.weight(1f),
                enabled = !busy,
                onClick = { leave() }
            )
            PanelButton(
                label = if (busy) "保存中…" else "保存并继续",
                dark = dark,
                primary = true,
                modifier = Modifier.weight(1f),
                enabled = canSave,
                onClick = { save() }
            )
        }
    ) {
        PanelCard(dark) {
            Text("别人看到的样子", fontSize = 15.sp, fontWeight = FontWeight.Medium, color = ink)
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                ProfileAvatar(draftImage, auth.avatar, 56.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        typedName.ifBlank { "还没有昵称" },
                        // 22/500: the reading step from DESIGN.md. This name is the one thing the
                        // page is about, so it has to outrank the 15sp card labels around it.
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (typedName.isEmpty()) muted else ink,
                        maxLines = 1
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "发布和评论里显示的就是这个。",
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        color = muted
                    )
                }
            }
        }

        PanelCard(dark) {
            Text("昵称", fontSize = 15.sp, fontWeight = FontWeight.Medium, color = ink)
            Spacer(Modifier.height(8.dp))
            TextField(
                value = nickname,
                onValueChange = { if (it.length <= 16) nickname = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                enabled = !busy,
                label = "别人怎么称呼你",
                useLabelAsPlaceholder = true,
                // Radius.block, not an ad-hoc 12: every input on every panel uses the same token,
                // so the field inside this card cannot look rounder than the one next door.
                cornerRadius = Radius.block,
                textStyle = androidx.compose.ui.text.TextStyle(fontFamily = MiSans,fontSize = 15.sp, color = ink)
            )
            Spacer(Modifier.height(8.dp))
            Text(nickname.length.toString() + " / 16", fontSize = 10.sp, color = muted)
        }

        PanelCard(dark) {
            Row(
                Modifier
                    .fillMaxWidth()
                    // Same control radius token as the name field above it.
                    .clip(RoundedCornerShape(Radius.block))
                    .clickable(enabled = !busy) {
                        picker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ProfileAvatar(draftImage, auth.avatar, 48.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        if (draftImage != null || avatarImageUrl(auth.avatar) != null) {
                            "自定义头像"
                        } else {
                            "默认头像"
                        },
                        fontSize = 15.sp,
                        color = ink
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (draftImage != null) "已选好，保存时才会上传" else "从相册选一张，裁成圆形",
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        color = muted
                    )
                }
                Text("选择", fontSize = 13.sp, color = if (busy) muted else accent)
            }
        }

        note?.let { message ->
            PanelCard(dark) {
                Text(message, fontSize = 12.sp, lineHeight = 18.sp, color = colors.error)
            }
        }
    }

    MotionOverlay(visible = cropSource != null) {
        rememberLastNonNull(cropSource)?.let { cropInput ->
            // The crop panel takes the whole screen, so backing out of it lands right back here.
            AvatarCropPanel(
                source = cropInput,
                dark = dark,
                onCancel = { cropSource = null }
            ) { jpeg ->
                draftJpeg = jpeg
                cropSource = null
                note = null
            }
        }
    }

    if (confirmingLeave) {
        ConfirmBox(
            title = "放弃这次填写？",
            body = "昵称和头像还没保存，返回后要重新填一次。",
            confirmLabel = "放弃",
            onConfirm = {
                confirmingLeave = false
                onSkip()
            },
            onDismiss = { confirmingLeave = false }
        )
    }
}

/**
 * The nickname the server mints at sign-up: "调音师" plus four digits.
 *
 * <p>It is a placeholder, not a choice, so a name that still matches it must not be mistaken for
 * "this account already introduced itself" - otherwise every new account skips the profile step
 * without ever seeing it, which is exactly what happened before this was recognised.
 */
private val SERVER_DEFAULT_NICKNAME = Regex("^调音师[0-9]{4}$")

/** True while the name is still whatever the server would have handed out. */
internal fun isServerDefaultNickname(nickname: String): Boolean {
    val value = nickname.trim()
    return value.isEmpty() || SERVER_DEFAULT_NICKNAME.matches(value)
}

/**
 * Whether a freshly signed-in account still owes a profile step.
 *
 * <p>An account is "default" while nobody has chosen anything for it: a placeholder name (or none
 * at all on older rows) and no picture. A chosen name, or any picture, is a decision this page must
 * not interrupt. A skipped answer is remembered per mailbox, so two accounts on one install do not
 * answer for each other.
 */
internal fun needsProfileSetup(auth: AuthState, prefs: SharedPreferences): Boolean {
    if (!auth.loggedIn) return false
    if (auth.avatar.isNotBlank()) return false
    if (!isServerDefaultNickname(auth.nickname)) return false
    val key = profileAskedKey(auth.email)
    return key.isEmpty() || !prefs.getBoolean(key, false)
}

/** Remembers that this mailbox has been asked, so skipping is not a nag on every sign-in. */
internal fun markProfileAsked(auth: AuthState, prefs: SharedPreferences) {
    val key = profileAskedKey(auth.email)
    if (key.isEmpty()) return
    prefs.edit().putBoolean(key, true).apply()
}

/** Keyed by mailbox: an email is the account, and a hash keeps it out of the prefs keys. */
private fun profileAskedKey(email: String): String {
    val normalized = email.trim().lowercase()
    if (normalized.isEmpty()) return ""
    return "profile_asked_" + Integer.toHexString(normalized.hashCode())
}

/** A picked-but-not-uploaded picture draws exactly like an uploaded one, just from memory. */
@Composable
private fun ProfileAvatar(draft: ImageBitmap?, avatar: String, size: Dp) {
    if (draft == null) {
        AvatarView(avatar, size, highlighted = true)
        return
    }
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .background(MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.10f))
    ) {
        Image(
            bitmap = draft,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .clip(CircleShape)
        )
    }
}

private fun failReason(error: String?): String =
    error?.takeIf { it.isNotBlank() } ?: "稍后再试。"