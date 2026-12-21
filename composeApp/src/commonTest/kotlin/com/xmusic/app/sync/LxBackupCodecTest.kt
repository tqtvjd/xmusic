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
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LxBackupCodecTest {

    private val song = """{"source":"kw","id":"kw_9","name":"测试","meta":{"songId":9}}"""
    private val mobileLists = """[
        {"id":"default","name":"试听列表","list":[$song]},
        {"id":"love","name":"我的收藏","list":[$song]},
        {"id":"abc","name":"通勤","locationUpdateTime":null,"list":[$song,{"source":"local"}]}
    ]"""

    @Test
    fun `旧版试听分组无需重导且同名普通歌单仍独立导出`() {
        val tracks = preview("""{"type":"playList_v2","data":$mobileLists}""").lists.first().tracks
        val legacy = FavoriteCategory("cat_123_3_0", "试听列表 (LX)", tracks)
        val manual = FavoriteCategory("cat_123_4", legacy.name, tracks)
        val custom = FavoriteCategory("cat_123_5_1", legacy.name, tracks, lxTrialList = false)
        val result = LxBackupCodec.encodeLxPlayListV2(emptyList(), listOf(legacy, manual, custom))
        assertEquals(listOf("default", "userlist_cat_123_4", "userlist_cat_123_5_1"),
            preview(result.jsonText).lists.map { it.id })
    }

    @Test
    fun `试听列表合并进历史并保留顺序和原有收藏且重复导入不增加分组`() {
        val trial = preview("""{"type":"playList_v2","data":$mobileLists}""").lists.first()
        val manual = FavoriteCategory("cat_123_4", "试听列表 (LX)", trial.tracks)
        val storage = InMemoryPrefsStorage(listOf(manual))
        val vm = UserPreferencesViewModel(storage)
        val local = Track("kw_10", "10", "本机歌曲", "歌手", platform = MusicPlatform.KW)
        vm.recordListeningHistory(local)
        val group = ImportedFavoriteGroup(trial.name, trial.tracks + trial.tracks, isLxTrialList = trial.id == "default")
        val before = vm.favoriteCategories.value
        val result = assertNotNull(vm.mergeImportedFavoriteGroups(listOf(group)))
        assertEquals(0, result.createdGroups)
        assertEquals(1, result.addedTracks)
        assertEquals(before, vm.favoriteCategories.value)
        val restored = UserPreferencesViewModel(storage)
        assertEquals(trial.tracks + local, restored.listeningHistory.value)
        assertEquals(0, restored.mergeImportedFavoriteGroups(listOf(group))?.addedTracks)
        assertEquals(trial.tracks + local, restored.listeningHistory.value)
        val encoded = LxBackupCodec.encodeLxPlayListV2(emptyList(), emptyList(), restored.listeningHistory.value)
        val item = preview(encoded.jsonText).lists.single()
        assertEquals("default", item.id)
        assertEquals(listOf("kw_9", "kw_10"), item.tracks.map { it.id })
        assertFalse(item.defaultSelected)
    }

    @Test
    fun `混合导入失败时试听记录和收藏都不发布`() {
        val storage = object : InMemoryPrefsStorage(emptyList()) {
            override fun saveFavoriteCollection(categories: List<FavoriteCategory>, tracks: List<Track>, history: List<Track>?): Boolean {
                assertEquals(1, history?.size)
                assertEquals(1, tracks.size)
                return false
            }
        }
        val vm = UserPreferencesViewModel(storage)
        val groups = preview("""{"type":"playList_v2","data":$mobileLists}""").lists.take(2).map {
            ImportedFavoriteGroup(it.name, it.tracks, it.targetIsDefault, it.id == "default")
        }
        assertNull(vm.mergeImportedFavoriteGroups(groups))
        assertTrue(vm.favoriteTracks.value.isEmpty())
        assertTrue(vm.listeningHistory.value.isEmpty())
    }

    @Test
    fun `一百条历史合并七条试听后只迁移完全匹配的旧分组`() {
        val songs = (1..107).map { Track("kw_$it", "$it", "歌曲$it", "歌手", platform = MusicPlatform.KW) }
        val trial = songs.take(7)
        val legacy = FavoriteCategory("cat_123_3_0", FavoriteCategory.LX_TRIAL_NAME, trial)
        val changed = legacy.copy(id = "cat_123_4_0", tracks = trial.reversed())
        val storage = InMemoryPrefsStorage(listOf(legacy, changed))
        storage.saveListeningHistory(songs.drop(7))
        val vm = UserPreferencesViewModel(storage)
        val group = ImportedFavoriteGroup("试听记录", trial, isLxTrialList = true)
        val result = assertNotNull(vm.mergeImportedFavoriteGroups(listOf(group)))
        assertEquals(7, result.addedTracks)
        assertEquals(0, result.createdGroups)
        val restored = UserPreferencesViewModel(storage)
        assertEquals(songs, restored.listeningHistory.value)
        assertEquals(listOf(changed), restored.favoriteCategories.value.filterNot { it.isDefault })
        restored.recordListeningHistory(songs.last())
        assertEquals(107, restored.listeningHistory.value.size)
    }

    private fun preview(text: String) =
        assertIs<AppResult.Success<LxBackupImportPreview>>(LxBackupCodec.parseLxBackup(text)).data

    @Test
    fun `移动版全部歌单和全量备份按列表标识映射并跳过本地曲目`() {
        for (text in listOf(
            """{"type":"playList_v2","data":$mobileLists}""",
            """{"type":"allData_v2","playList":$mobileLists}""",
            """{"type":"playList","data":$mobileLists}""",
            """{"type":"allData","playList":$mobileLists}"""
        )) {
            val parsed = preview(text)
            assertEquals(listOf("default", "love", "abc"), parsed.lists.map { it.id })
            assertEquals(listOf(false, true, true), parsed.lists.map { it.defaultSelected })
            assertEquals(listOf(false, true, false), parsed.lists.map { it.targetIsDefault })
            assertEquals("通勤", parsed.lists.last().name)
            assertTrue(parsed.lists.all { it.tracks.single().songMid == "9" })
            assertEquals(1, parsed.skippedTrackCount)
        }
    }

    @Test
    fun `兼容旧版对象和移动版单歌单且其他备份继续交给后续解码器`() {
        val old = preview("""{"type":"playList_v2","data":{"loveList":[$song]}}""")
        val part = preview("""{"type":"playListPart_v2","data":{"id":"love","list":[$song]}}""")
        assertEquals(old.lists, part.lists)
        assertTrue(part.lists.single().targetIsDefault)
        assertNull(LxBackupCodec.parseIfRecognized("""{"version":1}"""))
        val error = assertIs<AppResult.Failure>(
            LxBackupCodec.parseIfRecognized("""{"type":"playList_v2","data":[{"list":{}}]}""")
        )
        assertTrue(error.error.message.contains("曲目数组"))
    }

    @Test
    fun `导出数组符合移动版列表与音质字段约定且省略空的内置列表`() {
        val track = preview("""{"type":"playList_v2","data":$mobileLists}""").lists.first().tracks
        val groups = listOf(FavoriteCategory("1", "通勤", track))
        val output = LxBackupCodec.encodeLxPlayListV2(track, groups, track)
        val root = Json.parseToJsonElement(output.jsonText).jsonObject
        assertEquals("playList_v2", root.getValue("type").jsonPrimitive.content)
        val lists = root.getValue("data").jsonArray.map { it.jsonObject }
        assertEquals(listOf("default", "love", "userlist_1"), lists.map { it.getValue("id").jsonPrimitive.content })
        assertEquals(listOf("试听列表", "我的收藏", "通勤"), lists.map { it.getValue("name").jsonPrimitive.content })
        lists.forEach { list ->
            val item = list.getValue("list").jsonArray.single().jsonObject
            assertEquals("kw_9", item.getValue("id").jsonPrimitive.content)
            val meta = item.getValue("meta").jsonObject
            assertEquals("9", meta.getValue("songId").jsonPrimitive.content)
            assertTrue(meta.getValue("qualitys").jsonArray.isNotEmpty())
            assertTrue(meta.getValue("_qualitys").jsonObject.isNotEmpty())
        }
        val onlyUser = LxBackupCodec.encodeLxPlayListV2(emptyList(), groups)
        val entry = Json.parseToJsonElement(onlyUser.jsonText).jsonObject.getValue("data").jsonArray.single()
        assertEquals("userlist_1", entry.jsonObject.getValue("id").jsonPrimitive.content)
    }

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
            assertIs<AppResult.Failure>(LxBackupCodec.parseLxBackup(raw))
        }
    }

    @Test
    fun `导入歌单持久化失败时返回 null 且不污染内存状态`() {
        val t1 = Track("wy_1", "1", "晴天", "周杰伦", platform = MusicPlatform.WY)
        val storage = object : InMemoryPrefsStorage(emptyList()) {
            override fun saveFavoriteCollection(categories: List<FavoriteCategory>, tracks: List<Track>, history: List<Track>?): Boolean = false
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
