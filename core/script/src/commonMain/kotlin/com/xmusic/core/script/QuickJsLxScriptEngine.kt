package com.xmusic.core.script

import com.dokar.quickjs.binding.define
import com.dokar.quickjs.binding.function
import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppLogger
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.NoOpAppLogger
import com.xmusic.core.model.ResolvedMusicUrl
import com.xmusic.core.model.ResolvedScriptLyric
import com.xmusic.core.model.ScriptInitResult
import com.xmusic.core.model.ScriptMeta
import com.xmusic.core.model.ScriptSourceCapability
import com.xmusic.core.model.ScriptUpdateAlert
import com.xmusic.core.model.Track
import com.xmusic.core.network.HttpRequestSpec
import com.xmusic.core.network.NetworkHttpClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

private const val TAG = "QuickJsLxScriptEngine"
private const val MAX_UPDATE_ALERT_TEXT_LENGTH = 1024

/**
 * 基于 quickjs-kt 的 LX v2 沙箱脚本引擎实现。
 */
class QuickJsLxScriptEngine(
    private val networkClient: NetworkHttpClient,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val logger: AppLogger = NoOpAppLogger,
    private val onUnsupportedApiUsed: (LxUnsupportedApiInvocation) -> Unit = {},
    private val emitUpdateAlerts: Boolean = true
) : LxScriptEngine {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private data class RuntimeState(
        val generation: Long = 0,
        val scriptId: String? = null,
        val session: LxScriptSession? = null,
        val initResult: ScriptInitResult? = null,
        val initElapsedMs: Long? = null,
        val lastResolveElapsedMs: Long? = null,
        val failure: LxScriptDiagnosticFailure? = null
    ) {
        fun toDiagnostics() = LxScriptDiagnostics(
            generation = generation,
            initElapsedMs = initElapsedMs,
            lastResolveElapsedMs = lastResolveElapsedMs,
            capabilities = initResult?.sources?.values?.toList().orEmpty(),
            failure = failure,
            scriptId = scriptId
        )
    }

    private val runtime = MutableStateFlow(RuntimeState())
    private val _updateAlerts = MutableSharedFlow<ScriptUpdateAlert>(extraBufferCapacity = 4)
    override val currentInitResult: ScriptInitResult? get() = runtime.value.initResult
    override val currentSessionGeneration: Long?
        get() = runtime.value.let { state -> state.generation.takeIf { state.initResult != null } }

    override val hasObservedMultiUpstreamFanout: Boolean
        get() = runtime.value.session?.observedMultiUpstream?.value == true
    override val diagnostics: LxScriptDiagnostics get() = runtime.value.toDiagnostics()
    override val diagnosticsUpdates = runtime.map { it.toDiagnostics() }.distinctUntilChanged()
    override val updateAlerts = _updateAlerts.asSharedFlow()

    override suspend fun loadScript(
        rawScript: String,
        scriptId: String,
        initTimeoutMs: Long
    ): AppResult<ScriptInitResult> {
        val starting = retireRuntime { generation -> RuntimeState(generation, scriptId) }
        val startMark = TimeSource.Monotonic.markNow()
        val meta = LxScriptMetaParser.parse(rawScript, scriptId = scriptId)
        return try {
            val session = LxScriptSession(dispatcher, logger)
            val loading = starting.copy(session = session)
            if (!runtime.compareAndSet(starting, loading)) {
                session.close()
                return changedSession()
            }
            val engine = session.engine
            val metaJson = json.encodeToString(meta)
            val initResult = withContext(dispatcher) {
                withTimeout(initTimeoutMs) {
                    session.evalMutex.withLock {
                        requireCurrent(session)
                        val hostToken = generateHostToken()
                        bindHostApis(session, meta, hostToken)
                        engine.evaluate<Any?>(LxBootstrapScript.build(metaJson, hostToken))
                        engine.evaluate<Any?>(rawScript)
                    }
                    session.inited.await()
                }
            }
            val ready = loading.copy(
                initResult = initResult,
                initElapsedMs = startMark.elapsedNow().inWholeMilliseconds,
                failure = null
            )
            if (runtime.compareAndSet(loading, ready)) {
                AppResult.Success(initResult)
            } else changedSession()
        } catch (e: TimeoutCancellationException) {
            if (!currentCoroutineContext().isActive) {
                retireRuntime(starting.generation)
                throw e
            }
            if (runtime.value.generation != starting.generation) return changedSession()
            logger.w(TAG, "脚本初始化超时 (${initTimeoutMs}ms): ${meta.name}", e)
            val error = AppError.ScriptTimeout("音源脚本初始化超时（${initTimeoutMs}ms）", e)
            recordInitFailure(starting, startMark, error)
        } catch (e: CancellationException) {
            val changed = runtime.value.generation != starting.generation
            retireRuntime(starting.generation)
            currentCoroutineContext().ensureActive()
            if (e is SessionChanged || changed) return changedSession()
            throw e
        } catch (e: Exception) {
            if (runtime.value.generation != starting.generation) return changedSession()
            logger.e(TAG, "脚本初始化失败: ${meta.name}", e)
            val error = AppError.ScriptInitFailed(e.message ?: "音源脚本初始化失败", e)
            recordInitFailure(starting, startMark, error)
        }
    }

    override suspend fun resolveMusicUrl(
        track: Track,
        quality: AudioQuality,
        timeoutMs: Long
    ): AppResult<ResolvedMusicUrl> =
        dispatchAction(
            track = track,
            action = "musicUrl",
            requireExplicitAction = false,
            payloadJson = json.encodeToString(
                LxDispatchPayload(
                    source = track.platform.id,
                    action = "musicUrl",
                    info = LxDispatchInfo(
                        type = quality.lxKey,
                        quality = quality.lxKey,
                        musicInfo = track.toMusicInfoPayload()
                    )
                )
            ),
            timeoutMs = timeoutMs,
            recordDiagnostics = true,
            parser = { rawResponse -> parseDispatchResponse(rawResponse, track, quality) }
        )

    override suspend fun resolveLyric(
        track: Track,
        timeoutMs: Long
    ): AppResult<ResolvedScriptLyric> =
        dispatchAction(
            track = track,
            action = "lyric",
            requireExplicitAction = true,
            payloadJson = json.encodeToString(
                LxMediaDispatchPayload(
                    source = track.platform.id,
                    action = "lyric",
                    info = LxMediaDispatchInfo(musicInfo = track.toMusicInfoPayload())
                )
            ),
            timeoutMs = timeoutMs,
            recordDiagnostics = false,
            parser = ::parseLyricResponse
        )

    override suspend fun resolvePic(
        track: Track,
        timeoutMs: Long
    ): AppResult<String> =
        dispatchAction(
            track = track,
            action = "pic",
            requireExplicitAction = true,
            payloadJson = json.encodeToString(
                LxMediaDispatchPayload(
                    source = track.platform.id,
                    action = "pic",
                    info = LxMediaDispatchInfo(musicInfo = track.toMusicInfoPayload())
                )
            ),
            timeoutMs = timeoutMs,
            recordDiagnostics = false,
            parser = ::parsePicResponse
        )

    private suspend fun <T> dispatchAction(
        track: Track,
        action: String,
        requireExplicitAction: Boolean,
        payloadJson: String,
        timeoutMs: Long,
        recordDiagnostics: Boolean,
        parser: (String) -> AppResult<T>
    ): AppResult<T> {
        val state = runtime.value
        val session = state.session
        val initResult = state.initResult
        if (session == null || initResult == null) {
            return AppResult.Failure(AppError.ScriptInitFailed("尚未加载并初始化音源脚本"))
        }

        val capability = initResult.sources[track.platform.id]
            ?: return AppResult.Failure(
                AppError.UnsupportedAction("当前音源不支持平台：${track.platform.displayName}")
            )

        val supportsAction = if (requireExplicitAction) {
            capability.actions.contains(action)
        } else {
            capability.actions.isEmpty() || capability.actions.contains(action)
        }
        if (!supportsAction) {
            return AppResult.Failure(
                AppError.UnsupportedAction("当前音源不支持 $action 解析")
            )
        }

        val (reqId, deferred) = session.createDispatch(trackFanout = action == "musicUrl")
        val startMark = TimeSource.Monotonic.markNow()
        var completed = false
        return try {
            val rawResponse = withContext(dispatcher) {
                withTimeout(timeoutMs) {
                    val escapedReqId = json.encodeToString(reqId)
                    val escapedPayload = json.encodeToString(payloadJson)
                    session.evalMutex.withLock {
                        requireCurrent(session)
                        session.evaluateOwned(reqId, "globalThis.__lxDispatchRequest($escapedReqId, $escapedPayload)")
                    }
                    deferred.await()
                }
            }
            val parsed = parser(rawResponse)
            currentCoroutineContext().ensureActive()
            requireCurrent(session)
            if (recordDiagnostics) {
                recordResolveStatus(state.generation, startMark, parsed)
            }
            completed = parsed is AppResult.Success
            parsed
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            if (runtime.value.session !== session) return changedSession()
            val timeoutMsg = if (action == "musicUrl") {
                "解析播放链接超时（${timeoutMs}ms）"
            } else {
                "脚本 $action 请求超时（${timeoutMs}ms）"
            }
            logger.w(TAG, "$timeoutMsg: ${track.name}", e)
            val error = AppError.ScriptTimeout(timeoutMsg, e)
            if (recordDiagnostics) recordResolveFailure(state.generation, startMark, error)
            AppResult.Failure(error)
        } catch (e: CancellationException) {
            currentCoroutineContext().ensureActive()
            if (e is SessionChanged || runtime.value.session !== session) return changedSession()
            throw e
        } catch (e: Exception) {
            logger.e(TAG, "脚本 $action 执行失败: ${track.name}", e)
            val error = AppError.ScriptExecutionFailed(e.message ?: "脚本执行异常", e)
            if (recordDiagnostics) recordResolveFailure(state.generation, startMark, error)
            AppResult.Failure(error)
        } finally {
            if (completed) session.removeDispatch(reqId) else abortDispatch(session, reqId)
        }
    }

    private fun Track.toMusicInfoPayload(): LxMusicInfoPayload =
        LxMusicInfoPayload(
            id = id,
            songmid = songMid,
            name = name,
            singer = artist,
            albumName = album,
            interval = formatDuration(durationMs),
            hash = extra["hash"].orEmpty(),
            meta = LxMusicMetaPayload(
                songId = songMid,
                albumName = album
            )
        )

    private suspend fun abortDispatch(session: LxScriptSession, id: String) =
        withContext(NonCancellable + dispatcher) {
            session.evalMutex.withLock {
                val callbacks = session.abortDispatch(id)
                if (runtime.value.session !== session ||
                    (callbacks.httpIds.isEmpty() && callbacks.timerIds.isEmpty() && callbacks.zlibIds.isEmpty())
                ) return@withLock
                val http = json.encodeToString(callbacks.httpIds)
                val timers = json.encodeToString(callbacks.timerIds)
                val zlibs = json.encodeToString(callbacks.zlibIds)
                runCatching {
                    session.evaluateOwned(
                        LxScriptSession.ABORTED_OWNER,
                        "globalThis.__lxForgetCallbacks($http, $timers, $zlibs)"
                    )
                }.onFailure { logger.w(TAG, "清理已结束的脚本派发回调失败") }
            }
        }

    override fun close() {
        retireRuntime()
    }

    override suspend fun healthCheck(
        rawScript: String,
        scriptId: String,
        sampleTracks: List<Track>,
        initTimeoutMs: Long,
        requestTimeoutMs: Long
    ): AppResult<LxScriptHealthReport> {
        // 健康检查使用独立沙箱，避免影响当前播放中的脚本实例，也不弹出全局 updateAlert。
        val probe = QuickJsLxScriptEngine(
            networkClient = networkClient,
            dispatcher = dispatcher,
            logger = logger,
            onUnsupportedApiUsed = onUnsupportedApiUsed,
            emitUpdateAlerts = false
        )
        return try {
            val init = probe.loadScript(rawScript, scriptId = scriptId, initTimeoutMs = initTimeoutMs)
            val initDiagnostics = probe.diagnostics
            val initialization = LxScriptCheckStep(
                elapsedMs = initDiagnostics.initElapsedMs ?: 0L,
                failure = initDiagnostics.failure
            )
            if (init is AppResult.Failure) return AppResult.Failure(init.error)

            val capabilities = initDiagnostics.capabilities
            val sample = sampleTracks.firstNotNullOfOrNull { track ->
                val capability = capabilities.firstOrNull { it.platformId == track.platform.id }
                    ?: return@firstNotNullOfOrNull null
                if (capability.actions.isNotEmpty() && "musicUrl" !in capability.actions) {
                    return@firstNotNullOfOrNull null
                }
                val qualities = track.availableQualities.ifEmpty { AudioQuality.entries }
                val quality = qualities.firstOrNull {
                    capability.qualities.isEmpty() || it.lxKey in capability.qualities
                } ?: return@firstNotNullOfOrNull null
                track to quality
            }
            if (sample == null) {
                return AppResult.Success(
                    LxScriptHealthReport(initialization = initialization, capabilities = capabilities)
                )
            }

            probe.resolveMusicUrl(sample.first, sample.second, timeoutMs = requestTimeoutMs)
            val resolveDiagnostics = probe.diagnostics
            AppResult.Success(
                LxScriptHealthReport(
                    initialization = initialization,
                    resolution = LxScriptCheckStep(
                        elapsedMs = resolveDiagnostics.lastResolveElapsedMs ?: 0L,
                        failure = resolveDiagnostics.failure
                            ?.takeIf { it.stage == LxScriptFailureStage.REQUEST }
                    ),
                    capabilities = capabilities
                )
            )
        } finally {
            probe.close()
        }
    }

    private fun recordInitFailure(starting: RuntimeState, startMark: TimeMark, error: AppError): AppResult.Failure {
        val elapsedMs = startMark.elapsedNow().inWholeMilliseconds
        val failure = error.toDiagnosticFailure(LxScriptFailureStage.INITIALIZATION)
        val failed = retireRuntime(starting.generation) { generation ->
            RuntimeState(
                generation = generation,
                scriptId = starting.scriptId,
                initElapsedMs = elapsedMs,
                failure = failure
            )
        }
        return if (failed.failure === failure) AppResult.Failure(error) else changedSession()
    }

    private fun recordResolveFailure(expectedGeneration: Long, startMark: TimeMark, error: AppError) {
        val elapsedMs = startMark.elapsedNow().inWholeMilliseconds
        updateRuntime(expectedGeneration) { state ->
            state.copy(
                lastResolveElapsedMs = elapsedMs,
                failure = error.toDiagnosticFailure(LxScriptFailureStage.REQUEST)
            )
        }
    }

    private fun recordResolveStatus(
        expectedGeneration: Long,
        startMark: TimeMark,
        result: AppResult<*>
    ) {
        when (result) {
            is AppResult.Success ->
                updateRuntime(expectedGeneration) { state ->
                    state.copy(
                        lastResolveElapsedMs = startMark.elapsedNow().inWholeMilliseconds,
                        failure = null
                    )
                }
            is AppResult.Failure -> recordResolveFailure(expectedGeneration, startMark, result.error)
        }
    }

    /** 只在代次未被其他加载或关闭替换时写入诊断，避免迟到的结果污染新实例。 */
    private inline fun updateRuntime(expectedGeneration: Long, transform: (RuntimeState) -> RuntimeState) {
        runtime.update { state -> if (state.generation == expectedGeneration) transform(state) else state }
    }

    private fun retireRuntime(
        expectedGeneration: Long? = null,
        replacement: (Long) -> RuntimeState = { RuntimeState(generation = it) }
    ): RuntimeState {
        while (true) {
            val previous = runtime.value
            if (expectedGeneration != null && previous.generation != expectedGeneration) return previous
            val next = replacement(previous.generation + 1)
            if (runtime.compareAndSet(previous, next)) {
                previous.session?.close()
                return next
            }
        }
    }

    private class SessionChanged : CancellationException()

    private fun requireCurrent(session: LxScriptSession) {
        if (runtime.value.session !== session) throw SessionChanged()
    }

    private fun changedSession(): AppResult.Failure =
        AppResult.Failure(AppError.ScriptInitFailed("音源已变更，请重新播放"))

    private fun generateHostToken(): String {
        val chars = "0123456789abcdef"
        return buildString(32) {
            repeat(32) { append(chars[kotlin.random.Random.nextInt(chars.length)]) }
        }
    }

    @OptIn(ExperimentalEncodingApi::class)
    private fun bindHostApis(
        session: LxScriptSession,
        meta: ScriptMeta,
        hostToken: String
    ) {
        val engine = session.engine
        engine.define("__lxHost") {
            function("onSend") { args ->
                if (args.getOrNull(0)?.toString() != hostToken) return@function Unit
                val eventName = args.getOrNull(1)?.toString().orEmpty()
                val rawData = args.getOrNull(2)?.toString().orEmpty()
                when (eventName) {
                    "inited" -> {
                        try {
                            val initPayload = json.decodeFromString<LxInitedPayload>(rawData)
                            val mappedSources = initPayload.sources.mapValues { (platformId, dto) ->
                                ScriptSourceCapability(
                                    platformId = platformId,
                                    name = dto.name.ifBlank { platformId },
                                    type = dto.type,
                                    actions = dto.actions,
                                    qualities = dto.qualitys
                                )
                            }
                            session.inited.complete(
                                ScriptInitResult(
                                    meta = meta,
                                    sources = mappedSources,
                                    openDevTools = initPayload.openDevTools
                                )
                            )
                        } catch (e: Exception) {
                            session.inited.completeExceptionally(e)
                        }
                    }
                    "updateAlert" -> {
                        logger.d(TAG, "脚本上报 updateAlert: $rawData")
                        if (emitUpdateAlerts && session.tryMarkUpdateAlertEmitted()) {
                            runCatching {
                                val payload = json.decodeFromString<LxUpdateAlertPayload>(rawData)
                                val safeLog = payload.log.trim().take(MAX_UPDATE_ALERT_TEXT_LENGTH)
                                if (safeLog.isNotEmpty()) {
                                    val candidateUrl = payload.updateUrl.trim()
                                    val safeUrl = if (
                                        candidateUrl.isNotEmpty() &&
                                        candidateUrl.length <= MAX_UPDATE_ALERT_TEXT_LENGTH &&
                                        ScriptSandboxPolicy.validateHttpRequest(candidateUrl, "GET") == null
                                    ) {
                                        candidateUrl
                                    } else {
                                        null
                                    }
                                    _updateAlerts.tryEmit(
                                        ScriptUpdateAlert(
                                            scriptId = meta.id,
                                            scriptName = meta.name,
                                            log = safeLog,
                                            updateUrl = safeUrl
                                        )
                                    )
                                }
                            }.onFailure { error ->
                                logger.w(TAG, "解析 updateAlert 载荷失败", error)
                            }
                        }
                    }
                }
                Unit
            }

            function("startHttpRequest") { args ->
                if (args.getOrNull(0)?.toString() != hostToken) return@function Unit
                val reqId = args.getOrNull(1)?.toString().orEmpty()
                val rawReq = args.getOrNull(2)?.toString().orEmpty()
                val accepted = session.launchHttpRequest(reqId) { owner ->
                    val rawResult = handleBridgeHttpRequest(rawReq, owner, session)
                    if (!session.claimHttpForCallback(reqId)) return@launchHttpRequest
                    try {
                        val escapedReqId = json.encodeToString(reqId)
                        val escapedResult = json.encodeToString(rawResult)
                        session.evalMutex.withLock {
                            if (runtime.value.session === session) {
                                if (owner != null && !session.isDispatchPending(owner)) {
                                    val canceledResult = json.encodeToString(
                                        json.encodeToString(BridgeHttpResponse(error = "请求已取消"))
                                    )
                                    session.evaluateOwned(
                                        LxScriptSession.ABORTED_OWNER,
                                        "globalThis.__lxOnHttpResult($escapedReqId, $canceledResult)"
                                    )
                                } else {
                                    session.evaluateOwned(owner, "globalThis.__lxOnHttpResult($escapedReqId, $escapedResult)")
                                }
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        logger.w(TAG, "回传 JS HTTP 结果异常: reqId=$reqId", e)
                    }
                }
                if (!accepted) {
                    val aborting = session.isAbortingOwner()
                    if (!aborting) {
                        logger.w(TAG, "脚本并发 HTTP 请求超过上限，已拒绝: reqId=$reqId")
                    }
                    val escapedReqId = json.encodeToString(reqId)
                    val rejectMsg = if (aborting) "请求已取消" else "并发网络请求超过安全上限"
                    val escapedResult = json.encodeToString(
                        json.encodeToString(BridgeHttpResponse(error = rejectMsg))
                    )
                    session.launchDetachedCallback { owner ->
                        runCatching {
                            session.evalMutex.withLock {
                                if (runtime.value.session === session) {
                                    session.evaluateOwned(owner, "globalThis.__lxOnHttpResult($escapedReqId, $escapedResult)")
                                }
                            }
                        }
                    }
                }
                Unit
            }

            function("cancelHttpRequest") { args ->
                if (args.getOrNull(0)?.toString() != hostToken) return@function Unit
                val reqId = args.getOrNull(1)?.toString().orEmpty()
                session.cancelHttpRequest(reqId)
                Unit
            }

            function("startTimer") { args ->
                if (args.getOrNull(0)?.toString() != hostToken) return@function Unit
                val timerId = args.getOrNull(1)?.toString()?.toDoubleOrNull()?.toLong() ?: return@function Unit
                val ms = args.getOrNull(2)?.toString()?.toDoubleOrNull()?.toLong()?.coerceAtLeast(0L) ?: 0L
                val accepted = session.launchTimer(timerId) { owner ->
                    delay(ms)
                    if (!session.claimTimerForCallback(timerId)) return@launchTimer
                    try {
                        session.evalMutex.withLock {
                            if (runtime.value.session === session) {
                                if (owner != null && !session.isDispatchPending(owner)) {
                                    session.evaluateOwned(
                                        LxScriptSession.ABORTED_OWNER,
                                        "globalThis.__lxForgetCallbacks([], [$timerId], [])"
                                    )
                                } else {
                                    session.evaluateOwned(owner, "globalThis.__lxOnTimer($timerId)")
                                }
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        logger.w(TAG, "执行 JS 定时器回调异常: timerId=$timerId", e)
                    }
                }
                if (!accepted && !session.isAbortingOwner()) {
                    logger.w(TAG, "脚本并发定时器超过上限，已忽略: timerId=$timerId")
                }
                Unit
            }

            function("cancelTimer") { args ->
                if (args.getOrNull(0)?.toString() != hostToken) return@function Unit
                val timerId = args.getOrNull(1)?.toString()?.toDoubleOrNull()?.toLong()
                if (timerId != null) {
                    session.cancelTimer(timerId)
                }
                Unit
            }

            function("md5") { args ->
                if (args.getOrNull(0)?.toString() != hostToken) return@function ""
                val input = args.getOrNull(1)?.toString().orEmpty()
                PureMd5.digestHex(input)
            }

            function("randomBytes") { args ->
                if (args.getOrNull(0)?.toString() != hostToken) return@function ""
                val size = args.getOrNull(1)?.toString()?.toDoubleOrNull()?.toInt() ?: 0
                Base64.encode(PlatformScriptPrimitives.randomBytes(size))
            }

            function("aesEncrypt") { args ->
                if (args.getOrNull(0)?.toString() != hostToken) {
                    return@function json.encodeToString(BridgeBinaryResult(ok = false, error = "未授权的宿主调用"))
                }
                val dataB64 = args.getOrNull(1)?.toString().orEmpty()
                val mode = args.getOrNull(2)?.toString().orEmpty()
                val keyB64 = args.getOrNull(3)?.toString().orEmpty()
                val ivB64 = args.getOrNull(4)?.toString().orEmpty()
                if (dataB64.length > 2_800_000 || keyB64.length > 128 || ivB64.length > 128) {
                    return@function json.encodeToString(
                        BridgeBinaryResult(ok = false, error = "AES 输入参数超过安全长度上限")
                    )
                }
                try {
                    val dataBytes = if (dataB64.isEmpty()) ByteArray(0) else Base64.decode(dataB64)
                    val keyBytes = if (keyB64.isEmpty()) ByteArray(0) else Base64.decode(keyB64)
                    val ivBytes = if (ivB64.isEmpty()) ByteArray(0) else Base64.decode(ivB64)
                    val cipherBytes = PlatformScriptPrimitives.aesEncrypt(
                        data = dataBytes,
                        mode = mode,
                        key = keyBytes,
                        iv = ivBytes
                    )
                    json.encodeToString(
                        BridgeBinaryResult(ok = true, data = Base64.encode(cipherBytes))
                    )
                } catch (e: UnsupportedAesModeException) {
                    val detail = if (mode.isNotBlank()) "mode=${mode.trim().take(32)}" else ""
                    reportUnsupportedApiUsage(meta, "utils.crypto.aesEncrypt", detail)
                    json.encodeToString(BridgeBinaryResult(ok = false, error = e.message ?: "不支持的 AES 模式"))
                } catch (e: IllegalArgumentException) {
                    json.encodeToString(BridgeBinaryResult(ok = false, error = e.message ?: "AES 参数无效"))
                } catch (e: Exception) {
                    json.encodeToString(BridgeBinaryResult(ok = false, error = e.message ?: "AES 加密失败"))
                }
            }

            function("rsaEncrypt") { args ->
                if (args.getOrNull(0)?.toString() != hostToken) {
                    return@function json.encodeToString(BridgeBinaryResult(ok = false, error = "未授权的宿主调用"))
                }
                val dataB64 = args.getOrNull(1)?.toString().orEmpty()
                val publicKeyPem = args.getOrNull(2)?.toString().orEmpty()
                if (dataB64.length > 2_800_000 || publicKeyPem.length > 32_768) {
                    return@function json.encodeToString(
                        BridgeBinaryResult(ok = false, error = "RSA 输入参数超过安全长度上限")
                    )
                }
                try {
                    val dataBytes = if (dataB64.isEmpty()) ByteArray(0) else Base64.decode(dataB64)
                    val encrypted = PlatformScriptPrimitives.rsaEncrypt(dataBytes, publicKeyPem)
                    json.encodeToString(BridgeBinaryResult(ok = true, data = Base64.encode(encrypted)))
                } catch (e: Exception) {
                    json.encodeToString(BridgeBinaryResult(ok = false, error = e.message ?: "RSA 加密失败"))
                }
            }

            function("startZlib") { args ->
                if (args.getOrNull(0)?.toString() != hostToken) return@function Unit
                val opId = args.getOrNull(1)?.toString().orEmpty()
                val action = args.getOrNull(2)?.toString().orEmpty()
                val dataB64 = args.getOrNull(3)?.toString().orEmpty()
                val accepted = session.launchZlibTask(opId) { owner ->
                    val opResult = runCatching {
                        if (dataB64.length > 2_800_000) {
                            throw IllegalArgumentException("zlib 输入参数超过安全长度上限")
                        }
                        val input = if (dataB64.isEmpty()) ByteArray(0) else Base64.decode(dataB64)
                        val out = when (action) {
                            "inflate" -> PlatformScriptPrimitives.zlibInflate(input)
                            "deflate" -> PlatformScriptPrimitives.zlibDeflate(input)
                            else -> throw IllegalArgumentException("不支持的 zlib 操作: $action")
                        }
                        BridgeBinaryResult(ok = true, data = Base64.encode(out))
                    }.getOrElse { e ->
                        BridgeBinaryResult(ok = false, error = e.message ?: "zlib 处理失败")
                    }
                    if (!session.claimZlibForCallback(opId)) return@launchZlibTask
                    try {
                        val escapedId = json.encodeToString(opId)
                        val escapedResult = json.encodeToString(json.encodeToString(opResult))
                        session.evalMutex.withLock {
                            if (runtime.value.session === session) {
                                if (owner != null && !session.isDispatchPending(owner)) {
                                    val canceledResult = json.encodeToString(
                                        json.encodeToString(BridgeBinaryResult(ok = false, error = "zlib 任务已取消"))
                                    )
                                    session.evaluateOwned(
                                        LxScriptSession.ABORTED_OWNER,
                                        "globalThis.__lxOnZlibResult($escapedId, $canceledResult)"
                                    )
                                } else {
                                    session.evaluateOwned(owner, "globalThis.__lxOnZlibResult($escapedId, $escapedResult)")
                                }
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        logger.w(TAG, "回传 JS zlib 结果异常: opId=$opId", e)
                    }
                }
                if (!accepted) {
                    val escapedId = json.encodeToString(opId)
                    val rejectMsg = if (session.isAbortingOwner()) "zlib 任务已取消" else "并发 zlib 任务超过安全上限"
                    val escapedResult = json.encodeToString(
                        json.encodeToString(BridgeBinaryResult(ok = false, error = rejectMsg))
                    )
                    session.launchDetachedCallback { owner ->
                        runCatching {
                            session.evalMutex.withLock {
                                if (runtime.value.session === session) {
                                    session.evaluateOwned(owner, "globalThis.__lxOnZlibResult($escapedId, $escapedResult)")
                                }
                            }
                        }
                    }
                }
                Unit
            }

            function("log") { args ->
                if (args.getOrNull(0)?.toString() != hostToken) return@function Unit
                if (args.size >= 3) {
                    val level = args[1]?.toString().orEmpty().lowercase()
                    val msg = args[2]?.toString().orEmpty()
                    when (level) {
                        "warn" -> logger.w(TAG, "[JS] $msg")
                        "error" -> logger.e(TAG, "[JS] $msg")
                        else -> logger.d(TAG, "[JS] $msg")
                    }
                } else if (args.size >= 2) {
                    logger.d(TAG, "[JS] ${args.drop(1).joinToString(" ") { it.toString() }}")
                }
                Unit
            }

            function("onDispatchResult") { args ->
                if (args.getOrNull(0)?.toString() != hostToken) return@function Unit
                val reqId = args.getOrNull(1)?.toString().orEmpty()
                val rawResult = args.getOrNull(2)?.toString().orEmpty()
                session.completeDispatch(reqId, rawResult)
                Unit
            }

            function("reportUnsupportedApi") { args ->
                if (args.getOrNull(0)?.toString() != hostToken) return@function Unit
                val api = args.getOrNull(1)?.toString().orEmpty()
                val detail = args.getOrNull(2)?.toString().orEmpty()
                reportUnsupportedApiUsage(meta, api, detail)
                Unit
            }
        }
    }

    private fun reportUnsupportedApiUsage(
        meta: ScriptMeta,
        rawApi: String,
        rawDetail: String
    ) {
        val api = rawApi.trim().take(64)
        if (api.isEmpty()) return
        val detail = rawDetail.trim().take(120)
        val suffix = if (detail.isNotEmpty()) " ($detail)" else ""
        logger.w(TAG, "脚本调用暂不支持的 API: $api$suffix [script=${meta.name}]")
        runCatching {
            onUnsupportedApiUsed(
                LxUnsupportedApiInvocation(
                    api = api,
                    scriptName = meta.name,
                    scriptVersion = meta.version,
                    detail = detail
                )
            )
        }
    }

    private suspend fun handleBridgeHttpRequest(
        rawReq: String,
        owner: String? = null,
        session: LxScriptSession? = null
    ): String {
        val startMark = TimeSource.Monotonic.markNow()
        return try {
            val req = json.decodeFromString<BridgeHttpRequest>(rawReq)
            val rejection = ScriptSandboxPolicy.validateHttpRequest(req.url, req.method)
            if (rejection != null) {
                logger.w(TAG, "拦截非法脚本网络请求: $rejection")
                return json.encodeToString(BridgeHttpResponse(error = rejection))
            }
            val spec = HttpRequestSpec(
                url = req.url.trim(),
                method = req.method.trim().uppercase(),
                headers = req.headers,
                body = req.body,
                timeoutMs = (req.timeout ?: DEFAULT_SCRIPT_REQUEST_TIMEOUT_MS)
                    .coerceIn(1_000L, DEFAULT_SCRIPT_REQUEST_TIMEOUT_MS),
                binaryResponse = req.binary,
                bodyBytesBase64 = req.bodyBase64
            )
            session?.recordUpstreamRequest(owner, spec.url, spec.method, spec.headers)
            val response = withTimeoutOrNull(spec.timeoutMs) { networkClient.execute(spec) }
                ?: AppResult.Failure(AppError.Timeout("音源网络请求超时（${spec.timeoutMs}ms）"))
            when (val result = response) {
                is AppResult.Success -> {
                    val elapsedMs = startMark.elapsedNow().inWholeMilliseconds
                    logger.d(TAG, "JS HTTP ${spec.method} -> ${result.data.statusCode} (${elapsedMs}ms)")
                    json.encodeToString(
                        BridgeHttpResponse(
                            statusCode = result.data.statusCode,
                            statusMessage = result.data.statusMessage,
                            headers = result.data.headers,
                            body = result.data.body,
                            bodyBytes = result.data.body.encodeToByteArray().size,
                            bodyBase64 = result.data.bodyBytesBase64
                        )
                    )
                }
                is AppResult.Failure -> {
                    val elapsedMs = startMark.elapsedNow().inWholeMilliseconds
                    logger.w(TAG, "JS HTTP ${spec.method} 失败 (${elapsedMs}ms)")
                    json.encodeToString(
                        BridgeHttpResponse(error = result.error.message)
                    )
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val elapsedMs = startMark.elapsedNow().inWholeMilliseconds
            logger.e(TAG, "代理 HTTP 请求异常 (${elapsedMs}ms)", e)
            json.encodeToString(BridgeHttpResponse(error = e.message ?: "请求异常"))
        }
    }

    private fun parseLyricResponse(rawResponse: String): AppResult<ResolvedScriptLyric> {
        val dataElement = unwrapDispatchData(rawResponse)
        if (dataElement is AppResult.Failure) return dataElement
        val elem = (dataElement as AppResult.Success).data
        val resolved = when (elem) {
            is JsonPrimitive -> ResolvedScriptLyric(lyric = elem.contentOrNull.orEmpty())
            is JsonObject -> ResolvedScriptLyric(
                lyric = elem["lyric"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                tlyric = elem["tlyric"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                rlyric = elem["rlyric"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                lxlyric = elem["lxlyric"]?.jsonPrimitive?.contentOrNull.orEmpty()
            )
            else -> ResolvedScriptLyric()
        }
        if (resolved.isEmpty()) {
            return AppResult.Failure(AppError.ScriptExecutionFailed("脚本未返回有效歌词内容"))
        }
        return AppResult.Success(resolved)
    }

    private fun parsePicResponse(rawResponse: String): AppResult<String> {
        val dataElement = unwrapDispatchData(rawResponse)
        if (dataElement is AppResult.Failure) return dataElement
        val url = extractUrl((dataElement as AppResult.Success).data)?.trim()
        if (url.isNullOrBlank()) {
            return AppResult.Failure(AppError.ScriptExecutionFailed("脚本未返回有效的封面链接"))
        }
        if (!ScriptSandboxPolicy.isAllowedAudioUrl(url)) {
            logger.w(TAG, "拦截非 HTTP/HTTPS 封面链接协议")
            return AppResult.Failure(AppError.ScriptExecutionFailed("脚本返回了不受支持的封面链接协议"))
        }
        return AppResult.Success(url)
    }

    private fun unwrapDispatchData(rawResponse: String): AppResult<JsonElement?> {
        val root = try {
            json.parseToJsonElement(rawResponse).jsonObject
        } catch (e: Exception) {
            return AppResult.Failure(AppError.ParseError("脚本返回格式非法", e))
        }

        val ok = root["ok"]?.jsonPrimitive?.contentOrNull?.toBooleanStrictOrNull() ?: false
        if (!ok) {
            val errorMsg = root["error"]?.jsonPrimitive?.contentOrNull ?: "脚本返回未知错误"
            val stack = root["stack"]?.jsonPrimitive?.contentOrNull
            return AppResult.Failure(AppError.ScriptExecutionFailed(errorMsg, scriptStack = stack))
        }
        return AppResult.Success(root["data"])
    }

    private fun parseDispatchResponse(
        rawResponse: String,
        track: Track,
        quality: AudioQuality
    ): AppResult<ResolvedMusicUrl> {
        val dataResult = unwrapDispatchData(rawResponse)
        if (dataResult is AppResult.Failure) return dataResult
        val dataElement = (dataResult as AppResult.Success).data
        val url = extractUrl(dataElement)?.trim()
        if (url.isNullOrBlank()) {
            return AppResult.Failure(AppError.ScriptExecutionFailed("脚本未返回有效的音频直链"))
        }
        if (!ScriptSandboxPolicy.isAllowedAudioUrl(url)) {
            logger.w(TAG, "拦截非 HTTP/HTTPS 音频直链协议")
            return AppResult.Failure(AppError.ScriptExecutionFailed("脚本返回了不受支持的音频链接协议"))
        }

        return AppResult.Success(
            ResolvedMusicUrl(
                url = url,
                quality = quality,
                platform = track.platform
            )
        )
    }

    private fun extractUrl(element: JsonElement?): String? {
        return when (element) {
            is JsonPrimitive -> element.contentOrNull
            is JsonObject -> element["url"]?.jsonPrimitive?.contentOrNull
            else -> null
        }
    }

    private fun formatDuration(durationMs: Long): String {
        if (durationMs <= 0L) return "00:00"
        val totalSeconds = durationMs / 1000L
        val minutes = totalSeconds / 60L
        val seconds = totalSeconds % 60L
        return "${minutes.toString().padStart(2, '0')}:${seconds.toString().padStart(2, '0')}"
    }

    @Serializable
    private data class LxInitedPayload(
        val openDevTools: Boolean = false,
        val sources: Map<String, LxSourceDto> = emptyMap()
    )

    @Serializable
    private data class LxSourceDto(
        val name: String = "",
        val type: String = "music",
        val actions: List<String> = emptyList(),
        val qualitys: List<String> = emptyList()
    )

    @Serializable
    private data class BridgeHttpRequest(
        val url: String,
        val method: String = "GET",
        val headers: Map<String, String> = emptyMap(),
        val body: String? = null,
        val bodyBase64: String? = null,
        val timeout: Long? = null,
        val binary: Boolean = false
    )

    @Serializable
    private data class BridgeHttpResponse(
        val error: String? = null,
        val statusCode: Int = 0,
        val statusMessage: String = "",
        val headers: Map<String, String> = emptyMap(),
        val body: String = "",
        val bodyBytes: Int = 0,
        val bodyBase64: String? = null
    )

    @Serializable
    private data class BridgeBinaryResult(
        val ok: Boolean,
        val data: String = "",
        val error: String = ""
    )

    @Serializable
    private data class LxUpdateAlertPayload(
        val log: String = "",
        val updateUrl: String = ""
    )

    @Serializable
    private data class LxMediaDispatchPayload(
        val source: String,
        val action: String,
        val info: LxMediaDispatchInfo
    )

    @Serializable
    private data class LxMediaDispatchInfo(
        val musicInfo: LxMusicInfoPayload
    )

    @Serializable
    private data class LxDispatchPayload(
        val source: String,
        val action: String,
        val info: LxDispatchInfo
    )

    @Serializable
    private data class LxDispatchInfo(
        val type: String,
        val quality: String,
        val musicInfo: LxMusicInfoPayload
    )

    @Serializable
    private data class LxMusicInfoPayload(
        val id: String,
        val songmid: String,
        val name: String,
        val singer: String,
        val albumName: String,
        val interval: String,
        val hash: String = "",
        val meta: LxMusicMetaPayload = LxMusicMetaPayload()
    )

    @Serializable
    private data class LxMusicMetaPayload(
        val songId: String = "",
        val albumName: String = ""
    )
}
