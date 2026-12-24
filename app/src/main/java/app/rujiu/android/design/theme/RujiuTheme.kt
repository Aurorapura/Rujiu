@file:Suppress("ktlint:standard:function-naming")

package app.rujiu.android.design.theme

import android.animation.ValueAnimator
import android.graphics.drawable.ColorDrawable
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import app.rujiu.android.design.tokens.RujiuDarkColors
import app.rujiu.android.design.tokens.RujiuLightColors

val LocalRujiuColors = staticCompositionLocalOf { RujiuLightColors }
val LocalReducedMotion = staticCompositionLocalOf { false }

/** Font roles from SPEC §4.2. Chinese uses the platform default sans; no bundled Apple fonts. */
object RujiuType {
    private val family = FontFamily.SansSerif
    val largeTitle = TextStyle(fontFamily = family, fontWeight = FontWeight.Bold, fontSize = 34.sp, lineHeight = 41.sp)
    val title = TextStyle(fontFamily = family, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 34.sp)
    val headline = TextStyle(fontFamily = family, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 22.sp)
    val body = TextStyle(fontFamily = family, fontWeight = FontWeight.Normal, fontSize = 17.sp, lineHeight = 24.sp)
    val subhead = TextStyle(fontFamily = family, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 20.sp)
    val subheadStrong = TextStyle(fontFamily = family, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 20.sp)
    val footnote = TextStyle(fontFamily = family, fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 18.sp)
    val caption = TextStyle(fontFamily = family, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 16.sp)
    val button = TextStyle(fontFamily = family, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 22.sp)
    val bubble = TextStyle(fontFamily = family, fontWeight = FontWeight.Normal, fontSize = 17.sp, lineHeight = 24.sp)
}

/**
 * A deliberately Material-minimal theme. Material supplies mechanics only; every color,
 * type role and shape comes from 如旧's tokens so no default purple can leak through.
 */
@Composable
fun RujiuTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    reducedMotion: Boolean? = null,
    content: @Composable () -> Unit,
) {
    val colors = if (darkTheme) RujiuDarkColors else RujiuLightColors
    val resolvedReducedMotion = reducedMotion ?: !ValueAnimator.areAnimatorsEnabled()
    // The window theme is only the pre-Compose frame; once Compose is on screen it owns every
    // pixel, including the edge-to-edge system bar area. Keep the window background and the
    // status/navigation bar icon tint in sync with the palette that is actually painted, so a
    // dark-mode page can never show light bar icons or a cream window backdrop through a
    // transparent composable. Screens also paint their own surface; this is the safety net.
    val activity = LocalActivity.current
    val view = LocalView.current
    SideEffect {
        val window = activity?.window ?: return@SideEffect
        window.setBackgroundDrawable(ColorDrawable(colors.surface.toArgb()))
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !darkTheme
            isAppearanceLightNavigationBars = !darkTheme
        }
    }
    val scheme =
        if (darkTheme) {
            darkColorScheme(
                primary = colors.accent,
                onPrimary = colors.onAccent,
                background = colors.surface,
                onBackground = colors.label,
                surface = colors.surface,
                onSurface = colors.label,
                surfaceVariant = colors.fill,
                onSurfaceVariant = colors.labelSecondary,
                outline = colors.outline,
                outlineVariant = colors.cardBorder,
                error = colors.destructive,
                onError = colors.surfaceElevated,
                scrim = colors.scrim,
            )
        } else {
            lightColorScheme(
                primary = colors.accent,
                onPrimary = colors.onAccent,
                background = colors.surface,
                onBackground = colors.label,
                surface = colors.surface,
                onSurface = colors.label,
                surfaceVariant = colors.fill,
                onSurfaceVariant = colors.labelSecondary,
                outline = colors.outline,
                outlineVariant = colors.cardBorder,
                error = colors.destructive,
                onError = colors.surfaceElevated,
                scrim = colors.scrim,
            )
        }
    androidx.compose.runtime.CompositionLocalProvider(
        LocalRujiuColors provides colors,
        LocalReducedMotion provides resolvedReducedMotion,
    ) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
