package app.rujiu.android.ingest.pc

import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class PcImportClientTest {
    private lateinit var server: MockWebServer
    private val token = "HUtt40jLDFfCsLpV7wdxn1pnUGxYxGcc"

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.close()
    }

    // MockWebServer binds to 127.0.0.1 (loopback is intentionally rejected by PcImportUrl for phone UX),
    // so construct the transport-level PcImportLink directly to exercise PcImportClient.
    private fun link(): PcImportLink = PcImportLink(url = server.url("/import/$token"), token = token)

    @Test
    fun downloadsJsonFromOneTimeLink() {
        val payload = """{"contract":"weflow-v1","messages":[]}"""
        server.enqueue(
            MockResponse
                .Builder()
                .code(200)
                .addHeader("Content-Type", "application/json; charset=utf-8")
                .addHeader("Content-Disposition", "attachment; filename=\"rujiu-export.json\"")
                .body(payload)
                .build(),
        )

        val file = runBlocking { PcImportClient().download(link()) }

        assertEquals("rujiu-export.json", file.name)
        assertEquals(payload, file.bytes.decodeToString())
        val request = server.takeRequest()
        assertEquals("GET", request.method)
        assertEquals("/import/$token", request.url.encodedPath)
        assertEquals("dl=1", request.url.query)
        assertEquals("application/json", request.headers["Accept"])
        assertTrue(request.headers["User-Agent"]!!.startsWith("Rujiu-Android/"))
    }

    @Test
    fun expiredOrUsedLinkExplainsHowToRecover() {
        server.enqueue(
            MockResponse
                .Builder()
                .code(410)
                .addHeader("Content-Type", "text/html; charset=utf-8")
                .body("<h1>链接已失效</h1>")
                .build(),
        )
        val error =
            runCatching { runBlocking { PcImportClient().download(link()) } }
                .exceptionOrNull()
        assertTrue(error is PcImportException)
        assertTrue(error!!.message!!.contains("失效"))
    }

    @Test
    fun htmlLandingPageIsNotAcceptedAsChatData() {
        server.enqueue(
            MockResponse
                .Builder()
                .code(200)
                .addHeader("Content-Type", "text/html; charset=utf-8")
                .body("<html><body>如旧导出助手</body></html>")
                .build(),
        )
        val error =
            runCatching { runBlocking { PcImportClient().download(link()) } }
                .exceptionOrNull()
        assertTrue(error is PcImportException)
        assertTrue(error!!.message!!.contains("不是聊天记录"))
    }

    @Test
    fun serverErrorKeepsStatusCodeInMessage() {
        server.enqueue(
            MockResponse
                .Builder()
                .code(500)
                .body("oops")
                .build(),
        )
        val error =
            runCatching { runBlocking { PcImportClient().download(link()) } }
                .exceptionOrNull()
        assertTrue(error is PcImportException)
        assertTrue(error!!.message!!.contains("没能发出文件"))
        assertEquals("HTTP 500", (error as PcImportException).technicalDetail)
    }
}
