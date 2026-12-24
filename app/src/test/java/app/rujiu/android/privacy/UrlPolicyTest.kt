package app.rujiu.android.privacy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlPolicyTest {
    @Test
    fun releaseRejectsPlainHttp() {
        assertNull(UrlPolicy().normalizeBaseUrl("http://api.deepseek.com/v1"))
        assertNull(UrlPolicy().normalizeBaseUrl("http://127.0.0.1:8080/v1"))
    }

    @Test
    fun httpsBaseIsNormalizedWithoutTrailingSlash() {
        assertEquals(
            "https://api.deepseek.com/v1",
            UrlPolicy().normalizeBaseUrl("  https://api.deepseek.com/v1/ "),
        )
    }

    @Test
    fun debugAllowsOnlyLocalCleartext() {
        val debug = UrlPolicy(allowInsecureLocalhost = true)
        assertEquals("http://10.0.2.2:8080/v1", debug.normalizeBaseUrl("http://10.0.2.2:8080/v1/"))
        assertNull(debug.normalizeBaseUrl("http://example.com/v1"))
        assertNull(debug.normalizeBaseUrl("http://localhost.evil.test/v1"))
    }

    @Test
    fun credentialsQueryAndFragmentAreRejected() {
        val policy = UrlPolicy()
        assertNull(policy.normalizeBaseUrl("https://user:pass@example.com/v1"))
        assertNull(policy.normalizeBaseUrl("https://example.com/v1?x=1"))
        assertNull(policy.normalizeBaseUrl("https://example.com/v1#frag"))
        assertNull(policy.normalizeBaseUrl("javascript:alert(1)"))
    }

    @Test
    fun chatCompletionsUrlIsDerivedFromBase() {
        assertEquals(
            "https://api.deepseek.com/v1/chat/completions",
            UrlPolicy().chatCompletionsUrl("https://api.deepseek.com/v1/"),
        )
        assertNull(UrlPolicy().chatCompletionsUrl("http://api.deepseek.com"))
    }

    @Test
    fun baseUrlWithoutV1GetsTheConventionalApiRoot() {
        val policy = UrlPolicy()
        assertEquals("https://api.deepseek.com/v1", policy.apiBaseUrl("https://api.deepseek.com"))
        assertEquals("https://api.deepseek.com/v1", policy.apiBaseUrl("https://api.deepseek.com/v1/"))
        assertEquals(
            "https://api.deepseek.com/v1/chat/completions",
            policy.chatCompletionsUrl("https://api.deepseek.com"),
        )
        assertEquals("https://api.deepseek.com/v1/models", policy.modelsUrl("https://api.deepseek.com"))
        assertEquals(
            "https://api.deepseek.com/v1/chat/completions",
            policy.chatCompletionsUrl("https://api.deepseek.com/v1/chat/completions"),
        )
    }

    @Test
    fun localHostListDoesNotAllowLookalikes() {
        assertTrue(UrlPolicy.isLocalDevHost("localhost"))
        assertTrue(UrlPolicy.isLocalDevHost("127.0.0.1"))
        assertFalse(UrlPolicy.isLocalDevHost("localhost.evil.test"))
        assertFalse(UrlPolicy.isLocalDevHost("127.0.0.1.evil"))
    }
}
