package com.xmusic.core.source.kw

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.LeaderboardItem
import com.xmusic.core.model.LyricData
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.SearchHotKeyword
import com.xmusic.core.model.SongListDetail
import com.xmusic.core.model.SongListPage
import com.xmusic.core.model.SongListSort
import com.xmusic.core.model.SongListSortOption
import com.xmusic.core.model.SongListTag
import com.xmusic.core.model.SongListTagGroup
import com.xmusic.core.model.SongListTags
import com.xmusic.core.model.Track
import com.xmusic.core.network.HttpRequestSpec
import com.xmusic.core.network.NetworkHttpClient
import com.xmusic.core.source.LxLeaderboardCatalog
import com.xmusic.core.source.MusicMetadataProvider
import com.xmusic.core.source.SearchDiscoveryParser
import com.xmusic.core.source.SearchResult
import com.xmusic.core.source.UrlEncoder
import kotlinx.coroutines.delay

/**
 * 酷我音乐元数据适配器（仅提供搜索与歌词元数据）。
 */
class KwMetadataProvider(
    private val httpClient: NetworkHttpClient
) : MusicMetadataProvider {

    override val platform: MusicPlatform = MusicPlatform.KW

    override suspend fun search(
        keyword: String,
        page: Int,
        limit: Int
    ): AppResult<SearchResult> {
        val encoded = UrlEncoder.encodeUrlComponent(keyword.trim())
        val pn = (page - 1).coerceAtLeast(0)
        val url = buildString {
            append("https://search.kuwo.cn/r.s")
            append("?client=kt")
            append("&all=").append(encoded)
            append("&pn=").append(pn)
            append("&rn=").append(limit)
            append("&uid=794762570")
            append("&ver=kwplayer_ar_9.2.2.1")
            append("&vipver=1")
            append("&show_copyright_off=1")
            append("&newver=1")
            append("&ft=music")
            append("&cluster=0")
            append("&strategy=2012")
            append("&encoding=utf8")
            append("&rformat=json")
            append("&vermerge=1")
            append("&mobi=1")
            append("&issubtitle=1")
        }

        return when (val response = httpClient.execute(HttpRequestSpec(url = url))) {
            is AppResult.Failure -> response
            is AppResult.Success -> {
                if (response.data.statusCode !in 200..299) {
                    AppResult.Failure(
                        AppError.Network(
                            message = "酷我搜索请求失败 (HTTP ${response.data.statusCode})",
                            statusCode = response.data.statusCode
                        )
                    )
                } else {
                    KwResponseParser.parseSearchResponse(response.data.body, page = page, limit = limit)
                }
            }
        }
    }

    override suspend fun getHotSearchKeywords(): AppResult<List<SearchHotKeyword>> {
        val url = "https://hotword.kuwo.cn/hotword.s?prod=kwplayer_ar_9.3.0.1&corp=kuwo&newver=2" +
            "&vipver=9.3.0.1&source=kwplayer_ar_9.3.0.1_40.apk&p2p=1&notrace=0&uid=0" +
            "&plat=kwplayer_ar&rformat=json&encoding=utf8&tabid=1"
        return when (val response = httpClient.execute(HttpRequestSpec(url = url))) {
            is AppResult.Failure -> response
            is AppResult.Success -> {
                if (response.data.statusCode !in 200..299) {
                    AppResult.Failure(
                        AppError.Network(
                            message = "酷我热搜请求失败 (HTTP ${response.data.statusCode})",
                            statusCode = response.data.statusCode
                        )
                    )
                } else {
                    SearchDiscoveryParser.parseKwHotKeywords(response.data.body)
                }
            }
        }
    }

    override suspend fun getSearchSuggestions(keyword: String): AppResult<List<String>> {
        val trimmed = keyword.trim()
        if (trimmed.isEmpty()) return AppResult.Success(emptyList())
        val encoded = UrlEncoder.encodeUrlComponent(trimmed)
        // 仅带 c/w 时接口固定返回 HITNUM=0，需补齐客户端参数才会返回 WORDITEMS。
        val url = "https://tips.kuwo.cn/t.s?c=mbox&w=$encoded&prod=kwplayer_ar_9.3.0.1&corp=kuwo&newver=2" +
            "&vipver=9.3.0.1&source=kwplayer_ar_9.3.0.1_40.apk&p2p=1&notrace=0&uid=0" +
            "&plat=kwplayer_ar&rformat=json&encoding=utf8"
        return when (val response = httpClient.execute(HttpRequestSpec(url = url))) {
            is AppResult.Failure -> response
            is AppResult.Success -> {
                if (response.data.statusCode !in 200..299) {
                    AppResult.Failure(
                        AppError.Network(
                            message = "酷我联想请求失败 (HTTP ${response.data.statusCode})",
                            statusCode = response.data.statusCode
                        )
                    )
                } else {
                    SearchDiscoveryParser.parseKwSuggestions(response.data.body, query = trimmed)
                }
            }
        }
    }

    override suspend fun searchSongLists(
        keyword: String,
        page: Int,
        limit: Int
    ): AppResult<SongListPage> {
        val encoded = UrlEncoder.encodeUrlComponent(keyword.trim())
        val pn = (page - 1).coerceAtLeast(0)
        val url = buildString {
            append("https://search.kuwo.cn/r.s")
            append("?client=kt")
            append("&all=").append(encoded)
            append("&pn=").append(pn)
            append("&rn=").append(limit)
            append("&ft=playlist")
            append("&encoding=utf8")
            append("&rformat=json")
            append("&mobi=1")
        }

        return when (val response = httpClient.execute(HttpRequestSpec(url = url))) {
            is AppResult.Failure -> response
            is AppResult.Success -> {
                if (response.data.statusCode !in 200..299) {
                    AppResult.Failure(
                        AppError.Network(
                            message = "酷我歌单搜索请求失败 (HTTP ${response.data.statusCode})",
                            statusCode = response.data.statusCode
                        )
                    )
                } else {
                    KwDiscoverParser.parseSearchSongLists(response.data.body, page = page, limit = limit)
                }
            }
        }
    }

    override suspend fun trackById(songMid: String): Track? {
        if (songMid.toLongOrNull() == null) return null
        val response = httpClient.execute(HttpRequestSpec(
            url = "https://m.kuwo.cn/newh5/singles/songinfoandlrc?musicId=$songMid",
            headers = mapOf("Referer" to "https://m.kuwo.cn/")
        )) as? AppResult.Success ?: return null
        if (response.data.statusCode !in 200..299) return null
        return KwResponseParser.parseTrackDetail(response.data.body, songMid)
    }

    override suspend fun getLyric(track: Track): AppResult<LyricData> {
        val mid = UrlEncoder.encodeUrlComponent(track.songMid)
        val url = "https://m.kuwo.cn/newh5/singles/songinfoandlrc?musicId=$mid"

        // 该接口缺少 Referer 时返回 status=301「音乐查询失败」，且多节点随机返回 301，需要重试。
        val request = HttpRequestSpec(
            url = url,
            headers = mapOf(
                "Referer" to "https://m.kuwo.cn/",
                "User-Agent" to "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
            )
        )
        var lastResult: AppResult<LyricData>? = null
        repeat(MAX_LYRIC_ATTEMPTS) { attempt ->
            when (val response = httpClient.execute(request)) {
                is AppResult.Failure -> lastResult = response
                is AppResult.Success -> {
                    if (response.data.statusCode !in 200..299) {
                        lastResult = AppResult.Failure(
                            AppError.Network(
                                message = "酷我歌词请求失败 (HTTP ${response.data.statusCode})",
                                statusCode = response.data.statusCode
                            )
                        )
                    } else {
                        val parsed = KwResponseParser.parseLyricResponse(response.data.body)
                        when (parsed) {
                            is AppResult.Success -> return parsed
                            is AppResult.Failure -> lastResult = parsed
                        }
                    }
                }
            }
            if (attempt < MAX_LYRIC_ATTEMPTS - 1) delay(LYRIC_RETRY_DELAY_MS)
        }
        return lastResult ?: AppResult.Failure(AppError.Network("酷我歌词请求失败"))
    }

    override suspend fun getCover(track: Track): AppResult<String> {
        val mid = UrlEncoder.encodeUrlComponent(track.songMid)
        val url = "http://artistpicserver.kuwo.cn/pic.web" +
            "?corp=kuwo&type=rid_pic&pictype=500&size=500&rid=$mid"
        return when (val response = httpClient.execute(HttpRequestSpec(url = url))) {
            is AppResult.Failure -> response
            is AppResult.Success -> {
                if (response.data.statusCode !in 200..299) {
                    AppResult.Failure(
                        AppError.Network(
                            message = "酷我封面请求失败 (HTTP ${response.data.statusCode})",
                            statusCode = response.data.statusCode
                        )
                    )
                } else {
                    val cover = response.data.body.trim()
                    if (cover.startsWith("http")) {
                        AppResult.Success(cover)
                    } else {
                        AppResult.Failure(AppError.ParseError("酷我封面响应无效"))
                    }
                }
            }
        }
    }

    override fun getSongListSorts(): List<SongListSortOption> = listOf(
        SongListSortOption(id = "new", name = "最新"),
        SongListSortOption(id = "hot", name = "最热")
    )

    override fun getSongListTags(): SongListTags = SongListTags(
        hotTags = listOf(
            SongListTag("1848", "抖音"),
            SongListTag("621", "古风"),
            SongListTag("146", "DJ"),
            SongListTag("578", "伤感"),
            SongListTag("37", "经典"),
            SongListTag("393", "轻音乐")
        ),
        groups = listOf(
            SongListTagGroup(
                "主题",
                listOf(
                    SongListTag("1848", "抖音热歌"),
                    SongListTag("37", "经典老歌"),
                    SongListTag("38", "影视金曲"),
                    SongListTag("1847", "网红新歌")
                )
            ),
            SongListTagGroup(
                "场景",
                listOf(
                    SongListTag("64", "睡前"),
                    SongListTag("65", "运动"),
                    SongListTag("67", "开车"),
                    SongListTag("68", "咖啡馆")
                )
            )
        )
    )

    override suspend fun getSongLists(
        sort: SongListSort,
        page: Int,
        limit: Int,
        sortId: String?,
        tagId: String?
    ): AppResult<SongListPage> {
        val order = when (sortId) {
            "new" -> "new"
            "hot" -> "hot"
            else -> if (sort == SongListSort.NEW) "new" else "hot"
        }
        val url = if (!tagId.isNullOrBlank()) {
            val encodedTag = UrlEncoder.encodeUrlComponent(tagId)
            "https://wapi.kuwo.cn/api/pc/classify/playlist/getTagPlayList" +
                "?loginUid=0&loginSid=0&appUid=76039576&id=$encodedTag&pn=$page&rn=$limit"
        } else {
            "https://wapi.kuwo.cn/api/pc/classify/playlist/getRcmPlayList" +
                "?loginUid=0&loginSid=0&appUid=76039576&pn=$page&rn=$limit&order=$order"
        }
        return when (val response = httpClient.execute(HttpRequestSpec(url = url))) {
            is AppResult.Failure -> response
            is AppResult.Success -> {
                if (response.data.statusCode !in 200..299) {
                    AppResult.Failure(
                        AppError.Network("酷我歌单请求失败 (HTTP ${response.data.statusCode})", response.data.statusCode)
                    )
                } else {
                    KwDiscoverParser.parseSongLists(response.data.body, page = page, limit = limit)
                }
            }
        }
    }

    override suspend fun getSongListDetail(
        listId: String,
        page: Int,
        limit: Int
    ): AppResult<SongListDetail> {
        val encodedId = UrlEncoder.encodeUrlComponent(listId.trim())
        val pn = (page - 1).coerceAtLeast(0)
        val url = "https://nplserver.kuwo.cn/pl.svc?op=getlistinfo&pid=$encodedId" +
            "&pn=$pn&rn=$limit&encode=utf8&keyset=pl2012&identity=kuwo&pcmp4=1&vipver=MUSIC_9.0.5.0_W1&newver=1"
        return when (val response = httpClient.execute(HttpRequestSpec(url = url))) {
            is AppResult.Failure -> response
            is AppResult.Success -> {
                if (response.data.statusCode !in 200..299) {
                    AppResult.Failure(
                        AppError.Network("酷我歌单详情请求失败 (HTTP ${response.data.statusCode})", response.data.statusCode)
                    )
                } else {
                    KwDiscoverParser.parseSongListDetail(response.data.body, listId = listId, page = page, limit = limit)
                }
            }
        }
    }

    override fun getLeaderboards(): List<LeaderboardItem> = LxLeaderboardCatalog.kuwo

    override suspend fun getLeaderboardTracks(
        bangId: String,
        page: Int,
        limit: Int
    ): AppResult<SearchResult> {
        val encodedId = UrlEncoder.encodeUrlComponent(bangId.trim())
        val pn = (page - 1).coerceAtLeast(0)
        val url = "https://kbangserver.kuwo.cn/ksong.s?from=pc&fmt=json&pn=$pn&rn=$limit" +
            "&type=bang&data=content&id=$encodedId&show_copyright_off=0&pcmp4=1&isbang=1"
        return when (val response = httpClient.execute(HttpRequestSpec(url = url))) {
            is AppResult.Failure -> response
            is AppResult.Success -> {
                if (response.data.statusCode !in 200..299) {
                    AppResult.Failure(
                        AppError.Network("酷我排行榜请求失败 (HTTP ${response.data.statusCode})", response.data.statusCode)
                    )
                } else {
                    KwDiscoverParser.parseLeaderboardTracks(response.data.body, page = page, limit = limit)
                }
            }
        }
    }
}

private const val MAX_LYRIC_ATTEMPTS = 5
private const val LYRIC_RETRY_DELAY_MS = 100L
