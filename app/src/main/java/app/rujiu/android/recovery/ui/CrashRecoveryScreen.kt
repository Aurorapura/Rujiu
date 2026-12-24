@file:Suppress("ktlint:standard:function-naming")

package app.rujiu.android.recovery.ui

import android.content.ClipData
import android.content.ClipboardManager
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.rujiu.android.core.crash.CrashDiagnostics
import app.rujiu.android.core.crash.CrashRecord
import app.rujiu.android.design.components.RujiuButton
import app.rujiu.android.design.components.RujiuButtonStyle
import app.rujiu.android.design.components.RujiuCard
import app.rujiu.android.design.theme.LocalRujiuColors
import app.rujiu.android.design.theme.RujiuType
import app.rujiu.android.design.tokens.RujiuRadii
import app.rujiu.android.design.tokens.RujiuSpacing
import kotlinx.coroutines.delay

/**
 * "Last time the app did not exit cleanly" recovery page.
 *
 * Shown by RujiuRoot before onboarding and before the shell whenever a pending crash record
 * exists. Only the primary action ("重新进入如旧") leaves this page; Back stays here. The page
 * itself never touches storage, so it cannot crash from a corrupt record: callers hand it an
 * already sanitized record and own the consume/clear step.
 */
@Composable
fun CrashRecoveryScreen(
    record: CrashRecord,
    onContinue: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalRujiuColors.current
    val context = LocalContext.current
    var showTechnical by rememberSaveable { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }
    val diagnostics = remember(record) { CrashDiagnostics.clipboardText(record) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(2400)
            copied = false
        }
    }

    val copyDiagnostics = {
        val ok =
            runCatching {
                val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                if (manager == null) {
                    false
                } else {
                    manager.setPrimaryClip(ClipData.newPlainText("如旧诊断信息", diagnostics))
                    true
                }
            }.getOrDefault(false)
        copied = ok
    }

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
                text = "如旧 · 恢复",
                style = RujiuType.footnote,
                color = colors.accent,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(RujiuSpacing.md))
            Text(
                text = "上次没有\n正常退出",
                style = RujiuType.largeTitle,
                color = colors.label,
            )
            Spacer(Modifier.height(RujiuSpacing.md))
            Text(
                text = "软件上次遇到了一点意外，没能正常收尾。",
                style = RujiuType.body,
                color = colors.labelSecondary,
            )
            Spacer(Modifier.height(RujiuSpacing.sm))
            Text(
                text = "你的聊天、人物和导入的本机数据没有被自动清空，仍然留在这台手机上。",
                style = RujiuType.body,
                color = colors.label,
            )

            Spacer(Modifier.height(RujiuSpacing.lg))
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(RujiuRadii.card))
                        .background(colors.warningSoft)
                        .padding(RujiuSpacing.lg),
            ) {
                Text(text = "可以先这样做", style = RujiuType.headline, color = colors.warning)
                Spacer(Modifier.height(RujiuSpacing.xs))
                Text(
                    text = "点底部「重新进入如旧」就能继续使用，不会清空聊天、人物或设置。如果之后又遇到同样的情况，可以展开技术信息，把诊断内容复制给帮助你的人。",
                    style = RujiuType.subhead,
                    color = colors.label,
                )
            }

            Spacer(Modifier.height(RujiuSpacing.lg))
            RujiuCard(modifier = Modifier.fillMaxWidth(), contentPadding = RujiuSpacing.lg) {
                Text(text = "这次意外", style = RujiuType.subheadStrong, color = colors.label)
                Spacer(Modifier.height(RujiuSpacing.sm))
                MetaLine(
                    label = "发生时间",
                    value = CrashDiagnostics.formatTime(record.occurredAtMillis),
                )
                Spacer(Modifier.height(RujiuSpacing.sm))
                MetaLine(
                    label = "应用版本",
                    value = "${record.appVersionName.ifBlank { "未知" }}（版本号 ${record.appVersionCode}）",
                )
                Spacer(Modifier.height(RujiuSpacing.sm))
                MetaLine(
                    label = "出错位置",
                    value = record.exceptionClass.ifBlank { "未知" },
                )
            }

            Spacer(Modifier.height(RujiuSpacing.lg))
            RujiuButton(
                text = if (showTechnical) "收起技术信息" else "查看技术信息",
                onClick = {
                    showTechnical = !showTechnical
                    if (!showTechnical) copied = false
                },
                modifier = Modifier.fillMaxWidth(),
                style = RujiuButtonStyle.Tinted,
            )

            if (showTechnical) {
                Spacer(Modifier.height(RujiuSpacing.md))
                RujiuCard(modifier = Modifier.fillMaxWidth(), contentPadding = RujiuSpacing.lg) {
                    Text(
                        text = "技术信息（已脱敏、已截断）",
                        style = RujiuType.subheadStrong,
                        color = colors.label,
                    )
                    Spacer(Modifier.height(RujiuSpacing.xs))
                    Text(
                        text = "这里只保留这条异常的脱敏摘要，不记录聊天正文；令牌、API Key 和带查询参数的地址会显示为 [REDACTED]。",
                        style = RujiuType.footnote,
                        color = colors.labelSecondary,
                    )
                    Spacer(Modifier.height(RujiuSpacing.md))
                    Text(
                        text = record.stackTrace.ifBlank { "（没有可显示的堆栈信息）" },
                        style =
                            TextStyle(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                lineHeight = 18.sp,
                                color = colors.label,
                            ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(RujiuSpacing.md))
                    RujiuButton(
                        text = if (copied) "已复制" else "复制诊断信息",
                        onClick = { copyDiagnostics() },
                        modifier = Modifier.fillMaxWidth(),
                        style = RujiuButtonStyle.Text,
                        enabled = !copied,
                    )
                    if (copied) {
                        Spacer(Modifier.height(RujiuSpacing.xs))
                        Text(
                            text = "诊断信息已复制到剪贴板。只包含上面的脱敏技术信息。",
                            style = RujiuType.footnote,
                            color = colors.success,
                            modifier = Modifier.semantics { stateDescription = "已复制诊断信息" },
                        )
                    }
                }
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
                    text = "重新进入如旧",
                    onClick = onContinue,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(RujiuSpacing.xs))
                Text(
                    text = "只是关掉这张提示，不会清空聊天、人物或设置。",
                    style = RujiuType.caption,
                    color = colors.labelSecondary,
                )
            }
        }
    }
}

@Composable
private fun MetaLine(
    label: String,
    value: String,
) {
    val colors = LocalRujiuColors.current
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(text = label, style = RujiuType.footnote, color = colors.labelSecondary)
        Text(text = value, style = RujiuType.subhead, color = colors.label)
    }
}
