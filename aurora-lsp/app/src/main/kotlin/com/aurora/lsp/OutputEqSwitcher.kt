package com.aurora.lsp

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import kotlin.math.abs

/**
 * 社区页顶的输出切换：「扬声器 EQ」/「蓝牙 EQ」。
 *
 * 薄适配层，不自己画玻璃、不自己接手势：模糊、折射、按压 swell、拖动吸附、点选去重全部来自
 * [FloatingBottomBar]，和底部四格 Dock 是同一份实现。这里只做三件事——传两项、把高度调成适合
 * 页顶的尺寸、让两个标签跟着选中块的连续位置动。
 *
 * ## 标签的连续动效
 *
 * - **位移**：[FloatingBottomBar] 通过 [LocalFloatingBottomBarProgress] 暴露选中块当前落点，
 *   两个标签各自朝它「倾」一点（最多 8dp），静止时归零。所以滑动/拨动过程中文字真的在动，
 *   松开又稳稳回到原来的位置，不会让字错开格子。
 * - **颜色**：交给共享实现。可见层画 `onSurface`，选中块是一层采样窗口，采到的是内部那份
 *   accent 文字的副本，所以粉色只出现在块覆盖到的地方，块移到哪就跟到哪——和底部四格 Dock
 *   完全同一条路径。这里不再自己叠 accent 文字：那会让颜色在原地渐显而不是跟着走，并且把
 *   被采样的那一层也染成半透明，块里出现重影。
 *
 * 位移写在 `graphicsLayer` 里，逐帧只改 transform，不触发重组、不重新排版文字。
 *
 * ## 和 Dock 的两处差别
 *
 * - **高度**：[SwitcherHeight] 是 56dp（Dock 64dp），为此 [FloatingBottomBar] 有 `height` 参数，
 *   内高和按压放大量都从它推出来；Dock 不传，默认 64dp，行为不变。
 * - **宽度**：每格左右各 20dp 内边距，格子宽度取「最宽标签 + 40dp」，两项均分。默认字号下整条
 *   约 200dp × 56dp，两侧仍露出列表——它不是横贯屏幕的色带。文字 13sp，比 Dock 的 11sp 大一档。
 *
 * ## 采样契约（防递归）
 *
 * 本控件只把调用者的 [backdrop] 转交给 [FloatingBottomBar]，自己从不注册采样层，所以悬浮层
 * 永远采不到自己。前提是把列表和它摆成「列表进层、它在层外」。
 *
 * ## 接入（最小改动，列表层 + 悬浮层）
 *
 * ```
 * val sections = rememberPagerState(pageCount = { 2 })
 * val listBackdrop = rememberLayerBackdrop()
 *
 * Box(Modifier.fillMaxSize()) {
 *     HorizontalPager(
 *         state = sections,
 *         // 不再叠一层可横滑的 pager：否则社区页会吃掉外层四个 Tab 的横滑手势。
 *         userScrollEnabled = false,
 *         modifier = Modifier.fillMaxSize().layerBackdrop(listBackdrop)
 *     ) { page ->
 *         AuroraPage(
 *             title = "社区",
 *             underTitle = { StatusStrip(state, onStatusClick) },
 *             topInset = 56.dp + 12.dp   // 给悬浮长圆让位，见下
 *         ) { if (page == 0) SpeakerSection() else BluetoothSection() }
 *     }
 *
 *     OutputEqSwitcher(
 *         backdrop = listBackdrop,
 *         selectedIndex = sections.currentPage,
 *         onSelect = { scope.launch { sections.animateScrollToPage(it) } },
 *         progress = { sections.currentPage + sections.currentPageOffsetFraction },
 *         modifier = Modifier.align(Alignment.TopCenter).padding(top = 12.dp)
 *     )
 * }
 * ```
 *
 * 配套两点：`AuroraPage` 需要一个 `topInset: Dp = 0.dp` 参数并加进 `contentPadding.top`（默认 0，
 * 其它页一个像素都不变）；位置与四周留白由调用者决定，本控件不写任何 align / padding。
 *
 * @param backdrop 列表层注册的采样源，只包含列表内容。
 * @param selectedIndex 当前板块，应与 [progress] 一致。
 * @param onSelect 板块真的变了才回调，一次手势只调一次。
 * @param labels 板块名，至少两个。
 * @param progress 连续的板块位置（0..labels.size-1）；不传则由控件自己滑动。
 */
@Composable
internal fun OutputEqSwitcher(
    backdrop: Backdrop,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    labels: List<String> = OutputEqLabels,
    progress: (() -> Float)? = null
) {
    require(labels.size >= 2) { "OutputEqSwitcher needs at least two labels" }

    val lastIndex = labels.lastIndex
    // The bar sizes itself from its content, but the content is a weighted row: the intrinsic pass
    // measures the slot, not the word, and the labels came out clipped to a couple of glyphs. Width
    // is measured here instead - widest label plus its padding, for as many slots as there are.
    val measurer = rememberTextMeasurer()
    val labelStyle = TextStyle(fontFamily = MiSans,fontSize = LabelSize)
    val widestPx = labels.maxOf { label ->
        measurer.measure(label, labelStyle, softWrap = false, maxLines = 1).size.width
    }
    val barWidth = with(LocalDensity.current) {
        (widestPx.toDp() + SlotSidePadding * 2) * labels.size + BarSideInset * 2
    }
    // The bar's live position in slot units, refreshed per frame; read it inside graphicsLayer only,
    // so neither the translation nor the crossfade costs a recomposition.
    val blockProgress = LocalFloatingBottomBarProgress.current

    FloatingBottomBar(
        modifier = modifier.width(barWidth),
        selectedIndex = selectedIndex,
        onSelected = onSelect,
        backdrop = backdrop,
        tabsCount = labels.size,
        height = SwitcherHeight,
        progressOverride = progress,
        // This is the one place the shared bar sits inside a horizontally paging parent. Without
        // this, a drag that starts on the pill is also a drag on the four-tab pager behind it, and
        // the page changes under the finger. Claiming it scopes that to the pill: the same finger
        // that came down outside it still pages, as before.
        dragConsumption = true
    ) { activateTab ->
        labels.forEachIndexed { index, label ->
            FloatingBottomBarItem(
                selected = index == selectedIndex,
                onClick = { activateTab(index) },
                // Padding widens the slot: the bar is intrinsically sized, so this is what makes the
                // selected block and the tap area big enough for a word rather than an icon.
                modifier = Modifier.padding(horizontal = SlotSidePadding)
            ) {
                Box(
                    Modifier.graphicsLayer {
                        val t = blockProgress().coerceIn(0f, lastIndex.toFloat())
                        translationX = lean(t, index) * LeanDp.toPx()
                    }
                ) {
                    LabelText(label)
                }
            }
        }
    }
}

@Composable
private fun LabelText(text: String) {
    Text(
        text = text,
        fontSize = LabelSize,
        lineHeight = LabelLineHeight,
        maxLines = 1,
        softWrap = false
    )
}

/** 1 when the block sits on this label, 0 when it is a full slot away. */
private fun near(progress: Float, index: Int): Float =
    (1f - abs(progress - index)).coerceIn(0f, 1f)

/** Signed pull toward the block: zero at rest and at both ends of the travel, strongest halfway. */
private fun lean(progress: Float, index: Int): Float =
    (progress - index).coerceIn(-1f, 1f) * near(progress, index)

private val OutputEqLabels = listOf("扬声器 EQ", "蓝牙 EQ")

/** 56dp: the dock's 64dp reads too heavy at the top of a page; inner height 48dp keeps a 44dp target. */
private val SwitcherHeight = 56.dp

/** Slot = widest label + 40dp, so the two words sit in equal cells with room to tap. */
private val SlotSidePadding = 20.dp

/** The bar insets its content 4dp on each side; the width we ask for has to include it. */
private val BarSideInset = 4.dp

private val LabelSize = 13.sp
private val LabelLineHeight = 16.sp

/** 4 × this is the largest lean: 8dp at the midpoint between two labels. */
private val LeanDp = 32.dp