package app.rujiu.android.design.theme

import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable

/**
 * Motion tiers. durationMillis is honored by specs(); dampingRatio and stiffness are retained
 * for gentle spring use cases (and backward source compatibility) with near-critical damping.
 */
data class RujiuMotionTier(
    val durationMillis: Int,
    val dampingRatio: Float,
    val stiffness: Float,
)

object RujiuMotion {
    val fast = RujiuMotionTier(durationMillis = 180, dampingRatio = 1f, stiffness = 700f)
    val standard = RujiuMotionTier(durationMillis = 300, dampingRatio = 1f, stiffness = 500f)
    val large = RujiuMotionTier(durationMillis = 420, dampingRatio = 1f, stiffness = 420f)
    val reduced = RujiuMotionTier(durationMillis = 0, dampingRatio = 1f, stiffness = 10_000f)

    /**
     * Time-based spec using the tier's real durationMillis (no overshoot bounce on controls).
     * Generic over T so it works with Float, Dp and Color animators.
     */
    fun <T> specs(
        tier: RujiuMotionTier,
        easing: Easing = FastOutSlowInEasing,
    ): FiniteAnimationSpec<T> =
        tween(
            durationMillis = tier.durationMillis,
            easing = easing,
        )

    /** Same as specs with a calm entrance curve for crossfades and content reveals. */
    fun <T> fadeSpecs(tier: RujiuMotionTier): FiniteAnimationSpec<T> =
        tween(durationMillis = tier.durationMillis, easing = LinearOutSlowInEasing)

    /** Gentle critically-damped spring for Float physics-driven gestures. */
    fun springSpecs(tier: RujiuMotionTier): FiniteAnimationSpec<Float> =
        spring(
            dampingRatio = tier.dampingRatio.coerceIn(0.9f, 1f),
            stiffness = tier.stiffness,
        )

    /** Returns an animation tier honoring the system reduce-motion switch. */
    @Composable
    @ReadOnlyComposable
    fun effective(tier: RujiuMotionTier): RujiuMotionTier = if (LocalReducedMotion.current) reduced else tier
}
