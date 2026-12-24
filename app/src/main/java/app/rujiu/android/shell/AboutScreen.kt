@file:Suppress("ktlint:standard:function-naming")

package app.rujiu.android.shell

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import app.rujiu.android.AppIdentity
import app.rujiu.android.design.components.RujiuCard
import app.rujiu.android.design.components.RujiuHeader
import app.rujiu.android.design.components.RujiuSectionHeader
import app.rujiu.android.design.theme.LocalRujiuColors
import app.rujiu.android.design.theme.RujiuType
import app.rujiu.android.design.tokens.RujiuSpacing

@Composable
fun AboutScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    context: Context = LocalContext.current,
) {
    val colors = LocalRujiuColors.current
    val versionName =
        remember {
            readVersionName(context) ?: AppIdentity.VERSION_NAME
        }
    Column(modifier = modifier.fillMaxSize().background(colors.surface).statusBarsPadding()) {
        RujiuHeader(
            title = "关于如旧",
            onBack = onBack,
            modifier = Modifier.padding(horizontal = RujiuSpacing.screenGutter),
        )
        Column(
            modifier =
                Modifier
                    .weight(1f, fill = true)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = RujiuSpacing.screenGutter)
                    .navigationBarsPadding()
                    .padding(top = RujiuSpacing.md, bottom = RujiuSpacing.xxl),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(RujiuSpacing.xl))
            Text(
                text = "如旧",
                style = RujiuType.largeTitle.copy(fontWeight = FontWeight.Bold),
                color = colors.label,
            )
            Spacer(Modifier.height(RujiuSpacing.xs))
            Text(
                text = "RUJIU · 版本 $versionName",
                style = RujiuType.subhead,
                color = colors.labelSecondary,
            )
            Spacer(Modifier.height(RujiuSpacing.sm))
            Text(
                text = "把熟悉的对话，留在眼前。",
                style = RujiuType.body,
                color = colors.labelSecondary,
            )
            Spacer(Modifier.height(RujiuSpacing.xl))

            RujiuCard(modifier = Modifier.fillMaxWidth()) {
                Text(text = "本地优先，无账号", style = RujiuType.headline, color = colors.label)
                Spacer(Modifier.height(RujiuSpacing.xs))
                Text(
                    text = "不注册账号、没有会员和内购，也没有广告和统计追踪。你的聊天记录保存在这台手机里。MIT 开源许可。",
                    style = RujiuType.subhead,
                    color = colors.labelSecondary,
                )
            }

            RujiuSectionHeader("使用边界", Modifier.fillMaxWidth())
            RujiuCard(modifier = Modifier.fillMaxWidth()) {
                Text(text = "AI 模拟，不是本人", style = RujiuType.headline, color = colors.accent)
                Spacer(Modifier.height(RujiuSpacing.xs))
                Text(
                    text = "如旧里的人物由模型根据你导入的聊天记录模拟生成，不是真人本人，也不代表本人的想法和立场。请善待回忆，也善待自己。",
                    style = RujiuType.subhead,
                    color = colors.label,
                )
            }
            Spacer(Modifier.height(RujiuSpacing.md))
            RujiuCard(modifier = Modifier.fillMaxWidth()) {
                Text(text = "合法使用与隐私提醒", style = RujiuType.headline, color = colors.label)
                Spacer(Modifier.height(RujiuSpacing.xs))
                Text(
                    text = "仅限个人回忆与陪伴，需有合法使用权。请确保对导入的聊天记录拥有合法使用权，不要冒充真人联系他人或用于欺骗、侵犯隐私。",
                    style = RujiuType.subhead,
                    color = colors.label,
                )
            }
        }
    }
}

@Suppress("DEPRECATION")
private fun readVersionName(context: Context): String? =
    runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0)?.versionName
    }.getOrNull()?.takeIf { it.isNotBlank() }
