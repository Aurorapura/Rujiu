@file:Suppress("ktlint:standard:function-naming")

package app.rujiu.android.design.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.rujiu.android.design.theme.LocalReducedMotion
import app.rujiu.android.design.theme.LocalRujiuColors
import app.rujiu.android.design.theme.RujiuMotion
import app.rujiu.android.design.theme.RujiuType
import app.rujiu.android.design.tokens.RujiuRadii
import app.rujiu.android.design.tokens.RujiuSpacing

@Composable
fun RujiuSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentDescription: String? = null,
    label: String? = null,
    subtitle: String? = null,
) {
    val colors = LocalRujiuColors.current
    val reduceMotion = LocalReducedMotion.current
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 24.dp else 4.dp,
        animationSpec = if (reduceMotion) snap() else RujiuMotion.specs(RujiuMotion.fast),
        label = "rujiuSwitchThumb",
    )
    val track by animateColorAsState(
        targetValue = if (checked) colors.accent else colors.fillStrong,
        animationSpec = if (reduceMotion) snap() else RujiuMotion.specs(RujiuMotion.fast),
        label = "rujiuSwitchTrack",
    )
    val interactionSource = remember { MutableInteractionSource() }
    val switchControl: @Composable () -> Unit = {
        Box(
            modifier =
                Modifier
                    .heightIn(min = 48.dp)
                    .width(52.dp)
                    .clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        enabled = enabled,
                        role = Role.Switch,
                        onClick = { onCheckedChange(!checked) },
                    ).semantics {
                        val desc = contentDescription ?: label
                        if (desc != null) this.contentDescription = desc
                    },
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                modifier =
                    Modifier
                        .size(width = 52.dp, height = 32.dp)
                        .clip(CircleShape)
                        .background(if (enabled) track else track.copy(alpha = 0.4f))
                        .border(
                            width = 1.dp,
                            color = if (checked) Color.Transparent else colors.outline,
                            shape = CircleShape,
                        ),
            ) {
                Box(
                    modifier =
                        Modifier
                            .offset { IntOffset(x = thumbOffset.roundToPx(), y = 0) }
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFFFFBF5)),
                )
            }
        }
    }

    if (label != null || subtitle != null) {
        Row(
            modifier =
                modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RujiuSpacing.md),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                if (label != null) {
                    Text(text = label, style = RujiuType.body, color = colors.label)
                }
                if (subtitle != null) {
                    Text(text = subtitle, style = RujiuType.footnote, color = colors.labelSecondary)
                }
            }
            switchControl()
        }
    } else {
        Box(modifier = modifier) {
            switchControl()
        }
    }
}

@Composable
fun RujiuSegmentedControl(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalRujiuColors.current
    val reduceMotion = LocalReducedMotion.current
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(RujiuRadii.control))
                .background(colors.fill)
                .padding(4.dp)
                .selectableGroup(),
    ) {
        options.forEachIndexed { index, option ->
            val selected = index == selectedIndex
            val bg by animateColorAsState(
                targetValue = if (selected) colors.surfaceElevated else Color.Transparent,
                animationSpec = if (reduceMotion) snap() else RujiuMotion.specs(RujiuMotion.fast),
                label = "rujiuSegmentBg",
            )
            val fg by animateColorAsState(
                targetValue = if (selected) colors.label else colors.labelSecondary,
                animationSpec = if (reduceMotion) snap() else RujiuMotion.specs(RujiuMotion.fast),
                label = "rujiuSegmentFg",
            )
            Box(
                modifier =
                    Modifier
                        .weight(1f)
                        .heightIn(min = 38.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(bg)
                        .selectable(
                            selected = selected,
                            role = Role.Tab,
                            onClick = { onSelect(index) },
                        ).semantics { this.selected = selected },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = option,
                    style = RujiuType.subheadStrong,
                    color = fg,
                )
            }
        }
    }
}
