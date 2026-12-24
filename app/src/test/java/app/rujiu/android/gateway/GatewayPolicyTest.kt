package app.rujiu.android.gateway

import app.rujiu.android.core.error.AppErrorKind
import app.rujiu.android.privacy.UrlPolicy
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

class GatewayPolicyTest {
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

    private fun client() =
        GatewayClient(
            httpClient = OkHttpClient.Builder().readTimeout(2, TimeUnit.SECONDS).build(),
            urlPolicy = UrlPolicy(allowInsecureLocalhost = true),
            sleeper = { delay(0) },
        )

    private fun config() = GatewayConfig(server.url("/v1").toString().trimEnd('/'), "deepseek-v4.1-flash", true)

    private fun messages() =
        listOf(GatewayMessage("system", "prompt")) +
            (1..6).map { index -> GatewayMessage(if (index % 2 == 1) "user" else "assistant", "消息$index") }

    private fun overflowResponse(): MockResponse =
        MockResponse
            .Builder()
            .code(400)
            .body("""{"error":{"message":"maximum context length exceeded"}}""")
            .build()

    private fun successResponse(): MockResponse =
        MockResponse
            .Builder()
            .code(200)
            .addHeader("Content-Type", "application/json")
            .body(
                """
                {"model":"deepseek-v4.1-flash",
                 "choices":[{"message":{"role":"assistant","content":"回复"},"finish_reason":"stop"}],
                 "usage":{"prompt_tokens":3,"completion_tokens":1,"total_tokens":4}}
                """.trimIndent(),
            ).build()

    @Test
    fun contextOverflowRetriesOnceWithASmallerConversation() =
        runBlocking {
            server.enqueue(overflowResponse())
            server.enqueue(successResponse())
            val response = GatewayPolicy(client()).complete(config(), "sk-test", messages(), chatId = "c1")
            assertEquals("回复", response.content)
            assertEquals(2, server.requestCount)

            val first = Json.parseToJsonElement(server.takeRequest().body!!.utf8()).jsonObject
            val second = Json.parseToJsonElement(server.takeRequest().body!!.utf8()).jsonObject
            val firstMessages = first["messages"]!!.jsonArray
            val secondMessages = second["messages"]!!.jsonArray
            assertEquals(7, firstMessages.size)
            assertEquals(4, secondMessages.size)
            assertEquals(
                "prompt",
                secondMessages
                    .first()
                    .jsonObject["content"]!!
                    .jsonPrimitive.content,
            )
            assertEquals(
                "消息6",
                secondMessages
                    .last()
                    .jsonObject["content"]!!
                    .jsonPrimitive.content,
            )
        }

    @Test
    fun aSecondContextOverflowIsSurfacedInsteadOfLooping() =
        runBlocking {
            server.enqueue(overflowResponse())
            server.enqueue(overflowResponse())
            try {
                GatewayPolicy(client()).complete(config(), "sk-test", messages())
                fail("expected a GatewayException after the single self-heal retry")
            } catch (e: GatewayException) {
                assertEquals(AppErrorKind.CONTEXT_OVERFLOW, e.appError.kind)
            }
            assertEquals(2, server.requestCount)
        }

    @Test
    fun streamingAlsoHealsContextOverflowOnce() =
        runBlocking {
            server.enqueue(overflowResponse())
            server.enqueue(
                MockResponse
                    .Builder()
                    .code(200)
                    .addHeader("Content-Type", "text/event-stream")
                    .body("data: {\"choices\":[{\"delta\":{\"content\":\"好\"}}]}\n\ndata: [DONE]\n\n")
                    .build(),
            )
            val events = GatewayPolicy(client()).streamChat(config(), "sk-test", messages()).toList()
            assertEquals(2, server.requestCount)
            assertEquals("好", events.filterIsInstance<StreamEvent.TextDelta>().joinToString("") { it.text })
            assertTrue(events.any { it is StreamEvent.Completed })
        }
}
