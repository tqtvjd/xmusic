package com.xmusic.feature.search

import com.xmusic.core.model.MusicPlatform
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SearchHistoryStoreTest {

    private class InMemorySearchHistoryStorage(
        var entries: List<SearchHistoryEntry> = emptyList()
    ) : SearchHistoryStorage {
        var saveCount = 0
        override fun load(): List<SearchHistoryEntry> = entries
        override fun save(entries: List<SearchHistoryEntry>) {
            this.entries = entries
            saveCount++
        }
    }

    @Test
    fun `删除仅影响所选平台且最后一条删除后持久化为空`() {
        val storage = InMemorySearchHistoryStorage()
        val store = SearchHistoryStore(storage)
        store.record("晴天", MusicPlatform.KW)
        store.record("晴天", null)
        val first = store.load().first()
        val remaining = store.remove(first)
        assertEquals(listOf(SearchHistoryEntry("晴天", MusicPlatform.KW)), remaining)
        assertEquals(remaining, SearchHistoryStore(storage).load())
        assertTrue(store.remove(remaining.single()).isEmpty())
        assertTrue(SearchHistoryStore(storage).load().isEmpty())
    }

    private class BrokenSearchHistoryStorage : SearchHistoryStorage {
        override fun load(): List<SearchHistoryEntry> =
            throw IllegalArgumentException("Unexpected JSON token at offset 0")
        override fun save(entries: List<SearchHistoryEntry>) = Unit
    }

    @Test
    fun `最多保留最近二十条查询且最近置顶`() {
        val store = SearchHistoryStore(InMemorySearchHistoryStorage())

        repeat(25) { index -> store.record("关键词$index", MusicPlatform.KW) }

        val history = store.load()
        assertEquals(20, history.size)
        assertEquals("关键词24", history.first().keyword)
        assertEquals("关键词5", history.last().keyword)
        assertTrue(history.all { it.platform == MusicPlatform.KW })
    }

    @Test
    fun `关键词去首尾空格后写入且与已提交关键词去重`() {
        val storage = InMemorySearchHistoryStorage()
        val store = SearchHistoryStore(storage)

        store.record("  晴天  ", MusicPlatform.KW)
        assertEquals("晴天", store.load().single().keyword)
        assertEquals("晴天", storage.entries.single().keyword)

        store.record("晴天", MusicPlatform.KW)
        assertEquals(1, store.load().size)
    }

    @Test
    fun `相同关键词不同平台分别保留`() {
        val store = SearchHistoryStore(InMemorySearchHistoryStorage())

        store.record("晴天", MusicPlatform.KW)
        store.record("晴天", MusicPlatform.WY)

        val history = store.load()
        assertEquals(2, history.size)
        assertEquals(MusicPlatform.WY, history.first().platform)
        assertEquals(MusicPlatform.KW, history.last().platform)
        assertTrue(history.all { it.keyword == "晴天" })
    }

    @Test
    fun `相同关键词与平台再次提交时去重并置顶`() {
        val store = SearchHistoryStore(InMemorySearchHistoryStorage())

        store.record("晴天", MusicPlatform.KW)
        store.record("下雨", MusicPlatform.WY)
        store.record(" 晴天 ", MusicPlatform.KW)

        val history = store.load()
        assertEquals(2, history.size)
        assertEquals("晴天", history.first().keyword)
        assertEquals(MusicPlatform.KW, history.first().platform)
        assertEquals("下雨", history.last().keyword)
    }

    @Test
    fun `一键清空后不再保留任何历史`() {
        val storage = InMemorySearchHistoryStorage()
        val store = SearchHistoryStore(storage)
        store.record("晴天", MusicPlatform.KW)
        store.record("下雨", null)

        store.clear()

        assertTrue(store.load().isEmpty())
        assertTrue(storage.entries.isEmpty())
    }

    @Test
    fun `空查询不写入历史`() {
        val storage = InMemorySearchHistoryStorage()
        val store = SearchHistoryStore(storage)

        store.record("", MusicPlatform.KW)
        store.record("   ", null)
        store.record("\n\t", MusicPlatform.WY)

        assertTrue(store.load().isEmpty())
        assertEquals(0, storage.saveCount)
    }

    @Test
    fun `持久化数据损坏时回退空列表且可继续写入`() {
        val store = SearchHistoryStore(BrokenSearchHistoryStorage())

        assertTrue(store.load().isEmpty())

        val history = store.record("晴天", MusicPlatform.KW)
        assertEquals(1, history.size)
        assertEquals("晴天", history.single().keyword)
    }
}
