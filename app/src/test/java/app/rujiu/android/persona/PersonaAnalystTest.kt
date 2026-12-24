package app.rujiu.android.persona

import app.rujiu.android.core.model.Message
import app.rujiu.android.core.model.MessageKind
import app.rujiu.android.core.model.MessageSource
import app.rujiu.android.core.model.MessageState
import app.rujiu.android.core.model.Persona
import app.rujiu.android.core.model.SenderType
import app.rujiu.android.gateway.GatewayClient
import app.rujiu.android.gateway.GatewayConfig
import app.rujiu.android.gateway.GatewayPolicy
import app.rujiu.android.privacy.UrlPolicy
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

class PersonaAnalystTest {
    private lateinit var server: MockWebServer
    private val persona = Persona(id = "p1", name = "阿梨", relation = "朋友", sourceChatId = "c1")

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.close()
    }

    private fun config() = GatewayConfig(server.url("/v1").toString().trimEnd('/'), "test-model", true)

    private fun analyst(messages: List<Message>): PersonaAnalyst {
        val client =
            GatewayClient(
                httpClient = OkHttpClient.Builder().readTimeout(2, TimeUnit.SECONDS).build(),
                urlPolicy = UrlPolicy(allowInsecureLocalhost = true),
                sleeper = { delay(0) },
            )
        return PersonaAnalyst(
            gateway = GatewayPolicy(client),
            loadPersona = { persona },
            loadMessages = { messages },
        )
    }

    private fun message(
        id: String,
        text: String,
        kind: MessageKind = MessageKind.TEXT,
        sender: SenderType = SenderType.PERSONA,
    ) = Message(
        id = id,
        chatId = "c1",
        senderType = sender,
        kind = kind,
        text = text,
        source = MessageSource.IMPORTED,
        state = MessageState.SENT,
        createdAt = 1_700_000_000_000L + id.hashCode(),
        senderName = "阿梨",
    )

    private fun ok(content: String): MockResponse =
        MockResponse
            .Builder()
            .code(200)
            .addHeader("Content-Type", "application/json")
            .body(
                """{"model":"test-model","choices":[{"message":{"role":"assistant","content":${JsonPrimitive(
                    content,
                )} },"finish_reason":"stop"}],"usage":{"prompt_tokens":10,"completion_tokens":10,"total_tokens":20}}""",
            ).build()

    @Test
    fun producesProfileFromSingleChunkAndParsesFencedJson() =
        runBlocking {
            server.enqueue(
                ok(
                    "```json\n{\"name\":\"阿梨\",\"relationship\":\"老朋友\",\"personality\":\"干脆\",\"statement\":\"ignored\",\"typicalQuotes\":[\"今晚见\"],\"unknowns\":[\"不知道住哪\"]}\n```",
                ),
            )
            val messages =
                listOf(
                    message("m1", "今晚见", sender = SenderType.PERSONA),
                    message("m2", "好", sender = SenderType.SELF),
                )
            val profile = analyst(messages).analyze("p1", config(), "sk-test")
            assertEquals("阿梨", profile.name)
            assertEquals("老朋友", profile.relationship)
            assertEquals(listOf("今晚见"), profile.typicalQuotes)
            assertEquals("不知道住哪", profile.unknowns.single())
            assertEquals(listOf("文本", "时间"), profile.usedModalities)
            assertEquals(1, server.requestCount)
            val body = server.takeRequest().body!!.utf8()
            assertTrue(body.contains("personality"))
            assertTrue(body.contains("\"stream\":false"))
        }

    @Test
    fun recordsUnsupportedModalitiesWithoutPretendingTheyWereRead() =
        runBlocking {
            server.enqueue(ok("{\"name\":\"阿梨\",\"personality\":\"干脆\",\"unknowns\":[\"没有语音原文\"]}"))
            val messages =
                listOf(
                    message("m1", "文字"),
                    message("m2", "[语音]", kind = MessageKind.VOICE),
                    message("m3", "[图片]", kind = MessageKind.IMAGE),
                )
            val profile = analyst(messages).analyze("p1", config(), "sk-test")
            assertTrue(profile.unsupportedModalities.any { it.contains("图片") })
            assertTrue(profile.unsupportedModalities.any { it.contains("语音") })
        }

    @Test
    fun chunksLongLogsAndSynthesizesTheirObservations() =
        runBlocking {
            server.enqueue(ok("第一块：说话短，爱用句号。"))
            server.enqueue(ok("第二块：喜欢粤语歌，不聊工作。"))
            server.enqueue(ok("{\"name\":\"阿梨\",\"speakingStyle\":\"短句，句号\",\"unknowns\":[\"家庭情况\"]}"))
            val longText = "我最近还好，就是有点累，放心啦。".repeat(20)
            val messages = (1..50).map { i -> message("m$i", "$i$longText") }
            val profile = analyst(messages).analyze("p1", config(), "sk-test")
            assertEquals("短句，句号", profile.speakingStyle)
            assertEquals(3, server.requestCount)
            val requests = (1..3).map { server.takeRequest().body!!.utf8() }
            assertTrue(requests[0].contains("第 1/2 块"))
            assertTrue(requests[1].contains("第 2/2 块"))
            assertTrue(requests[2].contains("第 1 块观察"))
            assertTrue(requests[2].contains("第 2 块观察"))
        }

    @Test
    fun retriesOnceWhenTheModelReturnsNonJson() =
        runBlocking {
            server.enqueue(ok("这不是 JSON，抱歉。"))
            server.enqueue(ok("{\"name\":\"阿梨\",\"personality\":\"爽快\"}"))
            val messages = listOf(message("m1", "走，吃火锅。"))
            val profile = analyst(messages).analyze("p1", config(), "sk-test")
            assertEquals("爽快", profile.personality)
            assertEquals(2, server.requestCount)
            server.takeRequest()
            val retryBody = server.takeRequest().body!!.utf8()
            assertTrue(retryBody.contains("上一次输出不是合法"))
        }
}
