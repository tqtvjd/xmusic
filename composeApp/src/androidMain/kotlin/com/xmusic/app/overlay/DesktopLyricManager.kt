package com.xmusic.app.overlay

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.view.Choreographer
import android.view.Gravity
import android.view.WindowManager
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.xmusic.app.PlaybackControls
import com.xmusic.app.R
import com.xmusic.app.storage.UserPreferencesViewModel
import com.xmusic.core.model.AppLogger
import com.xmusic.core.model.DesktopLyricPreferences
import com.xmusic.core.model.PlaybackStatus
import com.xmusic.core.player.AudioPlayerController
import com.xmusic.core.player.AudioPlayerEngine
import com.xmusic.core.player.LyricController
import com.xmusic.core.player.LyricDemandSource
import com.xmusic.core.player.LyricTimeline
import com.xmusic.core.player.ProgressDemandSource
import com.xmusic.core.player.findActiveLyricIndex
import androidx.compose.ui.graphics.toArgb
import com.xmusic.core.designsystem.theme.desktopLyricAccent
import com.xmusic.core.designsystem.theme.loadCoverSample
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * 驱动桌面歌词窗口状态同步的精简快照（不包含每 500ms 变化的 `positionMs`，
 * 避免拖拽回弹与锁定通知高频重发）。
 */
private data class DesktopLyricSyncSnapshot(
    val prefs: DesktopLyricPreferences,
    val showLyricRomaji: Boolean,
    val hasTrack: Boolean,
    val coverUrl: String?,
    val status: PlaybackStatus,
    val lyricTrackKey: String?,
    val lyricLineCount: Int,
    val lyricLoading: Boolean,
    val lyricOffsetMs: Long,
    val activeLyricIndex: Int
)

/**
 * Android 桌面悬浮歌词总控管理器：
 * - 订阅全局 [AudioPlayerController]、[LyricController] 与 [UserPreferencesViewModel]；
 * - 回到 XMusic 前台自动暂隐，退至桌面或其他应用自动浮现；
 * - 熄屏自动停止 `Choreographer` 帧循环与后台按需门控，零空转耗电；
 * - 锁定态启用 `FLAG_NOT_TOUCHABLE` 触摸穿透，并发送静默通知支持一键解锁。
 */
internal class DesktopLyricManager(
    private val context: Context,
    private val scope: CoroutineScope,
    private val playerController: AudioPlayerController,
    private val playerEngine: AudioPlayerEngine,
    private val playbackControls: PlaybackControls,
    private val lyricController: LyricController,
    private val prefsViewModel: UserPreferencesViewModel,
    private val openPlayerIntent: PendingIntent,
    private val hasAcceptedAgreement: () -> Boolean,
    private val logger: AppLogger
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    @Volatile
    private var appInForeground: Boolean = false

    @Volatile
    private var screenInteractive: Boolean = runCatching {
        (context.getSystemService(Context.POWER_SERVICE) as? PowerManager)?.isInteractive ?: true
    }.getOrDefault(true)

    /** 播放服务销毁后抑制窗口复活，直到服务重建或重新进入播放/缓冲态。 */
    @Volatile
    private var serviceDismissed: Boolean = false

    private var overlayView: DesktopLyricOverlayView? = null
    private var windowParams: WindowManager.LayoutParams? = null
    private var attached: Boolean = false
    private var frameLoopActive: Boolean = false
    private var isUserDragging: Boolean = false
    private var lockNotificationShown: Boolean = false
    private var observeJob: Job? = null
    private var coverJob: Job? = null
    private var sampledUrl: String? = null
    private var coverAccent: Long? = null
    private var screenReceiverRegistered: Boolean = false

    private var latestPrefs: DesktopLyricPreferences = prefsViewModel.displayPreferences.value.desktopLyric
    private var latestShowRomaji: Boolean = prefsViewModel.displayPreferences.value.showLyricRomaji

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    screenInteractive = false
                    mainHandler.post { syncWindowAndLoops() }
                }
                Intent.ACTION_SCREEN_ON -> {
                    screenInteractive = true
                    mainHandler.post { syncWindowAndLoops() }
                }
            }
        }
    }

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!frameLoopActive) return
            renderCurrentLyricFrame()
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    fun start(initialAppForeground: Boolean = appInForeground) {
        appInForeground = initialAppForeground
        if (observeJob?.isActive == true) {
            mainHandler.post { syncWindowAndLoops() }
            return
        }
        registerScreenReceiver()
        observeJob = scope.launch {
            combine(
                prefsViewModel.displayPreferences,
                playerController.state,
                lyricController.state
            ) { display, playback, lyric ->
                DesktopLyricSyncSnapshot(
                    prefs = display.desktopLyric,
                    showLyricRomaji = display.showLyricRomaji,
                    hasTrack = playback.currentTrack != null,
                    coverUrl = playback.currentTrack?.coverUrl,
                    status = playback.status,
                    lyricTrackKey = lyric.trackKey,
                    lyricLineCount = lyric.lyricLines.size,
                    lyricLoading = lyric.isLyricLoading,
                    lyricOffsetMs = lyric.lyricOffsetMs,
                    activeLyricIndex = lyric.activeLyricIndex
                )
            }
                .distinctUntilChanged()
                .collect { snapshot ->
                    latestPrefs = snapshot.prefs
                    latestShowRomaji = snapshot.showLyricRomaji
                    if (snapshot.status == PlaybackStatus.PLAYING ||
                        snapshot.status == PlaybackStatus.BUFFERING ||
                        snapshot.status == PlaybackStatus.LOADING
                    ) {
                        serviceDismissed = false
                    }
                    mainHandler.post { syncWindowAndLoops() }
                }
        }
    }

    fun setAppForeground(foreground: Boolean) {
        if (appInForeground == foreground) return
        appInForeground = foreground
        mainHandler.post { syncWindowAndLoops() }
    }

    fun onServiceCreated() {
        serviceDismissed = false
        mainHandler.post { syncWindowAndLoops() }
    }

    fun onServiceDestroyed() {
        serviceDismissed = true
        mainHandler.post {
            stopFrameLoop()
            detachWindow()
            cancelLockNotification()
            updateDemands(active = false)
        }
    }

    fun unlockFromNotification() {
        prefsViewModel.updateDesktopLyric { it.copy(locked = false) }
        mainHandler.post {
            Toast.makeText(context, "桌面歌词已解锁", Toast.LENGTH_SHORT).show()
            syncWindowAndLoops()
        }
    }

    fun disableFromNotification() {
        prefsViewModel.updateDesktopLyric { it.copy(enabled = false, locked = false) }
        mainHandler.post { syncWindowAndLoops() }
    }

    fun canDrawOverlays(): Boolean = Settings.canDrawOverlays(context)

    private fun registerScreenReceiver() {
        if (screenReceiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(screenReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                context.registerReceiver(screenReceiver, filter)
            }
            screenReceiverRegistered = true
        }.onFailure {
            logger.w(TAG, "注册熄屏监听失败: ${it.message}")
        }
    }

    private fun syncWindowAndLoops() {
        if (!hasAcceptedAgreement()) {
            stopFrameLoop()
            detachWindow()
            cancelLockNotification()
            updateDemands(active = false)
            return
        }

        val prefs = latestPrefs
        val playback = playerController.state.value
        val hasTrack = playback.currentTrack != null
        val permitted = canDrawOverlays()

        // 若用户在系统设置中撤销了悬浮窗权限，自动关闭开关并清理窗口，避免反复报错
        if (prefs.enabled && !permitted) {
            detachWindow()
            cancelLockNotification()
            updateDemands(active = false)
            prefsViewModel.updateDesktopLyric { it.copy(enabled = false, locked = false) }
            return
        }

        val hasLiveSession = hasTrack &&
            !serviceDismissed &&
            playback.status != PlaybackStatus.IDLE &&
            playback.status != PlaybackStatus.ERROR
        val shouldShowWindow = prefs.enabled && permitted && !appInForeground && hasLiveSession
        val demandsActive = shouldShowWindow && screenInteractive
        updateDemands(active = demandsActive)

        if (!shouldShowWindow) {
            stopFrameLoop()
            detachWindow()
            cancelLockNotification()
            return
        }

        ensureWindowAttached(prefs)
        val view = overlayView ?: return
        syncCover(playback.currentTrack?.coverUrl)
        view.applyPreferences(prefs, coverAccent)
        view.updatePlayingState(playback.status == PlaybackStatus.PLAYING)
        applyWindowFlagsAndPosition(prefs)

        if (prefs.locked) {
            showLockNotificationIfNeeded()
        } else {
            cancelLockNotification()
        }

        renderCurrentLyricFrame()
        if (screenInteractive && playback.status == PlaybackStatus.PLAYING) {
            startFrameLoop()
        } else {
            stopFrameLoop()
        }
    }

    private fun updateDemands(active: Boolean) {
        lyricController.setDemandActive(LyricDemandSource.DESKTOP_LYRIC, active)
        playerEngine.setProgressDemandActive(ProgressDemandSource.DESKTOP_LYRIC, active)
    }

    private fun ensureWindowAttached(prefs: DesktopLyricPreferences) {
        if (attached && overlayView != null) return
        val view = DesktopLyricOverlayView(context, createCallbacks())
        val screenHeight = currentScreenHeightPx()
        val initialY = (screenHeight * prefs.yFraction).toInt().coerceIn(minOverlayY(screenHeight), maxOverlayY(screenHeight))
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            buildWindowFlags(prefs.locked),
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = initialY
        }
        val added = runCatching {
            windowManager.addView(view, params)
            true
        }.getOrElse { error ->
            logger.e(TAG, "添加桌面歌词悬浮窗失败", error)
            false
        }
        if (added) {
            overlayView = view
            windowParams = params
            attached = true
        }
    }

    private fun applyWindowFlagsAndPosition(prefs: DesktopLyricPreferences) {
        val view = overlayView ?: return
        val params = windowParams ?: return
        val targetFlags = buildWindowFlags(prefs.locked)
        val screenHeight = currentScreenHeightPx()
        val targetY = (screenHeight * prefs.yFraction).toInt().coerceIn(minOverlayY(screenHeight), maxOverlayY(screenHeight))
        val flagsChanged = params.flags != targetFlags
        // 拖拽过程中绝不覆写 params.y，防止任何状态刷新将窗口拉回旧位置
        val yChanged = !isUserDragging && kotlin.math.abs(params.y - targetY) > 6
        if (!flagsChanged && !yChanged) return

        params.flags = targetFlags
        if (yChanged) params.y = targetY
        runCatching {
            windowManager.updateViewLayout(view, params)
        }.onFailure { error ->
            logger.w(TAG, "更新桌面歌词窗口布局失败: ${error.message}")
            detachWindow()
        }
    }

    private fun clampWindowPositionWithinScreen() {
        val view = overlayView ?: return
        val params = windowParams ?: return
        if (!attached || isUserDragging) return
        val screenHeight = currentScreenHeightPx()
        val preferredY = (screenHeight * latestPrefs.yFraction).toInt()
        val clampedY = preferredY.coerceIn(minOverlayY(screenHeight), maxOverlayY(screenHeight))
        if (clampedY == params.y) return
        params.y = clampedY
        runCatching { windowManager.updateViewLayout(view, params) }
    }

    // 仅在窗口可见且封面变化时采样。切歌和销毁窗口都会取消旧请求。
    private fun syncCover(url: String?) {
        if (sampledUrl == url) return
        coverJob?.cancel()
        sampledUrl = url
        if (url.isNullOrBlank()) {
            coverAccent = null
            return
        }
        // 等新封面解码完成再换色，避免快速切歌时闪过手动预设色。
        coverJob = scope.launch(Dispatchers.Main) {
            val sample = loadCoverSample(context, url)
            if (sampledUrl != url) return@launch
            coverAccent = sample?.let { desktopLyricAccent(it).toArgb().toLong() and 0xffffffffL }
            overlayView?.applyPreferences(latestPrefs, coverAccent)
        }
    }

    private fun detachWindow() {
        syncCover(null)
        stopFrameLoop()
        isUserDragging = false
        val view = overlayView ?: return
        view.releaseAnimations()
        if (attached) {
            runCatching { windowManager.removeViewImmediate(view) }
                .onFailure { logger.w(TAG, "移除桌面歌词悬浮窗异常: ${it.message}") }
        }
        overlayView = null
        windowParams = null
        attached = false
    }

    private fun startFrameLoop() {
        if (frameLoopActive || !attached) return
        frameLoopActive = true
        Choreographer.getInstance().postFrameCallback(frameCallback)
    }

    private fun stopFrameLoop() {
        if (!frameLoopActive) return
        frameLoopActive = false
        Choreographer.getInstance().removeFrameCallback(frameCallback)
    }

    private fun renderCurrentLyricFrame() {
        val view = overlayView ?: return
        val prefs = latestPrefs
        val playback = playerController.state.value
        val lyric = lyricController.state.value
        val track = playback.currentTrack

        val lines = lyric.lyricLines
        if (lines.isEmpty()) {
            val fallbackTitle = track?.name.orEmpty().ifBlank { "XMusic" }
            val fallbackSub = if (lyric.isLyricLoading) "正在加载歌词…" else track?.artist.orEmpty()
            view.updateLyrics(
                primaryText = fallbackTitle,
                secondaryText = fallbackSub,
                isWordByWord = false,
                sungCharCount = fallbackTitle.length.toFloat(),
                showDoubleLine = prefs.doubleLine && fallbackSub.isNotBlank()
            )
            return
        }

        val estimatedPosMs = if (playback.status == PlaybackStatus.PLAYING) {
            playerEngine.currentClockAnchor().estimatedPositionMs(SystemClock.elapsedRealtime())
        } else {
            playback.positionMs
        }
        val activeIndex = findActiveLyricIndex(lines, estimatedPosMs, lyric.lyricOffsetMs)
        val effectiveIndex = if (activeIndex in lines.indices) activeIndex else 0
        val currentLine = lines[effectiveIndex]
        val timeline = LyricTimeline(lyric.lyricOffsetMs)
        val progress = timeline.resolveLineProgress(lines, effectiveIndex, estimatedPosMs)

        val secondaryText = if (!prefs.doubleLine) {
            null
        } else if (prefs.showTranslation && !currentLine.translation.isNullOrBlank()) {
            currentLine.translation
        } else if (latestShowRomaji && !currentLine.romaji.isNullOrBlank()) {
            currentLine.romaji
        } else {
            lines.getOrNull(effectiveIndex + 1)?.text
        }

        view.updateLyrics(
            lineIndex = effectiveIndex,
            primaryText = currentLine.text,
            secondaryText = secondaryText,
            isWordByWord = progress.isWordByWord,
            sungCharCount = progress.sungCharCount,
            showDoubleLine = prefs.doubleLine
        )
    }

    private fun createCallbacks(): DesktopLyricCallbacks = object : DesktopLyricCallbacks {
        override fun onOpenPlayer() {
            runCatching { openPlayerIntent.send() }
                .onFailure { logger.w(TAG, "拉起播放页失败: ${it.message}") }
        }

        override fun onCloseDesktopLyric() {
            prefsViewModel.updateDesktopLyric { it.copy(enabled = false, locked = false) }
        }

        override fun onLockDesktopLyric() {
            prefsViewModel.updateDesktopLyric { it.copy(locked = true) }
            val canNotify = NotificationManagerCompat.from(context).areNotificationsEnabled()
            val message = if (canNotify) {
                "桌面歌词已锁定，可在通知栏或应用内解锁"
            } else {
                "桌面歌词已锁定（通知权限未开启，请回应用「设置 - 桌面歌词」解锁）"
            }
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }

        override fun onPrevious() {
            playbackControls.dispatch(PlaybackControls.Action.PREVIOUS, playerController)
        }

        override fun onTogglePlayPause() {
            val action = if (playerController.state.value.status == PlaybackStatus.PLAYING) {
                PlaybackControls.Action.PAUSE
            } else {
                PlaybackControls.Action.PLAY
            }
            playbackControls.dispatch(action, playerController)
        }

        override fun onNext() {
            playbackControls.dispatch(PlaybackControls.Action.NEXT, playerController)
        }

        override fun onFollowCover() {
            prefsViewModel.updateDesktopLyric { it.copy(followCover = true) }
        }

        override fun onSelectColor(colorArgb: Long) {
            prefsViewModel.updateDesktopLyric { it.copy(highlightColorArgb = colorArgb, followCover = false) }
        }

        override fun onStepFontSize(deltaSp: Int) {
            prefsViewModel.updateDesktopLyric { it.copy(fontSizeSp = it.fontSizeSp + deltaSp) }
        }

        override fun onDragStarted() {
            isUserDragging = true
        }

        override fun onDragBy(deltaYPx: Int) {
            val view = overlayView ?: return
            val params = windowParams ?: return
            isUserDragging = true
            val screenHeight = currentScreenHeightPx()
            val clamped = (params.y + deltaYPx).coerceIn(minOverlayY(screenHeight), maxOverlayY(screenHeight))
            if (clamped == params.y) return
            params.y = clamped
            runCatching { windowManager.updateViewLayout(view, params) }
        }

        override fun onDragFinished() {
            val params = windowParams
            isUserDragging = false
            if (params == null) return
            val screenHeight = currentScreenHeightPx().coerceAtLeast(1)
            val fraction = (params.y.toFloat() / screenHeight.toFloat())
            prefsViewModel.updateDesktopLyric { it.copy(yFraction = fraction) }
        }

        override fun onLayoutOrConfigChanged() {
            mainHandler.post { clampWindowPositionWithinScreen() }
        }
    }

    private fun buildWindowFlags(locked: Boolean): Int {
        var flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        if (locked) {
            flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        }
        return flags
    }

    private fun currentScreenHeightPx(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            windowManager.currentWindowMetrics.bounds.height()
        } else {
            context.resources.displayMetrics.heightPixels
        }.coerceAtLeast(1)
    }

    private fun minOverlayY(screenHeight: Int): Int = (screenHeight * DesktopLyricPreferences.MIN_Y_FRACTION).toInt()

    private fun maxOverlayY(screenHeight: Int): Int {
        val viewHeight = overlayView?.height?.takeIf { it > 0 } ?: (120 * context.resources.displayMetrics.density).toInt()
        return (screenHeight - viewHeight - (24 * context.resources.displayMetrics.density).toInt())
            .coerceAtLeast(minOverlayY(screenHeight))
    }

    private fun showLockNotificationIfNeeded() {
        if (lockNotificationShown) return
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        ensureNotificationChannel()
        val unlockIntent = PendingIntent.getBroadcast(
            context,
            REQ_UNLOCK,
            Intent(context, DesktopLyricActionReceiver::class.java).setAction(DesktopLyricActionReceiver.ACTION_UNLOCK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val disableIntent = PendingIntent.getBroadcast(
            context,
            REQ_DISABLE,
            Intent(context, DesktopLyricActionReceiver::class.java).setAction(DesktopLyricActionReceiver.ACTION_DISABLE),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification = NotificationCompat.Builder(context, LOCK_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle("桌面歌词已锁定")
            .setContentText("点击此处一键解锁，恢复拖动与播控")
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(unlockIntent)
            .addAction(0, "解锁", unlockIntent)
            .addAction(0, "关闭桌面歌词", disableIntent)
            .build()
        runCatching {
            notificationManager.notify(LOCK_NOTIFICATION_ID, notification)
            lockNotificationShown = true
        }.onFailure {
            logger.w(TAG, "发送桌面歌词解锁通知失败: ${it.message}")
        }
    }

    private fun cancelLockNotification() {
        if (!lockNotificationShown) return
        lockNotificationShown = false
        runCatching { notificationManager.cancel(LOCK_NOTIFICATION_ID) }
    }

    private fun ensureNotificationChannel() {
        val existing = notificationManager.getNotificationChannel(LOCK_CHANNEL_ID)
        if (existing != null) return
        val channel = NotificationChannel(
            LOCK_CHANNEL_ID,
            "桌面歌词控制",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "桌面歌词锁定时提供一键解锁入口"
            setShowBadge(false)
            setSound(null, null)
            enableVibration(false)
        }
        notificationManager.createNotificationChannel(channel)
    }

    private companion object {
        const val TAG = "DesktopLyricManager"
        const val LOCK_CHANNEL_ID = "xmusic_desktop_lyric_lock"
        const val LOCK_NOTIFICATION_ID = 4102
        const val REQ_UNLOCK = 41021
        const val REQ_DISABLE = 41022
    }
}
