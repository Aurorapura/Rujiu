@file:OptIn(ExperimentalMaterial3Api::class)
@file:Suppress("ktlint:standard:function-naming")

package app.rujiu.android.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.rujiu.android.design.theme.LocalRujiuColors
import app.rujiu.android.design.theme.RujiuType
import app.rujiu.android.design.tokens.RujiuLayout
import app.rujiu.android.design.tokens.RujiuRadii
import app.rujiu.android.design.tokens.RujiuSpacing

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RujiuBottomSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = LocalRujiuColors.current
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        sheetState = sheetState,
        containerColor = colors.surfaceElevated,
        contentColor = colors.label,
        tonalElevation = 0.dp,
        scrimColor = colors.scrim,
        shape = RoundedCornerShape(topStart = RujiuRadii.sheet, topEnd = RujiuRadii.sheet),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .navigationBarsPadding()
                    .padding(horizontal = RujiuSpacing.lg)
                    .padding(bottom = RujiuSpacing.lg),
        ) {
            if (title != null) {
                Text(
                    text = title,
                    style = RujiuType.headline,
                    color = colors.label,
                    modifier = Modifier.padding(bottom = RujiuSpacing.md),
                )
            }
            content()
        }
    }
}

data class RujiuActionItem(
    val label: String,
    val onClick: () -> Unit,
    val destructive: Boolean = false,
    val enabled: Boolean = true,
    val icon: ImageVector? = null,
    val detail: String? = null,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RujiuActionSheet(
    title: String?,
    actions: List<RujiuActionItem>,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    message: String? = null,
    cancelLabel: String = "取消",
) {
    val colors = LocalRujiuColors.current
    RujiuBottomSheet(onDismissRequest = onDismissRequest, modifier = modifier, title = null) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(RujiuSpacing.md),
        ) {
            if (title != null || message != null) {
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(bottom = RujiuSpacing.xs),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(RujiuSpacing.xs),
                ) {
                    if (title != null) {
                        Text(
                            text = title,
                            style = RujiuType.subhead,
                            color = colors.labelSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (message != null) {
                        Text(
                            text = message,
                            style = RujiuType.footnote,
                            color = colors.labelSecondary,
                        )
                    }
                }
            }

            val groupShape = RoundedCornerShape(RujiuRadii.card)
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clip(groupShape)
                        .background(colors.surface)
                        .border(1.dp, colors.cardBorder, groupShape),
            ) {
                actions.forEachIndexed { index, item ->
                    val foreground =
                        when {
                            !item.enabled -> colors.labelTertiary
                            item.destructive -> colors.destructive
                            else -> colors.label
                        }
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = RujiuLayout.listRowMinHeight)
                                .clickable(enabled = item.enabled, role = Role.Button, onClick = item.onClick)
                                .padding(horizontal = RujiuSpacing.lg, vertical = RujiuSpacing.md),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        if (item.icon != null) {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = null,
                                tint = foreground,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(RujiuSpacing.md))
                        }
                        Column(
                            modifier = Modifier.weight(1f, fill = false),
                            horizontalAlignment = Alignment.Start,
                        ) {
                            Text(
                                text = item.label,
                                style = RujiuType.body,
                                color = foreground,
                                textAlign = TextAlign.Start,
                            )
                            if (item.detail != null) {
                                Text(
                                    text = item.detail,
                                    style = RujiuType.caption,
                                    color = colors.labelSecondary,
                                    textAlign = TextAlign.Start,
                                )
                            }
                        }
                    }
                    if (index < actions.lastIndex) {
                        HorizontalDivider(
                            thickness = 1.dp,
                            color = colors.separator,
                            modifier = Modifier.padding(start = if (item.icon != null) 52.dp else RujiuSpacing.lg),
                        )
                    }
                }
            }

            val cancelShape = RoundedCornerShape(RujiuRadii.card)
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = RujiuLayout.listRowMinHeight)
                        .clip(cancelShape)
                        .background(colors.surface)
                        .border(1.dp, colors.cardBorder, cancelShape)
                        .clickable(role = Role.Button, onClick = onDismissRequest)
                        .padding(horizontal = RujiuSpacing.lg, vertical = RujiuSpacing.md),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = cancelLabel,
                    style = RujiuType.body,
                    color = colors.accent,
                )
            }
        }
    }
}
