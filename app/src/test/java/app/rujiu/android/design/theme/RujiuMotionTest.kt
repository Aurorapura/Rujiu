package app.rujiu.android.design.theme

import androidx.compose.animation.core.TweenSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RujiuMotionTest {
    @Test
    fun `three tiers are ordered and land inside the specified windows`() {
        val tiers = listOf(RujiuMotion.fast, RujiuMotion.standard, RujiuMotion.large)
        assertEquals(tiers.sortedBy { it.durationMillis }, tiers)
        assertTrue(RujiuMotion.fast.durationMillis in 150..250)
        assertTrue(RujiuMotion.standard.durationMillis in 250..400)
        assertTrue(RujiuMotion.large.durationMillis in 350..500)
    }

    @Test
    fun `each tier keeps near-critical damping metadata and specs use real tween durations`() {
        listOf(RujiuMotion.fast, RujiuMotion.standard, RujiuMotion.large).forEach {
            assertTrue(it.dampingRatio in 0.5f..1f)
            assertTrue(it.stiffness > 0f)
            val spec = RujiuMotion.specs<Float>(it)
            assertTrue(spec is TweenSpec)
            assertEquals(it.durationMillis, (spec as TweenSpec).durationMillis)
        }
    }

    @Test
    fun `the reduce motion tier collapses decorative duration but keeps feedback possible`() {
        assertEquals(0, RujiuMotion.reduced.durationMillis)
        assertEquals(1f, RujiuMotion.reduced.dampingRatio)
    }
}
