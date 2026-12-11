package com.xmusic.core.script

import com.dokar.quickjs.binding.define
import com.dokar.quickjs.binding.function
import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppLogger
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.NoOpAppLogger
import com.xmusic.core.model.ResolvedMusicUrl
import com.xmusic.core.model.ScriptInitResult
import com.xmusic.core.model.ScriptMeta
import com.xmusic.core.model.ScriptSourceCapability
import com.xmusic.core.model.Track
import com.xmusic.core.network.HttpRequestSpec
import com.xmusic.core.network.NetworkHttpClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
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

/**
 * 基于 quickjs-kt 的 LX v2 沙箱脚本引擎实现。
 */
class QuickJsLxScriptEngine(
    private val networkClient: NetworkHttpClient,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val logger: AppLogger = NoOpAppLogger
) : LxScriptEngine {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private data class RuntimeState(
        val generation: Long = 0,
        val session: LxScriptSession? = null,
        val initResult: ScriptInitResult? = null
    )

    private val runtime = MutableStateFlow(RuntimeState())
    override val currentInitResult: ScriptInitResult? get() = runtime.value.initResult
    override val currentSessionGeneration: Long?
        get() = runtime.value.let { state -> state.generation.takeIf { state.initResult != null } }

    override suspend fun loadScript(
        rawScript: String,
        scriptId: String,
        initTimeoutMs: Long
    ): AppResult<ScriptInitResult> {
        val starting = retireRuntime()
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
                        bindHostApis(session, meta)
                        engine.evaluate<Any?>(LxBootstrapScript.build(metaJson))
                        engine.evaluate<Any?>(rawScript)
                    }
                    session.inited.await()
                }
            }
            if (runtime.compareAndSet(loading, loading.copy(initResult = initResult))) {
                AppResult.Success(initResult)
            } else changedSession()
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            if (runtime.value.generation != starting.generation) return changedSession()
            logger.w(TAG, "脚本初始化超时 (${initTimeoutMs}ms): ${meta.name}", e)
            retireRuntime(starting.generation)
            AppResult.Failure(AppError.ScriptTimeout("音源脚本初始化超时（${initTimeoutMs}ms）", e))
        } catch (e: CancellationException) {
            val changed = runtime.value.generation != starting.generation
            retireRuntime(starting.generation)
            currentCoroutineContext().ensureActive()
            if (e is SessionChanged || changed) return changedSession()
            throw e
        } catch (e: Exception) {
            if (runtime.value.generation != starting.generation) return changedSession()
            logger.e(TAG, "脚本初始化失败: ${meta.name}", e)
            retireRuntime(starting.generation)
            AppResult.Failure(AppError.ScriptInitFailed(e.message ?: "音源脚本初始化失败", e))
        }
    }

    override suspend fun resolveMusicUrl(
        track: Track,
        quality: AudioQuality,
        timeoutMs: Long
    ): AppResult<ResolvedMusicUrl> {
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

        if (capability.actions.isNotEmpty() && !capability.actions.contains("musicUrl")) {
            return AppResult.Failure(
                AppError.UnsupportedAction("当前音源不支持 musicUrl 解析")
            )
        }

        val payload = json.encodeToString(
            LxDispatchPayload(
                source = track.platform.id,
                action = "musicUrl",
                info = LxDispatchInfo(
                    type = quality.lxKey,
                    quality = quality.lxKey,
                    musicInfo = LxMusicInfoPayload(
                        id = track.id,
                        songmid = track.songMid,
                        name = track.name,
                        singer = track.artist,
                        albumName = track.album,
                        interval = formatDuration(track.durationMs),
                        hash = track.extra["hash"].orEmpty(),
                        meta = LxMusicMetaPayload(
                            songId = track.songMid,
                            albumName = track.album
                        )
                    )
                )
            )
        )

        val (reqId, deferred) = session.createDispatch()
        return try {
            val rawResponse = withContext(dispatcher) {
                withTimeout(timeoutMs) {
                    val escapedReqId = json.encodeToString(reqId)
                    val escapedPayload = json.encodeToString(payload)
                    session.evalMutex.withLock {
                        requireCurrent(session)
                        session.engine.evaluate<Any?>("globalThis.__lxDispatchRequest($escapedReqId, $escapedPayload)")
                    }
                    deferred.await()
                }
            }
            val resolved = parseDispatchResponse(rawResponse, track, quality)
            currentCoroutineContext().ensureActive()
            requireCurrent(session)
            resolved
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            if (runtime.value.session !== session) return changedSession()
            logger.w(TAG, "解析播放链接超时 (${timeoutMs}ms): ${track.name}", e)
            AppResult.Failure(AppError.ScriptTimeout("解析播放链接超时（${timeoutMs}ms）", e))
        } catch (e: CancellationException) {
            currentCoroutineContext().ensureActive()
            if (e is SessionChanged || runtime.value.session !== session) return changedSession()
            throw e
        } catch (e: Exception) {
            logger.e(TAG, "脚本执行失败: ${track.name}", e)
            AppResult.Failure(AppError.ScriptExecutionFailed(e.message ?: "脚本执行异常", e))
        } finally {
            // 调用被取消时，清理仍挂起的派发，避免其继续留在会话的父任务中。
            session.removeDispatch(reqId)?.cancel()
        }
    }

    override fun close() {
        retireRuntime()
    }

    private fun retireRuntime(expectedGeneration: Long? = null): RuntimeState {
        while (true) {
            val previous = runtime.value
            if (expectedGeneration != null && previous.generation != expectedGeneration) return previous
            val next = RuntimeState(generation = previous.generation + 1)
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

    private fun bindHostApis(
        session: LxScriptSession,
        meta: ScriptMeta
    ) {
        val engine = session.engine
        engine.define("__lxHost") {
            function("onSend") { args ->
                val eventName = args.getOrNull(0)?.toString().orEmpty()
                val rawData = args.getOrNull(1)?.toString().orEmpty()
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
                    }
                }
                Unit
            }

            function("startHttpRequest") { args ->
                val reqId = args.getOrNull(0)?.toString().orEmpty()
                val rawReq = args.getOrNull(1)?.toString().orEmpty()
                session.launchHttpRequest(reqId) {
                    val rawResult = handleBridgeHttpRequest(rawReq)
                    try {
                        val escapedReqId = json.encodeToString(reqId)
                        val escapedResult = json.encodeToString(rawResult)
                        session.evalMutex.withLock {
                            if (runtime.value.session === session) {
                                engine.evaluate<Any?>("globalThis.__lxOnHttpResult($escapedReqId, $escapedResult)")
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        logger.w(TAG, "回传 JS HTTP 结果异常: reqId=$reqId", e)
                    }
                }
                Unit
            }

            function("cancelHttpRequest") { args ->
                val reqId = args.getOrNull(0)?.toString().orEmpty()
                session.cancelHttpRequest(reqId)
                Unit
            }

            function("startTimer") { args ->
                val timerId = args.getOrNull(0)?.toString()?.toDoubleOrNull()?.toLong() ?: return@function Unit
                val ms = args.getOrNull(1)?.toString()?.toDoubleOrNull()?.toLong()?.coerceAtLeast(0L) ?: 0L
                session.launchTimer(timerId) {
                    delay(ms)
                    try {
                        session.evalMutex.withLock {
                            if (runtime.value.session === session) {
                                engine.evaluate<Any?>("globalThis.__lxOnTimer($timerId)")
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        logger.w(TAG, "执行 JS 定时器回调异常: timerId=$timerId", e)
                    }
                }
                Unit
            }

            function("cancelTimer") { args ->
                val timerId = args.getOrNull(0)?.toString()?.toDoubleOrNull()?.toLong()
                if (timerId != null) {
                    session.cancelTimer(timerId)
                }
                Unit
            }

            function("md5") { args ->
                val input = args.getOrNull(0)?.toString().orEmpty()
                PureMd5.digestHex(input)
            }

            function("log") { args ->
                if (args.size >= 2) {
                    val level = args[0]?.toString().orEmpty().lowercase()
                    val msg = args[1]?.toString().orEmpty()
                    when (level) {
                        "warn" -> logger.w(TAG, "[JS] $msg")
                        "error" -> logger.e(TAG, "[JS] $msg")
                        else -> logger.d(TAG, "[JS] $msg")
                    }
                } else {
                    logger.d(TAG, "[JS] ${args.joinToString(" ") { it.toString() }}")
                }
                Unit
            }

            function("onDispatchResult") { args ->
                val reqId = args.getOrNull(0)?.toString().orEmpty()
                val rawResult = args.getOrNull(1)?.toString().orEmpty()
                session.removeDispatch(reqId)?.complete(rawResult)
                Unit
            }
        }
    }

    private suspend fun handleBridgeHttpRequest(rawReq: String): String {
        val startMark = TimeSource.Monotonic.markNow()
        return try {
            val req = json.decodeFromString<BridgeHttpRequest>(rawReq)
            val spec = HttpRequestSpec(
                url = req.url,
                method = req.method,
                headers = req.headers,
                body = req.body,
                timeoutMs = (req.timeout ?: 4_000L).coerceIn(1_000L, 6_000L)
            )
            when (val result = networkClient.execute(spec)) {
                is AppResult.Success -> {
                    val elapsedMs = startMark.elapsedNow().inWholeMilliseconds
                    logger.d(TAG, "JS HTTP ${spec.method} ${spec.url} -> ${result.data.statusCode} (${elapsedMs}ms)")
                    json.encodeToString(
                        BridgeHttpResponse(
                            statusCode = result.data.statusCode,
                            headers = result.data.headers,
                            body = result.data.body
                        )
                    )
                }
                is AppResult.Failure -> {
                    val elapsedMs = startMark.elapsedNow().inWholeMilliseconds
                    logger.w(TAG, "JS HTTP 失败 ${spec.method} ${spec.url} (${elapsedMs}ms): ${result.error.message}")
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

    private fun parseDispatchResponse(
        rawResponse: String,
        track: Track,
        quality: AudioQuality
    ): AppResult<ResolvedMusicUrl> {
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

        val dataElement = root["data"]
        val url = extractUrl(dataElement)
        if (url.isNullOrBlank()) {
            return AppResult.Failure(AppError.ScriptExecutionFailed("脚本未返回有效的音频直链"))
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
        val timeout: Long? = null
    )

    @Serializable
    private data class BridgeHttpResponse(
        val error: String? = null,
        val statusCode: Int = 0,
        val headers: Map<String, String> = emptyMap(),
        val body: String = ""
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
