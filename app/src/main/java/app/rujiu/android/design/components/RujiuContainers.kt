@file:Suppress("ktlint:standard:function-naming")

package app.rujiu.android.design.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.rujiu.android.design.theme.LocalReducedMotion
import app.rujiu.android.design.theme.LocalRujiuColors
import app.rujiu.android.design.theme.RujiuMotion
import app.rujiu.android.design.theme.RujiuType
import app.rujiu.android.design.tokens.RujiuLayout
import app.rujiu.android.design.tokens.RujiuRadii
import app.rujiu.android.design.tokens.RujiuSpacing

@Composable
fun RujiuCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    container: Color = LocalRujiuColors.current.surfaceElevated,
    contentPadding: Dp = RujiuSpacing.lg,
    border: BorderStroke? = BorderStroke(1.dp, LocalRujiuColors.current.cardBorder),
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(RujiuRadii.card)
    val clickableModifier =
        if (onClick != null) {
            Modifier.clickable(role = Role.Button, onClick = onClick)
        } else {
            Modifier
        }
    val borderModifier = if (border != null) Modifier.border(border, shape) else Modifier
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(shape)
                .background(container)
                .then(clickableModifier)
                .then(borderModifier)
                .padding(contentPadding),
        content = content,
    )
}

@Composable
fun RujiuSectionHeader(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        style = RujiuType.footnote,
        color = LocalRujiuColors.current.labelSecondary,
        modifier =
            modifier.padding(
                start = RujiuSpacing.xs,
                top = RujiuSpacing.xl,
                bottom = RujiuSpacing.sm,
            ),
    )
}

@Composable
fun RujiuDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(
        modifier = modifier.fillMaxWidth(),
        thickness = 1.dp,
        color = LocalRujiuColors.current.separator,
    )
}

@Composable
fun RujiuListRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    destructive: Boolean = false,
    showChevron: Boolean? = null,
    horizontalPadding: Dp = RujiuSpacing.md,
) {
    val colors = LocalRujiuColors.current
    val foreground = if (destructive) colors.destructive else colors.label
    val resolvedChevron = showChevron ?: (onClick != null && trailing == null)
    val rowModifier =
        modifier
            .fillMaxWidth()
            .heightIn(min = RujiuLayout.listRowMinHeight)
            .clip(RoundedCornerShape(RujiuRadii.small))
            .let { if (onClick != null) it.clickable(enabled = enabled, role = Role.Button, onClick = onClick) else it }
            .padding(horizontal = horizontalPadding, vertical = RujiuSpacing.sm)
    Row(modifier = rowModifier, verticalAlignment = Alignment.CenterVertically) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(RujiuSpacing.md))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = RujiuType.body,
                color = foreground.copy(alpha = if (enabled) 1f else 0.45f),
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = RujiuType.footnote,
                    color = colors.labelSecondary.copy(alpha = if (enabled) 1f else 0.45f),
                    overflow = TextOverflow.Ellipsis,
                    maxLines = 2,
                )
            }
        }
        if (trailing != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RujiuSpacing.sm),
                content = trailing,
            )
        }
        if (resolvedChevron) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = colors.labelTertiary,
                modifier =
                    Modifier
                        .padding(start = RujiuSpacing.sm)
                        .size(20.dp),
            )
        }
    }
}

@Composable
fun RujiuHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    val colors = LocalRujiuColors.current
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .background(colors.surface),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            Box(
                modifier = Modifier.size(width = 52.dp, height = 48.dp),
                contentAlignment = Alignment.Center,
            ) {
                RujiuIconButton(
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "返回",
                    onClick = onBack,
                    tint = colors.label,
                )
            }
        } else if (trailing != null) {
            Spacer(Modifier.width(RujiuSpacing.sm))
        }
        Column(
            modifier =
                Modifier
                    .weight(1f)
                    .padding(vertical = RujiuSpacing.sm),
        ) {
            Text(
                text = title,
                style = RujiuType.title.copy(fontSize = 20.sp, lineHeight = 26.sp),
                color = colors.label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = RujiuType.footnote,
                    color = colors.labelSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        if (trailing != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RujiuSpacing.xs),
                content = trailing,
            )
        }
        if (onBack != null && trailing == null) {
            Spacer(Modifier.width(RujiuSpacing.sm))
        }
    }
}

data class RujiuTab(
    val label: String,
    val glyph: String = "",
    val icon: ImageVector? = null,
    val selectedIcon: ImageVector? = null,
)

@Composable
fun RujiuBottomBar(
    items: List<RujiuTab>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalRujiuColors.current
    val reduceMotion = LocalReducedMotion.current
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .background(colors.surfaceElevated)
                .navigationBarsPadding(),
    ) {
        HorizontalDivider(thickness = 1.dp, color = colors.separator)
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = RujiuSpacing.xs)
                    .heightIn(min = 58.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEachIndexed { index, item ->
                val selected = index == selectedIndex
                val tint by animateColorAsState(
                    targetValue = if (selected) colors.accent else colors.labelSecondary,
                    animationSpec = if (reduceMotion) snap() else RujiuMotion.specs(RujiuMotion.fast),
                    label = "rujiuTabTint",
                )
                val pillBg by animateColorAsState(
                    targetValue = if (selected) colors.accentSoft else Color.Transparent,
                    animationSpec = if (reduceMotion) snap() else RujiuMotion.specs(RujiuMotion.fast),
                    label = "rujiuTabPillBg",
                )
                Column(
                    modifier =
                        Modifier
                            .weight(1f)
                            .heightIn(min = RujiuSpacing.tapTarget)
                            .clip(RoundedCornerShape(RujiuRadii.control))
                            .clickable(role = Role.Tab) { onSelect(index) }
                            .semantics {
                                this.selected = selected
                                stateDescription = if (selected) "已选中" else "未选中"
                            }.padding(vertical = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Box(
                        modifier =
                            Modifier
                                .width(56.dp)
                                .height(28.dp)
                                .clip(CircleShape)
                                .background(pillBg),
                        contentAlignment = Alignment.Center,
                    ) {
                        val iconVector = if (selected) (item.selectedIcon ?: item.icon) else item.icon
                        if (iconVector != null) {
                            Icon(
                                imageVector = iconVector,
                                contentDescription = null,
                                tint = tint,
                                modifier = Modifier.size(24.dp),
                            )
                        } else {
                            Text(
                                text = item.glyph,
                                style = RujiuType.headline,
                                color = tint,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = item.label,
                        style = RujiuType.caption.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal),
                        color = tint,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

private val AvatarLightPalette =
    listOf(
        Color(0xFFF3DED3) to Color(0xFF8C3F22),
        Color(0xFFEFE4D2) to Color(0xFF6E4E2B),
        Color(0xFFE6E8D5) to Color(0xFF4F5B28),
        Color(0xFFDFE6EC) to Color(0xFF3E576E),
    )

private val AvatarDarkPalette =
    listOf(
        Color(0xFF3C2820) to Color(0xFFF1A27D),
        Color(0xFF362B1F) to Color(0xFFDDB88E),
        Color(0xFF2C311F) to Color(0xFFBCCB8B),
        Color(0xFF232D36) to Color(0xFF9FC0DC),
    )

@Composable
fun RujiuAvatar(
    name: String,
    modifier: Modifier = Modifier,
    size: Dp = 42.dp,
) {
    val colors = LocalRujiuColors.current
    val initial = name.trim().take(1).ifEmpty { "?" }
    val palette = if (colors.isDark) AvatarDarkPalette else AvatarLightPalette
    val index = ((name.trim().hashCode() % palette.size) + palette.size) % palette.size
    val (background, foreground) = palette[index]
    val fontSize = (size.value * 0.4f).coerceIn(11f, 32f).sp
    Box(
        modifier =
            modifier
                .size(size)
                .clip(CircleShape)
                .background(background),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = initial,
            style = RujiuType.headline.copy(fontSize = fontSize),
            color = foreground,
            maxLines = 1,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
fun RujiuBadge(
    modifier: Modifier = Modifier,
    count: Int? = null,
) {
    val colors = LocalRujiuColors.current
    if (count != null && count <= 0) return
    if (count == null) {
        Box(
            modifier =
                modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(colors.accent),
        )
        return
    }
    val text = if (count > 99) "99+" else count.toString()
    Box(
        modifier =
            modifier
                .heightIn(min = 18.dp)
                .widthIn(min = 18.dp)
                .clip(CircleShape)
                .background(colors.accent)
                .padding(horizontal = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = RujiuType.caption.copy(fontSize = 11.sp, lineHeight = 14.sp),
            color = colors.onAccent,
            maxLines = 1,
        )
    }
}

@Composable
fun RujiuPill(
    text: String,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
) {
    val colors = LocalRujiuColors.current
    Box(
        modifier =
            modifier
                .clip(CircleShape)
                .background(if (highlighted) colors.accentSoft else colors.fill)
                .padding(horizontal = RujiuSpacing.md, vertical = RujiuSpacing.xs),
    ) {
        Text(text = text, style = RujiuType.caption, color = if (highlighted) colors.accent else colors.labelSecondary)
    }
}

/** A footer spacer used by scrolling detail pages so buttons never kiss the gesture bar. */
@Composable
fun RujiuBottomSpacer() {
    Spacer(Modifier.height(RujiuSpacing.xxl))
}
