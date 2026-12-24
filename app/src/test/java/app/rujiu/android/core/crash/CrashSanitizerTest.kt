package app.rujiu.android.core.crash

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

class CrashSanitizerTest {
    @Test
    fun `redact removes bearer sk api key and url query secrets`() {
        val raw =
            "POST https://api.example.com/v1/chat/completions?api_key=query-secret-123&model=deepseek failed; " +
                "Authorization: Bearer eyJhbGciOiJIUzI1NiJ9.secretpayload.sig; " +
                "retry with sk-proj-abcdefgh12345678 and api_key=form-secret; " +
                "{\"api_key\":\"json-secret\",\"password\":\"hunter2\"}"
        val safe = CrashSanitizer.redact(raw)
        listOf(
            "query-secret-123",
            "eyJhbGciOiJIUzI1NiJ9",
            "secretpayload",
            "sk-proj-abcdefgh12345678",
            "form-secret",
            "json-secret",
            "hunter2",
        ).forEach { secret ->
            assertFalse("leaked $secret in: $safe", safe.contains(secret))
        }
        assertTrue(safe.contains("https://api.example.com/v1/chat/completions"))
        assertTrue(safe.contains("[REDACTED]"))
    }

    @Test
    fun `redact handles lower case forms and other credential names`() {
        val raw =
            "bearer lowercase-token-1; basic dXNlcjpwYXNz; x-api-key: header-secret; apiKey=form-secret; " +
                "access_token=access-secret; password=pw-secret; Authorization: Token token-secret; " +
                "api-key=key-secret; sk-abcdefgh12345678"
        val safe = CrashSanitizer.redact(raw)
        listOf(
            "lowercase-token-1",
            "dXNlcjpwYXNz",
            "header-secret",
            "form-secret",
            "access-secret",
            "pw-secret",
            "token-secret",
            "key-secret",
            "sk-abcdefgh12345678",
        ).forEach { secret ->
            assertFalse("leaked $secret in: $safe", safe.contains(secret))
        }
    }

    @Test
    fun `redact strips url userinfo query and fragment but keeps the base url`() {
        val safe =
            CrashSanitizer.redact(
                "GET https://alice:hunter2@api.example.com/v1/models?api_key=abc123&x=1#frag-secret and https://api.example.com/v1?token=zzz999",
            )
        assertFalse(safe.contains("hunter2"))
        assertFalse(safe.contains("abc123"))
        assertFalse(safe.contains("frag-secret"))
        assertFalse(safe.contains("zzz999"))
        assertTrue(safe.contains("https://[REDACTED]@api.example.com/v1/models?[REDACTED]"))
        assertTrue(safe.contains("https://api.example.com/v1?[REDACTED]"))
    }

    @Test
    fun `redact handles relative query strings`() {
        val safe = CrashSanitizer.redact("GET /v1/messages?token=relative-secret&x=1 failed")
        assertFalse(safe.contains("relative-secret"))
        assertTrue(safe.contains("token=[REDACTED]"))
    }

    @Test
    fun `redact leaves ordinary diagnostics untouched and is idempotent`() {
        val plain =
            "java.lang.IllegalStateException: 读取本地数据库失败\n" +
                "\tat app.rujiu.android.core.db.RujiuDatabase.open(RujiuDatabase.kt:42)"
        assertEquals(plain, CrashSanitizer.redact(plain))

        val raw =
            "Authorization: Bearer tok-123; api_key=leak-456; https://host.example/path?api_key=q-789; sk-abcdefgh12345678"
        val once = CrashSanitizer.redact(raw)
        assertEquals(once, CrashSanitizer.redact(once))
    }

    @Test
    fun `message is flattened redacted and bounded before it can reach the record`() {
        val raw = "line one\nline two\tBearer message-token-123 api_key=message-leak " + "长".repeat(5000)
        val safe = CrashSanitizer.sanitizeMessage(raw)
        assertTrue(safe.length <= CrashSanitizer.MAX_MESSAGE_CHARS)
        assertTrue(safe.startsWith("line one line two"))
        assertTrue(safe.endsWith("…"))
        assertFalse(safe.contains('\n'))
        assertFalse(safe.contains('\t'))
        assertFalse(safe.contains("message-token-123"))
        assertFalse(safe.contains("message-leak"))
        assertEquals("", CrashSanitizer.sanitizeMessage(null))
        assertEquals("", CrashSanitizer.sanitizeMessage("   "))
    }

    @Test
    fun `stack trace is capped at 40 lines and redacted before truncation`() {
        val raw =
            (1..500).joinToString("\n") { index ->
                "at app.rujiu.android.Foo.bar(Foo.kt:$index) Bearer stack-token-123 api_key=stack-leak-$index"
            }
        val safe = CrashSanitizer.sanitizeStackTrace(raw)
        assertTrue(safe.length <= CrashSanitizer.MAX_STACK_TRACE_CHARS)
        assertTrue(safe.endsWith(CrashSanitizer.TRUNCATED_MARKER))
        val body = safe.removeSuffix(CrashSanitizer.TRUNCATED_MARKER)
        assertTrue(body.lines().size <= CrashSanitizer.MAX_STACK_TRACE_LINES)
        assertFalse(safe.contains("stack-token-123"))
        assertFalse(safe.contains("stack-leak-"))
    }

    @Test
    fun `stack trace character cap holds even for a single hostile line`() {
        val raw = "Bearer stack-token-456 api_key=stack-leak-456 " + "x".repeat(100_000) + " tail-secret"
        val safe = CrashSanitizer.sanitizeStackTrace(raw)
        assertTrue(safe.length <= CrashSanitizer.MAX_STACK_TRACE_CHARS)
        assertTrue(safe.endsWith(CrashSanitizer.TRUNCATED_MARKER))
        assertFalse(safe.contains("stack-token-456"))
        assertFalse(safe.contains("stack-leak-456"))
        assertFalse(safe.contains("tail-secret"))
        assertTrue(safe.contains("[REDACTED]"))
    }

    @Test
    fun `from throwable records class message thread version and a bounded frame list`() {
        val error = IllegalStateException("读取失败 api_key=leak-me-123 Bearer tok-abcdef")
        error.stackTrace =
            arrayOf(
                StackTraceElement("app.rujiu.android.Foo", "bar", "Foo.kt", 42),
                StackTraceElement("Bearer stack-secret", "baz", "Baz.kt", 7),
            )
        val record =
            CrashSanitizer.fromThrowable(
                thread = Thread("worker-7"),
                throwable = error,
                occurredAtMillis = 1_700_000_000_000L,
                versionName = "1.2.0",
                versionCode = 12L,
            )
        assertEquals(CrashRecordSchema.VERSION, record.schema)
        assertEquals(1_700_000_000_000L, record.occurredAtMillis)
        assertEquals("worker-7", record.threadName)
        assertEquals("java.lang.IllegalStateException", record.exceptionClass)
        assertEquals("1.2.0", record.appVersionName)
        assertEquals(12L, record.appVersionCode)
        assertTrue(record.message.contains("读取失败"))
        assertTrue(record.stackTrace.contains("app.rujiu.android.Foo.bar(Foo.kt:42)"))
        assertFalse(record.message.contains("leak-me-123"))
        assertFalse(record.message.contains("tok-abcdef"))
        assertFalse(record.stackTrace.contains("leak-me-123"))
        assertFalse(record.stackTrace.contains("tok-abcdef"))
        assertFalse(record.stackTrace.contains("stack-secret"))
    }

    @Test
    fun `cause chain is included but bounded`() {
        val root = IllegalArgumentException("root cause")
        val middle = IllegalStateException("middle layer", root)
        val top = RuntimeException("top api_key=top-secret", middle)
        val record = CrashSanitizer.fromThrowable(Thread("main"), top, 1_000L, "1.2.0", 12L)
        assertTrue(record.stackTrace.contains("Caused by: java.lang.IllegalStateException: middle layer"))
        assertTrue(record.stackTrace.contains("Caused by: java.lang.IllegalArgumentException: root cause"))
        assertFalse(record.stackTrace.contains("top-secret"))
        assertTrue(record.stackTrace.lines().size <= CrashSanitizer.MAX_STACK_TRACE_LINES + 2)
    }

    @Test
    fun `a throwable with a hostile message and toString never blocks recording or pulls in chat text`() {
        val hostile =
            object : RuntimeException("placeholder") {
                override val message: String?
                    get() = throw IllegalStateException("message getter exploded")

                override fun toString(): String = "私密聊天正文 chat body never read"
            }
        val record = CrashSanitizer.fromThrowable(Thread("worker"), hostile, 1_000L, "1.2.0", 12L)
        assertEquals("", record.message)
        assertTrue(record.exceptionClass.isNotBlank())
        assertFalse(record.stackTrace.contains("私密聊天正文"))
        assertFalse(record.stackTrace.contains("chat body"))
        assertFalse(record.stackTrace.contains("placeholder"))
    }

    @Test
    fun `diagnostic clipboard text is local timed and sanitized again`() {
        val record =
            CrashRecord(
                occurredAtMillis = 1_700_000_000_000L,
                threadName = "main",
                exceptionClass = "java.lang.IllegalStateException",
                message = "boom Bearer diag-token-123 api_key=diag-leak",
                stackTrace = "java.lang.IllegalStateException: boom\n\tat app.rujiu.android.Foo.bar(Foo.kt:42)",
                appVersionName = "1.2.0",
                appVersionCode = 12L,
            )
        val text = CrashDiagnostics.clipboardText(record, ZoneId.of("Asia/Shanghai"))
        assertTrue(text.contains("2023-11-15 06:13:20"))
        assertTrue(text.contains("1.2.0"))
        assertTrue(text.contains("java.lang.IllegalStateException"))
        assertTrue(text.contains("Foo.kt:42"))
        assertFalse(text.contains("diag-token-123"))
        assertFalse(text.contains("diag-leak"))
        assertTrue(text.contains("[REDACTED]"))
    }
}
