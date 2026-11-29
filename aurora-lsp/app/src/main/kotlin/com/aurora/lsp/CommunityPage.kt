package com.aurora.lsp

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.UploadCloud
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Room under the title for the floating output switch: 56dp control + 12dp clearance. */
private val SwitcherClearance = 68.dp

/**
 * The community page, split by output: 扬声器 EQ and 蓝牙 EQ.
 *
 * <p>The two sections are two pages of an inner pager whose only driver is the floating switch
 * above them - the pager itself does not take horizontal drags, because those belong to the
 * four-tab pager this page already sits in. Each section pages its own feed from the server, so a
 * long speaker list cannot push the Bluetooth one off its own cursor.
 *
 * <p>Browsing is open to anyone; the moment a tap would create something - publishing, liking,
 * commenting - the page asks for an account first.
 */
@Composable
internal fun CommunityPage(
    state: AuroraState,
    community: CommunityState,
    dark: Boolean,
    scope: CoroutineScope,
    active: Boolean,
    onOpenShare: (String) -> Unit,
    onOpenDetail: (Community.Item) -> Unit,
    onOpenLogin: () -> Unit,
    onOpenAccount: () -> Unit,
    onOpenMyPosts: () -> Unit,
    onStatusClick: () -> Unit
) {
    val colors = MiuixTheme.colorScheme
    val muted = colors.onSurfaceVariantSummary
    val signedIn = community.auth.loggedIn
    val sections = rememberPagerState(pageCount = { 2 })
    val listBackdrop = rememberLayerBackdrop()

    // All four tabs are composed at startup, so fetching here on `Unit` would hit the network on
    // every launch even when nobody opens this tab. Load the first time the tab is actually shown.
    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
        if (community.speaker.status == CommunityState.FeedStatus.Idle ||
            community.bluetooth.status == CommunityState.FeedStatus.Idle ||
            community.bluetooth.status == CommunityState.FeedStatus.Offline
        ) {
            community.refreshFeed()
        }
        if (signedIn) community.auth.refresh()
    }

    Box(Modifier.fillMaxSize()) {
        HorizontalPager(
            state = sections,
            // A second swipeable pager would steal the outer four-tab drags. The switch above is the
            // way between the two sections.
            userScrollEnabled = false,
            modifier = Modifier
                .fillMaxSize()
                .layerBackdrop(listBackdrop)
                .background(colors.surface)
        ) { page ->
            val section = if (page == 0) community.speaker else community.bluetooth
            AuroraPage(
                title = "社区",
                underTitle = { StatusStrip(state, onStatusClick) },
                topInset = SwitcherClearance
            ) {
                ShareGroup(
                    community = community,
                    signedIn = signedIn,
                    muted = muted,
                    onOpenShare = { onOpenShare(section.output) },
                    onOpenLogin = onOpenLogin,
                    onOpenAccount = onOpenAccount,
                    onOpenMyPosts = onOpenMyPosts
                )

                SectionFeed(
                    section = section,
                    title = if (page == 0) "大家的声音" else "蓝牙曲线",
                    muted = muted,
                    scope = scope,
                    community = community,
                    onOpenDetail = onOpenDetail,
                    onOpenShare = { onOpenShare(section.output) },
                    onOpenLogin = onOpenLogin
                )

                community.error?.let { message ->
                    AuroraGroup {
                        PaddedBlock {
                            Text(message, fontSize = 12.sp, lineHeight = 18.sp, color = colors.error)
                        }
                    }
                }
            }
        }

        OutputEqSwitcher(
            backdrop = listBackdrop,
            selectedIndex = sections.currentPage,
            onSelect = { scope.launch { sections.animateScrollToPage(it) } },
            progress = { sections.currentPage + sections.currentPageOffsetFraction },
            modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 12.dp)
        )
    }
}

/** Publish entry and account line. Identical on both sections except for where publishing lands. */
@Composable
private fun ShareGroup(
    community: CommunityState,
    signedIn: Boolean,
    muted: androidx.compose.ui.graphics.Color,
    onOpenShare: () -> Unit,
    onOpenLogin: () -> Unit,
    onOpenAccount: () -> Unit,
    onOpenMyPosts: () -> Unit
) {
    AuroraGroup("分享") {
        AuroraRow(
            title = if (signedIn) "分享我的曲线" else "登录后发布曲线",
            leading = {
                Icon(MiuixIcons.UploadCloud, null, tint = muted)
            },
            trailing = { ValueText(if (signedIn) "发布" else "登录", accent = true) },
            // Both states arrive at the same entry: the caller decides whether the form opens
            // now or after the sign-in, so the publish intent survives the login.
            onClick = onOpenShare
        )
        RowDivider()
        AuroraRow(
            title = if (signedIn) community.auth.nickname.ifBlank { "账号" } else "邮箱登录",
            leading = {
                if (signedIn) {
                    AvatarBadge(community.auth.avatar, 26.dp)
                } else {
                    AvatarBadge("eq", 26.dp)
                }
            },
            trailing = { ValueText(if (signedIn) "账号" else "") },
            mutedTitle = true,
            onClick = if (signedIn) onOpenAccount else onOpenLogin
        )
        if (signedIn) {
            RowDivider()
            AuroraRow(
                title = "我的发布",
                trailing = { ValueText("管理") },
                mutedTitle = true,
                onClick = onOpenMyPosts
            )
        }
    }
}

/** One section's list, with its own loading, empty and offline states. */
@Composable
private fun SectionFeed(
    section: CommunityState.Section,
    title: String,
    muted: androidx.compose.ui.graphics.Color,
    scope: CoroutineScope,
    community: CommunityState,
    onOpenDetail: (Community.Item) -> Unit,
    onOpenShare: () -> Unit,
    onOpenLogin: () -> Unit
) {
    val colors = MiuixTheme.colorScheme
    val signedIn = community.auth.loggedIn
    AuroraGroup(title) {
        // A section that the service does not separate must say so. Showing the ordinary empty
        // state here would claim "nobody shared a Bluetooth curve yet" when the truth is that the
        // answer would be speaker records whatever is asked for.
        val unpartitioned = section.output == "bt" &&
            community.outputSupport == OutputPartition.Support.Unsupported
        // One key decides both what the swap animates between and which branch renders, so
        // the outgoing slot can never draw a different branch than the incoming one.
        val statusKey = when {
            unpartitioned -> "unsupported"
            section.status == CommunityState.FeedStatus.Loading ||
                section.status == CommunityState.FeedStatus.Idle -> "loading"
            section.status == CommunityState.FeedStatus.Offline -> "offline"
            section.status == CommunityState.FeedStatus.Empty -> "empty"
            else -> "list"
        }
        AuroraContentSwap(target = statusKey) { swapKey ->
        when (swapKey) {
            "unsupported" -> {
                PaddedBlock {
                    Column {
                        Text(
                            "这个社区服务还不支持蓝牙专区。",
                            fontSize = 13.sp,
                            color = colors.onSurface
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "现在只会拿回扬声器的记录，所以先空着，不把扬声器曲线当蓝牙曲线。",
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            color = muted
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "重试",
                            fontSize = 13.sp,
                            color = colors.primary,
                            modifier = Modifier
                                .clickable { scope.launch { community.refreshFeed() } }
                                .padding(vertical = 4.dp)
                        )
                    }
                }
            }
            // Idle renders as loading too: the two sections are fetched in order, so the second one is
// still untouched when the user taps over to it. Showing an empty card there reads as broken.
            "loading" -> {
                PaddedBlock {
                    Text("正在加载…", fontSize = 12.sp, color = muted)
                }
            }
            "offline" -> {
                PaddedBlock {
                    Column {
                        Text("连不上社区服务器。", fontSize = 13.sp, color = colors.onSurface)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "检查网络再试。调音不受影响。",
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            color = muted
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "重试",
                            fontSize = 13.sp,
                            color = colors.primary,
                            modifier = Modifier
                                .clickable { scope.launch { community.refreshFeed() } }
                                .padding(vertical = 4.dp)
                        )
                    }
                }
            }
            "empty" -> {
                PaddedBlock {
                    Column {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            if (section.output == "bt") "还没有人分享蓝牙曲线。" else "还没有人分享曲线。",
                            fontSize = 13.sp,
                            color = colors.onSurface
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            if (signedIn) "发布第一条" else "登录后发布第一条",
                            fontSize = 15.sp,
                            fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
                            color = colors.primary,
                            modifier = Modifier
                                .clickable { onOpenShare() }
                                .padding(vertical = 8.dp)
                        )
                    }
                }
            }
            else -> {
                section.items.forEachIndexed { index, item ->
                    if (index > 0) RowDivider(startInset = Space.card)
                    CommunityCard(
                        item = item,
                        onOpen = { onOpenDetail(item) },
                        onLike = {
                            if (signedIn) {
                                scope.launch { community.toggleLike(item) }
                            } else {
                                onOpenLogin()
                            }
                        }
                    )
                }
                if (section.nextCursor != null) {
                    RowDivider()
                    AuroraRow(
                        title = if (section.loadingMore) "正在加载…" else "加载更多",
                        onClick = { scope.launch { community.loadMore(section) } }
                    )
                }
            }
        }
        }
    }
}
