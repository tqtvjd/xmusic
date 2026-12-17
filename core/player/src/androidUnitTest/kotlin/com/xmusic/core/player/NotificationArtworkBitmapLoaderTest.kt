package com.xmusic.core.player

import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.SettableFuture
import java.io.IOException
import java.util.concurrent.ExecutionException
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class NotificationArtworkBitmapLoaderTest {

    private val side = 320
    private val inset = 19

    @Test
    fun `默认无内边距时居中裁切并铺满整个画布`() {
        val square = artworkSquareTransform(300, 300)
        assertEquals(320f / 300f, square.scale)
        assertEquals(0f, square.mapX(0f), 0.001f)
        assertEquals(0f, square.mapY(0f), 0.001f)
        assertEquals(320f, square.mapX(300f), 0.001f)
        assertEquals(320f, square.mapY(300f), 0.001f)

        val wide = artworkSquareTransform(600, 300)
        assertEquals(0f, wide.mapX(150f), 0.001f)
        assertEquals(320f, wide.mapX(450f), 0.001f)
        assertEquals(0f, wide.mapY(0f), 0.001f)
        assertEquals(320f, wide.mapY(300f), 0.001f)
    }

    @Test
    fun `正方形源图只做缩放并保留四周内边距`() {
        val transform = artworkSquareTransform(300, 300, side, inset)

        assertEquals(282f / 300f, transform.scale)
        assertEquals(19f, transform.mapX(0f))
        assertEquals(19f, transform.mapY(0f))
        assertEquals(301f, transform.mapX(300f))
        assertEquals(301f, transform.mapY(300f))
    }

    @Test
    fun `横图按短边居中裁切左右两侧`() {
        val transform = artworkSquareTransform(600, 300, side, inset)

        assertEquals(19f, transform.mapX(150f))
        assertEquals(301f, transform.mapX(450f))
        assertEquals(19f, transform.mapY(0f))
        assertEquals(301f, transform.mapY(300f))
    }

    @Test
    fun `竖图按短边居中裁切上下两侧`() {
        val transform = artworkSquareTransform(300, 600, side, inset)

        assertEquals(19f, transform.mapX(0f))
        assertEquals(301f, transform.mapX(300f))
        assertEquals(19f, transform.mapY(150f))
        assertEquals(301f, transform.mapY(450f))
    }

    @Test
    fun `非整数比例源图裁切后四边对齐内边距`() {
        val transform = artworkSquareTransform(1080, 720, side, inset)

        assertEquals(19f, transform.mapX(180f))
        assertEquals(301f, transform.mapX(900f))
        assertEquals(19f, transform.mapY(0f))
        assertEquals(301f, transform.mapY(720f))
    }

    @Test
    fun `同一 key 的并发加载只解码一次并共享结果`() {
        val decodeCount = AtomicInteger()
        val pending = SettableFuture.create<String>()
        val loads = InFlightArtworkLoads<String, String> {
            decodeCount.incrementAndGet()
            pending
        }

        val first = loads.load("cover")
        val second = loads.load("cover")
        val third = loads.load("cover")

        assertEquals(1, decodeCount.get())
        assertSame(first, second)
        assertSame(first, third)
        pending.set("完成")
        assertEquals("完成", first.get())
    }

    @Test
    fun `加载完成后同一 key 可以重新解码`() {
        val decodeCount = AtomicInteger()
        val loads = InFlightArtworkLoads<String, String> {
            decodeCount.incrementAndGet()
            Futures.immediateFuture("封面")
        }

        loads.load("cover")
        loads.load("cover")

        assertEquals(2, decodeCount.get())
    }

    @Test
    fun `失败结果传播给所有等待者并可重试`() {
        val decodeCount = AtomicInteger()
        val pending = SettableFuture.create<String>()
        val loads = InFlightArtworkLoads<String, String> {
            decodeCount.incrementAndGet()
            pending
        }
        val first = loads.load("cover")
        val second = loads.load("cover")
        pending.setException(IOException("网络失败"))

        val firstError = runCatching { first.get() }.exceptionOrNull()
        val secondError = runCatching { second.get() }.exceptionOrNull()
        assertTrue(firstError is ExecutionException)
        assertTrue(secondError is ExecutionException)
        assertTrue(firstError?.cause is IOException)
        assertTrue(secondError?.cause is IOException)

        loads.load("cover")
        assertEquals(2, decodeCount.get())
    }

    private fun ArtworkSquareTransform.mapX(sourceX: Float): Float = sourceX * scale + translateX

    private fun ArtworkSquareTransform.mapY(sourceY: Float): Float = sourceY * scale + translateY
}
