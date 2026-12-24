package app.rujiu.android.gateway

import app.rujiu.android.core.error.AppError
import app.rujiu.android.core.error.AppErrorKind
import app.rujiu.android.core.error.AppErrors
import app.rujiu.android.privacy.AppLog
import app.rujiu.android.privacy.UrlPolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.Call
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.ResponseBody
import java.io.IOException
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.util.UUID
import java.util.concurrent.TimeUnit

fun interface GatewayUsageSink {
    fun record(event: GatewayUsageEvent)
}

/**
 * One OpenAI-compatible client for every model call. No telemetry, no alternative endpoint.
 * Keys are passed in memory from SecretStore and are never logged.
 */
class GatewayClient(
    private val httpClient: OkHttpClient = defaultHttpClient(),
    private val json: Json =
        Json {
            ignoreUnknownKeys = true
            isLenient = true
        },
    private val urlPolicy: UrlPolicy = UrlPolicy(),
    private val sleeper: suspend (Long) -> Unit = { delay(it) },
    private val retryLimit: Int = 2,
    private val usageSink: GatewayUsageSink? = null,
    private val clientSessionId: String = UUID.randomUUID().toString(),
) {
    private val jsonMedia: MediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun complete(
        config: GatewayConfig,
        apiKey: String,
        messages: List<GatewayMessage>,
        purpose: GatewayPurpose = GatewayPurpose.CHAT,
        maxTokensOverride: Int? = null,
        chatId: String? = null,
    ): GatewayResponse {
        val payload = buildChatPayload(config.model, messages, purpose, maxTokensOverride, stream = false)
        val response = executeUnary(config, apiKey, payload, purpose, chatId ?: clientSessionId)
        val finalResponse =
            if (response.usage == null) {
                response.copy(usage = estimateUsage(messages, response.content))
            } else {
                response
            }
        finalResponse.usage?.let { usageSink?.record(GatewayUsageEvent(purpose, it, config.model, chatId)) }
        return finalResponse
    }

    fun streamChat(
        config: GatewayConfig,
        apiKey: String,
        messages: List<GatewayMessage>,
        purpose: GatewayPurpose = GatewayPurpose.CHAT,
        maxTokensOverride: Int? = null,
        chatId: String? = null,
    ): Flow<StreamEvent> =
        channelFlow {
            val payload = buildChatPayload(config.model, messages, purpose, maxTokensOverride, stream = true)
            var attempt = 0
            var stripTries = 0
            while (true) {
                val call =
                    httpClient.newCall(
                        buildRequest(config, apiKey, payload, stream = true, sessionId = chatId ?: clientSessionId),
                    )
                val watcher =
                    launch {
                        try {
                            awaitCancellation()
                        } finally {
                            call.cancel()
                        }
                    }
                var started = false
                try {
                    val response = withContext(Dispatchers.IO) { call.execute() }
                    if (!response.isSuccessful) {
                        val body = response.use { it.body.string() }
                        val error = errorFrom(response.code, response.header("Retry-After"), body)
                        if (error.kind == AppErrorKind.UNSUPPORTED_FIELD && stripTries == 0) {
                            val field = findOffendingField(body)
                            if (field != null && payload.remove(field) != null) {
                                stripTries++
                                continue
                            }
                        }
                        if (error.retryable && attempt < retryLimit) {
                            attempt++
                            sleeper(retryDelayMillis(attempt, error.retryAfterSeconds))
                            continue
                        }
                        send(StreamEvent.Failed(error))
                        return@channelFlow
                    }

                    started = true
                    send(StreamEvent.Started(null))
                    val contentType = response.header("Content-Type").orEmpty()
                    val isSseHeader = contentType.contains("text/event-stream", ignoreCase = true)

                    var accumulated = StringBuilder()
                    var finalUsage: GatewayUsage? = null
                    var finishReason: String? = null
                    var done = false

                    suspend fun emitChunk(chunk: SseChunk) {
                        if (!chunk.text.isNullOrEmpty()) {
                            accumulated.append(chunk.text)
                            send(StreamEvent.TextDelta(chunk.text))
                        }
                        if (chunk.usage != null) finalUsage = chunk.usage
                        if (chunk.finishReason != null) finishReason = chunk.finishReason
                    }

                    suspend fun finishStream() {
                        val usage = finalUsage ?: estimateUsage(messages, accumulated.toString())
                        send(StreamEvent.Usage(usage))
                        usageSink?.record(GatewayUsageEvent(purpose, usage, config.model, chatId))
                        send(StreamEvent.Completed(finishReason))
                    }

                    val res = response
                    try {
                        if (isSseHeader) {
                            val source = res.body.source()
                            while (!done) {
                                val line = withContext(Dispatchers.IO) { source.readUtf8Line() } ?: break
                                val data = line.removePrefix("data:").trim()
                                if (!line.startsWith("data:")) continue
                                if (data == "[DONE]") {
                                    done = true
                                    break
                                }
                                if (data.isEmpty()) continue
                                emitChunk(parseSseChunk(data) ?: continue)
                            }
                        } else {
                            val text = withContext(Dispatchers.IO) { res.body.string() }
                            if (text.trimStart().startsWith("data:")) {
                                for (line in text.lineSequence()) {
                                    if (done) break
                                    if (!line.startsWith("data:")) continue
                                    val data = line.removePrefix("data:").trim()
                                    if (data == "[DONE]") {
                                        done = true
                                        break
                                    }
                                    if (data.isEmpty()) continue
                                    emitChunk(parseSseChunk(data) ?: continue)
                                }
                            } else {
                                // Some compatible gateways ignore stream=true and return one JSON object.
                                val unary = parseUnary(text)
                                unary.content.takeIf { it.isNotEmpty() }?.let { send(StreamEvent.TextDelta(it)) }
                                val usage = unary.usage ?: estimateUsage(messages, unary.content)
                                send(StreamEvent.Usage(usage))
                                usageSink?.record(GatewayUsageEvent(purpose, usage, config.model, chatId))
                                send(StreamEvent.Completed(null))
                                return@channelFlow
                            }
                        }
                    } finally {
                        res.close()
                    }
                    finishStream()
                    return@channelFlow
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    AppLog.warn(
                        "gateway_stream_failed",
                        mapOf(
                            "type" to e.javaClass.name,
                            "cause" to e.cause?.javaClass?.name,
                            "frames" to e.stackTrace.take(4).joinToString(" | "),
                        ),
                    )
                    val error = errorFromThrowable(e).appError
                    if (!started && error.retryable && attempt < retryLimit) {
                        attempt++
                        sleeper(retryDelayMillis(attempt, null))
                        continue
                    }
                    send(StreamEvent.Failed(error))
                    return@channelFlow
                } finally {
                    watcher.cancel()
                }
            }
        }

    /** Validates the endpoint. GET /models is preferred; a 404/405 falls back to a 1-token chat test. */
    suspend fun testConnection(
        config: GatewayConfig,
        apiKey: String,
    ): ConnectionTestResult {
        val normalized =
            urlPolicy.apiBaseUrl(config.baseUrl)
                ?: return ConnectionTestResult(
                    ok = false,
                    message = "服务地址填得不对，没法连接。",
                    suggestion = "服务地址需要以 https:// 开头（加密连接保护聊天隐私）",
                )
        if (apiKey.isBlank()) {
            return ConnectionTestResult(false, "还没有填写 API Key（密钥）。", "请先粘贴你的 API 密钥再试。")
        }
        try {
            val modelsUrl = "$normalized/models"
            val request =
                Request
                    .Builder()
                    .url(modelsUrl)
                    .header("Authorization", "Bearer $apiKey")
                    .header("Accept", "application/json")
                    .header("User-Agent", "Rujiu/0.1 (Android)")
                    .header("x-opencode-session", clientSessionId)
                    .get()
                    .build()
            val call = httpClient.newCall(request)
            val response = withContext(Dispatchers.IO) { call.execute() }
            val code = response.code
            val body = response.use { it.body.string() }
            if (response.isSuccessful) {
                // A 200 HTML error page is not a successful OpenAI-compatible endpoint.
                val looksLikeModelList = runCatching { json.parseToJsonElement(body).jsonObject["data"] is JsonArray }.getOrDefault(false)
                if (looksLikeModelList) return ConnectionTestResult(true, "连接成功，可以开始聊天了。")
                return ConnectionTestResult(false, "这个地址没能认出模型服务。", "请检查服务地址有没有填错，默认地址通常不用改。")
            }
            if (code == 404 || code == 405 || code == 501) {
                return testWithTinyChat(config, apiKey)
            }
            return connectionFailureFrom(AppErrors.fromHttp(code, body, response.header("Retry-After")?.toLongOrNull()))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            return connectionFailureFrom(errorFromThrowable(e).appError)
        }
    }

    private suspend fun testWithTinyChat(
        config: GatewayConfig,
        apiKey: String,
    ): ConnectionTestResult {
        val payload =
            linkedMapOf<String, JsonElement>(
                "model" to JsonPrimitive(config.model),
                "messages" to
                    buildJsonArray {
                        add(
                            buildJsonObject {
                                put("role", "user")
                                put("content", "ping")
                            },
                        )
                    },
                "max_tokens" to JsonPrimitive(1),
                "stream" to JsonPrimitive(false),
            )
        return try {
            val response = executeUnary(config, apiKey, payload, GatewayPurpose.TEST)
            response.usage?.let { usageSink?.record(GatewayUsageEvent(GatewayPurpose.TEST, it, config.model)) }
            ConnectionTestResult(true, "连接成功，可以开始聊天了。")
        } catch (e: GatewayException) {
            connectionFailureFrom(e.appError)
        } catch (e: SerializationException) {
            connectionFailureFrom(AppError(AppErrorKind.MALFORMED))
        }
    }

    private fun connectionFailureFrom(error: AppError): ConnectionTestResult {
        val suggestion =
            when (error.kind) {
                AppErrorKind.UNAUTHORIZED -> "请检查 API Key 是否复制完整、是否仍然有效。"
                AppErrorKind.FORBIDDEN -> "请检查这个 Key 是否有权限使用所选模型。"
                AppErrorKind.RATE_LIMITED -> "模型服务正在限流，请稍后重试。"
                AppErrorKind.NETWORK -> "请检查手机的网络连接，以及服务地址能不能正常打开。"
                AppErrorKind.TIMEOUT -> "等模型回应太久了，请检查网络后再试一次。"
                AppErrorKind.SERVER -> "模型服务商那边暂时出错，可以稍后再试或换一个模型。"
                AppErrorKind.CONTEXT_OVERFLOW -> "测试内容超长了，请到「服务地址与高级设置」调整「记住的聊天长度」。"
                AppErrorKind.UNSUPPORTED_FIELD -> "当前模型不支持某项功能设置，请换一个常用模型试试。"
                AppErrorKind.BAD_REQUEST -> "请检查服务地址和模型名称有没有填错。"
                AppErrorKind.MALFORMED -> "模型返回的内容没能读懂，请确认模型名称填对了。"
                AppErrorKind.UNSUPPORTED_MODALITY -> "当前模型不支持这种内容。"
                AppErrorKind.CANCELLED -> "已取消。"
                AppErrorKind.UNKNOWN -> "请检查配置后再试。"
            }
        return ConnectionTestResult(false, error.userMessage, suggestion)
    }

    /**
     * Optional OpenAI-compatible speech-to-text. Missing support is a normal degraded state:
     * the user can still type, and the voice presentation stays visible in the transcript.
     */
    suspend fun transcribe(
        config: GatewayConfig,
        apiKey: String,
        fileName: String,
        audio: ByteArray,
    ): TranscriptionOutcome {
        val transcriptionUrl = urlPolicy.audioTranscriptionsUrl(config.baseUrl)
        if (transcriptionUrl == null) {
            return TranscriptionOutcome.Failure(AppError(AppErrorKind.BAD_REQUEST))
        }
        val mediaType =
            when (fileName.substringAfterLast('.', "").lowercase()) {
                "m4a", "mp4" -> "audio/mp4"
                "mp3" -> "audio/mpeg"
                "wav" -> "audio/wav"
                "amr" -> "audio/amr"
                "ogg", "opus" -> "audio/ogg"
                else -> "application/octet-stream"
            }.toMediaType()
        val body =
            MultipartBody
                .Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("model", config.model)
                .addFormDataPart("file", fileName, audio.toRequestBody(mediaType))
                .build()
        val request =
            Request
                .Builder()
                .url(transcriptionUrl)
                .header("Authorization", "Bearer ${apiKey.trim()}")
                .header("User-Agent", "Rujiu/0.1 (Android)")
                .header("x-opencode-session", clientSessionId)
                .post(body)
                .build()
        val call = httpClient.newCall(request)
        return try {
            coroutineScope {
                val watcher =
                    launch {
                        try {
                            awaitCancellation()
                        } finally {
                            call.cancel()
                        }
                    }
                try {
                    val response = withContext(Dispatchers.IO) { call.execute() }
                    val code = response.code
                    val retryAfter = response.header("Retry-After")
                    val successful = response.isSuccessful
                    val text = response.use { it.body.string() }
                    if (successful) {
                        val content =
                            runCatching {
                                json
                                    .parseToJsonElement(text)
                                    .jsonObject["text"]
                                    ?.jsonPrimitive
                                    ?.contentOrNull
                            }.getOrNull()
                        if (!content.isNullOrBlank()) {
                            TranscriptionOutcome.Success(content)
                        } else {
                            TranscriptionOutcome.Failure(AppError(AppErrorKind.MALFORMED))
                        }
                    } else {
                        val lower = text.lowercase()
                        val unsupported =
                            code in setOf(404, 405, 415, 501) ||
                                (
                                    code == 400 &&
                                        listOf("audio", "transcri", "not support", "unsupported", "modal")
                                            .any { lower.contains(it) }
                                )
                        if (unsupported) {
                            TranscriptionOutcome.Unsupported
                        } else {
                            TranscriptionOutcome.Failure(errorFrom(code, retryAfter, text))
                        }
                    }
                } finally {
                    watcher.cancel()
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            TranscriptionOutcome.Failure(errorFromThrowable(e).appError)
        }
    }

    private sealed interface AttemptOutcome {
        data class Success(
            val response: GatewayResponse,
        ) : AttemptOutcome

        data class Failure(
            val error: AppError,
            val body: String? = null,
        ) : AttemptOutcome
    }

    private suspend fun executeUnary(
        config: GatewayConfig,
        apiKey: String,
        payload: LinkedHashMap<String, JsonElement>,
        purpose: GatewayPurpose,
        sessionId: String = clientSessionId,
    ): GatewayResponse {
        var attempt = 0
        var stripTries = 0
        while (true) {
            val call = httpClient.newCall(buildRequest(config, apiKey, payload, stream = false, sessionId = sessionId))
            val outcome =
                kotlinx.coroutines.coroutineScope {
                    val watcher =
                        launch {
                            try {
                                awaitCancellation()
                            } finally {
                                call.cancel()
                            }
                        }
                    try {
                        val response = withContext(Dispatchers.IO) { call.execute() }
                        if (!response.isSuccessful) {
                            val body = response.use { it.body.string() }
                            AttemptOutcome.Failure(
                                errorFrom(response.code, response.header("Retry-After"), body),
                                body,
                            )
                        } else {
                            val text = response.use { it.body.string() }
                            AttemptOutcome.Success(parseUnary(text))
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: GatewayException) {
                        AttemptOutcome.Failure(e.appError)
                    } catch (e: SerializationException) {
                        AttemptOutcome.Failure(AppError(AppErrorKind.MALFORMED))
                    } catch (e: Throwable) {
                        AttemptOutcome.Failure(errorFromThrowable(e).appError)
                    } finally {
                        watcher.cancel()
                    }
                }
            when (outcome) {
                is AttemptOutcome.Success -> {
                    return outcome.response
                }

                is AttemptOutcome.Failure -> {
                    val error = outcome.error
                    if (error.kind == AppErrorKind.UNSUPPORTED_FIELD && stripTries == 0) {
                        val field = outcome.body?.let(::findOffendingField)
                        if (field != null && payload.remove(field) != null) {
                            stripTries++
                            continue
                        }
                    }
                    if (error.retryable && attempt < retryLimit) {
                        attempt++
                        sleeper(retryDelayMillis(attempt, error.retryAfterSeconds))
                        continue
                    }
                    throw GatewayException(error)
                }
            }
        }
    }

    private fun buildRequest(
        config: GatewayConfig,
        apiKey: String,
        payload: Map<String, JsonElement>,
        stream: Boolean,
        sessionId: String = clientSessionId,
    ): Request {
        val url =
            urlPolicy.chatCompletionsUrl(config.baseUrl)
                ?: throw GatewayException(AppError(AppErrorKind.BAD_REQUEST))
        if (apiKey.isBlank()) throw GatewayException(AppError(AppErrorKind.UNAUTHORIZED))
        val body = JsonObject(payload).toString().toRequestBody(jsonMedia)
        return Request
            .Builder()
            .url(url)
            .header("Authorization", "Bearer $apiKey")
            .header("Content-Type", "application/json; charset=utf-8")
            .header("Accept", if (stream) "text/event-stream" else "application/json")
            .header("User-Agent", "Rujiu/0.1 (Android)")
            .header("x-opencode-session", sessionId)
            .post(body)
            .build()
    }

    private fun buildChatPayload(
        model: String,
        messages: List<GatewayMessage>,
        purpose: GatewayPurpose,
        maxTokensOverride: Int?,
        stream: Boolean,
    ): LinkedHashMap<String, JsonElement> {
        val conversational = purpose == GatewayPurpose.CHAT || purpose == GatewayPurpose.PROACTIVE
        val payload = linkedMapOf<String, JsonElement>()
        payload["model"] = JsonPrimitive(model)
        payload["messages"] = buildMessages(messages)
        payload["stream"] = JsonPrimitive(stream)
        payload["temperature"] = JsonPrimitive(if (conversational) LikeMostPreset.temperature else StructuredPreset.temperature)
        payload["top_p"] = JsonPrimitive(if (conversational) LikeMostPreset.topP else StructuredPreset.topP)
        payload["presence_penalty"] = JsonPrimitive(if (conversational) LikeMostPreset.presencePenalty else 0.0)
        payload["frequency_penalty"] = JsonPrimitive(if (conversational) LikeMostPreset.frequencyPenalty else 0.0)
        payload["max_tokens"] =
            JsonPrimitive(
                maxTokensOverride ?: if (conversational) LikeMostPreset.maxTokens else StructuredPreset.maxTokens,
            )
        if (stream) {
            payload["stream_options"] = buildJsonObject { put("include_usage", true) }
        }
        return payload
    }

    private fun buildMessages(messages: List<GatewayMessage>): JsonArray =
        buildJsonArray {
            for (message in messages) {
                add(
                    buildJsonObject {
                        put("role", message.role)
                        if (message.imageDataUrls.isEmpty()) {
                            put("content", message.content)
                        } else {
                            put(
                                "content",
                                buildJsonArray {
                                    add(
                                        buildJsonObject {
                                            put("type", "text")
                                            put("text", message.content)
                                        },
                                    )
                                    for (url in message.imageDataUrls) {
                                        add(
                                            buildJsonObject {
                                                put("type", "image_url")
                                                put("image_url", buildJsonObject { put("url", url) })
                                            },
                                        )
                                    }
                                },
                            )
                        }
                    },
                )
            }
        }

    private fun parseUnary(text: String): GatewayResponse {
        if (text.isBlank()) throw GatewayException(AppError(AppErrorKind.MALFORMED))
        val root =
            try {
                json.parseToJsonElement(text).jsonObject
            } catch (e: Exception) {
                throw GatewayException(AppError(AppErrorKind.MALFORMED))
            }
        val choices = root["choices"] as? JsonArray
        val message =
            choices?.firstOrNull()?.jsonObject?.get("message") as? JsonObject
                ?: throw GatewayException(AppError(AppErrorKind.MALFORMED))
        val content = (message["content"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        val reasoning = (message["reasoning_content"] as? JsonPrimitive)?.contentOrNull
        return GatewayResponse(
            content = content,
            reasoningContent = reasoning,
            usage = parseUsage(root["usage"]),
            model = (root["model"] as? JsonPrimitive)?.contentOrNull,
        )
    }

    private fun parseUsage(element: JsonElement?): GatewayUsage? {
        val obj = element as? JsonObject ?: return null
        val prompt = (obj["prompt_tokens"] as? JsonPrimitive)?.intOrNull ?: return null
        val completion = (obj["completion_tokens"] as? JsonPrimitive)?.intOrNull ?: return null
        val total = (obj["total_tokens"] as? JsonPrimitive)?.intOrNull ?: (prompt + completion)
        return GatewayUsage(prompt, completion, total)
    }

    private fun parseSseChunk(data: String): SseChunk? {
        val root =
            try {
                json.parseToJsonElement(data).jsonObject
            } catch (e: Exception) {
                return null
            }
        val choice = (root["choices"] as? JsonArray)?.firstOrNull()?.jsonObject
        val delta = choice?.get("delta") as? JsonObject
        val text = (delta?.get("content") as? JsonPrimitive)?.contentOrNull
        val finish = (choice?.get("finish_reason") as? JsonPrimitive)?.contentOrNull
        val usage = parseUsage(root["usage"])
        if (text.isNullOrEmpty() && finish == null && usage == null) return null
        return SseChunk(text, usage, finish)
    }

    private fun errorFrom(
        status: Int,
        retryAfterHeader: String?,
        body: String,
    ): AppError = AppErrors.fromHttp(status, body, retryAfterHeader?.trim()?.toLongOrNull())

    private fun errorFromThrowable(throwable: Throwable): GatewayException {
        val kind =
            when {
                throwable is GatewayException -> return throwable
                throwable is SerializationException -> AppErrorKind.MALFORMED
                throwable is SocketTimeoutException || throwable is InterruptedIOException -> AppErrorKind.TIMEOUT
                throwable is IOException -> AppErrorKind.NETWORK
                else -> AppErrorKind.UNKNOWN
            }
        val timeout = throwable.cause is SocketTimeoutException
        return GatewayException(AppError(if (timeout) AppErrorKind.TIMEOUT else kind))
    }

    private fun findOffendingField(body: String): String? {
        val lower = body.lowercase()
        return OPTIONAL_FIELDS.firstOrNull { field ->
            lower.contains(field) || lower.contains(field.replace('_', '-'))
        }
    }

    private fun retryDelayMillis(
        attempt: Int,
        retryAfterSeconds: Long?,
    ): Long {
        if (retryAfterSeconds != null) return (retryAfterSeconds * 1000L).coerceIn(0L, 30_000L)
        return (450L shl (attempt - 1).coerceAtLeast(0)).coerceIn(450L, 4_000L)
    }

    private fun estimateUsage(
        messages: List<GatewayMessage>,
        output: String,
    ): GatewayUsage {
        val prompt = messages.sumOf { it.content.length / 2 + 4 }
        val completion = (output.length / 2).coerceAtLeast(1)
        return GatewayUsage(prompt, completion, prompt + completion, estimated = true)
    }

    private data class SseChunk(
        val text: String?,
        val usage: GatewayUsage?,
        val finishReason: String?,
    )

    companion object {
        private val OPTIONAL_FIELDS =
            listOf(
                "stream_options",
                "frequency_penalty",
                "presence_penalty",
                "temperature",
                "top_p",
                "max_tokens",
                "response_format",
            )

        fun defaultHttpClient(): OkHttpClient =
            OkHttpClient
                .Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                .readTimeout(120, TimeUnit.SECONDS)
                .build()
    }
}
