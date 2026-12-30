package com.xmusic.app

import com.xmusic.core.model.SkinIndexEntry
import com.xmusic.core.model.SkinInstallState
import com.xmusic.core.model.SkinPublishStatus
import com.xmusic.core.model.SkinReleaseSchedule
import com.xmusic.core.model.SkinSchemaConstants

internal const val SPRING_INVITE_ID = "spring-2027"

/** 仅以已发布且兼容的远程条目为准。倒计时结束本身不代表已上架。 */
internal fun canInviteSpring(
    entry: SkinIndexEntry?,
    installState: SkinInstallState?,
    activeId: String,
    seen: Boolean,
    nowMs: Long
): Boolean {
    if (seen || activeId != SkinSchemaConstants.BUILTIN_SKIN_ID ||
        entry?.id != SPRING_INVITE_ID || entry.status != SkinPublishStatus.AVAILABLE ||
        entry.downloadUrl.isNullOrBlank() || installState != SkinInstallState.RemoteAvailable
    ) return false
    if (entry.releaseAt.isNullOrBlank()) return true
    val release = SkinReleaseSchedule.parseIso8601EpochMs(entry.releaseAt) ?: return false
    return nowMs >= release
}
