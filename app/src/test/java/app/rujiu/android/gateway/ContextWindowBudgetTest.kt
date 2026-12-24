package app.rujiu.android.gateway

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

class ContextWindowBudgetTest {
    @After
    fun tearDown() {
        ModelCatalog.applyContextWindowOverride(null)
    }

    @Test
    fun `budget presets round trip and default to standard`() {
        assertEquals(ContextWindowBudget.SHORT, ContextWindowBudget.fromTokens(16_384))
        assertEquals(ContextWindowBudget.STANDARD, ContextWindowBudget.fromTokens(32_768))
        assertEquals(ContextWindowBudget.LONG, ContextWindowBudget.fromTokens(65_536))
        assertEquals(ContextWindowBudget.DEFAULT, ContextWindowBudget.fromTokens(-1))
    }

    @Test
    fun `user budget caps context window without exceeding builtin model limit`() {
        ModelCatalog.applyContextWindowOverride(ContextWindowBudget.SHORT.tokens)
        assertEquals(16_384, ModelCatalog.contextWindow("deepseek-chat"))
        assertEquals(16_384, ModelCatalog.contextWindow("claude-sonnet-4"))

        ModelCatalog.applyContextWindowOverride(ContextWindowBudget.LONG.tokens)
        assertEquals(65_536, ModelCatalog.contextWindow("deepseek-chat"))
        // Never push a small native window (e.g. gpt-3.5 = 16_385) past its real limit.
        assertEquals(16_385, ModelCatalog.contextWindow("gpt-3.5-turbo"))

        ModelCatalog.applyContextWindowOverride(null)
        assertEquals(200_000, ModelCatalog.contextWindow("claude-sonnet-4"))
        assertEquals(ModelCatalog.DEFAULT_CONTEXT_WINDOW, ModelCatalog.contextWindow("unknown-model"))
    }
}
