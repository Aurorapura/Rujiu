package app.rujiu.android.design.tokens

import androidx.compose.ui.graphics.Color
import app.rujiu.android.design.theme.RujiuType
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ColorContrastTest {
    private val palettes = listOf("light" to RujiuLightColors, "dark" to RujiuDarkColors)

    @Test
    fun `text and status roles meet 4_5 to 1 on both surface layers`() {
        palettes.forEach { (name, p) ->
            listOf(
                "label" to p.label,
                "labelSecondary" to p.labelSecondary,
                "labelTertiary" to p.labelTertiary,
                "accent" to p.accent,
                "destructive" to p.destructive,
                "success" to p.success,
            ).forEach { (role, color) ->
                listOf("surface" to p.surface, "surfaceElevated" to p.surfaceElevated).forEach { (bgName, bg) ->
                    val ratio = RujiuColorMath.contrast(color, bg)
                    assertTrue("$name $role on $bgName was $ratio", ratio >= 4.5f)
                }
            }
        }
    }

    @Test
    fun `filled button and bubble text pairs are readable`() {
        palettes.forEach { (name, p) ->
            assertTrue("$name onAccent", RujiuColorMath.contrast(p.onAccent, p.accent) >= 4.5f)
            assertTrue("$name bubbleSelfText", RujiuColorMath.contrast(p.bubbleSelfText, p.bubbleSelf) >= 4.5f)
            assertTrue("$name bubbleOtherText", RujiuColorMath.contrast(p.bubbleOtherText, p.bubbleOther) >= 4.5f)
        }
    }

    @Test
    fun `labelSecondary and labelTertiary placeholders stay above 4_5 on fill backgrounds`() {
        palettes.forEach { (name, p) ->
            listOf(
                "surface" to p.surface,
                "surfaceElevated" to p.surfaceElevated,
                "fill" to p.fill,
                "accentSoft" to p.accentSoft,
            ).forEach { (bgName, bg) ->
                val secondary = RujiuColorMath.contrast(p.labelSecondary, bg)
                val tertiary = RujiuColorMath.contrast(p.labelTertiary, bg)
                assertTrue("$name labelSecondary on $bgName was $secondary", secondary >= 4.5f)
                assertTrue("$name labelTertiary on $bgName was $tertiary", tertiary >= 4.5f)
            }
        }
    }

    @Test
    fun `amber warning roles and accentSoft tint buttons meet 4_5 to 1`() {
        palettes.forEach { (name, p) ->
            val warningOnSoft = RujiuColorMath.contrast(p.warning, p.warningSoft)
            val onWarningOnWarning = RujiuColorMath.contrast(p.onWarning, p.warning)
            val warningOnSurface = RujiuColorMath.contrast(p.warning, p.surface)
            val accentOnSoft = RujiuColorMath.contrast(p.accent, p.accentSoft)
            assertTrue("$name warning on warningSoft was $warningOnSoft", warningOnSoft >= 4.5f)
            assertTrue("$name onWarning on warning was $onWarningOnWarning", onWarningOnWarning >= 4.5f)
            assertTrue("$name warning on surface was $warningOnSurface", warningOnSurface >= 4.5f)
            assertTrue("$name accent on accentSoft was $accentOnSoft", accentOnSoft >= 4.5f)
        }
    }

    @Test
    fun `input border outline and cardBorder separation meet non-text thresholds`() {
        palettes.forEach { (name, p) ->
            val outlineOnFill = RujiuColorMath.contrast(p.outline, p.fill)
            val outlineOnSurface = RujiuColorMath.contrast(p.outline, p.surface)
            val elevatedVsSurface = RujiuColorMath.contrast(p.surfaceElevated, p.surface)
            assertTrue("$name outline on fill was $outlineOnFill", outlineOnFill >= 3f)
            assertTrue("$name outline on surface was $outlineOnSurface", outlineOnSurface >= 3f)
            assertTrue("$name cardBorder differs from surface", p.cardBorder != p.surface)
            assertTrue("$name surfaceElevated differs from surface", elevatedVsSurface > 1.05f)
        }
    }

    @Test
    fun `dark and light are genuinely distinct and not the material default purple`() {
        assertTrue(RujiuLightColors.surface != RujiuDarkColors.surface)
        assertNotEquals(Color(0xFF6750A4), RujiuLightColors.accent)
        assertNotEquals(Color(0xFF6750A4), RujiuDarkColors.accent)
        assertTrue(RujiuLightColors.isDark == false && RujiuDarkColors.isDark)
    }

    @Test
    fun `spacing follows the four and eight dp grid`() {
        assertTrue(RujiuSpacing.xs.value == 4f)
        assertTrue(RujiuSpacing.sm.value == 8f)
        assertTrue(RujiuSpacing.md.value == 12f)
        assertTrue(RujiuSpacing.lg.value == 16f)
        assertTrue(RujiuSpacing.xl.value == 24f)
        assertTrue(RujiuSpacing.xxl.value == 32f)
        assertTrue(RujiuSpacing.tapTarget.value >= 44f)
    }

    @Test
    fun `radius roles match the specification numbers`() {
        assertTrue(RujiuRadii.card.value == 16f)
        assertTrue(RujiuRadii.sheetTop.value == 28f)
        assertTrue(RujiuRadii.bubble.value == 20f)
        assertTrue(RujiuRadii.small.value == 10f)
    }

    @Test
    fun `type roles use the specified sizes and weights`() {
        assertTrue(RujiuType.largeTitle.fontSize.value == 34f)
        assertTrue(RujiuType.title.fontSize.value == 28f)
        assertTrue(RujiuType.headline.fontSize.value == 17f)
        assertTrue(RujiuType.body.fontSize.value == 17f)
        assertTrue(RujiuType.subhead.fontSize.value == 15f)
        assertTrue(RujiuType.footnote.fontSize.value == 13f)
        assertTrue(RujiuType.caption.fontSize.value == 12f)
        assertTrue((RujiuType.largeTitle.fontWeight?.weight ?: 400) == 700)
        assertTrue((RujiuType.headline.fontWeight?.weight ?: 400) == 600)
    }
}
