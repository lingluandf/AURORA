package com.aurora.lsp

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

/**
 * State for the community page: the feed, my published curves, my likes.
 *
 * <p>Browsing works signed out; everything that creates something needs the account in [auth].
 * The page is not the gatekeeper, though - every write carries a token and the server refuses
 * without one, so a stale screen cannot publish on its own.
 */
class CommunityState(val auth: AuthState) {

    enum class FeedStatus { Idle, Loading, Ready, Empty, Offline }

    /** Whether the service separates the two outputs; see [OutputPartition.derive]. */
    internal var outputSupport by mutableStateOf(OutputPartition.Support.Unknown)
        private set

    /**
     * One section of the page: its own list, page state and cursor.
     *
     * <p>The two sections are separate feeds rather than one list filtered in the UI: the server
     * pages them independently, so a long speaker feed cannot starve the Bluetooth one of its own
     * cursor.
     */
    class Section internal constructor(val output: String) {
        var items by mutableStateOf<List<Community.Item>>(emptyList())
            private set
        var status by mutableStateOf(FeedStatus.Idle)
            private set
        var nextCursor by mutableStateOf<Int?>(null)
            private set
        var loadingMore by mutableStateOf(false)
            private set

        /** Bumped by every request; a reply that lost the race is dropped instead of applied. */
        private var generation = 0

        internal fun beginRequest(): Int {
            generation += 1
            return generation
        }

        internal fun isCurrent(token: Int): Boolean = generation == token

        internal fun setStatus(value: FeedStatus) { status = value }

        internal fun replace(list: List<Community.Item>, cursor: Int?) {
            items = list
            nextCursor = cursor
            status = if (list.isEmpty()) FeedStatus.Empty else FeedStatus.Ready
        }

        internal fun append(more: List<Community.Item>, cursor: Int?) {
            val known = items.map { it.id }.toHashSet()
            items = items + more.filter { it.id !in known }
            nextCursor = cursor
        }

        internal fun setLoadingMore(value: Boolean) { loadingMore = value }

        internal fun patch(transform: (Community.Item) -> Community.Item) {
            items = items.map(transform)
        }

        internal fun drop(id: Int) {
            items = items.filterNot { it.id == id }
        }

        /** Back to "never loaded", so the next visit fetches again. */
        internal fun reset() {
            generation += 1
            loadingMore = false
            items = emptyList()
            nextCursor = null
            status = FeedStatus.Idle
        }
    }

    val speaker = Section("speaker")
    val bluetooth = Section("bt")

    /** Refreshes both sections; the account-gated call sites only care that the lists are current. */
    suspend fun refreshFeed() {
        // Cleared once for the pair: doing it per section let the second refresh wipe the first
        // section's refusal, so a 401 on one list was never shown.
        error = null
        // Both answers are needed to tell a real partition from a service that ignores the query,
        // so they are read as a pair and judged together. They do not depend on each other, and
        // running them one after the other made the Bluetooth section wait out the speaker
        // request's whole timeout on a bad network.
        val accountToken = token
        val (speakerFeed, bluetoothFeed) = coroutineScope {
            val speakerCall = async { refresh(speaker) }
            val bluetoothCall = async { refresh(bluetooth) }
            speakerCall.await() to bluetoothCall.await()
        }
        if (token == accountToken) deriveOutputSupport(speakerFeed, bluetoothFeed)
    }

    /**
     * Decides what the two first pages prove about the service.
     *
     * <p>Evidence only, per the published contract: an item carries `output` when the service knows
     * about outputs, and a filtered query cannot return a record of the other output. So a
     * Bluetooth answer containing anything but an explicit `bt` record, or the two answers holding
     * the same records, both mean the filter was ignored. Two empty answers prove nothing and stay
     * [OutputSupport.Unknown]. A successful status, an empty array or matching ids are never taken
     * as proof of support on their own.
     */
    private fun deriveOutputSupport(speakerFeed: Community.Feed?, bluetoothFeed: Community.Feed?) {
        if (speakerFeed == null || bluetoothFeed == null) return
        outputSupport = OutputPartition.derive(
            speakerIds = speakerFeed.items.map { it.id }.toSet(),
            bluetoothSections = bluetoothFeed.items.map { it.output },
            bluetoothIds = bluetoothFeed.items.map { it.id }.toSet(),
            hasTypedOutput = speakerFeed.hasTypedOutput || bluetoothFeed.hasTypedOutput,
            partitionConfirmed = speakerFeed.outputPartition && bluetoothFeed.outputPartition
        )
    }

    /** Keeps a record only in the section it belongs to; records without an output are speaker. */
    private fun List<Community.Item>.forOutput(output: String): List<Community.Item> =
        OutputPartition.attribute(this, output) { it.output }

    private suspend fun refresh(section: Section): Community.Feed? {
        if (section.status == FeedStatus.Loading) return null
        section.setStatus(FeedStatus.Loading)
        section.setLoadingMore(false)
        val token = section.beginRequest()
        try {
            return when (val result = Community.feed(token = this.token, output = section.output)) {
                is Community.Result.Ok -> {
                    if (!section.isCurrent(token)) return null
                    section.replace(
                        result.value.items.forOutput(section.output),
                        result.value.nextCursor
                    )
                    result.value
                }
                is Community.Result.Denied -> {
                    if (section.isCurrent(token)) {
                        section.setStatus(
                            if (section.items.isEmpty()) FeedStatus.Offline else FeedStatus.Ready
                        )
                    }
                    error = "服务器拒绝了请求（" + result.code + "），稍后再试。"
                    null
                }
                is Community.Result.Failed -> {
                    if (section.isCurrent(token)) {
                        section.setStatus(
                            if (section.items.isEmpty()) FeedStatus.Offline else FeedStatus.Ready
                        )
                    }
                    error = null
                    null
                }
            }
        } finally {
            // Swiping away cancels this coroutine. Without the reset the section stays on Loading
            // forever: the guard above then blocks every retry and only a force stop recovers.
            if (section.isCurrent(token) && section.status == FeedStatus.Loading) {
                section.setStatus(if (section.items.isEmpty()) FeedStatus.Offline else FeedStatus.Ready)
            }
        }
    }

    suspend fun loadMore(section: Section) {
        val cursor = section.nextCursor ?: return
        if (section.loadingMore || section.status == FeedStatus.Loading) return
        section.setLoadingMore(true)
        val token = section.beginRequest()
        try {
            // The cursor is the one this section received last: the two partitions never share a
            // page boundary even though the column is a single id watermark.
            when (val result = Community.feed(this.token, cursor, section.output)) {
                is Community.Result.Ok -> if (section.isCurrent(token)) {
                    section.append(
                        result.value.items.forOutput(section.output),
                        result.value.nextCursor
                    )
                }
                else -> Unit
            }
        } finally {
            if (section.isCurrent(token)) section.setLoadingMore(false)
        }
    }

    var myPosts by mutableStateOf<List<Community.Item>>(emptyList())
        private set
    var myPostsStatus by mutableStateOf(FeedStatus.Idle)
        private set

    var myLikes by mutableStateOf<List<Community.Item>>(emptyList())
        private set
    var likesStatus by mutableStateOf(FeedStatus.Idle)
        private set

    var error by mutableStateOf<String?>(null)
        private set

    val token: String? get() = auth.token

    suspend fun refreshMine() {
        val current = token ?: run {
            myPosts = emptyList()
            myPostsStatus = FeedStatus.Idle
            return
        }
        myPostsStatus = FeedStatus.Loading
        when (val result = Community.mine(current)) {
            is Community.Result.Ok -> {
                myPosts = result.value.items
                myPostsStatus = if (result.value.items.isEmpty()) FeedStatus.Empty else FeedStatus.Ready
            }
            is Community.Result.Denied -> myPostsStatus = if (myPosts.isEmpty()) FeedStatus.Offline else FeedStatus.Ready
            is Community.Result.Failed -> myPostsStatus = if (myPosts.isEmpty()) FeedStatus.Offline else FeedStatus.Ready
        }
    }

    suspend fun refreshLikes() {
        val current = token ?: run {
            myLikes = emptyList()
            likesStatus = FeedStatus.Idle
            return
        }
        likesStatus = FeedStatus.Loading
        when (val result = Community.likes(current)) {
            is Community.Result.Ok -> {
                myLikes = result.value.items
                likesStatus = if (result.value.items.isEmpty()) FeedStatus.Empty else FeedStatus.Ready
            }
            is Community.Result.Denied -> likesStatus = FeedStatus.Ready
            is Community.Result.Failed -> likesStatus = FeedStatus.Offline
        }
    }

    suspend fun toggleLike(item: Community.Item): Boolean {
        val current = token ?: return false
        val target = !item.liked
        // Only the network call goes to IO: patching the three lists on an IO thread used to
        // let two taps race on the same snapshot, so one of them was silently lost.
        val result = withContext(Dispatchers.IO) { Community.like(item.id, current, target) }
        if (result !is Community.Result.Ok) return false
        val transform: (Community.Item) -> Community.Item = { row ->
            if (row.id == item.id) {
                row.copy(liked = target, likes = (row.likes + if (target) 1 else -1).coerceAtLeast(0))
            } else row
        }
        speaker.patch(transform)
        bluetooth.patch(transform)
        myPosts = myPosts.map(transform)
        myLikes = if (target) myLikes.map(transform) else myLikes.filterNot { it.id == item.id }
        return true
    }

    suspend fun publish(
        name: String,
        curve: FloatArray,
        model: String,
        deviceLabel: String,
        bandHz: String,
        preset: String = "",
        strength: Int = 100,
        output: String = "speaker"
    ): Community.Result<Int> {
        error = null
        val current = token ?: return Community.Result.Denied(401, "unauthorized")
        if (output == OutputPartition.BT && outputSupport != OutputPartition.Support.Supported) {
            return Community.Result.Denied(409, "outputUnsupported", "社区服务暂时不支持发布蓝牙曲线。")
        }
        val result = Community.publish(
            token = current,
            name = name,
            curve = curve,
            model = model,
            deviceLabel = deviceLabel,
            bandHz = bandHz,
            preset = preset,
            strength = strength,
            output = output
        )
        when (result) {
            is Community.Result.Ok -> {
                refreshFeed()
                refreshMine()
            }
            is Community.Result.Denied -> error = result.message ?: "服务器拒绝了这次发布（" + result.code + "）。"
            is Community.Result.Failed -> error = "连不上社区服务器，等网络正常再试。"
        }
        return result
    }

    /** Deletes one of my published curves. The server enforces ownership; this is the happy path. */
    suspend fun deletePost(item: Community.Item): Boolean {
        val current = token ?: return false
        return when (val result = Community.deletePreset(current, item.id)) {
            is Community.Result.Ok -> {
                speaker.drop(item.id)
                bluetooth.drop(item.id)
                myPosts = myPosts.filterNot { it.id == item.id }
                myLikes = myLikes.filterNot { it.id == item.id }
                if (myPosts.isEmpty()) myPostsStatus = FeedStatus.Empty
                error = null
                true
            }
            is Community.Result.Denied -> {
                error = result.message ?: "删除失败（" + result.code + "）。"
                false
            }
            is Community.Result.Failed -> {
                error = "连不上社区服务器，删除没完成。"
                false
            }
        }
    }

    suspend fun addComment(presetId: Int, body: String): Community.Result<Unit> {
        val current = token ?: return Community.Result.Denied(401, "unauthorized")
        return when (val result = Community.comment(presetId, current, body)) {
            is Community.Result.Ok -> {
                val bump: (Community.Item) -> Community.Item = { row ->
                    if (row.id == presetId) row.copy(comments = row.comments + 1) else row
                }
                speaker.patch(bump)
                bluetooth.patch(bump)
                result
            }
            is Community.Result.Denied -> {
                error = result.message ?: "评论没发出去（" + result.code + "）。"
                result
            }
            is Community.Result.Failed -> {
                error = "连不上社区服务器，评论没发出去。"
                result
            }
        }
    }

    /** Deletes one comment. Allowed for its author and for admins; the server decides. */
    suspend fun deleteComment(comment: Community.Comment): Boolean {
        val current = token ?: return false
        return when (val result = Community.deleteComment(current, comment.id)) {
            is Community.Result.Ok -> true
            is Community.Result.Denied -> {
                error = result.message ?: "删除失败（" + result.code + "）。"
                false
            }
            is Community.Result.Failed -> {
                error = "连不上社区服务器，删除没完成。"
                false
            }
        }
    }

    // ---- 管理 ----

    var adminUsers by mutableStateOf<List<Community.AdminUser>>(emptyList())
        private set
    var adminUsersStatus by mutableStateOf(FeedStatus.Idle)
        private set
    var adminPresets by mutableStateOf<List<Community.Item>>(emptyList())
        private set
    var adminPresetsStatus by mutableStateOf(FeedStatus.Idle)
        private set

    suspend fun refreshAdminUsers(query: String = "") {
        val current = token ?: return
        adminUsersStatus = FeedStatus.Loading
        when (val result = Community.adminUsers(current, query)) {
            is Community.Result.Ok -> {
                adminUsers = result.value
                adminUsersStatus = if (result.value.isEmpty()) FeedStatus.Empty else FeedStatus.Ready
            }
            is Community.Result.Denied -> adminUsersStatus = FeedStatus.Offline
            is Community.Result.Failed -> adminUsersStatus = FeedStatus.Offline
        }
    }

    suspend fun refreshAdminPresets() {
        val current = token ?: return
        adminPresetsStatus = FeedStatus.Loading
        when (val result = Community.adminPresets(current)) {
            is Community.Result.Ok -> {
                adminPresets = result.value
                adminPresetsStatus = if (result.value.isEmpty()) FeedStatus.Empty else FeedStatus.Ready
            }
            is Community.Result.Denied -> adminPresetsStatus = FeedStatus.Offline
            is Community.Result.Failed -> adminPresetsStatus = FeedStatus.Offline
        }
    }

    suspend fun banUser(accountId: Int, reason: String): Boolean {
        val current = token ?: return false
        return when (val result = Community.ban(current, accountId, reason)) {
            is Community.Result.Ok -> {
                error = null
                // 封禁只改变这个人的状态与 feed 可见性：两次请求就够，不必连刷三张列表。
                refreshAdminUsers()
                refreshFeed()
                true
            }
            is Community.Result.Denied -> {
                error = result.message ?: "封禁失败（" + result.code + "）。"
                false
            }
            is Community.Result.Failed -> {
                error = "连不上社区服务器，封禁没完成。"
                false
            }
        }
    }

    suspend fun unbanUser(accountId: Int): Boolean {
        val current = token ?: return false
        return when (val result = Community.unban(current, accountId)) {
            is Community.Result.Ok -> {
                error = null
                refreshAdminUsers()
                refreshFeed()
                true
            }
            is Community.Result.Denied -> {
                error = result.message ?: "解封失败（" + result.code + "）。"
                false
            }
            is Community.Result.Failed -> {
                error = "连不上社区服务器，解封没完成。"
                false
            }
        }
    }

    suspend fun setRole(accountId: Int, role: String): Boolean {
        val current = token ?: return false
        return when (val result = Community.setRole(current, accountId, role)) {
            is Community.Result.Ok -> {
                error = null
                refreshAdminUsers()
                true
            }
            is Community.Result.Denied -> {
                error = result.message ?: "改角色失败（" + result.code + "）。"
                false
            }
            is Community.Result.Failed -> {
                error = "连不上社区服务器，角色没改。"
                false
            }
        }
    }

    /** After signing in or out: whatever the feed said about ownership is no longer true. */
    fun resetForAuthChange() {
        speaker.reset()
        bluetooth.reset()
        // The two lists were read under the old identity, so the evidence behind the partition
        // verdict is gone with them. Back to "not proven" until a refresh reads both again.
        outputSupport = OutputPartition.Support.Unknown
        myPosts = emptyList()
        myPostsStatus = FeedStatus.Idle
        myLikes = emptyList()
        likesStatus = FeedStatus.Idle
        error = null
    }

    fun clearError() {
        error = null
    }
}
