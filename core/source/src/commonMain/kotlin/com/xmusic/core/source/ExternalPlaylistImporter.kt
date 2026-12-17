package com.xmusic.core.source

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.ImportedExternalPlaylist
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.Track
import com.xmusic.core.network.HttpRequestSpec
import com.xmusic.core.network.NetworkHttpClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull

private const val MAX_IMPORT_TRACKS = 500
private const val IMPORT_PAGE_SIZE = 100
private const val MAX_IMPORT_PAGES = 5
private const val SHORT_LINK_RESOLVE_TIMEOUT_MS = 8_000L

/**
 * 外部平台公开歌单导入编排器：
 * 1) 使用 [ExternalPlaylistLinkParser] 解析分享文案/URL/纯 ID；
 * 2) 若为短链，在公网安全白名单内解析目标 URL；
 * 3) 复用各平台 `getSongListDetail` 分页拉取曲目（硬上限 500 首防 OOM 与超时）。
 */
class ExternalPlaylistImporter(
    private val repository: MusicSourceRepository,
    private val httpClient: NetworkHttpClient? = null
) {

    suspend fun importFromInput(
        rawInput: String,
        manualPlatform: MusicPlatform? = null
    ): AppResult<ImportedExternalPlaylist> {
        val initial = ExternalPlaylistLinkParser.parse(rawInput, manualPlatform)
            ?: return AppResult.Failure(
                AppError.UnsupportedAction("未能识别有效的公开歌单链接或 ID，请检查后重试")
            )

        var resolvedPlatform = manualPlatform ?: initial.platform
        var resolvedListId = initial.listId

        val extractedUrl = initial.extractedUrl
        if (resolvedListId.isNullOrBlank() && initial.needsRedirectResolve && extractedUrl != null) {
            val resolvedFromShortLink = resolveShortLink(extractedUrl, resolvedPlatform)
            if (resolvedFromShortLink != null) {
                resolvedPlatform = resolvedPlatform ?: resolvedFromShortLink.platform
                resolvedListId = resolvedFromShortLink.listId
            }
        }

        val targetPlatform = resolvedPlatform
            ?: return AppResult.Failure(
                AppError.UnsupportedAction("检测到纯歌单 ID，请先选择对应的来源平台")
            )
        val targetListId = resolvedListId?.takeIf { it.isNotBlank() }
            ?: return AppResult.Failure(
                AppError.UnsupportedAction("无法从该链接中提取歌单 ID，请确认这是公开歌单链接")
            )

        val collectedTracks = mutableListOf<Track>()
        val seenKeys = HashSet<Pair<MusicPlatform, String>>()
        var listName = ""
        var listAuthor = ""
        var listCover: String? = null
        var reportedTotal = 0
        var truncated = false

        for (page in 1..MAX_IMPORT_PAGES) {
            val detailResult = repository.getSongListDetail(
                platform = targetPlatform,
                listId = targetListId,
                page = page,
                limit = IMPORT_PAGE_SIZE
            )
            when (detailResult) {
                is AppResult.Failure -> {
                    if (page == 1) {
                        return detailResult
                    }
                    break
                }
                is AppResult.Success -> {
                    val detail = detailResult.data
                    if (page == 1) {
                        listName = detail.info.name.trim()
                        listAuthor = detail.info.author.trim()
                        listCover = detail.info.coverUrl
                        reportedTotal = detail.total.coerceAtLeast(detail.tracks.size)
                    }
                    var addedInPage = 0
                    for (track in detail.tracks) {
                        if (collectedTracks.size >= MAX_IMPORT_TRACKS) {
                            truncated = true
                            break
                        }
                        if (seenKeys.add(track.platform to track.id)) {
                            collectedTracks.add(track)
                            addedInPage++
                        }
                    }
                    if (truncated || !detail.hasMore || addedInPage == 0) {
                        break
                    }
                }
            }
        }

        if (collectedTracks.isEmpty()) {
            return AppResult.Failure(
                AppError.Unknown("该歌单暂无可读取的公开曲目，请确认歌单未设为私密")
            )
        }

        val finalName = listName.ifBlank {
            "${targetPlatform.displayName}歌单 #${targetListId.takeLast(4)}"
        }
        return AppResult.Success(
            ImportedExternalPlaylist(
                platform = targetPlatform,
                listId = targetListId,
                name = finalName,
                author = listAuthor,
                coverUrl = listCover,
                tracks = collectedTracks,
                totalCount = reportedTotal.coerceAtLeast(collectedTracks.size),
                truncated = truncated
            )
        )
    }

    private suspend fun resolveShortLink(
        url: String,
        manualPlatform: MusicPlatform?
    ): com.xmusic.core.model.ExternalPlaylistLink? {
        val client = httpClient ?: return null
        if (!ExternalPlaylistLinkParser.isSafePublicHttpUrl(url)) return null
        val response = try {
            withTimeoutOrNull(SHORT_LINK_RESOLVE_TIMEOUT_MS) {
                client.execute(
                    HttpRequestSpec(
                        url = url,
                        method = "GET",
                        headers = mapOf(
                            "User-Agent" to "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/124.0 Mobile Safari/537.36"
                        ),
                        timeoutMs = SHORT_LINK_RESOLVE_TIMEOUT_MS
                    )
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        } ?: return null

        if (response !is AppResult.Success) return null
        val location = response.data.headers.entries
            .firstOrNull { it.key.equals("location", ignoreCase = true) }
            ?.value
            ?.trim()
        if (!location.isNullOrBlank()) {
            ExternalPlaylistLinkParser.parse(location, manualPlatform)?.takeIf { !it.listId.isNullOrBlank() }
                ?.let { return it }
        }
        // 部分短链会返回包含真实链接的轻量 HTML
        return ExternalPlaylistLinkParser.parse(response.data.body.take(8192), manualPlatform)
            ?.takeIf { !it.listId.isNullOrBlank() }
    }
}
