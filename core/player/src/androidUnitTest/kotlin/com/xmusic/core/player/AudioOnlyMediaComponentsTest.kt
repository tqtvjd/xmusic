package com.xmusic.core.player

import androidx.media3.extractor.amr.AmrExtractor
import androidx.media3.extractor.flac.FlacExtractor
import androidx.media3.extractor.mp3.Mp3Extractor
import androidx.media3.extractor.mp4.FragmentedMp4Extractor
import androidx.media3.extractor.mp4.Mp4Extractor
import androidx.media3.extractor.ogg.OggExtractor
import androidx.media3.extractor.ts.Ac3Extractor
import androidx.media3.extractor.ts.Ac4Extractor
import androidx.media3.extractor.ts.AdtsExtractor
import androidx.media3.extractor.wav.WavExtractor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AudioOnlyMediaComponentsTest {

    @Test
    fun `纯音频 ExtractorsFactory 应返回全部预期音频容器解析器且不含视频或字幕解析器`() {
        val factory = createAudioOnlyExtractorsFactory()
        val extractors = factory.createExtractors()

        val expectedClasses = listOf(
            Mp3Extractor::class,
            FlacExtractor::class,
            Mp4Extractor::class,
            FragmentedMp4Extractor::class,
            OggExtractor::class,
            WavExtractor::class,
            AdtsExtractor::class,
            Ac3Extractor::class,
            Ac4Extractor::class,
            AmrExtractor::class
        )

        assertEquals(expectedClasses.size, extractors.size)
        expectedClasses.forEachIndexed { index, expected ->
            assertEquals(expected, extractors[index]::class)
        }
        val names = extractors.map { it::class.java.name }
        assertTrue(names.none { it.contains(".mkv.") || it.contains(".avi.") || it.contains(".flv.") || it.contains(".text.") })
    }
}
