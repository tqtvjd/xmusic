package com.xmusic.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.xmusic.feature.discover.SongListViewModel
import org.koin.compose.koinInject
import com.xmusic.app.agreement.AgreementDocument
import com.xmusic.app.storage.UserPreferencesStorage
import com.xmusic.core.player.AudioPlayerController
import org.koin.android.ext.android.get

internal const val ACTION_OPEN_CURRENT_TRACK = "com.xmusic.app.action.OPEN_CURRENT_TRACK"

class MainActivity : ComponentActivity() {

    private var playerOpenRequests by mutableStateOf(0)

    override fun onResume() {
        super.onResume()
        (application as XMusicApplication).playbackWidget.checkAdded()
    }

    override fun onDestroy() {
        // 任务结束时 Activity 和服务回调顺序因系统而异，旋转和普通退后台不处理。
        if (isFinishing && !isChangingConfigurations && isTaskRoot) {
            (application as XMusicApplication).playbackWidget.onTaskRemoved()
        }
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        (application as XMusicApplication).playbackWidget.reconcile()
        if (intent.action == ACTION_OPEN_CURRENT_TRACK) playerOpenRequests++
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        (application as XMusicApplication).playbackWidget.reconcile()
        val openedFromMedia = intent.action == ACTION_OPEN_CURRENT_TRACK
        if (openedFromMedia && savedInstanceState == null) playerOpenRequests++
        enableEdgeToEdge()
        val appVersionName = readInstalledVersionName()
        setContent {
            val songListViewModel: SongListViewModel = koinInject()
            val detailState by songListViewModel.detailState.collectAsState()

            var showFullPlayer by rememberSaveable { mutableStateOf(false) }

            LaunchedEffect(playerOpenRequests) {
                if (playerOpenRequests > 0) {
                    val preferences = get<UserPreferencesStorage>()
                    if (preferences.loadAcceptedAgreementVersion() < AgreementDocument.VERSION) return@LaunchedEffect
                    val snapshot = preferences.loadPlaybackSnapshot()
                    val currentTrack = get<AudioPlayerController>().state.value.currentTrack
                    showFullPlayer = currentTrack != null || snapshot?.queue?.isNotEmpty() == true
                }
            }
            var showFavorites by remember { mutableStateOf(false) }
            var showHistory by remember { mutableStateOf(false) }
            var showSettings by remember { mutableStateOf(false) }
            var showDisplaySettings by remember { mutableStateOf(false) }
            var showSourceManager by remember { mutableStateOf(false) }
            var showWebDavSettings by remember { mutableStateOf(false) }
            var showAgreementDocument by remember { mutableStateOf(false) }
            var pendingFileCallback by remember { mutableStateOf<((String) -> Unit)?>(null) }

            val notificationLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission()
            ) { _ -> }

            LaunchedEffect(Unit) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    val granted = ContextCompat.checkSelfPermission(
                        this@MainActivity,
                        Manifest.permission.POST_NOTIFICATIONS
                    ) == PackageManager.PERMISSION_GRANTED
                    if (!granted) {
                        notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
            }

            val filePickerLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocument()
            ) { uri ->
                val callback = pendingFileCallback
                pendingFileCallback = null
                if (uri != null && callback != null) {
                    val content = runCatching {
                        contentResolver.openInputStream(uri)?.use { stream ->
                            stream.bufferedReader(Charsets.UTF_8).readText()
                        }
                    }.getOrNull()
                    if (!content.isNullOrBlank()) {
                        callback(content)
                    }
                }
            }

            val hasOverlay = showFullPlayer ||
                showDisplaySettings ||
                showSourceManager ||
                showWebDavSettings ||
                showSettings ||
                showFavorites ||
                showHistory ||
                showAgreementDocument ||
                detailState.songList != null

            BackHandler(enabled = hasOverlay) {
                when {
                    showFullPlayer -> showFullPlayer = false
                    showDisplaySettings -> showDisplaySettings = false
                    showSourceManager -> showSourceManager = false
                    showWebDavSettings -> showWebDavSettings = false
                    showAgreementDocument -> showAgreementDocument = false
                    showSettings -> showSettings = false
                    showFavorites -> showFavorites = false
                    showHistory -> showHistory = false
                    detailState.songList != null -> songListViewModel.clearDetail()
                }
            }

            val widgetAdded by (application as XMusicApplication).playbackWidget.added.collectAsState()
            var allowBackgroundAutoStart by remember {
                mutableStateOf(BackgroundAutoStart.isAllowed(this@MainActivity))
            }
            App(
                widgetAdded = widgetAdded,
                onPinWidget = { expanded -> requestPlaybackWidget(expanded) },
                onOpenAutoStart = { openAutoStartSettings() },
                allowBackgroundAutoStart = allowBackgroundAutoStart,
                onToggleBackgroundAutoStart = { allowed ->
                    allowBackgroundAutoStart = allowed
                    BackgroundAutoStart.setAllowed(this@MainActivity, allowed)
                },
                onPickLocalScriptFile = { onContentLoaded ->
                    pendingFileCallback = onContentLoaded
                    filePickerLauncher.launch(arrayOf("*/*"))
                },
                showFullPlayer = showFullPlayer,
                allowAutoPlayOnLaunch = !openedFromMedia,
                onPlaybackControllerReady = (application as XMusicApplication).playbackWidget::attach,
                onShowFullPlayerChange = { showFullPlayer = it },
                showFavorites = showFavorites,
                onShowFavoritesChange = { showFavorites = it },
                showHistory = showHistory,
                onShowHistoryChange = { showHistory = it },
                showSettings = showSettings,
                onShowSettingsChange = { showSettings = it },
                showDisplaySettings = showDisplaySettings,
                onShowDisplaySettingsChange = { showDisplaySettings = it },
                showSourceManager = showSourceManager,
                onShowSourceManagerChange = { showSourceManager = it },
                showWebDavSettings = showWebDavSettings,
                onShowWebDavSettingsChange = { showWebDavSettings = it },
                showAgreementDocument = showAgreementDocument,
                onShowAgreementDocumentChange = { showAgreementDocument = it },
                appVersionName = appVersionName,
                onExitApp = { finish() }
            )
        }
    }

    @Suppress("DEPRECATION")
    private fun readInstalledVersionName(): String? = try {
        val packageInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0L))
        } else {
            packageManager.getPackageInfo(packageName, 0)
        }
        packageInfo.versionName
    } catch (_: PackageManager.NameNotFoundException) {
        null
    }
}
