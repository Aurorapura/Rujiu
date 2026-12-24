package app.rujiu.android.core.error

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppErrorTest {
    @Test
    fun `authentication and permission failures are not retried`() {
        val unauthorized = AppErrors.fromHttp(401)
        val forbidden = AppErrors.fromHttp(403)
        assertEquals(AppErrorKind.UNAUTHORIZED, unauthorized.kind)
        assertEquals(AppErrorKind.FORBIDDEN, forbidden.kind)
        assertFalse(unauthorized.retryable)
        assertFalse(forbidden.retryable)
    }

    @Test
    fun `rate limit keeps retry metadata and is retryable`() {
        val error = AppErrors.fromHttp(429, retryAfterSeconds = 3L)
        assertEquals(AppErrorKind.RATE_LIMITED, error.kind)
        assertEquals(3L, error.retryAfterSeconds)
        assertTrue(error.retryable)
    }

    @Test
    fun `transient network and server classes are retryable`() {
        listOf(
            AppErrorKind.NETWORK,
            AppErrorKind.TIMEOUT,
            AppErrorKind.SERVER,
            AppErrorKind.RATE_LIMITED,
        ).forEach { kind ->
            assertTrue(kind.name, AppError(kind).retryable)
        }
        listOf(
            AppErrorKind.BAD_REQUEST,
            AppErrorKind.UNAUTHORIZED,
            AppErrorKind.CANCELLED,
            AppErrorKind.MALFORMED,
        ).forEach { kind ->
            assertFalse(kind.name, AppError(kind).retryable)
        }
    }

    @Test
    fun `typed provider errors map context overflow and unknown fields`() {
        assertEquals(
            AppErrorKind.CONTEXT_OVERFLOW,
            AppErrors.fromHttp(400, """{"error":"maximum context length exceeded"}""").kind,
        )
        assertEquals(
            AppErrorKind.UNSUPPORTED_FIELD,
            AppErrors.fromHttp(400, """{"error":"unknown parameter: reasoning_effort"}""").kind,
        )
        assertEquals(AppErrorKind.BAD_REQUEST, AppErrors.fromHttp(400, "invalid json").kind)
    }

    @Test
    fun `unsupported image modality gets its own error class`() {
        assertEquals(
            AppErrorKind.UNSUPPORTED_MODALITY,
            AppErrors.fromHttp(400, """{"error":"this model does not support image input"}""").kind,
        )
        assertTrue(AppErrors.fromHttp(422, "vision is not supported").kind == AppErrorKind.UNSUPPORTED_MODALITY)
    }

    @Test
    fun `user facing messages are chinese and never echo a raw provider body`() {
        val body = "SECRET_BODY_SHOULD_NOT_APPEAR"
        val error = AppErrors.fromHttp(500, body)
        assertTrue(error.userMessage.isNotBlank())
        assertFalse(error.userMessage.contains(body))
        assertFalse(error.userMessage.contains("SECRET"))
    }

    @Test
    fun `every declared error kind has a non blank message`() {
        AppErrorKind.entries.forEach { assertTrue(it.name, AppError(it).userMessage.isNotBlank()) }
    }
}
