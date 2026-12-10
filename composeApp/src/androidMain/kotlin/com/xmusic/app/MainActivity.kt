package com.xmusic.app

import android.Manifest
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
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.xmusic.app.storage.UserPreferencesStorage
import com.xmusic.app.storage.currentEpochMillis
import com.xmusic.core.player.AudioPlayerController
import com.xmusic.feature.discover.SongListViewModel
import org.koin.android.ext.android.inject
import org.koin.compose.koinInject

class MainActivity : ComponentActivity() {
    private val playerController: AudioPlayerController by inject()
    private val prefsStorage: UserPreferencesStorage by inject()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val appVersionName = readInstalledVersionName()
        setContent {
            val songListViewModel: SongListViewModel = koinInject()
            val detailState by songListViewModel.detailState.collectAsState()

            var showFullPlayer by remember { mutableStateOf(false) }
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

            App(
                onPickLocalScriptFile = { onContentLoaded ->
                    pendingFileCallback = onContentLoaded
                    filePickerLauncher.launch(arrayOf("*/*"))
                },
                showFullPlayer = showFullPlayer,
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

    override fun onStop() {
        super.onStop()
        val snapshot = playerController.captureSnapshot()
        if (snapshot.queue.isNotEmpty()) {
            prefsStorage.savePlaybackSnapshot(
                snapshot.copy(savedAtEpochMs = currentEpochMillis())
            )
        }
    }
}
