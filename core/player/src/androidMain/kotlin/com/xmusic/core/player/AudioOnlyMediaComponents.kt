package com.xmusic.core.player

import android.content.Context
import android.net.Uri
import android.os.Handler
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.RenderersFactory
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.DefaultAudioOffloadSupportProvider
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.MediaCodecAudioRenderer
import androidx.media3.exoplayer.mediacodec.MediaCodecAdapter
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.metadata.MetadataOutput
import androidx.media3.exoplayer.metadata.MetadataRenderer
import androidx.media3.exoplayer.text.TextOutput
import androidx.media3.exoplayer.video.VideoRendererEventListener
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.flac.FlacExtractor
import androidx.media3.extractor.mp3.Mp3Extractor
import androidx.media3.extractor.mp4.FragmentedMp4Extractor
import androidx.media3.extractor.mp4.Mp4Extractor
import androidx.media3.extractor.ogg.OggExtractor
import androidx.media3.extractor.text.SubtitleParser
import androidx.media3.extractor.ts.Ac3Extractor
import androidx.media3.extractor.ts.Ac4Extractor
import androidx.media3.extractor.ts.AdtsExtractor
import androidx.media3.extractor.amr.AmrExtractor
import androidx.media3.extractor.wav.WavExtractor

/**
 * 创建仅包含音频容器解析器的 [ExtractorsFactory]，避免默认工厂拉入视频、字幕与传输流解析器。
 */
@OptIn(UnstableApi::class)
internal fun createAudioOnlyExtractorsFactory(): ExtractorsFactory =
    object : ExtractorsFactory {
        override fun createExtractors(): Array<Extractor> = arrayOf(
            Mp3Extractor(),
            FlacExtractor(),
            Mp4Extractor(SubtitleParser.Factory.UNSUPPORTED, Mp4Extractor.FLAG_EMIT_RAW_SUBTITLE_DATA),
            FragmentedMp4Extractor(
                SubtitleParser.Factory.UNSUPPORTED,
                FragmentedMp4Extractor.FLAG_EMIT_RAW_SUBTITLE_DATA
            ),
            OggExtractor(),
            WavExtractor(),
            AdtsExtractor(),
            Ac3Extractor(),
            Ac4Extractor(),
            AmrExtractor()
        )

        override fun createExtractors(
            uri: Uri,
            responseHeaders: MutableMap<String, MutableList<String>>
        ): Array<Extractor> = createExtractors()
    }

/**
 * 创建仅包含音频渲染器与元数据渲染器的 [RenderersFactory]，确保保留 Audio Offload 与硬件音效会话能力。
 */
@OptIn(UnstableApi::class)
internal fun createAudioOnlyRenderersFactory(context: Context): RenderersFactory {
    val appContext = context.applicationContext
    return RenderersFactory { eventHandler, _: VideoRendererEventListener, audioListener: AudioRendererEventListener, _: TextOutput, metadataOutput: MetadataOutput ->
        val audioSink = DefaultAudioSink.Builder(appContext)
            .setEnableFloatOutput(false)
            .setEnableAudioTrackPlaybackParams(false)
            .setAudioOffloadSupportProvider(DefaultAudioOffloadSupportProvider(appContext))
            .build()
        val audioRenderer = MediaCodecAudioRenderer(
            appContext,
            MediaCodecAdapter.Factory.getDefault(appContext),
            MediaCodecSelector.DEFAULT,
            false,
            eventHandler,
            audioListener,
            audioSink
        )
        val metadataRenderer = MetadataRenderer(metadataOutput, eventHandler.looper)
        arrayOf<Renderer>(audioRenderer, metadataRenderer)
    }
}
