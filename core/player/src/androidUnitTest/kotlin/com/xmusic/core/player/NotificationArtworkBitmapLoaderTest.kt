package com.xmusic.core.player

import kotlin.test.Test
import kotlin.test.assertEquals

class NotificationArtworkBitmapLoaderTest {

    private val side = 320
    private val inset = 19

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

    private fun ArtworkSquareTransform.mapX(sourceX: Float): Float = sourceX * scale + translateX

    private fun ArtworkSquareTransform.mapY(sourceY: Float): Float = sourceY * scale + translateY
}
