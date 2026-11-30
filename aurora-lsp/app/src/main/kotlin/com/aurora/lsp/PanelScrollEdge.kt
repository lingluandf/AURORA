package com.aurora.lsp

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.blur
import top.yukonga.miuix.kmp.blur.drawBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.theme.MiuixTheme
import com.aurora.lsp.liquid.vibrancy

internal val PanelToolbarHeight = 52.dp

/**
 * Radius of the chrome blur.
 *
 * <p>Deliberately a constant. The band this replaced ramped both its radius and its mixing ratio
 * with the scroll offset, which changed how much sharp text sat under it every frame - that ratio
 * change is what read as the page shimmering behind the bar. A bar that is simply blurred, always,
 * has nothing to shimmer.
 */
private val BarBlurRadius = 24.dp

/** Theme colour laid over the blur, so text on the bar keeps its contrast on any wallpaper. */
private const val BarWash = 0.84f

/** Render effects need API 31; below that the bar falls back to the flat theme surface. */
private val BarBlurAvailable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/**
 * Bar background: a fixed-radius blur of [backdrop] under a wash of the theme surface.
 *
 * <p>[backdrop] must be recorded from a layer that does NOT contain the bar itself. A blur node
 * inside its own sampled layer makes the platform renderer recurse until it overflows.
 */
@Composable
private fun Modifier.barSurface(backdrop: Backdrop?): Modifier {
    val surface = MiuixTheme.colorScheme.surface
    if (backdrop == null || !BarBlurAvailable) return background(surface)
    return drawBackdrop(
        backdrop = backdrop,
        shape = { RectangleShape },
        effects = {
            // Sample past the bar's own bounds, otherwise the blur pulls transparent pixels in
            // from the edge and the outermost strip looks washed out.
            padding = maxOf(padding, BarBlurRadius.toPx() * 2f)
            vibrancy()
            blur(BarBlurRadius.toPx(), BarBlurRadius.toPx())
        },
        onDrawSurface = { drawRect(surface.copy(alpha = BarWash)) }
    )
}

/**
 * The bar shell: fixed height chrome that content scrolls underneath.
 *
 * <p>A one-pixel divider marks where the bar ends. That is the whole bottom-edge treatment: a
 * static line, never a fade whose length or strength follows the scroll position.
 */
@Composable
internal fun FixedBarSurface(
    backdrop: Backdrop?,
    modifier: Modifier = Modifier,
    statusInset: Boolean = true,
    hairline: Boolean = true,
    content: @Composable BoxScope.() -> Unit
) {
    val hair = MiuixTheme.colorScheme.dividerLine
    Box(
        modifier
            .fillMaxWidth()
            .barSurface(backdrop)
            .then(if (statusInset) Modifier.windowInsetsPadding(WindowInsets.statusBars) else Modifier)
    ) {
        content()
        if (hairline) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(hair.copy(alpha = 0.55f))
            )
        }
    }
}

/**
 * Fixed bar for the four main pages.
 *
 * <p>Only the status bar strip is covered, so a page title resting under it stays sharp. Content
 * that scrolls up into the strip is blurred by a constant amount.
 */
@Composable
internal fun StatusBarBand(backdrop: Backdrop?) {
    Box(
        Modifier
            .fillMaxWidth()
            .barSurface(backdrop)
            .windowInsetsPadding(WindowInsets.statusBars)
    )
}

/**
 * Fixed bar with a back button and a compact label.
 *
 * <p>[titleAlpha] is read inside the draw phase, so a scroll-linked fade never recomposes the bar.
 * The label carries no semantics: the large mark it hands over from is the one screen readers
 * should announce, and two nodes with the same brand text get read twice.
 */
@Composable
internal fun FixedToolbar(
    backdrop: Backdrop?,
    onBack: () -> Unit,
    title: String,
    titleAlpha: () -> Float,
    statusInset: Boolean = true
) {
    val ink = Ink
    FixedBarSurface(backdrop = backdrop, statusInset = statusInset) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(PanelToolbarHeight)
                .padding(start = 8.dp, end = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", tint = ink)
            }
            Text(
                title,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .graphicsLayer { alpha = titleAlpha().coerceIn(0f, 1f) }
                    .clearAndSetSemantics { },
                color = ink,
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.weight(1f))
        }
    }
}

/**
 * How far the compact label has come in: 0 while the large mark is still on screen, 1 once it has
 * gone behind the bar.
 *
 * <p>Three cases, not two. A page with no large mark shows its label at once. A page that has one
 * keeps the label hidden until that mark has been measured: before the first measurement the height
 * reads zero, and treating that as "no hero" put AURORA in the bar on top of the hero's own AURORA
 * for the first frame.
 */
internal fun labelFade(scroll: Int, heroPx: Int, hasHero: Boolean): Float = when {
    !hasHero -> 1f
    heroPx <= 0 -> 0f
    else -> ((scroll - heroPx * 0.45f) / (heroPx * 0.55f)).coerceIn(0f, 1f)
}

/**
 * One scrolling page under a fixed toolbar.
 *
 * <p>Single vertical scroll container: the hero in [hero], then the groups. [hero] scrolls away
 * with everything else; the compact label in the toolbar only starts to appear once it has gone
 * behind the bar, and scrolling back brings it in again.
 *
 * <p>[ambient] sits behind the scrolling content and outside the recorded backdrop, so an
 * animated background there never forces the bar's sample to be re-recorded every frame.
 */
@Composable
internal fun PanelScrollEdge(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    hero: (@Composable () -> Unit)? = null,
    ambient: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val scroll = rememberScrollState()
    val surface = MiuixTheme.colorScheme.surface
    val backdrop = rememberLayerBackdrop {
        drawRect(surface)
        drawContent()
    }
    val safeDrawing = WindowInsets.safeDrawing
    val toolbarInsets = safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
    var heroPx by remember { mutableIntStateOf(0) }
    val hasHero = hero != null

    val labelAlpha = remember(heroPx, hasHero) {
        derivedStateOf { labelFade(scroll.value, heroPx, hasHero) }
    }

    Box(modifier.fillMaxWidth()) {
        ambient?.invoke()
        Box(Modifier.fillMaxSize().layerBackdrop(backdrop)) {
            Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
                Spacer(Modifier.windowInsetsPadding(toolbarInsets).height(PanelToolbarHeight))
                Column(
                    Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(safeDrawing.only(WindowInsetsSides.Horizontal))
                        .padding(horizontal = Space.page, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(Space.group)
                ) {
                    if (hero != null) {
                        Box(Modifier.onSizeChanged { heroPx = it.height }) { hero() }
                    }
                    content()
                }
                Spacer(Modifier.height(28.dp))
            }
        }
        FixedToolbar(
            backdrop = backdrop,
            onBack = onBack,
            title = title,
            titleAlpha = { labelAlpha.value }
        )
    }
}

/**
 * Header that stays put while [content] scrolls under it.
 *
 * <p>The header is a sibling of the recorded layer, never a child of it. Its measured height is
 * what the scroll content is inset by, so the first item starts below the bar and slides beneath
 * it from there.
 */
@Composable
internal fun FixedHeaderColumn(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val ink = Ink
    val muted = Muted
    val surface = MiuixTheme.colorScheme.surface
    val backdrop = rememberLayerBackdrop {
        drawRect(surface)
        drawContent()
    }
    var headerPx by remember { mutableIntStateOf(0) }
    val headerHeight = with(LocalDensity.current) { headerPx.toDp() }

    Box(modifier.fillMaxWidth()) {
        Column(
            Modifier
                .fillMaxSize()
                .layerBackdrop(backdrop)
                .verticalScroll(rememberScrollState())
                .padding(top = headerHeight)
                .padding(horizontal = 22.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Spacer(Modifier.height(4.dp))
            content()
            Spacer(Modifier.height(8.dp))
        }
        FixedBarSurface(backdrop = backdrop, statusInset = false) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .onSizeChanged { headerPx = it.height }
                    .padding(start = 22.dp, end = 22.dp, top = 16.dp, bottom = 10.dp)
            ) {
                Text(title, fontSize = 24.sp, fontWeight = FontWeight.SemiBold, color = ink)
                Spacer(Modifier.height(6.dp))
                Text(subtitle, fontSize = 13.sp, lineHeight = 19.sp, color = muted)
            }
        }
    }
}
