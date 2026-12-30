package com.xmusic.core.designsystem.theme

import com.xmusic.core.model.MissingSkinHint
import com.xmusic.core.model.SkinIndexEntry
import com.xmusic.core.model.SkinInstallState
import kotlinx.coroutines.flow.StateFlow

/**
 * 皮肤管理仓库抽象接口（由 `composeApp` 提供平台实现，供 `feature:settings` 消费）。
 */
interface SkinRepository {
    val entries: StateFlow<List<SkinIndexEntry>>
    val installStates: StateFlow<Map<String, SkinInstallState>>
    val activeSkin: StateFlow<FestivalSkin?>
    val localPreviewUris: StateFlow<Map<String, String>>
    val missingSkinHint: StateFlow<MissingSkinHint?>
    val isOffline: StateFlow<Boolean>

    suspend fun refreshIndex(force: Boolean = false)
    suspend fun syncDesiredSkin(skinId: String)
    suspend fun selectSkin(id: String)
    suspend fun downloadSkin(id: String)
    suspend fun cancelDownload(id: String)
    suspend fun updateSkin(id: String)
    suspend fun deleteSkin(id: String)
    fun dismissMissingSkinHint()
}
