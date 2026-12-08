package com.xmusic.core.source.kw

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.LyricData
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.Track
import com.xmusic.core.network.HttpRequestSpec
import com.xmusic.core.network.NetworkHttpClient
import com.xmusic.core.source.MusicMetadataProvider
import com.xmusic.core.source.SearchResult
import com.xmusic.core.source.UrlEncoder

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

    override suspend fun getLyric(track: Track): AppResult<LyricData> {
        val mid = UrlEncoder.encodeUrlComponent(track.songMid)
        val url = "https://m.kuwo.cn/newh5/singles/songinfoandlrc?musicId=$mid"

        return when (val response = httpClient.execute(HttpRequestSpec(url = url))) {
            is AppResult.Failure -> response
            is AppResult.Success -> {
                if (response.data.statusCode !in 200..299) {
                    AppResult.Failure(
                        AppError.Network(
                            message = "酷我歌词请求失败 (HTTP ${response.data.statusCode})",
                            statusCode = response.data.statusCode
                        )
                    )
                } else {
                    KwResponseParser.parseLyricResponse(response.data.body)
                }
            }
        }
    }
}
