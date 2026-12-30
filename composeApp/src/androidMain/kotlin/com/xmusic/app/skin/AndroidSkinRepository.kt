package com.xmusic.app.skin

import android.content.Context
import com.xmusic.app.readBundledSkin
import com.xmusic.core.designsystem.theme.FestivalSkin
import com.xmusic.core.designsystem.theme.SkinRepository
import com.xmusic.core.designsystem.theme.evictSkinBitmapCache
import com.xmusic.core.model.AppLogger
import com.xmusic.core.model.InstalledSkinRecord
import com.xmusic.core.model.MissingSkinHint
import com.xmusic.core.model.SkinIndex
import com.xmusic.core.model.SkinIndexEntry
import com.xmusic.core.model.SkinInstallState
import com.xmusic.core.model.SkinPublishStatus
import com.xmusic.core.model.SkinReleaseSchedule
import com.xmusic.core.model.SkinSchemaConstants
import com.xmusic.core.model.SkinVersionComparator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

private const val TAG = "AndroidSkinRepository"
private const val REFRESH_COOLDOWN_MS = 30_000L

/**
 * Android 皮肤下载、安全解压、原子安装与离线管理仓库。
 */
class AndroidSkinRepository(
    private val context: Context,
    private val appVersionName: String?,
    private val currentSkinIdProvider: () -> String,
    private val onSkinIdPersist: (String) -> Unit,
    private val scope: CoroutineScope,
    private val logger: AppLogger,
    private val remoteIndexUrl: String? = null
) : SkinRepository {

    private val json = Json { ignoreUnknownKeys = true; prettyPrint = false }
    private val rootDir = File(context.filesDir, "skins")
    private val tmpDir = File(rootDir, ".tmp")
    private val stagingDir = File(rootDir, ".staging")
    private val installedFile = File(rootDir, "installed.json")
    private val indexCacheFile = File(rootDir, "index_cache.json")
    private val storageMutex = Mutex()
    private val refreshMutex = Mutex()

    private val inFlightJobs = ConcurrentHashMap<String, Job>()
    private val activeWorkPrefixes = ConcurrentHashMap.newKeySet<String>()
    private val installedRecords = LinkedHashMap<String, InstalledSkinRecord>()
    @Volatile
    private var bundledFallback: FestivalSkin? = null
    @Volatile
    private var lastRefreshSuccessMs: Long = 0L

    private val _entries = MutableStateFlow(listOf(builtinEntry()))
    override val entries: StateFlow<List<SkinIndexEntry>> = _entries.asStateFlow()

    private val _installStates = MutableStateFlow<Map<String, SkinInstallState>>(
        mapOf(SkinSchemaConstants.BUILTIN_SKIN_ID to SkinInstallState.Active(1, false, removable = false))
    )
    override val installStates: StateFlow<Map<String, SkinInstallState>> = _installStates.asStateFlow()

    private val _activeSkin = MutableStateFlow<FestivalSkin?>(null)
    override val activeSkin: StateFlow<FestivalSkin?> = _activeSkin.asStateFlow()

    private val _localPreviewUris = MutableStateFlow<Map<String, String>>(emptyMap())
    override val localPreviewUris: StateFlow<Map<String, String>> = _localPreviewUris.asStateFlow()

    private val _missingSkinHint = MutableStateFlow<MissingSkinHint?>(null)
    override val missingSkinHint: StateFlow<MissingSkinHint?> = _missingSkinHint.asStateFlow()

    private val _isOffline = MutableStateFlow(false)
    override val isOffline: StateFlow<Boolean> = _isOffline.asStateFlow()

    private val initJob: Job = scope.launch(Dispatchers.IO) {
        initializeOfflineState()
    }

    private suspend fun initializeOfflineState() {
        val snapshot = storageMutex.withLock {
            rootDir.mkdirs()
            tmpDir.mkdirs()
            stagingDir.mkdirs()
            val changed = loadInstalledLocked()
            cleanOrphansLocked()
            if (changed) persistInstalledLocked()
            installedRecords.toMap()
        }
        bundledFallback = runCatching { context.assets.readBundledSkin() }.getOrNull()
        val cachedOrBundled = loadCachedIndexFallback()
            .ifEmpty { loadBundledIndexFallback() }
            .map { entry -> rewriteEntryPreview(entry) }
        val mergedEntries = mergeEntries(cachedOrBundled, snapshot)
        _entries.value = mergedEntries
        refreshLocalPreviewUris(snapshot)

        val desiredId = currentSkinIdProvider()
        reconcileActiveSkin(desiredId, snapshot, mergedEntries)
        recomputeInstallStates(snapshot)
    }

    override suspend fun refreshIndex(force: Boolean) {
        initJob.join()
        val url = remoteIndexUrl
        if (url.isNullOrBlank()) {
            _isOffline.value = false
            return
        }
        refreshMutex.withLock {
            val now = System.currentTimeMillis()
            if (!force && !_isOffline.value && now - lastRefreshSuccessMs < REFRESH_COOLDOWN_MS) {
                return
            }
            try {
                val body = AndroidSkinDownloader.fetchText(url)
                val parsed = json.decodeFromString<SkinIndex>(body)
                if (parsed.schemaVersion != SkinSchemaConstants.SCHEMA_VERSION) {
                    throw SkinInstallException("不支持的索引协议版本")
                }
                val validRemote = filterValidIndexEntries(parsed.skins).map(::rewriteEntryPreview)
                persistIndexCache(body)
                val snapshot = storageMutex.withLock { installedRecords.toMap() }
                _entries.value = mergeEntries(validRemote, snapshot)
                _isOffline.value = false
                lastRefreshSuccessMs = System.currentTimeMillis()
                recomputeInstallStates(snapshot, clearFailures = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.w(TAG, "拉取远程皮肤索引失败，保留离线视图", e)
                _isOffline.value = true
                val snapshot = storageMutex.withLock { installedRecords.toMap() }
                recomputeInstallStates(snapshot)
            }
        }
    }

    override suspend fun syncDesiredSkin(skinId: String) {
        initJob.join()
        if (_activeSkin.value?.id == skinId || (skinId == SkinSchemaConstants.BUILTIN_SKIN_ID && _activeSkin.value == null)) {
            return
        }
        val snapshot = storageMutex.withLock { installedRecords.toMap() }
        reconcileActiveSkin(skinId, snapshot, _entries.value)
        recomputeInstallStates(snapshot)
    }

    override suspend fun selectSkin(id: String) {
        initJob.join()
        if (id == SkinSchemaConstants.BUILTIN_SKIN_ID) {
            onSkinIdPersist(SkinSchemaConstants.BUILTIN_SKIN_ID)
            applyActiveSkin(null)
            val snapshot = storageMutex.withLock { installedRecords.toMap() }
            recomputeInstallStates(snapshot)
            return
        }
        val snapshot = storageMutex.withLock { installedRecords.toMap() }
        val skin = withContext(Dispatchers.IO) { loadInstalledOrBundledSkin(id, snapshot) }
        if (skin != null) {
            onSkinIdPersist(id)
            applyActiveSkin(skin)
            if (_missingSkinHint.value?.id == id) {
                _missingSkinHint.value = null
            }
            recomputeInstallStates(snapshot)
            return
        }
        // 未安装时自动触发下载并激活（待发布或版本不兼容跳过）
        val entry = _entries.value.firstOrNull { it.id == id }
        if (entry != null &&
            entry.status != SkinPublishStatus.COMING_SOON &&
            !entry.downloadUrl.isNullOrBlank() &&
            SkinVersionComparator.isAppVersionSupported(appVersionName, entry.minAppVersion)
        ) {
            startDownloadInternal(entry, activateOnSuccess = true)
        } else if (entry == null) {
            _missingSkinHint.value = MissingSkinHint(id, id)
        }
    }

    override suspend fun downloadSkin(id: String) {
        initJob.join()
        val entry = _entries.value.firstOrNull { it.id == id } ?: return
        if (entry.status == SkinPublishStatus.COMING_SOON || entry.downloadUrl.isNullOrBlank()) return
        if (!SkinVersionComparator.isAppVersionSupported(appVersionName, entry.minAppVersion)) return
        val activate = _missingSkinHint.value?.id == id
        startDownloadInternal(entry, activateOnSuccess = activate)
    }

    override suspend fun updateSkin(id: String) {
        initJob.join()
        val entry = _entries.value.firstOrNull { it.id == id } ?: return
        if (entry.status != SkinPublishStatus.AVAILABLE || entry.downloadUrl.isNullOrBlank()) return
        if (!SkinVersionComparator.isAppVersionSupported(appVersionName, entry.minAppVersion)) return
        val activate = currentSkinIdProvider() == id
        startDownloadInternal(entry, activateOnSuccess = activate)
    }

    override suspend fun cancelDownload(id: String) {
        initJob.join()
        inFlightJobs.remove(id)?.cancel()
        val snapshot = storageMutex.withLock { installedRecords.toMap() }
        recomputeInstallStates(snapshot)
    }

    override suspend fun deleteSkin(id: String) {
        initJob.join()
        if (id == SkinSchemaConstants.BUILTIN_SKIN_ID) return
        inFlightJobs.remove(id)?.cancel()
        val snapshot = withContext(Dispatchers.IO) {
            storageMutex.withLock {
                if (!installedRecords.containsKey(id)) return@withLock installedRecords.toMap()
                installedRecords.remove(id)
                persistInstalledLocked()
                File(rootDir, id).deleteRecursively()
                installedRecords.toMap()
            }
        }
        if (currentSkinIdProvider() == id) {
            val fallback = bundledFallback?.takeIf { it.id == id }
            if (fallback != null) {
                applyActiveSkin(fallback)
            } else {
                onSkinIdPersist(SkinSchemaConstants.BUILTIN_SKIN_ID)
                applyActiveSkin(null)
            }
        }
        refreshLocalPreviewUris(snapshot)
        recomputeInstallStates(snapshot)
    }

    override fun dismissMissingSkinHint() {
        _missingSkinHint.value = null
    }

    private fun applyActiveSkin(skin: FestivalSkin?) {
        _activeSkin.value = skin
        evictSkinBitmapCache(keepSkinId = skin?.id)
    }

    private suspend fun reconcileActiveSkin(
        desiredId: String,
        snapshot: Map<String, InstalledSkinRecord>,
        availableEntries: List<SkinIndexEntry>
    ) {
        if (desiredId == SkinSchemaConstants.BUILTIN_SKIN_ID) {
            applyActiveSkin(null)
            return
        }
        val loaded = withContext(Dispatchers.IO) { loadInstalledOrBundledSkin(desiredId, snapshot) }
        if (loaded != null) {
            applyActiveSkin(loaded)
            if (_missingSkinHint.value?.id == desiredId) _missingSkinHint.value = null
        } else {
            onSkinIdPersist(SkinSchemaConstants.BUILTIN_SKIN_ID)
            applyActiveSkin(null)
            val hintName = availableEntries.firstOrNull { it.id == desiredId }?.name ?: desiredId
            _missingSkinHint.value = MissingSkinHint(desiredId, hintName)
        }
    }

    private fun startDownloadInternal(entry: SkinIndexEntry, activateOnSuccess: Boolean) {
        val id = entry.id
        if (inFlightJobs[id]?.isActive == true) return
        val downloadUrl = entry.downloadUrl
        val expectedSha256 = entry.sha256
        if (downloadUrl.isNullOrBlank() || expectedSha256.isNullOrBlank()) {
            updateState(id, SkinInstallState.Failed("皮肤索引缺少下载地址或校验码"))
            return
        }
        if (!SkinVersionComparator.isAppVersionSupported(appVersionName, entry.minAppVersion)) {
            updateState(id, SkinInstallState.Failed("需升级应用至 ${entry.minAppVersion} 后下载"))
            return
        }

        lateinit var currentJob: Job
        currentJob = scope.launch(Dispatchers.IO, start = CoroutineStart.LAZY) {
            val runId = UUID.randomUUID().toString()
            val workTag = "$id-v${entry.version}-$runId"
            val partFile = File(tmpDir, "$workTag.zip.part")
            val stageDir = File(stagingDir, workTag)
            activeWorkPrefixes.add(workTag)
            var committedRecordBefore: InstalledSkinRecord? = null
            var committedNewDir: File? = null
            var wasCommitted = false
            try {
                val minRequiredBytes = maxOf((entry.sizeBytes ?: 0L) * 4L, 20L * 1024 * 1024)
                if (rootDir.usableSpace < minRequiredBytes) {
                    throw SkinInstallException("设备存储空间不足")
                }

                updateState(id, SkinInstallState.Downloading(0))
                AndroidSkinDownloader.downloadZip(
                    url = downloadUrl,
                    expectedSizeBytes = entry.sizeBytes,
                    partFile = partFile,
                    expectedSha256 = expectedSha256
                ) { pct ->
                    updateState(id, SkinInstallState.Downloading(pct))
                }

                updateState(id, SkinInstallState.Installing)
                val manifest = AndroidSkinExtractor.extractAndVerify(
                    zipFile = partFile,
                    expectedId = id,
                    expectedVersion = entry.version,
                    expectedSha256 = expectedSha256,
                    stagingDir = stageDir
                )
                partFile.delete()

                // 在原子提交到正式目录之前先完成清单与纹理预加载校验，避免写入脏记录
                loadSkinFromDirectory(stageDir, entry.name, entry.description, logger)
                    ?: throw SkinInstallException("加载皮肤资源失败")

                var oldVersionToClean: Int? = null
                val targetDir = File(File(rootDir, id), "v${entry.version}")
                val snapshot = storageMutex.withLock {
                    committedRecordBefore = installedRecords[id]
                    oldVersionToClean = committedRecordBefore?.version?.takeIf { it != entry.version }
                    targetDir.parentFile?.mkdirs()
                    if (targetDir.exists()) targetDir.deleteRecursively()
                    if (!stageDir.renameTo(targetDir)) {
                        throw SkinInstallException("原子提交皮肤目录失败")
                    }
                    committedNewDir = targetDir
                    installedRecords[id] = InstalledSkinRecord(
                        id = id,
                        name = entry.name.ifBlank { manifest.name },
                        version = entry.version,
                        description = entry.description,
                        sizeBytes = entry.sizeBytes ?: 0L,
                        installedAtEpochMs = System.currentTimeMillis(),
                        previewRelPath = manifest.assets["preview"]
                    )
                    persistInstalledLocked()
                    wasCommitted = true
                    installedRecords.toMap()
                }

                if (activateOnSuccess || currentSkinIdProvider() == id) {
                    val newSkin = loadSkinFromDirectory(targetDir, entry.name, entry.description, logger)
                        ?: throw SkinInstallException("加载已安装皮肤失败")
                    onSkinIdPersist(id)
                    applyActiveSkin(newSkin)
                    if (_missingSkinHint.value?.id == id) {
                        _missingSkinHint.value = null
                    }
                }

                if (oldVersionToClean != null) {
                    storageMutex.withLock {
                        File(File(rootDir, id), "v$oldVersionToClean").deleteRecursively()
                    }
                }
                inFlightJobs.remove(id, currentJob)
                refreshLocalPreviewUris(snapshot)
                recomputeInstallStates(snapshot)
            } catch (e: CancellationException) {
                withContext(NonCancellable) {
                    partFile.delete()
                    stageDir.deleteRecursively()
                    val snapshot = storageMutex.withLock { installedRecords.toMap() }
                    val activeJob = inFlightJobs[id]
                    if (activeJob == null || activeJob === currentJob) {
                        recomputeInstallStates(snapshot)
                    }
                }
                throw e
            } catch (e: Exception) {
                logger.w(TAG, "安装皮肤 $id 失败", e)
                partFile.delete()
                stageDir.deleteRecursively()
                if (wasCommitted) {
                    withContext(NonCancellable) {
                        storageMutex.withLock {
                            committedNewDir?.deleteRecursively()
                            if (committedRecordBefore != null) {
                                installedRecords[id] = committedRecordBefore!!
                            } else {
                                installedRecords.remove(id)
                            }
                            persistInstalledLocked()
                        }
                    }
                }
                val activeJob = inFlightJobs[id]
                if (activeJob == null || activeJob === currentJob) {
                    updateState(id, SkinInstallState.Failed(e.message ?: "安装失败，请重试"))
                }
            } finally {
                activeWorkPrefixes.remove(workTag)
                inFlightJobs.remove(id, currentJob)
            }
        }
        inFlightJobs[id] = currentJob
        currentJob.start()
    }

    private fun loadInstalledOrBundledSkin(
        id: String,
        snapshot: Map<String, InstalledSkinRecord>
    ): FestivalSkin? {
        val record = snapshot[id]
        if (record != null) {
            val dir = File(File(rootDir, id), "v${record.version}")
            loadSkinFromDirectory(dir, record.name, record.description, logger)?.let { return it }
        }
        return bundledFallback?.takeIf { it.id == id }
    }

    private fun refreshLocalPreviewUris(snapshot: Map<String, InstalledSkinRecord>) {
        val previews = buildMap {
            bundledFallback?.let { bundled ->
                bundled.imageUri("preview")?.let { put(bundled.id, it) }
            }
            for ((id, record) in snapshot) {
                val dir = File(File(rootDir, id), "v${record.version}")
                val relPreview = record.previewRelPath
                    ?.takeIf { SkinSchemaConstants.ASSET_PATH_REGEX.matches(it) }
                    ?.let { File(dir, it) }
                    ?.takeIf { it.isFile }
                val png = File(dir, "assets/preview.png")
                val webp = File(dir, "assets/preview.webp")
                when {
                    relPreview != null -> put(id, relPreview.toSkinFileUri())
                    webp.isFile -> put(id, webp.toSkinFileUri())
                    png.isFile -> put(id, png.toSkinFileUri())
                }
            }
        }
        _localPreviewUris.value = previews
    }

    private fun rewriteEntryPreview(entry: SkinIndexEntry): SkinIndexEntry {
        val routedPreview = SkinMirrorRouter.rewriteWithCachedRoute(entry.previewUrl)
        return if (routedPreview != null && routedPreview != entry.previewUrl) {
            entry.copy(previewUrl = routedPreview)
        } else {
            entry
        }
    }

    private fun loadCachedIndexFallback(): List<SkinIndexEntry> = runCatching {
        if (!indexCacheFile.isFile) return emptyList()
        val text = indexCacheFile.readText(Charsets.UTF_8)
        val index = json.decodeFromString<SkinIndex>(text)
        if (index.schemaVersion == SkinSchemaConstants.SCHEMA_VERSION) {
            filterValidIndexEntries(index.skins)
        } else emptyList()
    }.getOrDefault(emptyList())

    private fun persistIndexCache(rawJson: String) {
        runCatching {
            val tmp = File(rootDir, "index_cache.json.tmp")
            FileOutputStream(tmp).use { out ->
                out.write(rawJson.toByteArray(Charsets.UTF_8))
                out.flush()
            }
            try {
                Files.move(
                    tmp.toPath(),
                    indexCacheFile.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE
                )
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(
                    tmp.toPath(),
                    indexCacheFile.toPath(),
                    StandardCopyOption.REPLACE_EXISTING
                )
            }
        }
    }

    private fun loadBundledIndexFallback(): List<SkinIndexEntry> = runCatching {
        val text = context.assets.open("skins.json").bufferedReader().use { it.readText() }
        val index = json.decodeFromString<SkinIndex>(text)
        if (index.schemaVersion == SkinSchemaConstants.SCHEMA_VERSION) {
            filterValidIndexEntries(index.skins)
        } else emptyList()
    }.getOrDefault(emptyList())

    private fun filterValidIndexEntries(raw: List<SkinIndexEntry>): List<SkinIndexEntry> {
        val seen = HashSet<String>()
        val result = mutableListOf<SkinIndexEntry>()
        for (item in raw) {
            if (item.id == SkinSchemaConstants.BUILTIN_SKIN_ID) continue
            if (!SkinSchemaConstants.SKIN_ID_REGEX.matches(item.id)) continue
            if (item.name.isBlank() || item.version < 1) continue
            if (item.minSchemaVersion != SkinSchemaConstants.SCHEMA_VERSION) continue
            if ((item.maxSchemaVersion ?: item.minSchemaVersion) < item.minSchemaVersion) continue

            val normalizedStatus = item.status.trim().lowercase()
            if (normalizedStatus != SkinPublishStatus.AVAILABLE &&
                normalizedStatus != SkinPublishStatus.COMING_SOON
            ) {
                continue
            }
            if (normalizedStatus == SkinPublishStatus.AVAILABLE) {
                val url = item.downloadUrl?.trim().orEmpty()
                val sha = item.sha256?.trim().orEmpty()
                val size = item.sizeBytes ?: 0L
                val hasValidRemote = SkinSecurityGuards.isSafeHttpsUrl(url) &&
                    SkinSchemaConstants.SHA256_REGEX.matches(sha) &&
                    size in 1L..SkinSchemaConstants.MAX_ZIP_BYTES
                if (!hasValidRemote) continue
            }
            if (!seen.add(item.id)) continue

            val safePreviewUrl = item.previewUrl?.trim()?.takeIf { SkinSecurityGuards.isSafeHttpsUrl(it) }
            result += item.copy(
                name = item.name.trim().take(40),
                description = item.description.trim().take(80),
                status = normalizedStatus,
                statusText = item.statusText?.trim()?.takeIf { it.isNotEmpty() }?.take(30),
                badge = item.badge?.trim()?.takeIf { it.isNotEmpty() }?.take(12),
                previewUrl = safePreviewUrl
            )
        }
        return result
    }

    private fun mergeEntries(
        remote: List<SkinIndexEntry>,
        snapshot: Map<String, InstalledSkinRecord>
    ): List<SkinIndexEntry> {
        val map = LinkedHashMap<String, SkinIndexEntry>()
        for (item in remote) {
            map[item.id] = item
        }
        for (record in snapshot.values) {
            if (record.id !in map) {
                map[record.id] = SkinIndexEntry(
                    id = record.id,
                    name = record.name,
                    description = record.description,
                    version = record.version,
                    sizeBytes = record.sizeBytes.takeIf { it > 0L }
                )
            }
        }
        val sortedRemote = map.values.sortedBy { it.sortOrder }
        return listOf(builtinEntry()) + sortedRemote
    }

    private fun recomputeInstallStates(
        snapshot: Map<String, InstalledSkinRecord>,
        clearFailures: Boolean = false
    ) {
        val activeId = currentSkinIdProvider()
        _installStates.update { previous ->
            val next = LinkedHashMap<String, SkinInstallState>()
            for (entry in _entries.value) {
                val id = entry.id
                if (id == SkinSchemaConstants.BUILTIN_SKIN_ID) {
                    next[id] = if (activeId == id) {
                        SkinInstallState.Active(1, hasUpdate = false, removable = false)
                    } else {
                        SkinInstallState.BuiltIn
                    }
                    continue
                }
                val prevState = previous[id]
                if (inFlightJobs[id]?.isActive == true &&
                    (prevState is SkinInstallState.Downloading || prevState is SkinInstallState.Installing)
                ) {
                    next[id] = prevState
                    continue
                }
                if (!clearFailures && prevState is SkinInstallState.Failed && id !in snapshot) {
                    next[id] = prevState
                    continue
                }
                val local = snapshot[id]
                val bundled = bundledFallback?.takeIf { it.id == id }
                val canUpdate = entry.status == SkinPublishStatus.AVAILABLE &&
                    entry.version > (local?.version ?: bundled?.version ?: 0) &&
                    !entry.downloadUrl.isNullOrBlank() &&
                    SkinVersionComparator.isAppVersionSupported(appVersionName, entry.minAppVersion)
                next[id] = when {
                    local != null -> {
                        if (activeId == id) SkinInstallState.Active(local.version, canUpdate, removable = true)
                        else SkinInstallState.Installed(local.version, canUpdate, removable = true)
                    }
                    bundled != null -> {
                        if (activeId == id) SkinInstallState.Active(bundled.version, canUpdate, removable = false)
                        else SkinInstallState.Installed(bundled.version, canUpdate, removable = false)
                    }
                    !SkinVersionComparator.isAppVersionSupported(appVersionName, entry.minAppVersion) -> {
                        SkinInstallState.RequiresAppUpgrade(entry.minAppVersion.orEmpty())
                    }
                    entry.status == SkinPublishStatus.COMING_SOON || entry.downloadUrl.isNullOrBlank() -> {
                        SkinInstallState.ComingSoon(
                            label = entry.statusText?.takeIf { it.isNotBlank() } ?: "待发布",
                            releaseAtEpochMs = SkinReleaseSchedule.parseIso8601EpochMs(entry.releaseAt)
                        )
                    }
                    else -> SkinInstallState.RemoteAvailable
                }
            }
            next
        }
    }

    private fun updateState(id: String, state: SkinInstallState) {
        _installStates.update { it + (id to state) }
    }

    /** 加载 `installed.json`；若剔除了失效记录返回 `true`。 */
    private fun loadInstalledLocked(): Boolean {
        installedRecords.clear()
        if (!installedFile.isFile) return false
        val records = runCatching {
            json.decodeFromString<List<InstalledSkinRecord>>(installedFile.readText(Charsets.UTF_8))
        }.getOrDefault(emptyList())
        var trimmed = false
        for (record in records) {
            val dir = File(File(rootDir, record.id), "v${record.version}")
            if (File(dir, "manifest.json").isFile) {
                installedRecords[record.id] = record
            } else {
                trimmed = true
            }
        }
        return trimmed
    }

    private fun persistInstalledLocked() {
        val tmp = File(rootDir, "installed.json.tmp")
        val payload = json.encodeToString(installedRecords.values.toList())
        FileOutputStream(tmp).use { out ->
            out.write(payload.toByteArray(Charsets.UTF_8))
            out.flush()
            runCatching { out.fd.sync() }
        }
        try {
            Files.move(
                tmp.toPath(),
                installedFile.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(
                tmp.toPath(),
                installedFile.toPath(),
                StandardCopyOption.REPLACE_EXISTING
            )
        }
    }

    private fun cleanOrphansLocked() {
        tmpDir.listFiles()?.forEach { file ->
            if (activeWorkPrefixes.none { file.name.startsWith(it) }) {
                file.deleteRecursively()
            }
        }
        stagingDir.listFiles()?.forEach { dir ->
            if (activeWorkPrefixes.none { dir.name.startsWith(it) }) {
                dir.deleteRecursively()
            }
        }
        rootDir.listFiles()?.forEach { child ->
            if (!child.isDirectory || child.name == ".tmp" || child.name == ".staging") return@forEach
            val record = installedRecords[child.name]
            if (record == null) {
                if (activeWorkPrefixes.none { it.startsWith("${child.name}-") }) {
                    child.deleteRecursively()
                }
            } else {
                val keepDirName = "v${record.version}"
                child.listFiles()?.forEach { verDir ->
                    if (verDir.name != keepDirName) {
                        verDir.deleteRecursively()
                    }
                }
            }
        }
    }

    private fun builtinEntry(): SkinIndexEntry = SkinIndexEntry(
        id = SkinSchemaConstants.BUILTIN_SKIN_ID,
        name = "默认主题",
        description = "跟随显示设置",
        builtin = true,
        version = 1
    )
}
