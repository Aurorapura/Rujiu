package app.rujiu.android.design.tokens

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * One semantic palette for both themes. UI code reads these names instead of raw color
 * constants. Contrast ratios are tested in ColorContrastTest (WCAG 2.x relative luminance).
 */
data class RujiuColors(
    val label: Color,
    val labelSecondary: Color,
    val labelTertiary: Color,
    val separator: Color,
    val accent: Color,
    val onAccent: Color,
    val accentSoft: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val fill: Color,
    val fillStrong: Color,
    val destructive: Color,
    val destructiveSoft: Color,
    val success: Color,
    val successSoft: Color,
    val bubbleSelf: Color,
    val bubbleSelfText: Color,
    val bubbleOther: Color,
    val bubbleOtherText: Color,
    val scrim: Color,
    val shadow: Color,
    val isDark: Boolean,
    val cardBorder: Color = Color(0xFFDFD3C4),
    val outline: Color = Color(0xFF8F7E6A),
    val warning: Color = Color(0xFF8A4B08),
    val onWarning: Color = Color(0xFFFFFFFF),
    val warningSoft: Color = Color(0xFFF8E7C8),
)

val RujiuLightColors =
    RujiuColors(
        label = Color(0xFF1D1D1F),
        labelSecondary = Color(0xFF5F5952),
        labelTertiary = Color(0xFF605A52),
        separator = Color(0xFFD6CCBF),
        accent = Color(0xFF8C3F22),
        onAccent = Color(0xFFFFFBF5),
        accentSoft = Color(0xFFF2E0D3),
        surface = Color(0xFFF4EDE1),
        surfaceElevated = Color(0xFFFFFBF4),
        fill = Color(0xFFEDE4D7),
        fillStrong = Color(0xFFDED2C2),
        destructive = Color(0xFFB3261E),
        destructiveSoft = Color(0xFFF6DED9),
        success = Color(0xFF1F6B3B),
        successSoft = Color(0xFFDDEBDD),
        bubbleSelf = Color(0xFF8C3F22),
        bubbleSelfText = Color(0xFFFFFBF5),
        bubbleOther = Color(0xFFFFFBF4),
        bubbleOtherText = Color(0xFF1D1D1F),
        scrim = Color(0x66000000),
        shadow = Color(0x1F000000),
        isDark = false,
        cardBorder = Color(0xFFDFD3C4),
        outline = Color(0xFF8F7E6A),
        warning = Color(0xFF8A4B08),
        onWarning = Color(0xFFFFFFFF),
        warningSoft = Color(0xFFF8E7C8),
    )

val RujiuDarkColors =
    RujiuColors(
        label = Color(0xFFF5F0E8),
        labelSecondary = Color(0xFFB9B1A6),
        labelTertiary = Color(0xFFA89F93),
        separator = Color(0xFF3A352F),
        accent = Color(0xFFF1A27D),
        onAccent = Color(0xFF20140E),
        accentSoft = Color(0xFF3C2A21),
        surface = Color(0xFF161311),
        surfaceElevated = Color(0xFF26211C),
        fill = Color(0xFF2B2520),
        fillStrong = Color(0xFF403830),
        destructive = Color(0xFFFF8A80),
        destructiveSoft = Color(0xFF4A2824),
        success = Color(0xFF7BD389),
        successSoft = Color(0xFF1F3527),
        bubbleSelf = Color(0xFFF1A27D),
        bubbleSelfText = Color(0xFF20140E),
        bubbleOther = Color(0xFF26211C),
        bubbleOtherText = Color(0xFFF5F0E8),
        scrim = Color(0x99000000),
        shadow = Color(0x66000000),
        isDark = true,
        cardBorder = Color(0xFF38312B),
        outline = Color(0xFF7D7165),
        warning = Color(0xFFF3B562),
        onWarning = Color(0xFF24180A),
        warningSoft = Color(0xFF3D2E1A),
    )

/** 4/8 dp grid. Screen gutters are 20 dp so the reading column stays calm on phones. */
object RujiuSpacing {
    val xxs: Dp = 2.dp
    val xs: Dp = 4.dp
    val sm: Dp = 8.dp
    val md: Dp = 12.dp
    val lg: Dp = 16.dp
    val xl: Dp = 24.dp
    val xxl: Dp = 32.dp
    val screenGutter: Dp = 20.dp
    val ample: Dp = 40.dp
    val tapTarget: Dp = 44.dp
}

object RujiuRadii {
    val small: Dp = 10.dp
    val card: Dp = 16.dp
    val control: Dp = 16.dp
    val bubble: Dp = 20.dp
    val input: Dp = 22.dp
    val sheetTop: Dp = 28.dp
    val sheet: Dp = 24.dp
}

object RujiuLayout {
    val maxContentWidth: Dp = 560.dp
    val bubbleMaxFraction: Float = 0.78f
    val listRowMinHeight: Dp = 56.dp
}

/** Pure math for WCAG contrast; kept outside Compose so it is easy to unit test. */
object RujiuColorMath {
    fun relativeLuminance(color: Color): Float {
        fun channel(value: Float): Float =
            if (value <= 0.04045f) {
                value / 12.92f
            } else {
                Math.pow(((value + 0.055f) / 1.055f).toDouble(), 2.4).toFloat()
            }

        return 0.2126f * channel(color.red) + 0.7152f * channel(color.green) + 0.0722f * channel(color.blue)
    }

    fun contrast(
        foreground: Color,
        background: Color,
    ): Float {
        val one = relativeLuminance(foreground)
        val two = relativeLuminance(background)
        val high = maxOf(one, two)
        val low = minOf(one, two)
        return (high + 0.05f) / (low + 0.05f)
    }
}
