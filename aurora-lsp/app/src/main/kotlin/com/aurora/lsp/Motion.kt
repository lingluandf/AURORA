package com.aurora.lsp

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

/**
 * The app's one motion language.
 *
 * <p>Places that show and hide a surface used to mount and unmount it in a single frame, so leaving
 * a screen was a cut: the panel vanished while the page behind it had already been drawn. Enter is
 * owned by the surface itself (a panel rises and fades as it appears, the About hero plays its own
 * 900 ms); what belongs to the host is the way OUT, and that is what [MotionOverlay] supplies.
 *
 * <p>Everything here is critically damped on purpose. This is an instrument, not a toy: a surface
 * that overshoots while it leaves reads as a glitch, and a spring that keeps moving after the finger
 * is gone makes a fast back-and-forth feel like fighting the screen.
 *
 * <p>Nothing here reads the animator scale by hand. On this minSdk these springs and tweens run under
 * Compose's motion duration scale, which already collapses to a single frame when the user turns
 * animations off - verified on device with all three scales at 0.
 */
internal object Motion {

    /** Exit spring for overlays and pages: no overshoot, settles in roughly 200 ms. */
    val exitSpring = spring<Float>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = 900f
    )

    /** Short fades for content swaps that carry no spatial meaning. */
    const val CONTENT_IN_MS = 180
    const val CONTENT_OUT_MS = 140
}

/**
 * Hosts a full-screen in-window overlay and closes it with the shared spring.
 *
 * <p>The content stays composed while it leaves, so the exit is a movement rather than a
 * disappearance. Two things are also true during that window, and both matter:
 *
 * <ul>
 *   <li>Input is swallowed. A tap that was aimed at the panel must not fall through to the page
 *       behind it, which is exactly what happened when the panel disappeared first.
 *   <li>A panel that is opened again inside the exit window gets a FRESH composition. Its draft
 *       state lives in `remember`, and handing the old instance back is how "close the editor, open
 *       a new one" came up with the previous curve still in it.
 * </ul>
 *
 * <p>Do not wrap a Dialog with this: a Dialog draws in its own window, so the alpha, offset and
 * input handling below apply to an empty box in the main window while the dialog simply stays up
 * longer and then still cuts. Dialogs keep their own platform animation.
 */
@Composable
internal fun MotionOverlay(
    visible: Boolean,
    modifier: Modifier = Modifier.fillMaxSize(),
    onExited: () -> Unit = {},
    content: @Composable () -> Unit
) {
    var mounted by remember { mutableStateOf(visible) }
    var exiting by remember { mutableStateOf(false) }
    var generation by remember { mutableIntStateOf(0) }
    val progress = remember { Animatable(if (visible) 1f else 0f) }

    LaunchedEffect(visible) {
        if (visible) {
            val reopening = mounted
            mounted = true
            exiting = false
            progress.snapTo(1f)
            if (reopening) generation++
        } else if (mounted) {
            exiting = true
            progress.animateTo(0f, Motion.exitSpring)
            exiting = false
            mounted = false
            onExited()
        }
    }

    if (!mounted) return

    val density = LocalDensity.current
    Box(
        modifier
            .graphicsLayer {
                // Read inside the layer so the exit only redraws, it does not recompose.
                val p = progress.value
                val gone = 1f - p
                alpha = p
                translationY = with(density) { (26.dp * gone).toPx() }
                val scale = 1f - 0.03f * gone
                scaleX = scale
                scaleY = scale
            }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (exiting) event.changes.forEach { it.consume() }
                    }
                }
            }
    ) {
        key(generation) { content() }
    }
}

/**
 * Keeps the last non-null value so a panel can still draw itself while it leaves.
 *
 * <p>A panel mounted with `item?.let { … }` renders nothing the moment the item becomes null, so
 * wrapping it in [MotionOverlay] alone would still cut: there would be an empty shell animating out.
 * This holds the previous item for the duration of the exit.
 */
private class MotionHolder<T>(var value: T?)

@Composable
internal fun <T : Any> rememberLastNonNull(value: T?): T? {
    val holder = remember { MotionHolder(value) }
    if (value != null) holder.value = value
    return holder.value
}

/**
 * A content swap with no spatial meaning: loading to content, content to empty, and back.
 *
 * <p>These used to replace each other in one frame, which reads as a flash when the two states have
 * different heights. Size is not clipped so the surrounding page settles instead of jumping.
 */
@Composable
internal fun <T> AuroraContentSwap(
    target: T,
    modifier: Modifier = Modifier,
    content: @Composable (T) -> Unit
) {
    AnimatedContent(
        targetState = target,
        modifier = modifier,
        transitionSpec = {
            fadeIn(tween(Motion.CONTENT_IN_MS)) togetherWith
                fadeOut(tween(Motion.CONTENT_OUT_MS)) using
                // Clipped: without it the outgoing state keeps drawing at its old height while the
                // incoming one measures shorter, and the overflow lands on top of the next group.
                SizeTransform(clip = true)
        },
        label = "content"
    ) { value ->
        // AnimatedContent lays its content out in a Box, so a branch that emits several children
        // (a list of cards, for instance) would stack them all at the same place. The Column makes
        // the swap transparent to its callers: they can emit as many siblings as they like.
        Column(Modifier.fillMaxWidth()) { content(value) }
    }
}