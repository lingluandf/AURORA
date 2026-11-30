package com.aurora.lsp

import android.animation.ValueAnimator
import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.sin
import top.yukonga.miuix.kmp.theme.MiuixTheme

private const val BLOG_URL = "https://lingluandf.online"
private const val WECHAT_GROUP_ID = "x080814OwO"
private const val GOLD_STANDARD_URL = "https://www.itgsa.com/"
private val aboutWaveHeights = floatArrayOf(0.31f, 0.56f, 0.82f, 0.66f, 0.42f, 0.27f)

@Composable
internal fun AboutPanel(
    dark: Boolean,
    ui: UiPrefs,
    versionName: String,
    checking: Boolean,
    message: String?,
    onCheckUpdate: () -> Unit,
    onFeedback: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    var copied by remember { mutableStateOf(false) }
    var taps by remember { mutableIntStateOf(0) }
    LaunchedEffect(taps) {
        if (taps == 0) return@LaunchedEffect
        copied = true
        delay(1600)
        copied = false
    }
    PanelScaffold(
        dark = dark,
        title = "AURORA",
        subtitle = "",
        onBack = onBack,
        topBack = true,
        predictiveBack = ui.predictiveBack,
        hero = { AboutHero(versionName) },
        ambient = { AmbientGlow() }
    ) {
        AuroraGroup("软件更新") {
            AuroraRow(
                title = if (checking) "正在检查更新" else "检查更新",
                onClick = if (checking) null else onCheckUpdate
            )
            if (message != null) {
                RowDivider()
                NoteText(message)
            }
            RowDivider()
            ToggleRow(
                title = "启动时检查更新",
                checked = ui.autoCheckUpdate,
                onChange = ui::changeAutoCheckUpdate
            )
        }

        AuroraGroup("组织号") {
            AuroraRow(
                title = "微信群联系号",
                summary = WECHAT_GROUP_ID,
                trailing = { ValueText(if (copied) "已复制" else "复制", accent = !copied) },
                onClick = {
                    context.getSystemService(ClipboardManager::class.java)
                        ?.setPrimaryClip(ClipData.newPlainText("微信群联系号", WECHAT_GROUP_ID))
                    // The copy does land, but the platform confirmation is suppressed on this ROM and
                    // the clipboard itself is invisible, so the row has to say what happened.
                    Toast.makeText(context, "已复制微信群联系号", Toast.LENGTH_SHORT).show()
                    // Keyed on the tap count: a second tap restarts the window instead of letting the
                    // first timer switch the row back early.
                    taps++
                }
            )
        }

        AuroraGroup("反馈") {
            AuroraRow(
                title = "反馈问题",
                trailing = { ValueText("去反馈") },
                onClick = onFeedback
            )
        }

        AuroraGroup("软件资料") {
            PaddedBlock { ProgramDetails(dark) }
        }

        AuroraGroup("创作者") {
            PaddedBlock { CreatorCard() }
        }

        AuroraGroup("金标联盟") {
            AuroraRow(
                title = "已完成金标联盟适配",
                summary = "内存、界面与系统行为均通过",
                trailing = { ValueText("查看") },
                onClick = {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(GOLD_STANDARD_URL)))
                    }
                }
            )
        }

        AuroraGroup("开源声明") {
            NoteText(
                "界面组件参考 MIUIX 与 KernelSU（GPL-3.0），液态玻璃折射效果来自 " +
                    "AndroidLiquidGlass（Apache-2.0）。"
            )
            NoteText("字体：MiSans（小米科技有限责任公司，MiSans 字体知识产权许可协议）。")
        }
    }
}

@Composable
private fun AboutHero(versionName: String) {
    val animationsEnabled = remember { ValueAnimator.areAnimatorsEnabled() }
    val progress = remember { Animatable(if (animationsEnabled) 0f else 1f) }
    val accent = Accent
    val textColor = Ink
    val muted = Muted
    val background = MiuixTheme.colorScheme.surfaceContainer

    LaunchedEffect(animationsEnabled) {
        if (animationsEnabled) progress.animateTo(1f, tween(900, easing = LinearEasing))
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Radius.card))
            .background(background)
            .padding(vertical = 20.dp, horizontal = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Canvas(Modifier.width(144.dp).height(76.dp)) {
            val fraction = progress.value
            val stroke = Stroke(4.dp.toPx(), cap = StrokeCap.Round)
            val wave = Path()
            aboutWaveHeights.forEachIndexed { index, height ->
                val settle = FastOutSlowInEasing.transform(
                    ((fraction - index * 0.044f) / 0.78f).coerceIn(0f, 1f)
                )
                val x = center.x + (index - 2.5f) * size.width * lerp(0.165f, 0.108f, settle)
                val half = size.height * height * lerp(0.26f, 0.5f, settle)
                val bend = size.width * (1f - settle) * 0.12f
                val y = center.y + (2.5f - index) * size.height * (1f - settle) * 0.095f
                wave.reset()
                wave.moveTo(x - bend, y + half)
                wave.cubicTo(x + bend, y + half * 0.45f, x - bend, y - half * 0.45f, x + bend, y - half)
                drawPath(wave, accent.copy(alpha = lerp(0.28f, 1f, settle)), style = stroke)
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "AURORA",
            color = textColor,
            fontSize = 29.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 2.sp
        )
        Text(
            versionName,
            modifier = Modifier.padding(top = 4.dp).graphicsLayer {
                val settle = FastOutSlowInEasing.transform(
                    ((progress.value - 0.32f) / 0.68f).coerceIn(0f, 1f)
                )
                translationY = 6.dp.toPx() * (1f - settle)
            },
            fontSize = 14.sp,
            color = muted
        )
    }
}

/**
 * Soft light behind the About page.
 *
 * <p>Three fields of the current accent, mixed most of the way to the surface colour so they read
 * as light rather than as colour, drifting on unrelated slow periods so the pattern takes minutes
 * to repeat. Drawn only while this panel is composed and the app is in front; with animations
 * switched off, or while backgrounded, it stays on its first frame.
 *
 * <p>Canvas gradients rather than a runtime shader: this runs on every device the module runs on,
 * and a shader that fails to compile would leave the page looking broken instead of plain.
 */
@Composable
private fun AmbientGlow() {
    val surface = MiuixTheme.colorScheme.surface
    val accent = Accent
    val clock = remember { mutableFloatStateOf(0f) }
    val animatorsEnabled = ValueAnimator.areAnimatorsEnabled()
    val context = LocalContext.current
    var inFront by remember {
        mutableStateOf(
            (context as? LifecycleOwner)?.lifecycle?.currentState
                ?.isAtLeast(Lifecycle.State.RESUMED) ?: true
        )
    }
    DisposableEffect(context) {
        val lifecycle = (context as? LifecycleOwner)?.lifecycle
        if (lifecycle == null) {
            onDispose { }
        } else {
            val observer = LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_RESUME -> inFront = true
                    Lifecycle.Event.ON_PAUSE -> inFront = false
                    else -> Unit
                }
            }
            lifecycle.addObserver(observer)
            onDispose { lifecycle.removeObserver(observer) }
        }
    }
    LaunchedEffect(animatorsEnabled, inFront) {
        if (!animatorsEnabled || !inFront) return@LaunchedEffect
        val origin = withFrameNanos { it }
        while (true) {
            withFrameNanos { now -> clock.floatValue = (now - origin) / 1_000_000_000f }
        }
    }

    val tint = lerpColor(accent, surface, 0.62f)
    val tintSoft = lerpColor(accent, surface, 0.78f)
    Canvas(Modifier.fillMaxSize()) {
        val t = clock.floatValue
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas
        fun glow(cx: Float, cy: Float, radius: Float, color: Color, alpha: Float) {
            drawCircle(
                brush = Brush.radialGradient(
                    0f to color.copy(alpha = alpha),
                    0.55f to color.copy(alpha = alpha * 0.42f),
                    1f to Color.Transparent,
                    center = Offset(cx, cy),
                    radius = radius
                ),
                radius = radius,
                center = Offset(cx, cy)
            )
        }
        glow(
            cx = w * (0.34f + 0.07f * sin(t * 0.083f)),
            cy = h * 0.10f + h * 0.03f * cos(t * 0.061f),
            radius = w * 0.62f,
            color = tint,
            alpha = 0.20f
        )
        glow(
            cx = w * (0.70f + 0.05f * cos(t * 0.052f)),
            cy = h * 0.16f + h * 0.04f * sin(t * 0.074f),
            radius = w * 0.52f,
            color = tintSoft,
            alpha = 0.16f
        )
        glow(
            cx = w * (0.50f + 0.09f * sin(t * 0.041f + 2.1f)),
            cy = h * 0.05f + h * 0.05f * cos(t * 0.055f),
            radius = w * 0.72f,
            color = tint,
            alpha = 0.12f
        )
        // Ends the wash before the first card: body text keeps a plain surface behind it, which is
        // what keeps the contrast measurable instead of "looks fine on my phone".
        drawRect(
            brush = Brush.verticalGradient(
                0.18f to Color.Transparent,
                0.52f to surface
            )
        )
    }
}

@Composable
private fun rememberAsset(name: String): ImageBitmap? {
    val context = LocalContext.current
    return remember(name) {
        runCatching {
            context.assets.open(name).use { BitmapFactory.decodeStream(it)?.asImageBitmap() }
        }.getOrNull()
    }
}

/** Avatar, name and the one-line bio, with a way out to the blog. */
@Composable
private fun CreatorCard() {
    val ink = Ink
    val muted = Muted
    val accent = Accent
    val context = LocalContext.current
    val avatar = rememberAsset("profile.jpg")

    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // A bitmap inside the dock's recorded backdrop layer was painted at the window origin
            // at full pixel size. Giving the image its own layer puts it in a child node, so the
            // node's offset is what positions it and the bitmap stays where it belongs.
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                if (avatar != null) {
                    Image(
                        bitmap = avatar,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(56.dp)
                            .graphicsLayer()
                    )
                } else {
                    Text(
                        "凌",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Medium,
                        color = accent
                    )
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("凌乱的风", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = ink)
                Text(
                    "18 岁",
                    fontSize = 12.sp,
                    color = muted,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        // A plain row with a chevron. The tinted block read as a second call to action inside a
        // card that already had one, and the accent belongs to the selection, not to a link.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable {
                    runCatching {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse(BLOG_URL))
                        )
                    }
                }
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("个人博客", fontSize = 15.sp, color = ink)
                Text(
                    "lingluandf.online",
                    fontSize = 12.sp,
                    color = muted
                )
            }
            Text("›", fontSize = 20.sp, color = muted)
        }
    }
}

@Composable
private fun ProgramDetails(dark: Boolean) {
    val muted = Muted

    Column(Modifier.fillMaxWidth()) {
        Text(
            "AURORA 将均衡曲线挂到播放会话上，为系统音频叠加调音。",
            fontSize = 12.sp,
            lineHeight = 19.sp,
            color = muted
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "小米全系列可用。其它品牌装上 LSPosed 并把作用域勾到系统框架，也能用；" +
                "能不能生效取决于本机音频链路，频点被拒时引擎会自动换到备用频点。",
            fontSize = 12.sp,
            lineHeight = 19.sp,
            color = muted
        )
        Spacer(Modifier.height(16.dp))
        LinkDiagram(dark)
    }
}

/**
 * Where the module sits: player session -> mixer -> our EQ -> speaker.
 *
 * Drawn with real Text nodes rather than baked into the banner image so the labels stay sharp at
 * every density and follow the light/dark palette.
 */
@Composable
private fun LinkDiagram(dark: Boolean) {
    val ink = Ink
    val muted = Muted
    val accent = Accent
    val line = if (dark) Color(0xFF3A4048) else Color(0xFFD5DAE2)

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        FlowNode("播放器", "App 会话", false, dark, ink, muted, accent, Modifier.weight(1f))
        FlowArrow(line, false)
        FlowNode("系统混音", "AudioFlinger", false, dark, ink, muted, accent, Modifier.weight(1f))
        FlowArrow(accent, true)
        FlowNode("AURORA", "实时 EQ", true, dark, ink, muted, accent, Modifier.weight(1f))
        FlowArrow(line, false)
        FlowNode("扬声器", "300Hz–6kHz", false, dark, ink, muted, accent, Modifier.weight(1f))
    }
}

@Composable
private fun FlowNode(
    title: String,
    detail: String,
    highlight: Boolean,
    dark: Boolean,
    ink: Color,
    muted: Color,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(
                when {
                    highlight && dark -> accent.copy(alpha = 0.16f)
                    highlight -> accent.copy(alpha = 0.10f)
                    dark -> Color(0xFF23262D)
                    else -> Color(0xFFF1F3F7)
                }
            )
            .padding(vertical = 9.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            title,
            fontSize = 10.sp,
            fontWeight = if (highlight) FontWeight.SemiBold else FontWeight.Normal,
            color = if (highlight) accent else ink,
            maxLines = 1,
            textAlign = TextAlign.Center
        )
        Text(
            detail,
            fontSize = 8.sp,
            color = muted,
            maxLines = 1,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 2.dp)
        )
    }
}

@Composable
private fun FlowArrow(color: Color, highlight: Boolean) {
    Canvas(
        Modifier
            .width(12.dp)
            .height(12.dp)
    ) {
        val w = size.width
        val h = size.height
        val midY = h / 2f
        drawLine(
            color = color,
            start = Offset(0f, midY),
            end = Offset(w * 0.62f, midY),
            strokeWidth = if (highlight) 2.2f else 1.4f,
            cap = StrokeCap.Round
        )
        val head = w * 0.34f
        drawLine(
            color = color,
            start = Offset(w - head, midY - head * 0.8f),
            end = Offset(w, midY),
            strokeWidth = if (highlight) 2.2f else 1.4f,
            cap = StrokeCap.Round
        )
        drawLine(
            color = color,
            start = Offset(w - head, midY + head * 0.8f),
            end = Offset(w, midY),
            strokeWidth = if (highlight) 2.2f else 1.4f,
            cap = StrokeCap.Round
        )
    }
}
