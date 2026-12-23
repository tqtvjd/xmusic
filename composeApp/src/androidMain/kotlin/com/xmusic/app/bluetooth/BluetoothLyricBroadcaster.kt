package com.xmusic.app.bluetooth

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.xmusic.app.storage.UserPreferencesViewModel
import com.xmusic.core.model.AppLogger
import com.xmusic.core.model.PlaybackStatus
import com.xmusic.core.model.Track
import com.xmusic.core.player.AudioPlayerController
import com.xmusic.core.player.AudioPlayerEngine
import com.xmusic.core.player.LyricController
import com.xmusic.core.player.LyricDemandSource
import com.xmusic.core.player.ProgressDemandSource
import com.xmusic.core.player.lyricOffsetKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

private data class BluetoothLyricSnapshot(
    val enabled: Boolean,
    val bluetoothConnected: Boolean,
    val track: Track?,
    val status: PlaybackStatus,
    val activeLineText: String?
)

/**
 * 蓝牙车载歌词推送器（AVRCP 元数据）：
 * - 通过 [AudioManager.registerAudioDeviceCallback] 零敏感权限检测蓝牙 A2DP / BLE 音频输出连接；
 * - 仅在开关开启、已连接蓝牙音频且处于播放/缓冲态时激活后台歌词与进度门控，
 *   通过 [AudioPlayerController.overrideSessionDisplayMetadata] 统一推送当前歌词行（自动适配换源歌曲且与封面补全零冲突）；
 * - 蓝牙断开、暂停、关闭开关或服务销毁时立即恢复原始曲目元数据。
 *   注：蓝牙推送期间 MediaSession 标题同步更新，通知栏/锁屏在蓝牙播放时亦会同步显示当前歌词。
 */
internal class BluetoothLyricBroadcaster(
    private val context: Context,
    private val scope: CoroutineScope,
    private val playerController: AudioPlayerController,
    private val playerEngine: AudioPlayerEngine,
    private val lyricController: LyricController,
    private val prefsViewModel: UserPreferencesViewModel,
    private val hasAcceptedAgreement: () -> Boolean,
    private val logger: AppLogger
) {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val mainHandler = Handler(Looper.getMainLooper())

    private val bluetoothConnectedFlow = MutableStateFlow(checkBluetoothAudioConnected())
    private val serviceRevisionFlow = MutableStateFlow(0L)
    private var deviceCallbackRegistered = false
    private var observeJob: Job? = null

    private var overriddenTrackKey: String? = null
    private var lastPushedLyric: String? = null
    private var demandsActive: Boolean = false

    private val audioDeviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
            refreshBluetoothConnection()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
            refreshBluetoothConnection()
        }
    }

    fun start() {
        if (observeJob?.isActive == true) return
        registerDeviceCallback()
        refreshBluetoothConnection()
        observeJob = scope.launch {
            combine(
                prefsViewModel.displayPreferences,
                bluetoothConnectedFlow,
                playerController.state,
                lyricController.state,
                serviceRevisionFlow
            ) { display, btConnected, playback, lyric, _ ->
                val track = playback.currentTrack
                // 严格校验 lyric.trackKey 与当前曲目一致，杜绝切歌瞬间将上一首歌词推到新歌
                val lyricsMatchTrack = track != null && lyric.trackKey == track.lyricOffsetKey()
                val activeText = if (lyricsMatchTrack) {
                    lyric.lyricLines
                        .getOrNull(lyric.activeLyricIndex)
                        ?.text
                        ?.trim()
                        ?.takeIf { it.isNotEmpty() }
                } else {
                    null
                }
                BluetoothLyricSnapshot(
                    enabled = display.bluetoothLyricEnabled,
                    bluetoothConnected = btConnected,
                    track = track,
                    status = playback.status,
                    activeLineText = activeText
                )
            }
                .distinctUntilChanged()
                .collect { snapshot ->
                    handleSnapshot(snapshot)
                }
        }
    }

    fun onServiceCreated() {
        serviceRevisionFlow.value += 1L
    }

    fun onServiceDestroyed() {
        updateDemands(active = false)
        overriddenTrackKey = null
        lastPushedLyric = null
        playerController.overrideSessionDisplayMetadata(null, null, null)
    }

    private fun handleSnapshot(snapshot: BluetoothLyricSnapshot) {
        // 允许弱网短暂 BUFFERING 保持门控与当前句不闪烁
        val activePlayback = snapshot.status == PlaybackStatus.PLAYING ||
            snapshot.status == PlaybackStatus.BUFFERING
        val shouldBroadcast = hasAcceptedAgreement() &&
            snapshot.enabled &&
            snapshot.bluetoothConnected &&
            snapshot.track != null &&
            activePlayback

        updateDemands(active = shouldBroadcast)

        if (!shouldBroadcast) {
            clearOverrideIfNeeded()
            return
        }

        val track = snapshot.track
        val trackKey = track.lyricOffsetKey()
        val lyricText = snapshot.activeLineText
        if (lyricText == null) {
            clearOverrideIfNeeded()
            return
        }
        if (overriddenTrackKey == trackKey && lastPushedLyric == lyricText) {
            return
        }

        overriddenTrackKey = trackKey
        lastPushedLyric = lyricText
        val subtitle = buildString {
            append(track.name)
            if (track.artist.isNotBlank()) {
                append(" - ")
                append(track.artist)
            }
        }
        playerController.overrideSessionDisplayMetadata(
            trackKey = trackKey,
            title = lyricText,
            artist = subtitle
        )
    }

    private fun clearOverrideIfNeeded() {
        if (overriddenTrackKey == null) return
        overriddenTrackKey = null
        lastPushedLyric = null
        playerController.overrideSessionDisplayMetadata(null, null, null)
    }

    private fun updateDemands(active: Boolean) {
        if (demandsActive == active) return
        demandsActive = active
        lyricController.setDemandActive(LyricDemandSource.BLUETOOTH_AVRCP, active)
        playerEngine.setProgressDemandActive(ProgressDemandSource.BLUETOOTH_AVRCP, active)
    }

    private fun registerDeviceCallback() {
        if (deviceCallbackRegistered) return
        runCatching {
            audioManager.registerAudioDeviceCallback(audioDeviceCallback, mainHandler)
            deviceCallbackRegistered = true
        }.onFailure {
            logger.w(TAG, "注册蓝牙音频设备监听失败: ${it.message}")
        }
    }

    private fun refreshBluetoothConnection() {
        bluetoothConnectedFlow.value = checkBluetoothAudioConnected()
    }

    private fun checkBluetoothAudioConnected(): Boolean {
        return runCatching {
            audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { device ->
                when (device.type) {
                    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> true
                    else -> Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && (
                        device.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                            device.type == AudioDeviceInfo.TYPE_BLE_SPEAKER
                        )
                }
            }
        }.getOrDefault(false)
    }

    private companion object {
        const val TAG = "BluetoothLyric"
    }
}
