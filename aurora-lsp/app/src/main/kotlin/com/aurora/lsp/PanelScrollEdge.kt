package com.aurora.lsp

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.getValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.ProgressiveBlur
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.progressiveTextureBlur
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val PanelToolbarHeight = 52.dp
private val PanelBlurGradient = ProgressiveBlur.Top.copy(startFraction = 0.22f)

/** How far the blur reaches below the status bar on the four main pages. */
private val StatusEdgeReach = 52.dp
/** How far it reaches below the toolbar on a second-level page. */
private val PanelEdgeReach = 28.dp
/** How far the page has to scroll before the edge is worth painting: past the title, not one pixel. */
internal val EdgeShowAfter = 44.dp

/**
 * The layer the shells below the status bar sample.
 *
 * <p>Handed down instead of passed through every page signature: the band lives inside each page
 * (so it can follow that page's own scroll position and stay hidden at the top), while the layer
 * itself is recorded once around the pager.
 */
internal val LocalShellBackdrop = androidx.compose.runtime.staticCompositionLocalOf<Backdrop?> { null }

/**
 * How far the current page is scrolled, reported from its own list so the band can stay at shell
 * level.
 *
 * <p>The band must NOT live inside the page: the page sits inside the layer the band samples, and a
 * blur node nested inside its own source makes the platform renderer recurse until the render
 * thread overflows its stack (SIGSEGV in MiBackgroundBlurBlend::postUpdateInfo). So the page only
 * reports a number, and the single band lives outside that layer.
 */
internal val LocalReportPageScroll = androidx.compose.runtime.staticCompositionLocalOf<(Float) -> Unit> { {} }

/** Whether the page reading this is the one on screen. Pages are all composed at once. */
internal val LocalPageActive = androidx.compose.runtime.compositionLocalOf { true }

@Composable
internal fun StatusBarScrollEdge(
    backdrop: Backdrop,
    alpha: () -> Float,
    moving: () -> Float = { 0f }
) {
    val statusBar = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    ScrollEdgeBand(
        backdrop = backdrop,
        height = statusBar + StatusEdgeReach,
        modifier = Modifier.fillMaxWidth(),
        alpha = alpha,
        moving = moving
    )
}

@Composable
internal fun ScrollEdgeBand(
    backdrop: Backdrop,
    height: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier,
    alpha: () -> Float = { 1f },
    /** 0 = settled, 1 = the content under the band is moving fast. */
    moving: () -> Float = { 0f }
) {
    val surface = MiuixTheme.colorScheme.surface
    val radiusPx = with(LocalDensity.current) { 28.dp.toPx() }
    // Two layers that cross-fade by scroll motion:
    //  - settled: the real backdrop blur plus a light wash, so the clock stays legible;
    //  - moving: the wash alone, opaque enough to cover the sharp text underneath.
    // The second layer is the whole point. Blurring a texture that moves under it re-samples every
    // frame, and the eye reads that as the text behind the band flickering. The reference component
    // this follows (expo-backdrop's ProgressiveBlurView) does the same thing: scrollFallback swaps
    // to a gradient while the scroll view moves, then returns to real blur once it settles.
    val wash = remember(surface) {
        Brush.verticalGradient(
            0f to surface.copy(alpha = 0.94f),
            0.55f to surface.copy(alpha = 0.62f),
            1f to surface.copy(alpha = 0f)
        )
    }
    val sheen = remember(surface) {
        Brush.verticalGradient(
            0f to surface.copy(alpha = 0.50f),
            0.45f to surface.copy(alpha = 0.22f),
            1f to surface.copy(alpha = 0f)
        )
    }
    Box(
        modifier
            .height(height)
            .graphicsLayer { this.alpha = alpha().coerceIn(0f, 1f) }
    ) {
        val movingNow = moving().coerceIn(0f, 1f)
        Box(
            Modifier
                .matchParentSize()
                .graphicsLayer { this.alpha = 1f - movingNow }
                .progressiveTextureBlur(
                    backdrop = backdrop,
                    shape = RectangleShape,
                    blurRadius = radiusPx,
                    gradient = PanelBlurGradient
                )
                .background(sheen)
        )
        Box(
            Modifier
                .matchParentSize()
                .graphicsLayer { this.alpha = movingNow }
                .background(wash)
        )
    }
}

@Composable
internal fun PanelScrollEdge(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val scroll = rememberScrollState()
    val surface = MiuixTheme.colorScheme.surface
    val ink = Ink
    val backdrop = rememberLayerBackdrop {
        drawRect(surface)
        drawContent()
    }
    val safeDrawing = WindowInsets.safeDrawing
    val toolbarInsets = safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)

    Box(modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxSize().layerBackdrop(backdrop).verticalScroll(scroll)) {
            Spacer(Modifier.windowInsetsPadding(toolbarInsets).height(PanelToolbarHeight))
            Column(
                Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(safeDrawing.only(WindowInsetsSides.Horizontal))
                    .padding(horizontal = Space.page, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(Space.group),
                content = content
            )
        }

        Box(Modifier.fillMaxWidth()) {
            // Always composed, faded by scroll position: composing it only when scrollable made the
            // band appear and disappear in one frame at the top of the page.
            val topInset = WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding()
            // Two states with a short tween, not a ramp with scroll distance: the ramp changed the
            // blur/sharp mix every frame and made the text under the edge look like it was flickering.
            // Threshold in draw-phase-derived state: reading scroll.value directly in composition
            // put the whole panel scope on the hook for every scrolled pixel.
            val thresholdPx = with(LocalDensity.current) { EdgeShowAfter.toPx() }
            val scrolled by remember(thresholdPx) { derivedStateOf { scroll.value > thresholdPx } }
            val edgeAlpha by animateFloatAsState(
                targetValue = if (scrolled) 1f else 0f,
                animationSpec = tween(140),
                label = "panelEdge"
            )
            val moving by animateFloatAsState(
                targetValue = if (scroll.isScrollInProgress) 1f else 0f,
                animationSpec = tween(180),
                label = "panelEdgeMotion"
            )
            ScrollEdgeBand(
                backdrop = backdrop,
                height = topInset + PanelToolbarHeight + PanelEdgeReach,
                alpha = { edgeAlpha },
                moving = { moving }
            )
            Column(Modifier.fillMaxWidth().windowInsetsPadding(toolbarInsets)) {
                Row(
                    Modifier.fillMaxWidth().height(PanelToolbarHeight)
                        .padding(start = 8.dp, end = Space.page),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", tint = ink)
                    }
                    Text(
                        title,
                        color = ink,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}
