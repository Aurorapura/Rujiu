@file:Suppress("ktlint:standard:function-naming")

package app.rujiu.android.ingest.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.rujiu.android.core.model.ChatKind
import app.rujiu.android.core.model.ImportJob
import app.rujiu.android.design.components.NoticeTone
import app.rujiu.android.design.components.RujiuButton
import app.rujiu.android.design.components.RujiuButtonStyle
import app.rujiu.android.design.components.RujiuCard
import app.rujiu.android.design.components.RujiuConfirmDialog
import app.rujiu.android.design.components.RujiuIconButton
import app.rujiu.android.design.components.RujiuListRow
import app.rujiu.android.design.components.RujiuNotice
import app.rujiu.android.design.components.RujiuPill
import app.rujiu.android.design.components.RujiuSectionHeader
import app.rujiu.android.design.components.RujiuSwitch
import app.rujiu.android.design.components.RujiuTextField
import app.rujiu.android.design.theme.LocalRujiuColors
import app.rujiu.android.design.theme.RujiuType
import app.rujiu.android.design.tokens.RujiuRadii
import app.rujiu.android.design.tokens.RujiuSpacing
import app.rujiu.android.ingest.adapter.ImportErrorFormatter
import app.rujiu.android.ingest.model.SupportedFormats
import app.rujiu.android.ingest.stats.WarningAggregation
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Group chats select all members above this count only after a second confirmation. */
private const val ALIVE_SELECT_ALL_CONFIRM_THRESHOLD: Int = 20

@Composable
fun ImportFlowScreen(
    state: ImportUiState,
    onPickFiles: () -> Unit,
    onOpenPcImport: () -> Unit,
    onSelectCandidate: (Int) -> Unit,
    onChooseSelf: (String) -> Unit,
    onToggleAlive: (String) -> Unit,
    onStartImport: () -> Unit,
    onCancelImport: () -> Unit,
    onBackToCandidates: () -> Unit,
    onResetToIntro: () -> Unit,
    onRetry: () -> Unit,
    onDismissError: () -> Unit,
    onDone: () -> Unit,
    onExit: () -> Unit,
    onSelectAllAlive: () -> Unit = {},
    onClearAlive: () -> Unit = {},
    onCancelParsing: () -> Unit = onResetToIntro,
    onContinueNext: () -> Unit = {},
    onOpenChat: ((String) -> Unit)? = null,
) {
    var confirmCancelImport by remember { mutableStateOf(false) }

    // Single back entry shared by header ‹, bottom back buttons and system BackHandler.
    val onBackAction: () -> Unit =
        when (resolveImportBackTarget(state.step, state.errorOrigin)) {
            ImportBackTarget.EXIT_TO_SOURCE -> onExit
            ImportBackTarget.BACK_TO_CANDIDATES -> onBackToCandidates
            ImportBackTarget.BACK_TO_INTRO -> onResetToIntro
            ImportBackTarget.CANCEL_PARSE_TO_INTRO -> onCancelParsing
            ImportBackTarget.CONFIRM_CANCEL_IMPORT -> ({ confirmCancelImport = true })
            ImportBackTarget.FINISH_TO_MESSAGES -> onDone
            ImportBackTarget.BACK_FROM_ERROR -> onDismissError
        }

    BackHandler(onBack = onBackAction)

    if (confirmCancelImport) {
        RujiuConfirmDialog(
            title = "正在导入，确定要取消吗？",
            message = "正在写入聊天记录，取消后本次未完成的导入不会保存。",
            confirmLabel = "取消导入",
            dismissLabel = "继续导入",
            onConfirm = {
                confirmCancelImport = false
                onCancelImport()
            },
            onDismiss = { confirmCancelImport = false },
        )
    }

    when (state.step) {
        ImportStep.INTRO -> {
            ImportIntroScreen(state = state, onPickFiles = onPickFiles, onOpenPcImport = onOpenPcImport, onBack = onBackAction)
        }

        ImportStep.PARSING -> {
            ImportProgressScreen(
                title = "正在解析",
                stageText = state.progressText.ifBlank { "正在读取并解析文件…" },
                progressFraction = state.progressFraction,
                footnote = "文件只在本机解析，不会上传到服务器。",
                backLabel = "取消解析",
                onBack = onBackAction,
            )
        }

        ImportStep.CANDIDATES -> {
            ImportCandidatesScreen(
                state = state,
                onSelectCandidate = onSelectCandidate,
                onPickFiles = onPickFiles,
                onBack = onBackAction,
            )
        }

        ImportStep.CONFIGURE -> {
            ImportConfigureScreen(
                state = state,
                onChooseSelf = onChooseSelf,
                onToggleAlive = onToggleAlive,
                onSelectAllAlive = onSelectAllAlive,
                onClearAlive = onClearAlive,
                onStartImport = onStartImport,
                onBack = onBackAction,
            )
        }

        ImportStep.IMPORTING -> {
            ImportProgressScreen(
                title = "正在导入",
                stageText = state.progressText.ifBlank { "正在写入聊天记录…" },
                progressFraction = state.progressFraction,
                footnote = "正在本地写入，请稍候。",
                backLabel = "取消导入",
                onBack = onBackAction,
            )
        }

        ImportStep.REPORT -> {
            ImportReportScreen(
                state = state,
                onOpenChat = onOpenChat,
                onContinueNext = onContinueNext,
                onDone = onDone,
                onBack = onBackAction,
            )
        }

        ImportStep.ERROR -> {
            ImportErrorScreen(
                state = state,
                onPickFiles = onPickFiles,
                onBack = onBackAction,
            )
        }
    }
}

@Composable
private fun ImportTopBar(
    title: String,
    onBack: (() -> Unit)?,
) {
    val colors = LocalRujiuColors.current
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = RujiuSpacing.screenGutter)
                .padding(top = RujiuSpacing.sm, bottom = RujiuSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            RujiuIconButton(
                icon = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "返回",
                onClick = onBack,
            )
            Spacer(Modifier.width(RujiuSpacing.sm))
        }
        Text(
            text = title,
            style = RujiuType.title.copy(fontSize = 20.sp, lineHeight = 26.sp),
            color = colors.label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ImportPage(
    title: String,
    onBack: (() -> Unit)?,
    bottomBar: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = LocalRujiuColors.current
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .background(colors.surface)
                .statusBarsPadding()
                .imePadding(),
    ) {
        ImportTopBar(title = title, onBack = onBack)
        Column(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = RujiuSpacing.screenGutter),
            content = content,
        )
        if (bottomBar != null) {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = RujiuSpacing.screenGutter)
                        .padding(top = RujiuSpacing.sm, bottom = RujiuSpacing.md),
                verticalArrangement = Arrangement.spacedBy(RujiuSpacing.sm),
            ) {
                bottomBar()
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 1. INTRO: primary file action first, PC import as a secondary entry, formats collapsed.
// ---------------------------------------------------------------------------

@Composable
private fun ImportIntroScreen(
    state: ImportUiState,
    onPickFiles: () -> Unit,
    onOpenPcImport: () -> Unit,
    onBack: () -> Unit,
) {
    val colors = LocalRujiuColors.current
    var showFormats by remember { mutableStateOf(false) }

    ImportPage(title = "导入聊天记录", onBack = onBack) {
        RujiuCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.PhoneAndroid,
                    contentDescription = null,
                    tint = colors.accent,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(Modifier.width(RujiuSpacing.sm))
                Text(text = "导入一段聊天记录", style = RujiuType.headline, color = colors.label)
            }
            Spacer(Modifier.height(RujiuSpacing.lg))
            RujiuButton(
                text = "选择手机里的导出文件",
                onClick = onPickFiles,
                style = RujiuButtonStyle.Primary,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(RujiuSpacing.sm))
            Text(
                text = SupportedFormats.USER_SUMMARY,
                style = RujiuType.footnote,
                color = colors.labelSecondary,
            )
            Spacer(Modifier.height(RujiuSpacing.xs))
            Text(
                text = "每次选择一个文件；压缩包里有多段对话时可以连续导入。",
                style = RujiuType.footnote,
                color = colors.labelTertiary,
            )
        }

        Spacer(Modifier.height(RujiuSpacing.md))

        RujiuCard(contentPadding = RujiuSpacing.xs) {
            RujiuListRow(
                title = "从电脑接收",
                subtitle = "电脑运行导出助手时，扫码或粘贴链接直接传到手机",
                leading = {
                    Icon(
                        imageVector = Icons.Filled.Computer,
                        contentDescription = null,
                        tint = colors.accent,
                        modifier = Modifier.size(24.dp),
                    )
                },
                onClick = onOpenPcImport,
                showChevron = true,
            )
        }

        Spacer(Modifier.height(RujiuSpacing.md))

        RujiuListRow(
            title = "支持的格式与操作步骤",
            subtitle = if (showFormats) "点击收起" else "查看支持的导出工具与导入步骤",
            trailing = {
                Icon(
                    imageVector = if (showFormats) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                    contentDescription = if (showFormats) "收起" else "展开",
                    tint = colors.labelSecondary,
                )
            },
            onClick = { showFormats = !showFormats },
            showChevron = false,
        )
        if (showFormats) {
            RujiuCard {
                Text(
                    text = SupportedFormats.descriptions.joinToString("\n") { "· $it" },
                    style = RujiuType.subhead,
                    color = colors.labelSecondary,
                )
                Spacer(Modifier.height(RujiuSpacing.md))
                Text(
                    text =
                        "操作步骤：\n" +
                            "1. 在导出工具里导出单个聊天或群聊（优先选 JSON，CSV / HTML 也可以）。\n" +
                            "2. 点上方「选择手机里的导出文件」，选中刚导出的文件。\n" +
                            "3. 点选哪一位是你；如果是群聊，再点选希望 TA 们能说话的人。\n" +
                            "4. 点「开始导入」，完成后可直接进入聊天。",
                    style = RujiuType.footnote,
                    color = colors.labelSecondary,
                )
            }
        }

        if (state.history.isNotEmpty()) {
            RujiuSectionHeader(text = "最近导入")
            state.history.take(3).forEach { job ->
                ImportHistoryRow(job = job)
                Spacer(Modifier.height(RujiuSpacing.sm))
            }
        }

        Spacer(Modifier.height(RujiuSpacing.md))
        Text(
            text = "导入后的人物由 AI 模拟，不是本人。",
            style = RujiuType.caption,
            color = colors.labelTertiary,
        )
        Spacer(Modifier.height(RujiuSpacing.lg))
    }
}

@Composable
private fun ImportHistoryRow(job: ImportJob) {
    val colors = LocalRujiuColors.current
    RujiuCard {
        Text(
            text =
                job.fileName.ifBlank {
                    "历史导入"
                },
            style = RujiuType.subheadStrong,
            color = colors.label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(RujiuSpacing.xs))
        Text(
            text = "${job.messageCount} 条消息 · ${formatTimestamp(job.importedAt)}",
            style = RujiuType.footnote,
            color = colors.labelSecondary,
        )
    }
}

// ---------------------------------------------------------------------------
// 2. PARSING / IMPORTING: indeterminate progress + human stage text, never fake percentages.
// ---------------------------------------------------------------------------

@Composable
private fun ImportProgressScreen(
    title: String,
    stageText: String,
    progressFraction: Float?,
    footnote: String,
    backLabel: String,
    onBack: () -> Unit,
) {
    val colors = LocalRujiuColors.current
    ImportPage(
        title = title,
        onBack = onBack,
        bottomBar = {
            RujiuButton(
                text = backLabel,
                onClick = onBack,
                style = RujiuButtonStyle.Tinted,
                modifier = Modifier.fillMaxWidth(),
            )
        },
    ) {
        Spacer(Modifier.height(RujiuSpacing.xl))
        RujiuCard {
            Text(text = stageText, style = RujiuType.headline, color = colors.label)
            Spacer(Modifier.height(RujiuSpacing.lg))
            if (progressFraction != null) {
                LinearProgressIndicator(
                    progress = { progressFraction.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                    color = colors.accent,
                    trackColor = colors.fillStrong,
                )
            } else {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = colors.accent,
                    trackColor = colors.fillStrong,
                )
            }
            Spacer(Modifier.height(RujiuSpacing.md))
            Text(text = footnote, style = RujiuType.footnote, color = colors.labelSecondary)
        }
    }
}

// ---------------------------------------------------------------------------
// 3. CANDIDATES: all conversations found in the file/ZIP become selectable rows.
// ---------------------------------------------------------------------------

@Composable
private fun ImportCandidatesScreen(
    state: ImportUiState,
    onSelectCandidate: (Int) -> Unit,
    onPickFiles: () -> Unit,
    onBack: () -> Unit,
) {
    val colors = LocalRujiuColors.current
    ImportPage(
        title = "选择要导入的会话",
        onBack = onBack,
        bottomBar = {
            RujiuButton(
                text = "重新选择文件",
                onClick = onPickFiles,
                style = RujiuButtonStyle.Tinted,
                modifier = Modifier.fillMaxWidth(),
            )
        },
    ) {
        Text(
            text = "识别出 ${state.candidates.size} 段会话。点选一段开始确认，其余稍后可以连续导入。",
            style = RujiuType.subhead,
            color = colors.labelSecondary,
        )
        if (state.fileErrors.isNotEmpty()) {
            Spacer(Modifier.height(RujiuSpacing.md))
            RujiuNotice(
                text = state.fileErrors.joinToString("\n"),
                tone = NoticeTone.Warning,
            )
        }
        Spacer(Modifier.height(RujiuSpacing.md))
        RujiuCard(contentPadding = RujiuSpacing.xs) {
            state.candidates.forEach { row ->
                RujiuListRow(
                    title = row.title,
                    subtitle = "${row.formatLabel} · ${row.messageCount} 条 · ${formatRange(row.dateFrom, row.dateTo)}",
                    onClick = { onSelectCandidate(row.index) },
                    showChevron = true,
                )
            }
        }
        Spacer(Modifier.height(RujiuSpacing.lg))
    }
}

// ---------------------------------------------------------------------------
// 4. CONFIGURE: LazyColumn member list + search + explicit self validation.
// ---------------------------------------------------------------------------

@Composable
private fun ImportConfigureScreen(
    state: ImportUiState,
    onChooseSelf: (String) -> Unit,
    onToggleAlive: (String) -> Unit,
    onSelectAllAlive: () -> Unit,
    onClearAlive: () -> Unit,
    onStartImport: () -> Unit,
    onBack: () -> Unit,
) {
    val colors = LocalRujiuColors.current
    val isGroup = state.candidates.firstOrNull { it.index == state.selectedIndex }?.kind == ChatKind.GROUP
    var query by remember { mutableStateOf("") }
    var showWarnings by remember { mutableStateOf(false) }
    var confirmSelectAll by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    val filteredParticipants =
        remember(state.participants, query) {
            val trimmed = query.trim()
            if (trimmed.isEmpty()) {
                state.participants
            } else {
                state.participants.filter { it.name.contains(trimmed, ignoreCase = true) }
            }
        }

    LaunchedEffect(state.selfSectionHighlighted, state.configError) {
        if (state.selfSectionHighlighted) {
            listState.animateScrollToItem(0)
        }
    }

    if (confirmSelectAll) {
        val count = filteredParticipants.size
        RujiuConfirmDialog(
            title = "全选 $count 位成员？",
            message = "全选后 TA 们都会在群里参与说话。群聊人较多时，建议只勾选希望复活的人。",
            confirmLabel = "全部选上",
            dismissLabel = "再想想",
            onConfirm = {
                confirmSelectAll = false
                onSelectAllAlive()
            },
            onDismiss = { confirmSelectAll = false },
        )
    }

    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .imePadding(),
    ) {
        ImportTopBar(title = "确认导入信息", onBack = onBack)

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = RujiuSpacing.screenGutter, vertical = RujiuSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(RujiuSpacing.sm),
        ) {
            if (state.warningSummary.totalCount > 0) {
                item(key = "warning-summary") {
                    WarningSummaryCard(
                        aggregation = state.warningSummary,
                        expanded = showWarnings,
                        onToggleExpanded = { showWarnings = !showWarnings },
                    )
                }
            }

            if (state.participants.size > 10) {
                item(key = "member-search") {
                    RujiuTextField(
                        value = query,
                        onValueChange = { query = it },
                        label = "搜索成员昵称",
                        placeholder = "输入昵称或备注，快速找到成员",
                    )
                }
            }

            item(key = "self-header") {
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .background(
                                if (state.selfSectionHighlighted) colors.destructiveSoft else colors.surfaceElevated,
                                RoundedCornerShape(RujiuRadii.card),
                            ).padding(RujiuSpacing.md),
                ) {
                    Text(
                        text = "哪一位是你？（必选）",
                        style = RujiuType.headline,
                        color = if (state.selfSectionHighlighted) colors.destructive else colors.label,
                    )
                    Spacer(Modifier.height(RujiuSpacing.xs))
                    Text(
                        text =
                            if (state.selfId != null) {
                                "已选「${state.participants.firstOrNull { it.id == state.selfId }?.name.orEmpty()}」为「我」，点下方成员可更换。"
                            } else {
                                "点选下方成员名字，告诉如旧哪一个是你的记录。"
                            },
                        style = RujiuType.footnote,
                        color = if (state.selfSectionHighlighted) colors.destructive else colors.labelSecondary,
                    )
                }
            }

            items(
                items = filteredParticipants,
                key = { participant -> "self-${participant.id}" },
            ) { participant ->
                val selected = participant.id == state.selfId
                RujiuListRow(
                    title = participant.name,
                    subtitle = if (participant.messageCount > 0) "${participant.messageCount} 条发言" else null,
                    modifier =
                        Modifier.background(
                            if (selected) {
                                colors.accentSoft
                            } else if (state.selfSectionHighlighted) {
                                colors.destructiveSoft.copy(alpha = 0.35f)
                            } else {
                                colors.surfaceElevated
                            },
                            RoundedCornerShape(RujiuRadii.small),
                        ),
                    trailing = {
                        if (selected) {
                            RujiuPill(text = "我", highlighted = true)
                        } else {
                            Text(text = "点选为我", style = RujiuType.caption, color = colors.labelSecondary)
                        }
                    },
                    onClick = { onChooseSelf(participant.id) },
                    showChevron = false,
                    horizontalPadding = RujiuSpacing.md,
                )
            }

            item(key = "self-error") {
                if (state.configError != null) {
                    Text(
                        text = state.configError,
                        style = RujiuType.subheadStrong,
                        color = colors.destructive,
                        modifier = Modifier.padding(vertical = RujiuSpacing.xs),
                    )
                }
            }

            if (isGroup) {
                item(key = "alive-header") {
                    Column(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(top = RujiuSpacing.md),
                    ) {
                        Text(text = "谁还会在群里说话？（可多选，默认不选）", style = RujiuType.headline, color = colors.label)
                        Spacer(Modifier.height(RujiuSpacing.xs))
                        Text(
                            text = "点选希望TA们也能在群里说话的人（可稍后再改）。已选 ${state.aliveSourceIds.size} 人。",
                            style = RujiuType.footnote,
                            color = colors.labelSecondary,
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RujiuButton(
                                text = "清空",
                                onClick = onClearAlive,
                                style = RujiuButtonStyle.Text,
                            )
                            Spacer(Modifier.width(RujiuSpacing.md))
                            RujiuButton(
                                text = "全选",
                                onClick = {
                                    val nonSelfCount = state.participants.count { it.id != state.selfId }
                                    if (nonSelfCount > ALIVE_SELECT_ALL_CONFIRM_THRESHOLD) {
                                        confirmSelectAll = true
                                    } else {
                                        onSelectAllAlive()
                                    }
                                },
                                style = RujiuButtonStyle.Text,
                            )
                        }
                    }
                }

                items(
                    items = filteredParticipants.filter { it.id != state.selfId },
                    key = { participant -> "alive-${participant.id}" },
                ) { participant ->
                    val checked = participant.id in state.aliveSourceIds
                    RujiuListRow(
                        title = participant.name,
                        subtitle = "点右侧开关选择 TA 是否能在群里发言",
                        modifier =
                            Modifier
                                .background(colors.surfaceElevated, RoundedCornerShape(RujiuRadii.small)),
                        trailing = {
                            RujiuSwitch(
                                checked = checked,
                                onCheckedChange = { onToggleAlive(participant.id) },
                                label = null,
                                contentDescription = "复活 ${participant.name}",
                            )
                        },
                        onClick = { onToggleAlive(participant.id) },
                        showChevron = false,
                        horizontalPadding = RujiuSpacing.md,
                    )
                }
            }

            if (filteredParticipants.isEmpty()) {
                item(key = "empty-filter") {
                    Text(
                        text = "没有找到名字包含「$query」的成员，换个关键词试试。",
                        style = RujiuType.footnote,
                        color = colors.labelSecondary,
                    )
                }
            }

            item(key = "bottom-spacer") {
                Spacer(Modifier.height(RujiuSpacing.lg))
            }
        }

        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = RujiuSpacing.screenGutter)
                    .padding(top = RujiuSpacing.sm, bottom = RujiuSpacing.md),
            verticalArrangement = Arrangement.spacedBy(RujiuSpacing.sm),
        ) {
            state.notice?.let { notice ->
                RujiuNotice(text = notice, tone = NoticeTone.Neutral)
            }
            if (state.selfId == null) {
                Text(
                    text = "还没选择「我」。可直接点「开始导入」定位到上方分区。",
                    style = RujiuType.caption,
                    color = colors.labelSecondary,
                )
            }
            RujiuButton(
                text = "开始导入",
                onClick = onStartImport,
                style = RujiuButtonStyle.Primary,
                enabled = true,
                modifier = Modifier.fillMaxWidth(),
            )
            RujiuButton(
                text = "返回选择会话",
                onClick = onBack,
                style = RujiuButtonStyle.Text,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun WarningSummaryCard(
    aggregation: WarningAggregation,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
) {
    val colors = LocalRujiuColors.current
    val preview =
        aggregation.groups
            .take(2)
            .joinToString("；") { "${it.label}（${formatCount(it.count)} 次）" }

    RujiuCard(
        container = colors.warningSoft,
        border = BorderStroke(1.dp, colors.warning.copy(alpha = 0.35f)),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "解析提示 ${formatCount(aggregation.totalCount)} 条",
                    style = RujiuType.subheadStrong,
                    color = colors.warning,
                )
                if (preview.isNotEmpty()) {
                    Spacer(Modifier.height(RujiuSpacing.xs))
                    Text(
                        text = preview,
                        style = RujiuType.caption,
                        color = colors.labelSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(RujiuSpacing.sm))
            RujiuButton(
                text = if (expanded) "收起" else "查看",
                onClick = onToggleExpanded,
                style = RujiuButtonStyle.Text,
            )
        }
        if (expanded) {
            Spacer(Modifier.height(RujiuSpacing.sm))
            aggregation.groups.take(5).forEach { group ->
                Text(
                    text = "· ${group.label}：${formatCount(group.count)} 次",
                    style = RujiuType.footnote,
                    color = colors.label,
                    modifier = Modifier.padding(vertical = RujiuSpacing.xs),
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 5. REPORT: success hero + true participant count + collapsible warnings + next candidate.
// ---------------------------------------------------------------------------

@Composable
private fun ImportReportScreen(
    state: ImportUiState,
    onOpenChat: ((String) -> Unit)?,
    onContinueNext: () -> Unit,
    onDone: () -> Unit,
    onBack: () -> Unit,
) {
    val colors = LocalRujiuColors.current
    val report = state.report
    var showWarningDetail by remember { mutableStateOf(false) }

    ImportPage(
        title = "导入完成",
        onBack = onBack,
        bottomBar = {
            RujiuButton(
                text = "去看看 TA / 开始聊天",
                onClick = {
                    val chatId = state.importedChatId
                    if (onOpenChat != null && !chatId.isNullOrBlank()) {
                        onOpenChat(chatId)
                    } else {
                        onDone()
                    }
                },
                style = RujiuButtonStyle.Primary,
                modifier = Modifier.fillMaxWidth(),
            )
            if (state.remainingImportCount > 0) {
                RujiuButton(
                    text = "继续导入下一段（还剩 ${state.remainingImportCount} 段）",
                    onClick = onContinueNext,
                    style = RujiuButtonStyle.Tinted,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            RujiuButton(
                text = "完成，回到消息",
                onClick = onDone,
                style = RujiuButtonStyle.Text,
                modifier = Modifier.fillMaxWidth(),
            )
        },
    ) {
        RujiuCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(imageVector = Icons.Filled.Check, contentDescription = null, tint = colors.success, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(RujiuSpacing.sm))
                Text(text = "已成功导入", style = RujiuType.headline, color = colors.success)
            }
            Spacer(Modifier.height(RujiuSpacing.sm))
            Text(
                text =
                    state.importedTitle.ifBlank {
                        "聊天记录"
                    },
                style = RujiuType.title.copy(fontSize = 22.sp, lineHeight = 28.sp),
                color = colors.label,
            )
            Spacer(Modifier.height(RujiuSpacing.sm))
            val participantCount =
                (report?.totalParticipants ?: 0).takeIf { it > 0 } ?: report?.topParticipants?.size ?: 0
            val summaryParts =
                buildList {
                    add("${report?.totalMessages ?: 0} 条消息")
                    if (participantCount > 0) add("$participantCount 位参与者")
                    val range = formatRange(report?.dateFrom, report?.dateTo)
                    if (range != "-") add(range)
                }
            Text(text = summaryParts.joinToString(" · "), style = RujiuType.subhead, color = colors.labelSecondary)
        }

        val warningTotal = report?.warningCount ?: 0
        val skippedRows = report?.skippedRows ?: 0
        Spacer(Modifier.height(RujiuSpacing.md))
        if (warningTotal > 0 || skippedRows > 0) {
            RujiuCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text =
                                buildString {
                                    if (warningTotal > 0) append("解析提示 ${formatCount(warningTotal)} 条")
                                    if (skippedRows > 0) {
                                        if (warningTotal > 0) append(" · ")
                                        append("跳过 ${formatCount(skippedRows)} 行")
                                    }
                                },
                            style = RujiuType.subheadStrong,
                            color = colors.warning,
                        )
                        Text(text = "不影响已成功写入的聊天", style = RujiuType.caption, color = colors.labelSecondary)
                    }
                    RujiuButton(
                        text = if (showWarningDetail) "收起" else "查看摘要",
                        onClick = { showWarningDetail = !showWarningDetail },
                        style = RujiuButtonStyle.Text,
                    )
                }
                if (showWarningDetail) {
                    Spacer(Modifier.height(RujiuSpacing.sm))
                    report?.warningGroups?.take(5)?.forEach { group ->
                        Text(
                            text = "· ${group.label}：${formatCount(group.count)} 次",
                            style = RujiuType.footnote,
                            color = colors.label,
                            modifier = Modifier.padding(vertical = RujiuSpacing.xs),
                        )
                    }
                    val samples = report?.skippedReasons.orEmpty().take(10)
                    if (samples.isNotEmpty()) {
                        Spacer(Modifier.height(RujiuSpacing.xs))
                        Text(text = "部分跳过记录示例：", style = RujiuType.caption, color = colors.labelSecondary)
                        samples.forEach { sample ->
                            Text(
                                text = "· ${sample.take(80)}",
                                style = RujiuType.caption,
                                color = colors.labelSecondary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(vertical = RujiuSpacing.xxs),
                            )
                        }
                    }
                    val missingMedia = report?.missingMedia ?: 0
                    if (missingMedia > 0) {
                        Spacer(Modifier.height(RujiuSpacing.xs))
                        Text(
                            text = "· 有 $missingMedia 个媒体文件未随包提供，已保留文字记录",
                            style = RujiuType.caption,
                            color = colors.labelSecondary,
                        )
                    }
                }
            }
        }

        if (!report?.topParticipants.isNullOrEmpty()) {
            RujiuSectionHeader(text = "发言最多的人（前 ${report.topParticipants.size} 名）")
            RujiuCard(contentPadding = RujiuSpacing.xs) {
                report.topParticipants.forEach { participant ->
                    RujiuListRow(
                        title = participant.name + if (participant.isSelf) "（我）" else "",
                        subtitle = "${participant.count} 条发言",
                        showChevron = false,
                    )
                }
            }
        }

        if (!report?.topWords.isNullOrEmpty() || !report?.topEmojis.isNullOrEmpty()) {
            RujiuSectionHeader(text = "聊天小档案")
            RujiuCard {
                if (report.topWords.isNotEmpty()) {
                    Text(text = "常见词", style = RujiuType.caption, color = colors.labelSecondary)
                    Spacer(Modifier.height(RujiuSpacing.xs))
                    Text(
                        text = report.topWords.take(8).joinToString("  ") { "${it.term} (${it.count})" },
                        style = RujiuType.footnote,
                        color = colors.label,
                    )
                }
                if (report.topEmojis.isNotEmpty()) {
                    Spacer(Modifier.height(RujiuSpacing.sm))
                    Text(text = "常用表情", style = RujiuType.caption, color = colors.labelSecondary)
                    Spacer(Modifier.height(RujiuSpacing.xs))
                    Text(
                        text = report.topEmojis.take(6).joinToString("  ") { "${it.term} ${it.count}" },
                        style = RujiuType.footnote,
                        color = colors.label,
                    )
                }
            }
        }

        Spacer(Modifier.height(RujiuSpacing.lg))
    }
}

// ---------------------------------------------------------------------------
// 6. ERROR: human reason + next-step suggestion + collapsed tech detail, 2 actions max.
// ---------------------------------------------------------------------------

@Composable
private fun ImportErrorScreen(
    state: ImportUiState,
    onPickFiles: () -> Unit,
    onBack: () -> Unit,
) {
    val colors = LocalRujiuColors.current
    val info =
        state.errorInfo ?: app.rujiu.android.ingest.adapter.ImportErrorInfo(
            reason = state.error ?: "这份文件暂时无法导入。",
            suggestion = "请确认文件完整、来自常见的聊天记录导出工具，或换一份文件再试。",
            technicalDetail = null,
        )
    var showTech by remember { mutableStateOf(false) }

    ImportPage(
        title = if (state.errorOrigin == ImportErrorOrigin.IMPORT) "导入未完成" else "无法读取这份文件",
        onBack = onBack,
        bottomBar = {
            RujiuButton(
                text = "重新选择文件",
                onClick = onPickFiles,
                style = RujiuButtonStyle.Primary,
                modifier = Modifier.fillMaxWidth(),
            )
            RujiuButton(
                text = "返回",
                onClick = onBack,
                style = RujiuButtonStyle.Text,
                modifier = Modifier.fillMaxWidth(),
            )
        },
    ) {
        Spacer(Modifier.height(RujiuSpacing.lg))
        RujiuCard {
            Text(
                text = info.reason,
                style = RujiuType.headline,
                color = colors.destructive,
            )
            Spacer(Modifier.height(RujiuSpacing.md))
            Text(
                text = info.suggestion,
                style = RujiuType.subhead,
                color = colors.labelSecondary,
            )
            Spacer(Modifier.height(RujiuSpacing.lg))
            RujiuListRow(
                title = "查看技术细节",
                subtitle = if (showTech) "点击收起" else null,
                trailing = {
                    Icon(
                        imageVector = if (showTech) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                        contentDescription = null,
                        tint = colors.labelSecondary,
                    )
                },
                onClick = { showTech = !showTech },
                showChevron = false,
                horizontalPadding = 0.dp,
            )
            if (showTech) {
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .background(colors.fill, RoundedCornerShape(RujiuRadii.small))
                            .padding(RujiuSpacing.md),
                ) {
                    Text(
                        text = info.technicalDetail?.take(ImportErrorFormatter.MAX_TECHNICAL_CHARS)?.ifBlank { null } ?: "未记录更多技术信息。",
                        style = RujiuType.caption,
                        color = colors.labelSecondary,
                    )
                }
            }
        }
        Spacer(Modifier.height(RujiuSpacing.lg))
    }
}

private fun formatCount(value: Int): String = "%,d".format(Locale.CHINA, value)

private fun formatTimestamp(epochMs: Long): String =
    if (epochMs <= 0L) {
        "刚刚"
    } else {
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(Date(epochMs))
    }

private fun formatRange(
    from: Long?,
    to: Long?,
): String {
    if (from == null || to == null || from <= 0L) return "-"
    val formatter = SimpleDateFormat("yyyy.MM.dd", Locale.CHINA)
    return "${formatter.format(Date(from))} – ${formatter.format(Date(to))}"
}
