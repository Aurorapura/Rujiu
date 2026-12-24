@file:Suppress("ktlint:standard:function-naming")

package app.rujiu.android.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.rujiu.android.core.model.UsageKind
import app.rujiu.android.core.model.UsageRecord
import app.rujiu.android.design.components.RujiuCard
import app.rujiu.android.design.components.RujiuDivider
import app.rujiu.android.design.components.RujiuEmptyState
import app.rujiu.android.design.components.RujiuHeader
import app.rujiu.android.design.components.RujiuListRow
import app.rujiu.android.design.components.RujiuSectionHeader
import app.rujiu.android.design.components.RujiuSegmentedControl
import app.rujiu.android.design.theme.LocalRujiuColors
import app.rujiu.android.design.theme.RujiuType
import app.rujiu.android.design.tokens.RujiuSpacing
import app.rujiu.android.gateway.UsageRepository
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val USAGE_KIND_LABELS: Map<UsageKind, String> =
    mapOf(
        UsageKind.CHAT to "和你聊天",
        UsageKind.PERSONA_ANALYSIS to "认识这位人物（整理记录）",
        UsageKind.MEMORY to "整理回忆",
        UsageKind.SUMMARY to "整理聊天摘要",
        UsageKind.SCHEDULING to "决定要不要主动找你",
        UsageKind.PROACTIVE to "主动找你聊天",
        UsageKind.TEST to "测试连接",
        UsageKind.TRANSCRIBE to "听懂语音消息",
    )

internal fun usageKindLabel(kind: UsageKind): String = USAGE_KIND_LABELS[kind] ?: "其他用途"

internal fun formatUsageNumber(value: Int): String = NumberFormat.getIntegerInstance(Locale.getDefault()).format(value)

@Composable
fun UsageScreen(
    usage: UsageRepository,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onConnectModel: (() -> Unit)? = null,
) {
    val colors = LocalRujiuColors.current
    val locale = LocalLocale.current.platformLocale
    val records by usage.records.collectAsStateWithLifecycle()
    val estimatedIds by usage.estimatedIds.collectAsStateWithLifecycle()
    var period by rememberSaveable { mutableIntStateOf(0) }
    var notesExpanded by rememberSaveable { mutableStateOf(false) }

    // One filtered list drives the total card, kind breakdown and recent list so they never disagree.
    val filteredRecords: List<UsageRecord> =
        remember(records, period) {
            val list =
                if (period == 1) {
                    records
                } else {
                    val cal = Calendar.getInstance()
                    cal.set(Calendar.DAY_OF_MONTH, 1)
                    cal.set(Calendar.HOUR_OF_DAY, 0)
                    cal.set(Calendar.MINUTE, 0)
                    cal.set(Calendar.SECOND, 0)
                    cal.set(Calendar.MILLISECOND, 0)
                    val monthStart = cal.timeInMillis
                    records.filter { it.createdAt >= monthStart }
                }
            list.sortedByDescending { it.createdAt }
        }
    val total = remember(filteredRecords) { UsageRepository.summarize(filteredRecords) }
    val byKind =
        remember(filteredRecords) {
            filteredRecords.groupBy { it.kind }.mapValues { (_, items) ->
                UsageRepository.summarize(items)
            }
        }

    Column(modifier = modifier.fillMaxSize().background(colors.surface).statusBarsPadding()) {
        RujiuHeader(
            title = "用量",
            subtitle = "这里记录模型帮忙读写文字的工作量",
            onBack = onBack,
            modifier = Modifier.padding(horizontal = RujiuSpacing.screenGutter),
        )
        RujiuSegmentedControl(
            options = listOf("本月", "全部"),
            selectedIndex = period,
            onSelect = { period = it },
            modifier = Modifier.padding(horizontal = RujiuSpacing.screenGutter, vertical = RujiuSpacing.sm),
        )

        Column(
            modifier =
                Modifier
                    .weight(1f, fill = true)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = RujiuSpacing.screenGutter)
                    .padding(top = RujiuSpacing.sm)
                    .navigationBarsPadding()
                    .padding(bottom = RujiuSpacing.xxl),
        ) {
            RujiuCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (period == 0) "本月总工作量" else "累计总工作量",
                        style = RujiuType.subheadStrong,
                        color = colors.labelSecondary,
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = "共 ${formatUsageNumber(total.callCount)} 次",
                        style = RujiuType.footnote,
                        color = colors.labelSecondary,
                    )
                }
                Spacer(Modifier.height(RujiuSpacing.sm))
                Text(
                    text = formatUsageNumber(total.totalTokens),
                    style = RujiuType.largeTitle.copy(fontWeight = FontWeight.Bold),
                    color = colors.label,
                )
                Spacer(Modifier.height(RujiuSpacing.xs))
                Text(
                    text = "发出 ${formatUsageNumber(total.promptTokens)}  ·  回复 ${formatUsageNumber(total.completionTokens)}",
                    style = RujiuType.footnote,
                    color = colors.labelSecondary,
                )
            }

            if (filteredRecords.isEmpty()) {
                Spacer(Modifier.height(RujiuSpacing.xl))
                RujiuEmptyState(
                    title = if (period == 0) "这个月还没有用过模型" else "还没有用过模型",
                    message = "连接模型后，每一次聊天、整理回忆用掉了多少工作量，都会记在这里。",
                    actionLabel = if (onConnectModel != null) "去连接模型" else null,
                    onAction = onConnectModel,
                )
            } else {
                RujiuSectionHeader("用在了哪些地方", Modifier.fillMaxWidth())
                RujiuCard {
                    val entries = byKind.entries.sortedByDescending { it.value.totalTokens }
                    entries.forEachIndexed { index, (kind, summary) ->
                        val ratio = if (total.totalTokens > 0) summary.totalTokens.toFloat() / total.totalTokens else 0f
                        val percent = (ratio * 100).toInt().coerceIn(0, 100)
                        Column(Modifier.fillMaxWidth().padding(vertical = RujiuSpacing.sm)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = usageKindLabel(kind),
                                    style = RujiuType.body,
                                    color = colors.label,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(text = "$percent%", style = RujiuType.subheadStrong, color = colors.accent)
                            }
                            Spacer(Modifier.height(RujiuSpacing.xs))
                            Box(
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(colors.fill),
                            ) {
                                Box(
                                    modifier =
                                        Modifier
                                            .fillMaxWidth(ratio.coerceIn(0.02f, 1f))
                                            .height(6.dp)
                                            .background(colors.accent),
                                )
                            }
                            Spacer(Modifier.height(RujiuSpacing.xs))
                            Text(
                                text = "用了 ${summary.callCount} 次 · 发出 ${formatUsageNumber(
                                    summary.promptTokens,
                                )} / 回复 ${formatUsageNumber(summary.completionTokens)}",
                                style = RujiuType.caption,
                                color = colors.labelSecondary,
                            )
                        }
                        if (index != entries.lastIndex) RujiuDivider()
                    }
                }

                RujiuSectionHeader("最近使用记录（最近 30 次）", Modifier.fillMaxWidth())
                RujiuCard(contentPadding = RujiuSpacing.xs) {
                    filteredRecords.take(30).forEachIndexed { index, record ->
                        val timeText = SimpleDateFormat("M月d日 HH:mm", locale).format(Date(record.createdAt))
                        RujiuListRow(
                            title = usageKindLabel(record.kind),
                            subtitle = "$timeText · 发出 ${formatUsageNumber(
                                record.promptTokens,
                            )} / 回复 ${formatUsageNumber(record.completionTokens)}",
                            showChevron = false,
                            trailing = {
                                Text(
                                    text =
                                        formatUsageNumber(record.totalTokens) +
                                            if (record.id in estimatedIds) " 估" else "",
                                    style = RujiuType.footnote,
                                    color = if (record.id in estimatedIds) colors.accent else colors.labelSecondary,
                                    modifier = Modifier.heightIn(min = 24.dp).padding(end = RujiuSpacing.xs),
                                )
                            },
                        )
                        if (index != minOf(30, filteredRecords.size) - 1) {
                            RujiuDivider(Modifier.padding(horizontal = RujiuSpacing.md))
                        }
                    }
                }
            }

            Spacer(Modifier.height(RujiuSpacing.lg))
            RujiuCard(contentPadding = RujiuSpacing.xs) {
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = RujiuSpacing.tapTarget)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { notesExpanded = !notesExpanded }
                            .padding(horizontal = RujiuSpacing.md, vertical = RujiuSpacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(text = "关于统计数字的说明", style = RujiuType.subhead, color = colors.label, modifier = Modifier.weight(1f))
                    Icon(
                        imageVector = if (notesExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = if (notesExpanded) "收起说明" else "展开说明",
                        tint = colors.labelSecondary,
                        modifier = Modifier.size(20.dp),
                    )
                }
                if (notesExpanded) {
                    Text(
                        text =
                            "1. 带「估」的数字，是服务商没给出明细时按字数估算出来的，可能有一点误差。\n" +
                                "2. 具体扣了多少费用，请以你模型服务商后台的账单为准。\n" +
                                "3. 在会话里删除某个人或清空全部数据时，对应的统计也会一起清掉。",
                        style = RujiuType.footnote,
                        color = colors.labelSecondary,
                        modifier = Modifier.padding(horizontal = RujiuSpacing.md, vertical = RujiuSpacing.sm),
                    )
                }
            }
        }
    }
}
