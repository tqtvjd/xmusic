package com.xmusic.app.sync

import com.xmusic.app.storage.ImportedFavoriteGroup
import com.xmusic.app.storage.UserPreferencesStorage
import com.xmusic.app.storage.UserPreferencesViewModel
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.DisplayPreferences
import com.xmusic.core.model.FavoriteCategory
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.Track
import com.xmusic.feature.sync.LxBackupCodec
import com.xmusic.feature.sync.LxBackupImportPreview
import com.xmusic.feature.sync.gzipCompress
import com.xmusic.feature.sync.gzipDecompress
import com.xmusic.feature.sync.isGzipBytes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LxBackupCodecTest {

    @Test
    fun `解析洛雪 allData_v2 并正确映射默认收藏、自建歌单与试听列表`() {
        val raw = """
            {
              "type": "allData_v2",
              "data": {
                "setting": { "theme": "green" },
                "playList": {
                  "loveList": [
                    {
                      "id": "wy_186016",
                      "name": "晴天",
                      "singer": "周杰伦",
                      "source": "wy",
                      "interval": "04:29",
                      "meta": {
                        "songId": "186016",
                        "albumName": "叶惠美",
                        "picUrl": "https://img.local/qingtian.jpg",
                        "qualitys": [{ "type": "128k" }, { "type": "flac" }]
                      }
                    },
                    {
                      "id": "local_1",
                      "name": "本地录音",
                      "singer": "未知",
                      "source": "local",
                      "interval": "01:00"
                    }
                  ],
                  "userList": [
                    {
                      "id": "userlist_1",
                      "name": "深夜循环",
                      "list": [
                        {
                          "id": "tx_0039MnYb0qxYhV",
                          "name": "七里香",
                          "singer": "周杰伦",
                          "source": "tx",
                          "interval": "04:59",
                          "meta": {
                            "songId": "0039MnYb0qxYhV",
                            "strMediaMid": "0039MnYb0qxYhV",
                            "albumMid": "000MkMni19ClKG",
                            "albumName": "七里香"
                          }
                        }
                      ]
                    }
                  ],
                  "defaultList": [
                    {
                      "id": "kw_999",
                      "name": "试听曲目",
                      "singer": "测试",
                      "source": "kw",
                      "interval": "03:10",
                      "meta": { "songId": "999" }
                    }
                  ]
                }
              }
            }
        """.trimIndent()

        val result = assertIs<AppResult.Success<LxBackupImportPreview>>(LxBackupCodec.parseLxBackup(raw))
        val preview = result.data
        assertEquals("洛雪全量备份", preview.backupTypeLabel)
        assertEquals(1, preview.skippedTrackCount)
        assertEquals(3, preview.lists.size)

        val love = preview.lists[0]
        assertTrue(love.targetIsDefault)
        assertTrue(love.defaultSelected)
        assertEquals(1, love.tracks.size)
        val qingtian = love.tracks.single()
        assertEquals(MusicPlatform.WY, qingtian.platform)
        assertEquals(269_000L, qingtian.durationMs)
        assertEquals("叶惠美", qingtian.album)
        assertEquals("https://img.local/qingtian.jpg", qingtian.coverUrl)
        assertEquals(listOf(AudioQuality.STANDARD_128K, AudioQuality.FLAC), qingtian.availableQualities)

        val userList = preview.lists[1]
        assertFalse(userList.targetIsDefault)
        assertTrue(userList.defaultSelected)
        assertEquals("深夜循环", userList.name)
        assertEquals("000MkMni19ClKG", userList.tracks.single().extra["albumMid"])

        val defaultList = preview.lists[2]
        assertFalse(defaultList.targetIsDefault)
        assertFalse(defaultList.defaultSelected)
    }

    @Test
    fun `兼容洛雪 v1 扁平结构单个歌单导出`() {
        val raw = """
            {
              "type": "playListPart",
              "data": {
                "id": "userlist_old",
                "name": "怀旧金曲",
                "list": [
                  {
                    "songmid": "kg_hash_abc",
                    "name": "富士山下",
                    "singer": "陈奕迅",
                    "source": "kg",
                    "interval": "04:19",
                    "albumName": "What's Going On...?",
                    "img": "https://img.local/fushishanxia.jpg",
                    "hash": "HASH123456",
                    "types": [{ "type": "320k" }]
                  }
                ]
              }
            }
        """.trimIndent()

        val result = assertIs<AppResult.Success<LxBackupImportPreview>>(LxBackupCodec.parseLxBackup(raw))
        val item = result.data.lists.single()
        assertEquals("怀旧金曲", item.name)
        val track = item.tracks.single()
        assertEquals(MusicPlatform.KG, track.platform)
        assertEquals("HASH123456", track.extra["hash"])
        assertEquals(259_000L, track.durationMs)
        assertEquals(listOf(AudioQuality.HIGH_320K), track.availableQualities)
    }

    @Test
    fun `导出洛雪 playList_v2 并经 Gzip 往返还原保真且过滤不支持平台`() {
        val supportedTrack = Track(
            id = "tx_001",
            songMid = "001",
            name = "稻香",
            artist = "周杰伦",
            album = "魔杰座",
            durationMs = 223_000L,
            coverUrl = "https://img.local/daoxiang.jpg",
            platform = MusicPlatform.TX,
            availableQualities = listOf(AudioQuality.HIGH_320K, AudioQuality.FLAC),
            extra = mapOf("strMediaMid" to "media001", "albumMid" to "alb001")
        )
        val qsTrack = Track(
            id = "qs_002",
            songMid = "002",
            name = "汽水独占",
            artist = "歌手",
            platform = MusicPlatform.QS
        )
        val userCategory = FavoriteCategory(
            id = "cat_1",
            name = "通勤歌单",
            tracks = listOf(supportedTrack, qsTrack),
            isDefault = false
        )

        val encoded = LxBackupCodec.encodeLxPlayListV2(
            loveTracks = listOf(supportedTrack),
            userCategories = listOf(userCategory)
        )
        assertEquals(2, encoded.exportedListCount)
        assertEquals(2, encoded.exportedTrackCount)
        assertEquals(1, encoded.skippedTrackCount)

        // 模拟 .lxmc Gzip 往返
        val compressed = gzipCompress(encoded.jsonText.encodeToByteArray())
        assertTrue(isGzipBytes(compressed))
        val decompressed = gzipDecompress(compressed)?.decodeToString()
        assertEquals(encoded.jsonText, decompressed)

        // 超出解压上限时安全拒绝
        assertNull(gzipDecompress(compressed, maxBytes = 16))
        assertNull(gzipDecompress(byteArrayOf(0x1F, 0x8B.toByte(), 0x00, 0x01)))

        val parsed = assertIs<AppResult.Success<LxBackupImportPreview>>(LxBackupCodec.parseLxBackup(decompressed!!))
        assertEquals("洛雪全部列表", parsed.data.backupTypeLabel)
        assertEquals(2, parsed.data.lists.size)
        val restoredTrack = parsed.data.lists[1].tracks.single()
        assertEquals("稻香", restoredTrack.name)
        assertEquals("media001", restoredTrack.extra["strMediaMid"])
        assertEquals("alb001", restoredTrack.extra["albumMid"])
        assertEquals(223_000L, restoredTrack.durationMs)
    }

    @Test
    fun `合并外部导入歌单时同名分组去重追加且不破坏现有数据`() {
        val t1 = Track("wy_1", "1", "晴天", "周杰伦", platform = MusicPlatform.WY)
        val t2 = Track("wy_2", "2", "七里香", "周杰伦", platform = MusicPlatform.WY)
        val t3 = Track("kw_3", "3", "红豆", "王菲", platform = MusicPlatform.KW)

        val storage = InMemoryPrefsStorage(
            categories = listOf(
                FavoriteCategory(FavoriteCategory.DEFAULT_ID, FavoriteCategory.DEFAULT_NAME, listOf(t1), isDefault = true),
                FavoriteCategory("cat_a", "车载歌单", listOf(t1), isDefault = false)
            )
        )
        val vm = UserPreferencesViewModel(storage)

        val summary = assertNotNull(
            vm.mergeImportedFavoriteGroups(
                listOf(
                    ImportedFavoriteGroup(FavoriteCategory.DEFAULT_NAME, listOf(t1, t2), targetIsDefault = true),
                    ImportedFavoriteGroup("车载歌单", listOf(t1, t3), targetIsDefault = false),
                    ImportedFavoriteGroup("新分组", listOf(t2), targetIsDefault = false)
                )
            )
        )

        assertEquals(1, summary.createdGroups)
        assertEquals(2, summary.mergedGroups)
        assertEquals(3, summary.addedTracks)
        assertEquals(2, summary.duplicateTracks)
        assertEquals(3, vm.favoriteCategories.value.size)
        assertEquals(listOf(t1, t2), vm.favoriteCategories.value.first { it.isDefault }.tracks)
        assertEquals(listOf(t1, t3), vm.favoriteCategories.value.first { it.name == "车载歌单" }.tracks)
        assertEquals(listOf(t2), vm.favoriteCategories.value.first { it.name == "新分组" }.tracks)
    }

    @Test
    fun `畸形字段类型的洛雪备份 JSON 返回 ParseError 而不崩溃`() {
        val malformedCases = listOf(
            """{"type": [], "data": "bad"}""",
            """{"type": "playListPart_v2", "data": {"name": {}, "id": [], "list": {}}}""",
            """{"type": "allData_v2", "data": {"playList": "not_an_object"}}""",
            """{"type": "playList_v2", "data": {"loveList": "not_an_array", "userList": [{"name": [], "id": {}, "list": "bad"}]}}""",
            """["root_is_array"]"""
        )
        malformedCases.forEach { raw ->
            val result = LxBackupCodec.parseLxBackup(raw)
            assertTrue(result is AppResult.Failure || result is AppResult.Success, "不应抛异常: $raw")
        }
        assertIs<AppResult.Failure>(LxBackupCodec.parseLxBackup("""{"type": [], "data": "bad"}"""))
        assertIs<AppResult.Failure>(LxBackupCodec.parseLxBackup("""{"type": "allData_v2", "data": {"playList": "not_an_object"}}"""))
        assertIs<AppResult.Failure>(LxBackupCodec.parseLxBackup("""["root_is_array"]"""))
    }

    @Test
    fun `导入歌单持久化失败时返回 null 且不污染内存状态`() {
        val t1 = Track("wy_1", "1", "晴天", "周杰伦", platform = MusicPlatform.WY)
        val storage = object : InMemoryPrefsStorage(emptyList()) {
            override fun saveFavoriteCollection(categories: List<FavoriteCategory>, tracks: List<Track>): Boolean = false
        }
        val vm = UserPreferencesViewModel(storage)
        val result = vm.mergeImportedFavoriteGroups(
            listOf(ImportedFavoriteGroup("测试分组", listOf(t1), targetIsDefault = false))
        )
        assertNull(result)
        assertTrue(vm.favoriteTracks.value.isEmpty())
    }

    private open class InMemoryPrefsStorage(
        private var categories: List<FavoriteCategory>
    ) : UserPreferencesStorage {
        private var favorites: List<Track> = emptyList()
        private var history: List<Track> = emptyList()

        override fun loadDisplayPreferences() = DisplayPreferences()
        override fun saveDisplayPreferences(preferences: DisplayPreferences) = Unit
        override fun loadFavoriteTracks() = favorites
        override fun saveFavoriteTracks(tracks: List<Track>) { favorites = tracks }
        override fun loadFavoriteCategories() = categories
        override fun saveFavoriteCategories(categories: List<FavoriteCategory>) { this.categories = categories }
        override fun loadListeningHistory() = history
        override fun saveListeningHistory(tracks: List<Track>) { history = tracks }
    }
}
