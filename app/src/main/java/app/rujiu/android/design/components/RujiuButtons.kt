@file:Suppress("ktlint:standard:function-naming")

package app.rujiu.android.design.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.rujiu.android.design.theme.LocalReducedMotion
import app.rujiu.android.design.theme.LocalRujiuColors
import app.rujiu.android.design.theme.RujiuMotion
import app.rujiu.android.design.theme.RujiuType
import app.rujiu.android.design.tokens.RujiuRadii
import app.rujiu.android.design.tokens.RujiuSpacing

enum class RujiuButtonStyle { Primary, Tinted, Text, Destructive, Icon, DangerSoft }

/** All button styles share the same press scaling, 44dp target and non-shaking loading state. */
@Composable
fun RujiuButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: RujiuButtonStyle = RujiuButtonStyle.Primary,
    enabled: Boolean = true,
    loading: Boolean = false,
    leading: (@Composable RowScope.() -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
    loadingLabel: String? = null,
) {
    val colors = LocalRujiuColors.current
    val haptics = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val reduceMotion = LocalReducedMotion.current
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled && !loading) 0.97f else 1f,
        animationSpec = if (reduceMotion) snap() else RujiuMotion.specs(RujiuMotion.fast),
        label = "rujiuButtonScale",
    )
    val activeContainer: Color =
        when (style) {
            RujiuButtonStyle.Primary -> colors.accent
            RujiuButtonStyle.Tinted -> colors.accentSoft
            RujiuButtonStyle.Text -> Color.Transparent
            RujiuButtonStyle.Destructive -> colors.destructive
            RujiuButtonStyle.Icon -> Color.Transparent
            RujiuButtonStyle.DangerSoft -> colors.destructiveSoft
        }
    val container: Color =
        if (enabled) {
            activeContainer
        } else {
            when (style) {
                RujiuButtonStyle.Primary, RujiuButtonStyle.Destructive -> colors.fillStrong
                RujiuButtonStyle.Tinted, RujiuButtonStyle.DangerSoft -> colors.fill
                RujiuButtonStyle.Text, RujiuButtonStyle.Icon -> Color.Transparent
            }
        }
    val content: Color =
        if (!enabled) {
            colors.labelSecondary
        } else {
            when (style) {
                RujiuButtonStyle.Primary -> colors.onAccent
                RujiuButtonStyle.Tinted, RujiuButtonStyle.Text, RujiuButtonStyle.Icon -> colors.accent
                RujiuButtonStyle.Destructive -> colors.onAccent
                RujiuButtonStyle.DangerSoft -> colors.destructive
            }
        }
    val shape = if (style == RujiuButtonStyle.Icon) CircleShape else RoundedCornerShape(RujiuRadii.control)
    val clickable = enabled && !loading
    val displayText = if (loading) (loadingLabel ?: text.ifBlank { "请稍候…" }) else text

    Box(
        modifier =
            modifier
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }.clip(shape)
                .background(container)
                .heightIn(min = RujiuSpacing.tapTarget)
                .widthIn(min = RujiuSpacing.tapTarget)
                .semantics {
                    if (loading) stateDescription = "加载中"
                }.clickable(
                    interactionSource = interaction,
                    indication = LocalIndication.current,
                    enabled = clickable,
                    role = Role.Button,
                    onClick = {
                        // A light tick only on the filled primary action; secondary rows stay quiet.
                        if (style == RujiuButtonStyle.Primary) {
                            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                        }
                        onClick()
                    },
                ).padding(horizontal = if (style == RujiuButtonStyle.Icon) RujiuSpacing.sm else RujiuSpacing.lg),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RujiuSpacing.sm),
        ) {
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    color = content,
                    strokeWidth = 2.dp,
                )
            }
            leading?.invoke(this)
            if (displayText.isNotEmpty()) {
                Text(text = displayText, style = RujiuType.button, color = content)
            }
            trailing?.invoke(this)
        }
    }
}

@Composable
fun RujiuIconButton(
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    glyph: String = "",
    contentDescription: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    tint: Color? = null,
) {
    val colors = LocalRujiuColors.current
    val content = tint ?: colors.label
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val reduceMotion = LocalReducedMotion.current
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.92f else 1f,
        animationSpec = if (reduceMotion) snap() else RujiuMotion.specs(RujiuMotion.fast),
        label = "rujiuIconButtonScale",
    )
    Box(
        modifier =
            modifier
                .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }.clip(CircleShape)
                .clickable(
                    interactionSource = interaction,
                    indication = LocalIndication.current,
                    enabled = enabled,
                    role = Role.Button,
                    onClick = onClick,
                ).semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = content.copy(alpha = if (enabled) 1f else 0.45f),
                modifier = Modifier.size(22.dp),
            )
        } else {
            Text(
                text = glyph,
                style = RujiuType.headline,
                color = content.copy(alpha = if (enabled) 1f else 0.45f),
            )
        }
    }
}

@Composable
fun RujiuTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String = "",
    enabled: Boolean = true,
    isError: Boolean = false,
    supportingText: String? = null,
    singleLine: Boolean = true,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    minHeight: Dp = 52.dp,
) {
    val colors = LocalRujiuColors.current
    var focused by remember { mutableStateOf(false) }
    val borderColor =
        when {
            isError -> colors.destructive
            focused -> colors.accent
            else -> colors.outline
        }
    val shape = RoundedCornerShape(RujiuRadii.input)
    Column(modifier = modifier.fillMaxWidth()) {
        if (label != null) {
            Text(
                text = label,
                style = RujiuType.footnote,
                color = colors.labelSecondary,
                modifier = Modifier.padding(start = RujiuSpacing.xs, bottom = RujiuSpacing.sm),
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
            textStyle = RujiuType.body.copy(color = colors.label),
            visualTransformation = visualTransformation,
            keyboardOptions = keyboardOptions,
            singleLine = singleLine,
            cursorBrush = SolidColor(colors.accent),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .onFocusChanged { focused = it.isFocused }
                    .semantics { this.contentDescription = label ?: placeholder },
            decorationBox = { innerTextField ->
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = minHeight)
                            .clip(shape)
                            .background(if (enabled) colors.fill else colors.fill.copy(alpha = 0.5f))
                            .border(1.dp, borderColor, shape)
                            .padding(horizontal = RujiuSpacing.lg, vertical = RujiuSpacing.md),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (value.isEmpty()) {
                        Text(text = placeholder, style = RujiuType.body, color = colors.labelTertiary)
                    }
                    innerTextField()
                }
            },
        )
        if (supportingText != null) {
            Text(
                text = supportingText,
                style = RujiuType.footnote,
                color = if (isError) colors.destructive else colors.labelSecondary,
                modifier = Modifier.padding(start = RujiuSpacing.xs, top = RujiuSpacing.xs),
            )
        }
    }
}
