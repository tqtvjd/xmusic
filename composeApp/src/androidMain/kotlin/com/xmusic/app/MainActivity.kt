package com.xmusic.app

import android.Manifest
import android.provider.DocumentsContract
import androidx.compose.runtime.CompositionLocalProvider
import com.xmusic.core.designsystem.theme.LocalAvailableFestivalSkin
import com.xmusic.core.designsystem.theme.SkinRepository
import com.xmusic.feature.settings.UpdateDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.xmusic.core.network.UpdateRoute
import com.xmusic.feature.discover.ArtistAlbumDetailViewModel
import com.xmusic.feature.discover.SongListViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.compose.koinInject
import com.xmusic.feature.settings.AgreementDocument
import com.xmusic.feature.settings.BackgroundProtectionStatus
import com.xmusic.app.storage.UserPreferencesStorage
import com.xmusic.app.storage.UserPreferencesViewModel
import com.xmusic.app.local.LocalMusicStorage
import com.xmusic.app.local.LocalMusicViewModel
import com.xmusic.core.model.LocalSafFolder
import com.xmusic.core.model.ThemeMode
import com.xmusic.feature.sync.MAX_IMPORT_RAW_BYTES
import com.xmusic.core.player.AudioPlayerController
import com.xmusic.core.player.AudioPlayerEngine
import org.koin.core.component.KoinComponent
import org.koin.core.component.get

internal const val ACTION_OPEN_CURRENT_TRACK = "com.xmusic.app.action.OPEN_CURRENT_TRACK"
private const val MAX_SCRIPT_FILE_BYTES = 2 * 1024 * 1024

class MainActivity : ComponentActivity(), KoinComponent {

    private var playerOpenRequests by mutableStateOf(0)
    private var isInForeground by mutableStateOf(true)
    private var hasMediaStoreAudioPermission by mutableStateOf(false)
    private var backgroundProtectionStatus by mutableStateOf(BackgroundProtectionStatus())

    private val batteryOptimizationLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        backgroundProtectionStatus = readBackgroundProtectionStatus()
    }

    private val overlayPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        if (Settings.canDrawOverlays(this)) {
            (application as XMusicApplication).ensureDesktopLyricStartedIfConsented()
            get<UserPreferencesViewModel>().updateDesktopLyric { it.copy(enabled = true, locked = false) }
            android.widget.Toast.makeText(
                this,
                "已开启桌面歌词，退至后台自动显示",
                android.widget.Toast.LENGTH_SHORT
            ).show()
        } else {
            android.widget.Toast.makeText(
                this,
                "未授予悬浮窗权限，桌面歌词未开启",
                android.widget.Toast.LENGTH_SHORT
            ).show()
        }
    }

    override fun onStart() {
        super.onStart()
        isInForeground = true
        runCatching { get<AudioPlayerEngine>().setUiForeground(true) }
        (application as XMusicApplication).setAppForegroundForDesktopLyric(true)
    }

    override fun onStop() {
        isInForeground = false
        runCatching { get<AudioPlayerEngine>().setUiForeground(false) }
        (application as XMusicApplication).setAppForegroundForDesktopLyric(false)
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        (application as XMusicApplication).playbackWidget.checkAdded()
        backgroundProtectionStatus = readBackgroundProtectionStatus()
        syncLocalAudioPermissionState(autoRescanIfNewlyGranted = true)
    }

    private fun localAudioPermission(): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }

    private fun hasLocalAudioPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, localAudioPermission()) == PackageManager.PERMISSION_GRANTED

    private fun isLocalAudioPermissionPermanentlyDenied(): Boolean {
        if (hasLocalAudioPermission()) return false
        val asked = runCatching { get<LocalMusicStorage>().loadPermissionAskedBefore() }.getOrDefault(false)
        return asked && !shouldShowRequestPermissionRationale(localAudioPermission())
    }

    private fun syncLocalAudioPermissionState(autoRescanIfNewlyGranted: Boolean) {
        val granted = hasLocalAudioPermission()
        hasMediaStoreAudioPermission = granted
        runCatching {
            get<LocalMusicViewModel>().syncPermissionState(
                granted = granted,
                isPermanentlyDenied = isLocalAudioPermissionPermanentlyDenied(),
                autoRescanIfNewlyGranted = autoRescanIfNewlyGranted
            )
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            // 部分厂商 ROM 的透明系统电池优化对话框关闭时不会重新走 onResume，聚焦恢复时补刷一次状态
            backgroundProtectionStatus = readBackgroundProtectionStatus()
        }
    }

    private fun handleBluetoothLyricToggle(enable: Boolean) {
        val prefsVm = get<UserPreferencesViewModel>()
        prefsVm.setBluetoothLyricEnabled(enable)
        if (enable) {
            (application as XMusicApplication).ensureBluetoothLyricStartedIfConsented()
        }
        android.widget.Toast.makeText(
            this,
            if (enable) "已开启蓝牙车载歌词推送" else "已关闭蓝牙车载歌词推送",
            android.widget.Toast.LENGTH_SHORT
        ).show()
    }

    private fun handleDesktopLyricToggle(enable: Boolean) {
        val prefsVm = get<UserPreferencesViewModel>()
        if (!enable) {
            prefsVm.updateDesktopLyric { it.copy(enabled = false, locked = false) }
            android.widget.Toast.makeText(this, "已关闭桌面歌词", android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        if (Settings.canDrawOverlays(this)) {
            (application as XMusicApplication).ensureDesktopLyricStartedIfConsented()
            prefsVm.updateDesktopLyric { it.copy(enabled = true) }
            android.widget.Toast.makeText(
                this,
                "已开启桌面歌词，退至后台自动显示",
                android.widget.Toast.LENGTH_SHORT
            ).show()
            return
        }
        android.widget.Toast.makeText(
            this,
            "请授予悬浮窗权限以显示桌面歌词",
            android.widget.Toast.LENGTH_LONG
        ).show()
        runCatching {
            overlayPermissionLauncher.launch(
                Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                )
            )
        }.onFailure {
            android.widget.Toast.makeText(
                this,
                "无法打开系统悬浮窗设置，请在系统设置中手动授权",
                android.widget.Toast.LENGTH_LONG
            ).show()
        }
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
        backgroundProtectionStatus = readBackgroundProtectionStatus()
        val appVersionName = readInstalledVersionName()
        setContent {
            val userPrefsViewModel: UserPreferencesViewModel = koinInject()
            val displayPrefs by userPrefsViewModel.displayPreferences.collectAsState()
            val systemDark = isSystemInDarkTheme()
            val useDarkTheme = when (displayPrefs.themeMode) {
                ThemeMode.SYSTEM -> systemDark
                ThemeMode.LIGHT -> false
                ThemeMode.DARK, ThemeMode.AMOLED -> true
            }
            var detailLightIcons by remember { mutableStateOf<Boolean?>(null) }
            val skinRepository: SkinRepository = koinInject()
            val activeSkin by skinRepository.activeSkin.collectAsState()
            val songListViewModel: SongListViewModel = koinInject()
            val detailState by songListViewModel.detailState.collectAsState()
            val artistAlbumDetailViewModel: ArtistAlbumDetailViewModel = koinInject()
            val playerDetails: ArtistAlbumDetailViewModel = koinInject(org.koin.core.qualifier.named("playerDetails"))
            val playerDetailsState by playerDetails.uiState.collectAsState()
            val artistAlbumState by artistAlbumDetailViewModel.uiState.collectAsState()

            var showFullPlayer by rememberSaveable { mutableStateOf(false) }
            var dockPanelExpanded by remember { mutableStateOf(false) }

            LaunchedEffect(playerOpenRequests) {
                if (playerOpenRequests > 0) {
                    val preferences = get<UserPreferencesStorage>()
                    if (preferences.loadAcceptedAgreementVersion() < AgreementDocument.VERSION) return@LaunchedEffect
                    val snapshot = preferences.loadPlaybackSnapshot()
                    val currentTrack = get<AudioPlayerController>().state.value.currentTrack
                    showFullPlayer = currentTrack != null || snapshot?.queue?.isNotEmpty() == true
                }
            }
            var showFavorites by rememberSaveable { mutableStateOf(false) }
            var showHistory by rememberSaveable { mutableStateOf(false) }
            var showCachedAudio by rememberSaveable { mutableStateOf(false) }
            var showLocalMusic by rememberSaveable { mutableStateOf(false) }
            var showSearch by rememberSaveable { mutableStateOf(false) }
            var showSettings by rememberSaveable { mutableStateOf(false) }
            var showDisplaySettings by rememberSaveable { mutableStateOf(false) }
            var showSkinSettings by rememberSaveable { mutableStateOf(false) }
            var showBackgroundProtection by rememberSaveable { mutableStateOf(false) }
            var showAudioEffects by rememberSaveable { mutableStateOf(false) }
            var audioEffectsFromPlayer by rememberSaveable { mutableStateOf(false) }
            var showSourceManager by rememberSaveable { mutableStateOf(false) }
            var showWebDavSettings by rememberSaveable { mutableStateOf(false) }
            var showLocalBackup by rememberSaveable { mutableStateOf(false) }
            var showAgreementDocument by rememberSaveable { mutableStateOf(false) }
            var detailSearchBackIntercept by remember { mutableStateOf(false) }
            var detailSearchCloseSignal by remember { mutableStateOf(0) }
            var pendingFileCallback by remember { mutableStateOf<((String?) -> Unit)?>(null) }
            var pendingBackupImportCallback by remember { mutableStateOf<((ByteArray?) -> Unit)?>(null) }
            var pendingBackupExport by remember { mutableStateOf<Pair<ByteArray, (Boolean?) -> Unit>?>(null) }

            var notificationPermissionRequested by rememberSaveable { mutableStateOf(false) }

            val localMusicVm: LocalMusicViewModel = koinInject()
            val localAudioPermissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission()
            ) { granted ->
                hasMediaStoreAudioPermission = granted
                val rationale = shouldShowRequestPermissionRationale(localAudioPermission())
                localMusicVm.onMediaStorePermissionResult(
                    granted = granted,
                    shouldShowRationale = rationale
                )
                if (!granted && localMusicVm.state.value.settings.safFolders.isNotEmpty()) {
                    android.widget.Toast.makeText(
                        this@MainActivity,
                        "未授予全局音频权限，已保留现有 SAF 文件夹曲库",
                        android.widget.Toast.LENGTH_SHORT
                    ).show()
                }
            }
            val safFolderLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocumentTree()
            ) { treeUri ->
                if (treeUri == null) return@rememberLauncherForActivityResult
                val persisted = runCatching {
                    contentResolver.takePersistableUriPermission(
                        treeUri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                    true
                }.getOrDefault(false)
                if (!persisted) {
                    android.widget.Toast.makeText(
                        this@MainActivity,
                        "无法获取该文件夹的持久访问权限，请重新选择",
                        android.widget.Toast.LENGTH_SHORT
                    ).show()
                    return@rememberLauncherForActivityResult
                }
                val docId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull().orEmpty()
                val rawPath = docId.substringAfter(':', docId).trim('/')
                val displayPath = if (rawPath.isBlank()) "/SAF" else "/$rawPath"
                val displayName = displayPath.substringAfterLast('/').ifBlank { "已选文件夹" }
                localMusicVm.onSafFolderSelected(
                    LocalSafFolder(
                        uri = treeUri.toString(),
                        displayName = displayName,
                        displayPath = displayPath
                    )
                )
            }
            LaunchedEffect(Unit) {
                syncLocalAudioPermissionState(autoRescanIfNewlyGranted = false)
            }

            val notificationLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission()
            ) { _ ->
                notificationPermissionRequested = true
                backgroundProtectionStatus = readBackgroundProtectionStatus()
            }

            LaunchedEffect(Unit) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    // 合规门禁：首启许可协议未同意前不提前弹出系统权限申请框
                    val accepted = get<UserPreferencesStorage>()
                        .loadAcceptedAgreementVersion() >= AgreementDocument.VERSION
                    if (!accepted) return@LaunchedEffect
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
                    lifecycleScope.launch {
                        val content = withContext(Dispatchers.IO) {
                            runCatching {
                                contentResolver.openInputStream(uri)?.use { stream ->
                                    val output = java.io.ByteArrayOutputStream()
                                    val buffer = ByteArray(8192)
                                    var total = 0
                                    while (true) {
                                        val read = stream.read(buffer)
                                        if (read < 0) break
                                        total += read
                                        if (total > MAX_SCRIPT_FILE_BYTES) {
                                            return@use null
                                        }
                                        output.write(buffer, 0, read)
                                    }
                                    output.toByteArray().toString(Charsets.UTF_8)
                                }
                            }.getOrNull()
                        }
                        callback(content)
                    }
                }
            }

            val backupImportLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocument()
            ) { uri ->
                val callback = pendingBackupImportCallback
                pendingBackupImportCallback = null
                if (uri != null && callback != null) {
                    lifecycleScope.launch {
                        val bytes = withContext(Dispatchers.IO) {
                            runCatching {
                                contentResolver.openInputStream(uri)?.use { stream ->
                                    val output = java.io.ByteArrayOutputStream()
                                    val buffer = ByteArray(8192)
                                    var total = 0
                                    while (true) {
                                        val read = stream.read(buffer)
                                        if (read < 0) break
                                        total += read
                                        output.write(buffer, 0, read)
                                        // 读满上限 + 1 字节即提前截断，交由上层提示超限，避免大文件 OOM
                                        if (total > MAX_IMPORT_RAW_BYTES) break
                                    }
                                    output.toByteArray()
                                }
                            }.getOrNull()
                        }
                        callback(bytes)
                    }
                }
            }

            val backupExportLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.CreateDocument("*/*")
            ) { uri ->
                val exportTask = pendingBackupExport
                pendingBackupExport = null
                if (exportTask == null) return@rememberLauncherForActivityResult
                val (bytes, onResult) = exportTask
                if (uri == null) {
                    onResult(null)
                    return@rememberLauncherForActivityResult
                }
                lifecycleScope.launch {
                    val saved = withContext(Dispatchers.IO) {
                        runCatching {
                            contentResolver.openOutputStream(uri)?.use { output ->
                                output.write(bytes)
                                output.flush()
                                true
                            } ?: false
                        }.getOrDefault(false)
                    }
                    onResult(saved)
                }
            }

            val effectiveSkin = activeSkin?.takeIf { it.id == displayPrefs.skinId }
            val darkPlayer = showFullPlayer && !showAudioEffects && playerDetailsState.activePage == null
            val effectiveDarkStatusBar = darkPlayer || (detailLightIcons
                ?: effectiveSkin?.prefersLightStatusBarIcons(useDarkTheme) ?: useDarkTheme)
            val darkNavigation = useDarkTheme || darkPlayer
            DisposableEffect(effectiveDarkStatusBar, darkNavigation) {
                enableEdgeToEdge(
                    statusBarStyle = if (effectiveDarkStatusBar) {
                        SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                    },
                    navigationBarStyle = if (darkNavigation) {
                        SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                    }
                )
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    window.isNavigationBarContrastEnforced = false
                }
                onDispose {}
            }

            val hasOverlay = showAudioEffects ||
                showFullPlayer ||
                showSearch ||
                showDisplaySettings ||
                showSkinSettings ||
                showBackgroundProtection ||
                showSourceManager ||
                showWebDavSettings ||
                showLocalBackup ||
                showSettings ||
                showFavorites ||
                showHistory ||
                showCachedAudio ||
                showLocalMusic ||
                showAgreementDocument ||
                detailState.songList != null ||
                artistAlbumState.activePage != null ||
                artistAlbumState.pendingArtistPickerTrack != null

            BackHandler(enabled = hasOverlay || dockPanelExpanded) {
                when {
                    showAudioEffects -> showAudioEffects = false
                    showFullPlayer && playerDetails.handleBack() -> Unit
                    showFullPlayer -> showFullPlayer = false
                    showDisplaySettings -> showDisplaySettings = false
                    showSkinSettings -> showSkinSettings = false
                    showBackgroundProtection -> showBackgroundProtection = false
                    showSourceManager -> showSourceManager = false
                    showWebDavSettings -> showWebDavSettings = false
                    showLocalBackup -> showLocalBackup = false
                    showAgreementDocument -> showAgreementDocument = false
                    showCachedAudio -> showCachedAudio = false
                    showSettings -> showSettings = false
                    artistAlbumState.pendingArtistPickerTrack != null || artistAlbumState.activePage != null ->
                        artistAlbumDetailViewModel.handleBack()
                    showFavorites -> showFavorites = false
                    showHistory -> showHistory = false
                    showLocalMusic -> showLocalMusic = false
                    detailState.songList != null && detailSearchBackIntercept -> detailSearchCloseSignal++
                    detailState.songList != null -> songListViewModel.clearDetail()
                    showSearch -> showSearch = false
                    dockPanelExpanded -> dockPanelExpanded = false
                }
            }

            val widgetAdded by (application as XMusicApplication).playbackWidget.added.collectAsState()
            CompositionLocalProvider(LocalAvailableFestivalSkin provides effectiveSkin) {
                App(
                    isAppForeground = isInForeground,
                    widgetAdded = widgetAdded,
                    onPinWidget = { expanded -> requestPlaybackWidget(expanded) },
                    onRequestDesktopLyricToggle = ::handleDesktopLyricToggle,
                    onRequestBluetoothLyricToggle = ::handleBluetoothLyricToggle,
                    backgroundProtectionStatus = backgroundProtectionStatus,
                    onOpenBatteryOptimization = {
                        openBatteryOptimizationSettings(
                            alreadyIgnored = backgroundProtectionStatus.batteryOptimizationIgnored,
                            launchForResult = { intent ->
                                try {
                                    batteryOptimizationLauncher.launch(intent)
                                    true
                                } catch (_: RuntimeException) {
                                    false
                                }
                            }
                        )
                    },
                    onOpenNotificationSettings = {
                        val canRequestRuntime = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                            ContextCompat.checkSelfPermission(
                                this@MainActivity,
                                Manifest.permission.POST_NOTIFICATIONS
                            ) != PackageManager.PERMISSION_GRANTED &&
                            (!notificationPermissionRequested ||
                                shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS))
                        if (canRequestRuntime) {
                            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            openAppNotificationSettings()
                        }
                    },
                    onOpenBackgroundAutoStart = {
                        // 后台播放保护页仅跳转系统自启动管理，不静默启用桌面挂件的开机广播自愈
                        openAutoStartSettings()
                    },
                    onOpenAppInfo = { openAppInfoSettings() },
                    onOpenAutoStart = {
                        // 入口在「桌面播放挂件」弹窗：先落应用内的自启动意图，再跳系统自启动设置
                        BackgroundAutoStart.allow(this@MainActivity)
                        openAutoStartSettings()
                    },
                    onShowToast = { message ->
                        android.widget.Toast.makeText(this@MainActivity, message, android.widget.Toast.LENGTH_SHORT).show()
                    },
                    onOpenCaptivePortalSettings = {
                        runCatching {
                            startActivity(Intent(Settings.ACTION_WIFI_SETTINGS))
                        }.onFailure {
                            android.widget.Toast.makeText(
                                this@MainActivity,
                                "无法打开系统 Wi-Fi 设置，请手动前往设置完成认证",
                                android.widget.Toast.LENGTH_SHORT
                            ).show()
                        }
                    },
                    onPickLocalScriptFile = { onContentLoaded ->
                        pendingFileCallback = onContentLoaded
                        filePickerLauncher.launch(arrayOf("*/*"))
                    },
                    onPickBackupFile = { onBytesLoaded ->
                        pendingBackupImportCallback = onBytesLoaded
                        backupImportLauncher.launch(arrayOf("*/*"))
                    },
                    onSaveBackupFile = { fileName, bytes, onResult ->
                        pendingBackupExport = bytes to onResult
                        backupExportLauncher.launch(fileName)
                    },
                    showFullPlayer = showFullPlayer,
                    dockPanelExpanded = dockPanelExpanded,
                    onDockPanelExpandedChange = { dockPanelExpanded = it },
                    allowAutoPlayOnLaunch = !openedFromMedia,
                    onPlaybackControllerReady = (application as XMusicApplication).playbackWidget::attach,
                    onShowFullPlayerChange = { showFullPlayer = it },
                    showFavorites = showFavorites,
                    onShowFavoritesChange = { showFavorites = it },
                    showHistory = showHistory,
                    showSearch = showSearch,
                    onShowSearchChange = { showSearch = it },
                    onShowHistoryChange = { showHistory = it },
                    showCachedAudio = showCachedAudio,
                    onShowCachedAudioChange = { showCachedAudio = it },
                    showLocalMusic = showLocalMusic,
                    onShowLocalMusicChange = { showLocalMusic = it },
                    hasMediaStoreAudioPermission = hasMediaStoreAudioPermission,
                    onRequestMediaStoreAudioPermission = {
                        localMusicVm.requestMediaStoreScan(
                            currentlyGranted = hasLocalAudioPermission(),
                            shouldShowRationale = shouldShowRequestPermissionRationale(localAudioPermission())
                        )
                    },
                    onTriggerMediaStorePermissionPrompt = {
                        localAudioPermissionLauncher.launch(localAudioPermission())
                    },
                    onRequestSafFolder = {
                        runCatching { safFolderLauncher.launch(null) }
                            .onFailure {
                                android.widget.Toast.makeText(
                                    this@MainActivity,
                                    "无法打开系统文件夹选择器",
                                    android.widget.Toast.LENGTH_SHORT
                                ).show()
                            }
                    },
                    showSettings = showSettings,
                    onShowSettingsChange = { showSettings = it },
                    showDisplaySettings = showDisplaySettings,
                    onShowDisplaySettingsChange = { showDisplaySettings = it },
                    showSkinSettings = showSkinSettings,
                    onShowSkinSettingsChange = { showSkinSettings = it },
                    showBackgroundProtection = showBackgroundProtection,
                    onShowBackgroundProtectionChange = { showBackgroundProtection = it },
                    showAudioEffects = showAudioEffects,
                    audioEffectsFromPlayer = audioEffectsFromPlayer,
                    onShowAudioEffectsChange = { visible, fromPlayer ->
                        showAudioEffects = visible
                        if (visible) audioEffectsFromPlayer = fromPlayer
                    },
                    showSourceManager = showSourceManager,
                    onShowSourceManagerChange = { showSourceManager = it },
                    showWebDavSettings = showWebDavSettings,
                    onShowWebDavSettingsChange = { showWebDavSettings = it },
                    showLocalBackup = showLocalBackup,
                    onShowLocalBackupChange = { showLocalBackup = it },
                    showAgreementDocument = showAgreementDocument,
                    onShowAgreementDocumentChange = { showAgreementDocument = it },
                    detailSearchCloseSignal = detailSearchCloseSignal,
                    onDetailSearchBackInterceptChange = { detailSearchBackIntercept = it },
                    onDetailLightIconsChange = { detailLightIcons = it },
                    appVersionName = appVersionName,
                    springInviteDialog = { dismiss, settings -> SpringInviteDialog(dismiss, settings) },
                    updateDialog = { state, dismiss, skip, select, retry ->
                        UpdateDialog(state, appVersionName.orEmpty(), dismiss, skip, select, retry) { url ->
                            openRelease(url, dismiss)
                        }
                    },
                    onOpenExternalUrl = ::openExternalUrl,
                    onExitApp = { finish() }
                )
            }
        }
    }

    private fun openExternalUrl(url: String) {
        val trimmed = url.trim()
        if (!trimmed.startsWith("https://", ignoreCase = true) &&
            !trimmed.startsWith("http://", ignoreCase = true)
        ) {
            android.widget.Toast.makeText(this, "链接协议不受支持", android.widget.Toast.LENGTH_LONG).show()
            return
        }
        val intent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse(trimmed))
            .addCategory(Intent.CATEGORY_BROWSABLE)
        try {
            startActivity(intent)
        } catch (error: RuntimeException) {
            if (error !is android.content.ActivityNotFoundException && error !is SecurityException) throw error
            android.widget.Toast.makeText(this, "无法打开浏览器，请检查浏览器设置", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    private fun openRelease(url: String, dismiss: () -> Unit) {
        if (!UpdateRoute.isAllowedDownloadUrl(url)) {
            android.widget.Toast.makeText(this, "下载地址未通过安全校验", android.widget.Toast.LENGTH_LONG).show()
            return
        }
        val intent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url))
            .addCategory(Intent.CATEGORY_BROWSABLE)
        try {
            startActivity(intent)
            dismiss()
        } catch (error: RuntimeException) {
            if (error !is android.content.ActivityNotFoundException && error !is SecurityException) throw error
            android.widget.Toast.makeText(this, "无法打开浏览器，请检查浏览器设置", android.widget.Toast.LENGTH_LONG).show()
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
