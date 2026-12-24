@file:Suppress("ktlint:standard:function-naming")

package app.rujiu.android.design.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.rujiu.android.design.theme.LocalRujiuColors

/**
 * Unified page container for detail/settings/sub pages.
 *
 * - Applies status-bar inset on the header, navigation-bar inset on bottomBar (or page content),
 *   and optional IME avoidance (`imePadding = true` when the page hosts text fields).
 * - `BackHandler` is wired automatically when `onBack` is non-null and `handleSystemBack` is true.
 * - `content` receives Scaffold `PaddingValues`; pass it to `LazyColumn(contentPadding = ...)` or
 *   apply `Modifier.padding(paddingValues)` on your root content column.
 */
@Composable
fun RujiuPageScaffold(
    modifier: Modifier = Modifier,
    title: String? = null,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    handleSystemBack: Boolean = true,
    imePadding: Boolean = false,
    showTopBar: Boolean = title != null || onBack != null,
    containerColor: Color = LocalRujiuColors.current.surface,
    actions: @Composable RowScope.() -> Unit = {},
    bottomBar: (@Composable () -> Unit)? = null,
    content: @Composable (PaddingValues) -> Unit,
) {
    val colors = LocalRujiuColors.current
    BackHandler(enabled = onBack != null && handleSystemBack) {
        onBack?.invoke()
    }
    Scaffold(
        modifier =
            modifier
                .fillMaxSize()
                .background(containerColor)
                .let { if (imePadding) it.imePadding() else it },
        containerColor = containerColor,
        contentColor = colors.label,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            if (showTopBar) {
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .background(containerColor)
                            .statusBarsPadding(),
                ) {
                    RujiuHeader(
                        title = title.orEmpty(),
                        subtitle = subtitle,
                        onBack = onBack,
                        trailing = actions,
                    )
                    HorizontalDivider(
                        thickness = 1.dp,
                        color = colors.cardBorder,
                    )
                }
            }
        },
        bottomBar = {
            if (bottomBar != null) {
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .background(colors.surfaceElevated)
                            .navigationBarsPadding(),
                ) {
                    HorizontalDivider(
                        thickness = 1.dp,
                        color = colors.cardBorder,
                    )
                    Box(modifier = Modifier.fillMaxWidth()) {
                        bottomBar()
                    }
                }
            }
        },
        content = { innerPadding ->
            Box(modifier = Modifier.fillMaxSize()) {
                content(innerPadding)
            }
        },
    )
}
