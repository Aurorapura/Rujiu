@file:Suppress("ktlint:standard:function-naming")

package app.rujiu.android.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.rujiu.android.design.theme.LocalRujiuColors
import app.rujiu.android.design.theme.RujiuType
import app.rujiu.android.design.tokens.RujiuRadii
import app.rujiu.android.design.tokens.RujiuSpacing

@Composable
fun RujiuEmptyState(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    badgeText: String = "如",
    icon: ImageVector? = null,
) {
    val colors = LocalRujiuColors.current
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = RujiuSpacing.xl, vertical = RujiuSpacing.xxl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier =
                Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(RujiuRadii.card))
                    .background(colors.accentSoft),
            contentAlignment = Alignment.Center,
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = colors.accent,
                    modifier = Modifier.size(26.dp),
                )
            } else {
                Text(text = badgeText.take(1).ifEmpty { "如" }, style = RujiuType.title, color = colors.accent)
            }
        }
        Spacer(Modifier.height(RujiuSpacing.lg))
        Text(text = title, style = RujiuType.headline, color = colors.label, textAlign = TextAlign.Center)
        Spacer(Modifier.height(RujiuSpacing.sm))
        Text(
            text = message,
            style = RujiuType.subhead,
            color = colors.labelSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(RujiuSpacing.xl))
            RujiuButton(text = actionLabel, onClick = onAction)
        }
    }
}

@Composable
fun RujiuLoadingState(
    modifier: Modifier = Modifier,
    message: String = "正在读取…",
) {
    val colors = LocalRujiuColors.current
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = 120.dp)
                .semantics { stateDescription = message }
                .padding(RujiuSpacing.xl),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(modifier = Modifier.size(22.dp), color = colors.accent, strokeWidth = 2.dp)
        Spacer(Modifier.size(RujiuSpacing.md))
        Text(text = message, style = RujiuType.subhead, color = colors.labelSecondary)
    }
}

@Composable
fun RujiuErrorState(
    message: String,
    modifier: Modifier = Modifier,
    title: String = "出了点问题",
    onRetry: (() -> Unit)? = null,
    retryLabel: String = "重试",
) {
    val colors = LocalRujiuColors.current
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(RujiuRadii.card))
                .background(colors.destructiveSoft)
                .padding(RujiuSpacing.lg),
    ) {
        Text(text = title, style = RujiuType.headline, color = colors.destructive)
        Spacer(Modifier.height(RujiuSpacing.xs))
        Text(text = message, style = RujiuType.subhead, color = colors.label)
        if (onRetry != null) {
            Spacer(Modifier.height(RujiuSpacing.md))
            RujiuButton(text = retryLabel, onClick = onRetry, style = RujiuButtonStyle.DangerSoft)
        }
    }
}

@Composable
fun RujiuNotice(
    text: String,
    modifier: Modifier = Modifier,
    tone: NoticeTone = NoticeTone.Neutral,
) {
    val colors = LocalRujiuColors.current
    val (bg, fg) =
        when (tone) {
            NoticeTone.Neutral -> colors.fill to colors.labelSecondary
            NoticeTone.Success -> colors.successSoft to colors.success
            NoticeTone.Warning -> colors.warningSoft to colors.warning
            NoticeTone.Danger -> colors.destructiveSoft to colors.destructive
        }
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(RujiuRadii.control))
                .background(bg)
                .padding(horizontal = RujiuSpacing.lg, vertical = RujiuSpacing.md),
    ) {
        Text(text = text, style = RujiuType.footnote, color = fg)
    }
}

enum class NoticeTone { Neutral, Success, Warning, Danger }

@Composable
fun RujiuConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    dismissLabel: String = "取消",
    destructive: Boolean = false,
) {
    val colors = LocalRujiuColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = modifier,
        containerColor = colors.surfaceElevated,
        shape = RoundedCornerShape(RujiuRadii.sheet),
        titleContentColor = colors.label,
        textContentColor = colors.labelSecondary,
        title = { Text(text = title, style = RujiuType.headline, color = colors.label) },
        text = { Text(text = message, style = RujiuType.subhead, color = colors.labelSecondary) },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                colors =
                    ButtonDefaults.textButtonColors(
                        contentColor = if (destructive) colors.destructive else colors.accent,
                    ),
                contentPadding = PaddingValues(horizontal = RujiuSpacing.md, vertical = RujiuSpacing.sm),
            ) {
                Text(text = confirmLabel, style = RujiuType.body, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                colors =
                    ButtonDefaults.textButtonColors(
                        contentColor = colors.labelSecondary,
                    ),
                contentPadding = PaddingValues(horizontal = RujiuSpacing.md, vertical = RujiuSpacing.sm),
            ) {
                Text(text = dismissLabel, style = RujiuType.body, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        },
    )
}
