package com.xmusic.feature.player

import androidx.compose.runtime.Immutable
import com.xmusic.core.model.CommentItem
import com.xmusic.core.model.CommentSort
import com.xmusic.core.model.Track

/**
 * 评论列表预展平渲染行，避免在 LazyColumn item 内深层递归 Composable。
 */
@Immutable
sealed interface CommentDisplayRow {
    val rowKey: String
    val contentType: Int

    @Immutable
    data class RootRow(
        override val rowKey: String,
        val item: CommentItem,
        val hasReplies: Boolean
    ) : CommentDisplayRow {
        override val contentType: Int = 0
    }

    @Immutable
    data class ReplyFloorRow(
        override val rowKey: String,
        val rootId: String,
        val item: CommentItem,
        val isOp: Boolean,
        val isFirstInRoot: Boolean,
        val isLastInRoot: Boolean
    ) : CommentDisplayRow {
        override val contentType: Int = 1
    }

    @Immutable
    data class ReplyToggleRow(
        override val rowKey: String,
        val rootId: String,
        val hiddenCount: Int,
        val isExpanded: Boolean,
        val isLoading: Boolean = false,
        val errorMessage: String? = null,
        val canLoadMoreRemote: Boolean = false,
        val hasVisibleFloors: Boolean = true
    ) : CommentDisplayRow {
        override val contentType: Int = 2
    }
}

@Immutable
data class CommentTabUiState(
    val loaded: Boolean = false,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val errorMessage: String? = null,
    val totalCount: Int? = null,
    val nextCursor: String? = null,
    val hasMore: Boolean = false,
    val rawItems: List<CommentItem> = emptyList(),
    val displayRows: List<CommentDisplayRow> = emptyList()
)

@Immutable
data class CommentSheetUiState(
    val isOpen: Boolean = false,
    val lockedTrack: Track? = null,
    val currentPlayingTrack: Track? = null,
    val activeSort: CommentSort = CommentSort.HOT,
    val isSupported: Boolean = true,
    val hotTab: CommentTabUiState = CommentTabUiState(),
    val newTab: CommentTabUiState = CommentTabUiState()
) {
    val currentTab: CommentTabUiState
        get() = if (activeSort == CommentSort.HOT) hotTab else newTab

    val hasTrackChanged: Boolean
        get() {
            val locked = lockedTrack ?: return false
            val playing = currentPlayingTrack ?: return false
            return locked.platform != playing.platform || locked.id != playing.id
        }
}
