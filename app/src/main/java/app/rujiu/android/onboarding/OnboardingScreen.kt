@file:Suppress("ktlint:standard:function-naming")

package app.rujiu.android.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.rujiu.android.design.components.RujiuButton
import app.rujiu.android.design.components.RujiuCard
import app.rujiu.android.design.theme.LocalRujiuColors
import app.rujiu.android.design.theme.RujiuType
import app.rujiu.android.design.tokens.RujiuSpacing

/**
 * Shown exactly once before any chat exists (ONB-01..04). Full screen, readable at 200% font,
 * with the acknowledge action pinned at the bottom so it never scrolls out of reach.
 */
@Composable
fun OnboardingScreen(
    onAcknowledge: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalRujiuColors.current
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(colors.surface)
                .statusBarsPadding(),
    ) {
        Column(
            modifier =
                Modifier
                    .weight(1f, fill = true)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = RujiuSpacing.screenGutter)
                    .padding(top = RujiuSpacing.xl, bottom = RujiuSpacing.lg),
        ) {
            Text(
                text = "如旧 · 开始之前",
                style = RujiuType.footnote,
                color = colors.accent,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(RujiuSpacing.md))
            Text(
                text = "把熟悉的对话，\n留在眼前。",
                style = RujiuType.largeTitle,
                color = colors.label,
            )
            Spacer(Modifier.height(RujiuSpacing.sm))
            Text(
                text = "开始之前，有四件事想先和你说清楚。",
                style = RujiuType.body,
                color = colors.labelSecondary,
            )
            Spacer(Modifier.height(RujiuSpacing.lg))

            RujiuCard(contentPadding = RujiuSpacing.lg) {
                OnboardingFact(
                    index = "01",
                    title = "这是 AI 模拟",
                    body = "它不是你认识的那个人，也不代表本人说话。",
                )
                Spacer(Modifier.height(RujiuSpacing.lg))
                OnboardingFact(
                    index = "02",
                    title = "内容来自你的记录",
                    body = "它会学习你导入的聊天记录。记录可能不全、过时，TA 说的话也可能和现实有出入。",
                )
                Spacer(Modifier.height(RujiuSpacing.lg))
                OnboardingFact(
                    index = "03",
                    title = "聊天会发到模型服务商",
                    body = "你发的消息会交给你下一步选好的模型服务商处理。记录仅用于你自己的回忆与陪伴，请确保有权使用这些聊天记录。",
                )
                Spacer(Modifier.height(RujiuSpacing.lg))
                OnboardingFact(
                    index = "04",
                    title = "以后随时可以回头调整",
                    body = "这次说明只出现一次。之后随时可以换模型、调整人物，或在「数据与隐私」里清空所有数据。",
                )
            }
        }

        Surface(color = colors.surfaceElevated) {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = RujiuSpacing.screenGutter, vertical = RujiuSpacing.md),
            ) {
                RujiuButton(
                    text = "我已知晓",
                    onClick = onAcknowledge,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(RujiuSpacing.xs))
                Text(
                    text = "点击即进入下一步。除此之外，不会收集与这段对话无关的信息。",
                    style = RujiuType.caption,
                    color = colors.labelSecondary,
                )
            }
        }
    }
}

@Composable
private fun OnboardingFact(
    index: String,
    title: String,
    body: String,
) {
    val colors = LocalRujiuColors.current
    Row(verticalAlignment = Alignment.Top) {
        Box(
            modifier =
                Modifier
                    .width(38.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.accentSoft)
                    .padding(vertical = RujiuSpacing.xs),
            contentAlignment = Alignment.Center,
        ) {
            Text(text = index, style = RujiuType.caption, color = colors.accent)
        }
        Spacer(Modifier.width(RujiuSpacing.md))
        Column(verticalArrangement = Arrangement.spacedBy(RujiuSpacing.xs)) {
            Text(text = title, style = RujiuType.headline, color = colors.label)
            Text(text = body, style = RujiuType.subhead, color = colors.labelSecondary)
        }
    }
}
