@file:Suppress("ktlint:standard:max-line-length")

package app.rujiu.android.gateway

import app.rujiu.android.core.error.AppErrorKind
import app.rujiu.android.privacy.UrlPolicy
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

class GatewayClientTest {
    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.close()
    }

    private fun config(model: String = "deepseek-v4.1-flash"): GatewayConfig =
        GatewayConfig(
            baseUrl = server.url("/v1").toString().trimEnd('/'),
            model = model,
            hasKey = true,
        )

    private fun client(
        httpClient: OkHttpClient = OkHttpClient.Builder().readTimeout(2, TimeUnit.SECONDS).build(),
        retryLimit: Int = 2,
        sleeper: suspend (Long) -> Unit = { delay(0) },
        usageSink: GatewayUsageSink? = null,
    ): GatewayClient =
        GatewayClient(
            httpClient = httpClient,
            urlPolicy = UrlPolicy(allowInsecureLocalhost = true),
            sleeper = sleeper,
            retryLimit = retryLimit,
            usageSink = usageSink,
        )

    private fun successJson(content: String = "好的"): String =
        """
        {"model":"deepseek-v4.1-flash",
         "choices":[{"message":{"role":"assistant","content":"$content"},"finish_reason":"stop"}],
         "usage":{"prompt_tokens":11,"completion_tokens":4,"total_tokens":15}}
        """.trimIndent()

    private fun json(request: RecordedRequest): JsonObject = Json.parseToJsonElement(request.body!!.utf8()).jsonObject

    private fun sse(chunks: List<String>): String =
        buildString {
            for (chunk in chunks) {
                append("data: ")
                append(chunk)
                append("\n\n")
            }
        }

    private fun sseBody(
        first: String = "你",
        second: String = "好",
    ): String =
        sse(
            listOf(
                """{"choices":[{"delta":{"content":"$first"}}]}""",
                """{"choices":[{"delta":{"content":"$second"}}]}""",
                """{"choices":[{"delta":{},"finish_reason":"stop"}]}""",
                """{"choices":[],"usage":{"prompt_tokens":8,"completion_tokens":2,"total_tokens":10}}""",
                "[DONE]",
            ),
        )

    @Test
    fun completeParsesContentReasoningUsageAndLikeMostPreset() =
        runBlocking {
            server.enqueue(
                MockResponse
                    .Builder()
                    .code(200)
                    .addHeader("Content-Type", "application/json")
                    .body(
                        """
                        {"model":"deepseek-v4.1-flash",
                         "choices":[{"message":{"role":"assistant","content":"想你了",
                            "reasoning_content":"internal"},"finish_reason":"stop"}],
                         "usage":{"prompt_tokens":12,"completion_tokens":3,"total_tokens":15}}
                        """.trimIndent(),
                    ).build(),
            )
            val recorded = mutableListOf<Pair<GatewayPurpose, GatewayUsage>>()
            val sink = GatewayUsageSink { event -> recorded.add(event.purpose to event.usage) }

            val response =
                client(usageSink = sink).complete(
                    config(),
                    "sk-local-test",
                    listOf(GatewayMessage("system", "sys"), GatewayMessage("user", "你好")),
                )

            assertEquals("想你了", response.content)
            assertEquals("internal", response.reasoningContent)
            assertEquals("deepseek-v4.1-flash", response.model)
            assertEquals(GatewayUsage(12, 3, 15, estimated = false), response.usage)
            assertEquals(listOf(GatewayPurpose.CHAT to GatewayUsage(12, 3, 15, false)), recorded)

            val request = server.takeRequest()
            assertEquals("POST", request.method)
            assertEquals("/v1/chat/completions", request.url.encodedPath)
            assertEquals("Bearer sk-local-test", request.headers["Authorization"])
            assertEquals("Rujiu/0.1 (Android)", request.headers["User-Agent"])
            assertEquals("application/json", request.headers["Accept"])
            val body = json(request)
            assertEquals("deepseek-v4.1-flash", body["model"]!!.jsonPrimitive.content)
            assertEquals(0.93, body["temperature"]!!.jsonPrimitive.double, 0.0001)
            assertEquals(0.95, body["top_p"]!!.jsonPrimitive.double, 0.0001)
            assertEquals(0.20, body["presence_penalty"]!!.jsonPrimitive.double, 0.0001)
            assertEquals(0.30, body["frequency_penalty"]!!.jsonPrimitive.double, 0.0001)
            assertEquals(2048, body["max_tokens"]!!.jsonPrimitive.int)
            assertFalse(body["stream"]!!.jsonPrimitive.boolean)
            val messages = body["messages"]!!.jsonArray
            assertEquals(2, messages.size)
            assertEquals("sys", messages[0].jsonObject["content"]!!.jsonPrimitive.content)
            assertEquals("user", messages[1].jsonObject["role"]!!.jsonPrimitive.content)
        }

    @Test
    fun structuredPurposeUsesStructuredPresetAndHonorsOverride() =
        runBlocking {
            server.enqueue(
                MockResponse
                    .Builder()
                    .code(200)
                    .body(successJson("{}"))
                    .build(),
            )
            server.enqueue(
                MockResponse
                    .Builder()
                    .code(200)
                    .body(successJson("{}"))
                    .build(),
            )

            client().complete(
                config(),
                "sk-test",
                listOf(GatewayMessage("user", "extract")),
                GatewayPurpose.PROFILE,
            )
            val first = json(server.takeRequest())
            assertEquals(0.20, first["temperature"]!!.jsonPrimitive.double, 0.0001)
            assertEquals(0.80, first["top_p"]!!.jsonPrimitive.double, 0.0001)
            assertEquals(1200, first["max_tokens"]!!.jsonPrimitive.int)
            assertEquals(0.0, first["presence_penalty"]!!.jsonPrimitive.double, 0.0001)

            client().complete(
                config(),
                "sk-test",
                listOf(GatewayMessage("user", "hi")),
                GatewayPurpose.CHAT,
                maxTokensOverride = 77,
            )
            val second = json(server.takeRequest())
            assertEquals(77, second["max_tokens"]!!.jsonPrimitive.int)
            assertEquals(0.93, second["temperature"]!!.jsonPrimitive.double, 0.0001)
        }

    @Test
    fun rateLimitRetriesAfterRetryAfterAndThenSucceeds() =
        runBlocking {
            server.enqueue(
                MockResponse
                    .Builder()
                    .code(429)
                    .addHeader("Retry-After", "1")
                    .body("slow down")
                    .build(),
            )
            server.enqueue(
                MockResponse
                    .Builder()
                    .code(200)
                    .body(successJson())
                    .build(),
            )
            val delays = mutableListOf<Long>()

            val response =
                client(sleeper = { delays.add(it) }).complete(
                    config(),
                    "sk-test",
                    listOf(GatewayMessage("user", "hi")),
                )

            assertEquals("好的", response.content)
            assertEquals(listOf(1000L), delays)
            assertEquals(2, server.requestCount)
        }

    @Test
    fun unauthorizedIsNotRetriedAndErrorMessageNeverContainsKey() {
        server.enqueue(
            MockResponse
                .Builder()
                .code(401)
                .body("bad key")
                .build(),
        )
        val delays = mutableListOf<Long>()
        val thrown =
            assertThrows(GatewayException::class.java) {
                runBlocking {
                    client(sleeper = { delays.add(it) }).complete(
                        config(),
                        "sk-super-secret-value",
                        listOf(GatewayMessage("user", "hi")),
                    )
                }
            }

        assertEquals(AppErrorKind.UNAUTHORIZED, thrown.appError.kind)
        assertEquals(1, server.requestCount)
        assertTrue(delays.isEmpty())
        assertFalse(thrown.message.orEmpty().contains("sk-super-secret-value"))
    }

    @Test
    fun unsupportedFieldIsStrippedAndRetried() =
        runBlocking {
            server.enqueue(
                MockResponse
                    .Builder()
                    .code(400)
                    .body("""{"error":{"message":"Unknown field: temperature"}}""")
                    .build(),
            )
            server.enqueue(
                MockResponse
                    .Builder()
                    .code(200)
                    .body(successJson())
                    .build(),
            )
            val delays = mutableListOf<Long>()
            val gateway = client(sleeper = { delays.add(it) })

            val response = gateway.complete(config(), "sk-test", listOf(GatewayMessage("user", "hi")))

            assertEquals("好的", response.content)
            assertTrue(delays.isEmpty())
            val first = json(server.takeRequest())
            val second = json(server.takeRequest())
            assertTrue(first.containsKey("temperature"))
            assertFalse(second.containsKey("temperature"))
            assertTrue(second.containsKey("top_p"))
            assertEquals(2, server.requestCount)
        }

    @Test
    fun contextOverflowIsClassifiedAndNotRetried() {
        server.enqueue(
            MockResponse
                .Builder()
                .code(400)
                .body("""{"error":{"message":"maximum context length exceeded"}}""")
                .build(),
        )
        val thrown =
            assertThrows(GatewayException::class.java) {
                runBlocking { client().complete(config(), "sk-test", listOf(GatewayMessage("user", "long"))) }
            }
        assertEquals(AppErrorKind.CONTEXT_OVERFLOW, thrown.appError.kind)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun missingUsageIsMarkedEstimated() =
        runBlocking {
            server.enqueue(
                MockResponse
                    .Builder()
                    .code(200)
                    .body("""{"choices":[{"message":{"content":"hello"}}]}""")
                    .build(),
            )
            val response = client().complete(config(), "sk-test", listOf(GatewayMessage("user", "hi")))
            val usage = response.usage
            assertNotNull(usage)
            assertTrue(usage!!.estimated)
            assertEquals(usage.promptTokens + usage.completionTokens, usage.totalTokens)
        }

    @Test
    fun streamingEmitsDeltasAcrossChunksThenUsageAndCompletion() =
        runBlocking {
            server.enqueue(
                MockResponse
                    .Builder()
                    .code(200)
                    .addHeader("Content-Type", "text/event-stream; charset=utf-8")
                    .chunkedBody(sseBody(), 24)
                    .build(),
            )
            val used = mutableListOf<GatewayUsage>()
            val events =
                client(usageSink = GatewayUsageSink { event -> used.add(event.usage) })
                    .streamChat(config(), "sk-test", listOf(GatewayMessage("user", "hi")))
                    .toList()

            assertTrue(events.first() is StreamEvent.Started)
            assertEquals("你好", events.filterIsInstance<StreamEvent.TextDelta>().joinToString("") { it.text })
            val usage = events.filterIsInstance<StreamEvent.Usage>().single().usage
            assertEquals(GatewayUsage(8, 2, 10, estimated = false), usage)
            assertEquals("stop", events.filterIsInstance<StreamEvent.Completed>().single().finishReason)
            assertEquals(listOf(usage), used)
            assertTrue(events.none { it is StreamEvent.Failed })

            val body = json(server.takeRequest())
            assertTrue(body["stream"]!!.jsonPrimitive.boolean)
            assertTrue(
                body["stream_options"]!!.jsonObject["include_usage"]!!.jsonPrimitive.boolean,
            )
        }

    @Test
    fun streamFallsBackToWholeUnaryJsonWhenServerIgnoresStream() =
        runBlocking {
            server.enqueue(
                MockResponse
                    .Builder()
                    .code(200)
                    .addHeader("Content-Type", "application/json")
                    .body(
                        """{"choices":[{"message":{"content":"整段回答"}}],"usage":{"prompt_tokens":3,"completion_tokens":2,"total_tokens":5}}""",
                    ).build(),
            )
            val events = client().streamChat(config(), "sk-test", listOf(GatewayMessage("user", "hi"))).toList()

            assertTrue(events.first() is StreamEvent.Started)
            assertEquals("整段回答", events.filterIsInstance<StreamEvent.TextDelta>().joinToString("") { it.text })
            assertEquals(
                5,
                events
                    .filterIsInstance<StreamEvent.Usage>()
                    .single()
                    .usage.totalTokens,
            )
            assertTrue(events.last() is StreamEvent.Completed)
        }

    @Test
    fun streamRetriesBeforeStartButNotAfterStart() =
        runBlocking {
            server.enqueue(
                MockResponse
                    .Builder()
                    .code(500)
                    .body("oops")
                    .build(),
            )
            server.enqueue(
                MockResponse
                    .Builder()
                    .code(200)
                    .addHeader("Content-Type", "text/event-stream")
                    .body(sseBody())
                    .build(),
            )
            val delays = mutableListOf<Long>()
            val events =
                client(sleeper = { delays.add(it) })
                    .streamChat(config(), "sk-test", listOf(GatewayMessage("user", "hi")))
                    .toList()
            assertEquals(listOf(450L), delays)
            assertEquals(2, server.requestCount)
            assertTrue(events.first() is StreamEvent.Started)
            assertEquals("你好", events.filterIsInstance<StreamEvent.TextDelta>().joinToString("") { it.text })

            server.enqueue(
                MockResponse
                    .Builder()
                    .code(401)
                    .body("no")
                    .build(),
            )
            val failed = client().streamChat(config(), "sk-test", listOf(GatewayMessage("user", "hi"))).toList()
            assertEquals(1, failed.size)
            assertEquals(AppErrorKind.UNAUTHORIZED, (failed.single() as StreamEvent.Failed).error.kind)
        }

    @Test
    fun unaryTimeoutIsReportedAndRetried() {
        val slowClient =
            OkHttpClient
                .Builder()
                .retryOnConnectionFailure(false)
                .connectTimeout(1, TimeUnit.SECONDS)
                .readTimeout(100, TimeUnit.MILLISECONDS)
                .writeTimeout(1, TimeUnit.SECONDS)
                .build()
        repeat(3) {
            server.enqueue(
                MockResponse
                    .Builder()
                    .code(200)
                    .headersDelay(500, TimeUnit.MILLISECONDS)
                    .body(successJson())
                    .build(),
            )
        }
        val delays = mutableListOf<Long>()
        val thrown =
            assertThrows(GatewayException::class.java) {
                runBlocking {
                    client(httpClient = slowClient, sleeper = { delays.add(it) })
                        .complete(config(), "sk-test", listOf(GatewayMessage("user", "hi")))
                }
            }
        assertEquals(AppErrorKind.TIMEOUT, thrown.appError.kind)
        assertEquals(2, delays.size)
    }

    @Test
    fun connectionTestUsesModelsEndpointAndFallsBackToTinyChat() =
        runBlocking {
            server.enqueue(
                MockResponse
                    .Builder()
                    .code(200)
                    .addHeader("Content-Type", "application/json")
                    .body("""{"object":"list","data":[{"id":"deepseek-v4.1-flash"}]}""")
                    .build(),
            )
            val gateway = client()
            assertTrue(gateway.testConnection(config(), "sk-test").ok)
            val first = server.takeRequest()
            assertEquals("GET", first.method)
            assertEquals("/v1/models", first.url.encodedPath)
            assertEquals("Bearer sk-test", first.headers["Authorization"])
            assertNull(first.headers["Content-Type"])

            server.enqueue(
                MockResponse
                    .Builder()
                    .code(404)
                    .body("not here")
                    .build(),
            )
            server.enqueue(
                MockResponse
                    .Builder()
                    .code(200)
                    .body(successJson("pong"))
                    .build(),
            )
            assertTrue(gateway.testConnection(config(), "sk-test").ok)
            val second = server.takeRequest()
            assertEquals("/v1/models", second.url.encodedPath)
            val ping = server.takeRequest()
            assertEquals("POST", ping.method)
            assertEquals("/v1/chat/completions", ping.url.encodedPath)
            val pingBody = json(ping)
            assertEquals(1, pingBody["max_tokens"]!!.jsonPrimitive.int)
            assertFalse(pingBody["stream"]!!.jsonPrimitive.boolean)
        }

    @Test
    fun connectionTestRejectsHtmlPretendingToBeOk() =
        runBlocking {
            server.enqueue(
                MockResponse
                    .Builder()
                    .code(200)
                    .addHeader("Content-Type", "text/html")
                    .body("<html>you are offline</html>")
                    .build(),
            )
            val result = client().testConnection(config(), "sk-test")
            assertFalse(result.ok)
            assertNotNull(result.suggestion)
        }

    @Test
    fun transcribePostsMultipartAndHandlesSuccess() =
        runBlocking {
            server.enqueue(
                MockResponse
                    .Builder()
                    .code(200)
                    .addHeader("Content-Type", "application/json")
                    .body("""{"text":"你好世界"}""")
                    .build(),
            )
            val outcome = client().transcribe(config(), "sk-test", "voice.mp3", byteArrayOf(1, 2, 3, 4))
            assertEquals(TranscriptionOutcome.Success("你好世界"), outcome)
            val request = server.takeRequest()
            assertEquals("POST", request.method)
            assertEquals("/v1/audio/transcriptions", request.url.encodedPath)
            assertEquals("Bearer sk-test", request.headers["Authorization"])
            assertTrue(request.headers["Content-Type"].orEmpty().startsWith("multipart/form-data"))
            val body = request.body!!.utf8()
            assertTrue(body.contains("name=\"file\"; filename=\"voice.mp3\""))
            assertTrue(body.contains("Content-Type: audio/mpeg"))
            assertTrue(body.contains("name=\"model\""))
            assertTrue(body.contains("deepseek-v4.1-flash"))
        }

    @Test
    fun transcribeUnsupportedEndpointDegradesInsteadOfFailing() =
        runBlocking {
            server.enqueue(
                MockResponse
                    .Builder()
                    .code(404)
                    .body("Not Found")
                    .build(),
            )
            assertEquals(
                TranscriptionOutcome.Unsupported,
                client().transcribe(config(), "sk-test", "voice.m4a", byteArrayOf(1)),
            )

            server.enqueue(
                MockResponse
                    .Builder()
                    .code(400)
                    .body("""{"error":{"message":"This model does not support audio"}}""")
                    .build(),
            )
            assertEquals(
                TranscriptionOutcome.Unsupported,
                client().transcribe(config(), "sk-test", "voice.ogg", byteArrayOf(1)),
            )
        }

    @Test
    fun transcribeAuthFailureIsReported() =
        runBlocking {
            server.enqueue(
                MockResponse
                    .Builder()
                    .code(401)
                    .body("bad key")
                    .build(),
            )
            val outcome = client().transcribe(config(), "sk-test", "voice.wav", byteArrayOf(1))
            assertEquals(
                TranscriptionOutcome.Failure(
                    app.rujiu.android.core.error
                        .AppError(AppErrorKind.UNAUTHORIZED, 401),
                ),
                outcome,
            )
        }

    @Test
    fun streamCancellationStopsCollectorWithoutAnError() =
        runBlocking {
            val many =
                buildString {
                    append(sseBody().removeSuffix("\n\n"))
                    append("\n\n")
                    repeat(80) { append("data: {\"choices\":[{\"delta\":{\"content\":\"x\"}}]}\n\n") }
                    append("data: [DONE]\n\n")
                }
            server.enqueue(
                MockResponse
                    .Builder()
                    .code(200)
                    .addHeader("Content-Type", "text/event-stream")
                    .chunkedBody(many, 50)
                    .build(),
            )
            val events = client().streamChat(config(), "sk-test", listOf(GatewayMessage("user", "hi"))).toList()
            assertTrue(events.filterIsInstance<StreamEvent.TextDelta>().isNotEmpty())
            assertTrue(events.any { it is StreamEvent.Completed })

            // A consumer that stops after the first delta cancels the producer rather than draining it.
            server.enqueue(
                MockResponse
                    .Builder()
                    .code(200)
                    .addHeader("Content-Type", "text/event-stream")
                    .body(many)
                    .build(),
            )
            val firstTwo =
                client()
                    .streamChat(config(), "sk-test", listOf(GatewayMessage("user", "hi")))
                    .let { flow ->
                        val result = mutableListOf<StreamEvent>()
                        try {
                            kotlinx.coroutines.withTimeout(2_000) {
                                flow.collect { event ->
                                    result.add(event)
                                    if (result.size == 2) throw StopCollecting()
                                }
                            }
                        } catch (_: StopCollecting) {
                            // expected
                        }
                        result
                    }
            assertEquals(2, firstTwo.size)
            assertTrue(firstTwo[0] is StreamEvent.Started)
            assertTrue(firstTwo[1] is StreamEvent.TextDelta)
        }

    @Test
    fun chatRequestsCarryStableSessionIdPerChat() =
        runBlocking {
            server.enqueue(
                MockResponse
                    .Builder()
                    .code(200)
                    .body(successJson("a"))
                    .build(),
            )
            server.enqueue(
                MockResponse
                    .Builder()
                    .code(200)
                    .body(successJson("b"))
                    .build(),
            )

            val gateway = client()
            gateway.complete(config(), "sk-test", listOf(GatewayMessage("user", "hi")), chatId = "chat-stable-1")
            gateway.complete(config(), "sk-test", listOf(GatewayMessage("user", "hi again")), chatId = "chat-stable-1")

            assertEquals("chat-stable-1", server.takeRequest().headers["x-opencode-session"])
            assertEquals("chat-stable-1", server.takeRequest().headers["x-opencode-session"])
        }

    private class StopCollecting : RuntimeException(null, null, false, false)
}
