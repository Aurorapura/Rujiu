@file:Suppress("ktlint:standard:function-naming")

package app.rujiu.android.persona.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import app.rujiu.android.core.model.MemoryItem
import app.rujiu.android.core.model.MemoryScope
import app.rujiu.android.core.model.Persona
import app.rujiu.android.design.components.NoticeTone
import app.rujiu.android.design.components.RujiuButton
import app.rujiu.android.design.components.RujiuButtonStyle
import app.rujiu.android.design.components.RujiuCard
import app.rujiu.android.design.components.RujiuConfirmDialog
import app.rujiu.android.design.components.RujiuDivider
import app.rujiu.android.design.components.RujiuEmptyState
import app.rujiu.android.design.components.RujiuErrorState
import app.rujiu.android.design.components.RujiuHeader
import app.rujiu.android.design.components.RujiuIconButton
import app.rujiu.android.design.components.RujiuListRow
import app.rujiu.android.design.components.RujiuLoadingState
import app.rujiu.android.design.components.RujiuNotice
import app.rujiu.android.design.components.RujiuSectionHeader
import app.rujiu.android.design.components.RujiuSwitch
import app.rujiu.android.design.components.RujiuTextField
import app.rujiu.android.design.theme.LocalReducedMotion
import app.rujiu.android.design.theme.LocalRujiuColors
import app.rujiu.android.design.theme.RujiuType
import app.rujiu.android.design.tokens.RujiuSpacing
import app.rujiu.android.persona.PersonaListDraftField
import app.rujiu.android.persona.PersonaProfile
import app.rujiu.android.persona.memoryCategoryLabel
import app.rujiu.android.persona.memoryScopeLabel
import app.rujiu.android.persona.personaHomeSummary
import app.rujiu.android.persona.personaListSummary
import app.rujiu.android.persona.storySubtitleFor
import app.rujiu.android.persona.styleSubtitleFor
import app.rujiu.android.persona.unsupportedModalityLabel
import java.io.File

/** Internal sub-page navigation for one person. Lives entirely inside the persona package. */
enum class PersonaSubPage {
    HOME,
    STORY,
    STYLE,
    MEMORIES,
    SETTINGS,
    PROFILE_EDIT,
    PROMPT_EDIT,
}

// ---------------------------------------------------------------------------
// List screen
// ---------------------------------------------------------------------------

@Composable
fun PersonaListScreen(
    state: PersonaListUiState,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier,
    onRetry: () -> Unit = {},
    onImportRecords: (() -> Unit)? = null,
) {
    val colors = LocalRujiuColors.current
    var menuOpen by remember { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxSize().background(colors.surface).statusBarsPadding()) {
        RujiuHeader(
            title = "人物",
            trailing = {
                if (onImportRecords != null) {
                    Box {
                        RujiuIconButton(
                            icon = Icons.Filled.Add,
                            contentDescription = "添加人物或导入聊天记录",
                            onClick = { menuOpen = true },
                            tint = colors.label,
                        )
                        DropdownMenu(
                            expanded = menuOpen,
                            onDismissRequest = { menuOpen = false },
                            containerColor = colors.surfaceElevated,
                        ) {
                            DropdownMenuItem(
                                text = { Text("导入聊天记录", style = RujiuType.body) },
                                onClick = {
                                    menuOpen = false
                                    onImportRecords.invoke()
                                },
                            )
                        }
                    }
                }
            },
        )

        when (state) {
            PersonaListUiState.Loading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    RujiuLoadingState(message = "正在读取人物列表…")
                }
            }

            is PersonaListUiState.Error -> {
                Box(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(RujiuSpacing.lg),
                    contentAlignment = Alignment.Center,
                ) {
                    RujiuErrorState(
                        message = state.message,
                        onRetry = onRetry,
                        retryLabel = "重试",
                    )
                }
            }

            is PersonaListUiState.Ready -> {
                if (state.entries.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                        contentAlignment = Alignment.Center,
                    ) {
                        RujiuEmptyState(
                            title = "还没有请回来的人",
                            message = "导入聊天记录，把 TA 请回来。我们会从聊天里整理 TA 的性格、说话方式和你们的故事。",
                            actionLabel = if (onImportRecords != null) "导入聊天记录" else null,
                            onAction = onImportRecords,
                            icon = Icons.Filled.Add,
                        )
                    }
                } else {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize().widthIn(max = 640.dp),
                            contentPadding = PaddingValues(bottom = RujiuSpacing.xxl),
                        ) {
                            items(items = state.entries, key = { it.persona.id }) { entry ->
                                PersonaCard(
                                    entry = entry,
                                    onClick = { onOpen(entry.persona.id) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PersonaCard(
    entry: PersonaListEntry,
    onClick: () -> Unit,
) {
    val persona: Persona = entry.persona
    val summary = personaListSummary(entry.profile)
    val subtitle =
        listOfNotNull(
            persona.relation.trim().takeIf { it.isNotEmpty() },
            summary?.trim()?.takeIf { it.isNotEmpty() },
        ).distinct().joinToString(" · ")
    RujiuListRow(
        title = persona.name,
        subtitle = subtitle.ifBlank { "点进来整理 TA 的性格和故事" },
        onClick = onClick,
        showChevron = true,
        modifier = Modifier.padding(horizontal = RujiuSpacing.sm, vertical = 2.dp),
        leading = {
            PersonaAvatarBadge(
                name = persona.name,
                avatarUri = persona.avatarUri,
                size = 56.dp,
            )
        },
    )
}

@Composable
private fun PersonaAvatarBadge(
    name: String,
    avatarUri: String?,
    size: Dp,
) {
    val monogram: @Composable () -> Unit = { MonogramBadge(name = name, size = size) }
    if (avatarUri.isNullOrBlank()) {
        monogram()
        return
    }
    val context = LocalContext.current
    val bitmap =
        remember(avatarUri) {
            runCatching {
                fun open() =
                    when {
                        avatarUri.startsWith("content://") || avatarUri.startsWith("file://") -> {
                            context.contentResolver.openInputStream(avatarUri.toUri())
                        }

                        else -> {
                            File(avatarUri).takeIf { it.exists() }?.inputStream()
                        }
                    }
                val bounds =
                    android.graphics.BitmapFactory
                        .Options()
                        .apply { inJustDecodeBounds = true }
                open()?.use { android.graphics.BitmapFactory.decodeStream(it, null, bounds) }
                val sample =
                    maxOf(
                        1,
                        maxOf(bounds.outWidth, bounds.outHeight) / 256,
                    )
                val opts =
                    android.graphics.BitmapFactory
                        .Options()
                        .apply { inSampleSize = sample }
                open()?.use { android.graphics.BitmapFactory.decodeStream(it, null, opts) }
            }.getOrNull()
        }
    if (bitmap == null) {
        monogram()
    } else {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(size).clip(CircleShape).background(LocalRujiuColors.current.accentSoft),
        )
    }
}

@Composable
private fun MonogramBadge(
    name: String,
    size: Dp,
) {
    val colors = LocalRujiuColors.current
    Box(
        modifier = Modifier.size(size).background(colors.accentSoft, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = name.trim().firstOrNull()?.toString() ?: "TA",
            style = RujiuType.title.copy(color = colors.accent, fontSize = (size.value * 0.4f).sp),
            maxLines = 1,
        )
    }
}

// ---------------------------------------------------------------------------
// Detail + sub-pages
// ---------------------------------------------------------------------------

@Composable
fun PersonaDetailScreen(
    modifier: Modifier = Modifier,
    state: PersonaDetailUiState,
    onBack: () -> Unit,
    onStartChat: () -> Unit,
    onNameChange: (String) -> Unit,
    onRelationChange: (String) -> Unit,
    onProfileChange: ((PersonaProfile) -> PersonaProfile) -> Unit = {},
    onListDraftChange: (PersonaListDraftField, String) -> Unit = { _, _ -> },
    onPromptChange: (String) -> Unit,
    onSaveDossier: () -> Unit = {},
    onSavePrompt: () -> Unit,
    onDiscardDossier: () -> Unit = {},
    onDiscardPrompt: () -> Unit = {},
    onRebuildPromptDraft: () -> Unit = {},
    onRevertPromptToSaved: () -> Unit = {},
    onGenerate: () -> Unit,
    onCancelGenerate: () -> Unit = {},
    onRequestRegenerate: () -> Unit,
    onDismissRegenerateConfirm: () -> Unit,
    onConfirmRegenerate: () -> Unit,
    onRequestDelete: () -> Unit,
    onDismissDelete: () -> Unit,
    onConfirmDelete: () -> Unit,
    onClearNotice: () -> Unit = {},
    onClearActionError: () -> Unit = {},
    onRetryLoad: () -> Unit = {},
    onToggleMemory: (MemoryItem, Boolean) -> Unit = { _, _ -> },
    onRequestDeleteMemory: (MemoryItem) -> Unit = {},
    onDismissDeleteMemory: () -> Unit = {},
    onConfirmDeleteMemory: () -> Unit = {},
    onNewMemoryTextChange: (String) -> Unit = {},
    onRequestAddMemory: () -> Unit = {},
    onDismissAddMemory: () -> Unit = {},
    onConfirmAddMemory: () -> Unit = {},
    onExitDetail: (() -> Unit)? = null,
) {
    val colors = LocalRujiuColors.current
    var subPage by rememberSaveable { mutableStateOf(PersonaSubPage.HOME) }
    var discardTarget by remember { mutableStateOf<PersonaSubPage?>(null) }
    val exitHandler: () -> Unit = onExitDetail ?: onBack

    LaunchedEffect(subPage) {
        onClearNotice()
    }

    val requestBack: () -> Unit = {
        val dirtyHere =
            when (subPage) {
                PersonaSubPage.PROFILE_EDIT -> state.dossierDirty
                PersonaSubPage.PROMPT_EDIT -> state.promptDirty
                PersonaSubPage.HOME -> state.dirty
                else -> false
            }
        if (dirtyHere) {
            discardTarget = subPage
        } else {
            when (subPage) {
                PersonaSubPage.HOME -> {
                    exitHandler()
                }

                PersonaSubPage.PROFILE_EDIT -> {
                    onDiscardDossier()
                    subPage = PersonaSubPage.SETTINGS
                }

                PersonaSubPage.PROMPT_EDIT -> {
                    onDiscardPrompt()
                    subPage = PersonaSubPage.SETTINGS
                }

                else -> {
                    subPage = PersonaSubPage.HOME
                }
            }
        }
    }

    if (subPage != PersonaSubPage.HOME || state.dirty) {
        BackHandler(onBack = requestBack)
    }

    discardTarget?.let { target ->
        RujiuConfirmDialog(
            title = "放弃未保存的修改？",
            message =
                when (target) {
                    PersonaSubPage.PROMPT_EDIT -> "你改过的说话规则还没保存。要放弃这些修改并返回吗？"
                    else -> "你在这一页改过的内容还没保存。要放弃这些修改并返回吗？"
                },
            confirmLabel = "放弃修改",
            dismissLabel = "继续编辑",
            destructive = true,
            onConfirm = {
                discardTarget = null
                when (target) {
                    PersonaSubPage.PROMPT_EDIT -> {
                        onDiscardPrompt()
                        subPage = PersonaSubPage.SETTINGS
                    }

                    PersonaSubPage.PROFILE_EDIT -> {
                        onDiscardDossier()
                        subPage = PersonaSubPage.SETTINGS
                    }

                    else -> {
                        onDiscardDossier()
                        onDiscardPrompt()
                        if (target != PersonaSubPage.HOME) {
                            subPage = PersonaSubPage.HOME
                        } else {
                            exitHandler()
                        }
                    }
                }
            },
            onDismiss = { discardTarget = null },
        )
    }

    if (state.showRegenerateConfirm) {
        RujiuConfirmDialog(
            title = "重新整理 TA 的档案？",
            message = "会根据已有的聊天记录重新分析 TA 的性格、说话方式和你们的故事。现有的档案内容会被新整理的结果替换（没保存的说话规则草稿会保留）。确定要重新整理吗？",
            confirmLabel = "重新整理",
            dismissLabel = "先不用",
            onConfirm = onConfirmRegenerate,
            onDismiss = onDismissRegenerateConfirm,
        )
    }

    if (state.showDeleteConfirm) {
        RujiuConfirmDialog(
            title = "删除这个人物？",
            message = "会删除「${state.name.ifBlank { "TA" }}」的档案、说话规则，以及只属于 TA 的聊天记录、导入资料和记忆。这个操作无法撤销。",
            confirmLabel = "确认删除",
            dismissLabel = "取消",
            destructive = true,
            onConfirm = onConfirmDelete,
            onDismiss = onDismissDelete,
        )
    }

    val noticeSlot: @Composable ColumnScope.() -> Unit = {
        state.actionError?.let { err ->
            if (subPage != PersonaSubPage.PROFILE_EDIT && subPage != PersonaSubPage.PROMPT_EDIT) {
                Spacer(Modifier.height(RujiuSpacing.xs))
                RujiuNotice(text = err.message, tone = NoticeTone.Danger)
                Spacer(Modifier.height(RujiuSpacing.xs))
                when (err) {
                    is PersonaActionError.DossierSaveFailed -> {
                        RujiuButton(text = "重试保存", onClick = onSaveDossier, style = RujiuButtonStyle.Tinted)
                    }

                    is PersonaActionError.PromptSaveFailed -> {
                        RujiuButton(text = "重试保存", onClick = onSavePrompt, style = RujiuButtonStyle.Tinted)
                    }

                    else -> {}
                }
            }
        }
        state.generationError?.let { msg ->
            Spacer(Modifier.height(RujiuSpacing.xs))
            RujiuNotice(text = msg, tone = NoticeTone.Danger)
            Spacer(Modifier.height(RujiuSpacing.xs))
            RujiuButton(
                text = if (state.hasSavedDossier) "重新生成档案" else "再试一次",
                onClick = { if (state.hasSavedDossier) onRequestRegenerate() else onGenerate() },
                style = RujiuButtonStyle.Tinted,
            )
            if (state.hasSavedDossier) {
                Spacer(Modifier.height(RujiuSpacing.xs))
                Text(
                    text = "点「重新生成档案」会先跟你确认，确认后才会替换当前档案。",
                    style = RujiuType.footnote.copy(color = colors.labelSecondary),
                )
            }
        }
        if (!state.notice.isNullOrBlank() && subPage != PersonaSubPage.PROMPT_EDIT && subPage != PersonaSubPage.PROFILE_EDIT) {
            Spacer(Modifier.height(RujiuSpacing.xs))
            RujiuNotice(text = state.notice, tone = NoticeTone.Success)
        }
    }

    val reducedMotion = LocalReducedMotion.current
    // Sub-pages (home -> detail -> edit) slide in the direction of travel, like a native push.
    // Reduced-motion users get an instant swap with no movement.
    AnimatedContent(
        targetState = subPage,
        modifier = Modifier.fillMaxSize(),
        transitionSpec = {
            if (reducedMotion) {
                fadeIn(tween(durationMillis = 0)) togetherWith fadeOut(tween(durationMillis = 0))
            } else {
                val towardDeeper = targetState.ordinal >= initialState.ordinal
                val enterSlide = if (towardDeeper) 1 else -1
                (
                    fadeIn(tween(durationMillis = 200, delayMillis = 40)) +
                        slideInHorizontally(tween(durationMillis = 280)) { full -> enterSlide * full / 8 }
                ) togetherWith
                    (
                        fadeOut(tween(durationMillis = 140)) +
                            slideOutHorizontally(tween(durationMillis = 220)) { full -> -enterSlide * full / 12 }
                    )
            }
        },
        label = "persona_sub_page",
    ) { page ->
        when (page) {
            PersonaSubPage.HOME -> {
                PersonaHomePage(
                    state = state,
                    modifier = modifier,
                    onBack = requestBack,
                    onStartChat = onStartChat,
                    onNavigate = { page -> subPage = page },
                    onRequestRegenerate = onRequestRegenerate,
                    noticeSlot = noticeSlot,
                )
            }

            PersonaSubPage.STORY -> {
                SubPageScaffold(
                    title = "你们的故事",
                    onBack = requestBack,
                    modifier = modifier,
                    noticeSlot = noticeSlot,
                ) {
                    StoryContent(state.profile)
                }
            }

            PersonaSubPage.STYLE -> {
                SubPageScaffold(
                    title = "说话风格与原话",
                    onBack = requestBack,
                    modifier = modifier,
                    noticeSlot = noticeSlot,
                ) {
                    StyleContent(state.profile)
                }
            }

            PersonaSubPage.MEMORIES -> {
                MemoriesSubPage(
                    state = state,
                    modifier = modifier,
                    onBack = requestBack,
                    onToggleMemory = onToggleMemory,
                    onRequestDeleteMemory = onRequestDeleteMemory,
                    onDismissDeleteMemory = onDismissDeleteMemory,
                    onConfirmDeleteMemory = onConfirmDeleteMemory,
                    onNewMemoryTextChange = onNewMemoryTextChange,
                    onRequestAddMemory = onRequestAddMemory,
                    onDismissAddMemory = onDismissAddMemory,
                    onConfirmAddMemory = onConfirmAddMemory,
                )
            }

            PersonaSubPage.SETTINGS -> {
                SubPageScaffold(
                    title = "更多设置",
                    onBack = requestBack,
                    modifier = modifier,
                    noticeSlot = noticeSlot,
                ) {
                    Column(modifier = Modifier.padding(horizontal = RujiuSpacing.lg)) {
                        if (state.busy) {
                            Spacer(Modifier.height(RujiuSpacing.md))
                            RujiuNotice(text = "正在整理：${state.stage.ifBlank { "分析聊天中" }}…", tone = NoticeTone.Neutral)
                            Spacer(Modifier.height(RujiuSpacing.sm))
                            RujiuButton(
                                text = "取消这次整理",
                                onClick = onCancelGenerate,
                                style = RujiuButtonStyle.Text,
                            )
                        }
                    }
                    RujiuSectionHeader(text = "档案与规则", modifier = Modifier.padding(horizontal = RujiuSpacing.lg))
                    RujiuCard(
                        contentPadding = 0.dp,
                        modifier = Modifier.padding(horizontal = RujiuSpacing.lg),
                    ) {
                        RujiuListRow(
                            title = "基本资料",
                            subtitle = "名字、关系、性格和经历背景",
                            leading = { ListLeadingIcon(Icons.Filled.Edit) },
                            onClick = { subPage = PersonaSubPage.PROFILE_EDIT },
                            showChevron = true,
                        )
                        RujiuDivider()
                        RujiuListRow(
                            title = "说话规则",
                            subtitle = if (state.promptCustomized) "自定义版本 · 手动改过，不随档案自动覆盖" else "告诉模型该怎么像 TA 一样说话",
                            onClick = { subPage = PersonaSubPage.PROMPT_EDIT },
                            showChevron = true,
                        )
                    }

                    RujiuSectionHeader(text = "整理与数据", modifier = Modifier.padding(horizontal = RujiuSpacing.lg))
                    RujiuCard(
                        contentPadding = 0.dp,
                        modifier = Modifier.padding(horizontal = RujiuSpacing.lg),
                    ) {
                        RujiuListRow(
                            title = "重新整理 TA 的档案",
                            subtitle = "根据聊天记录重新分析并刷新 TA 的性格与故事",
                            leading = { ListLeadingIcon(Icons.Filled.Refresh) },
                            onClick = onRequestRegenerate,
                            enabled = !state.busy,
                            showChevron = false,
                        )
                    }

                    RujiuSectionHeader(text = "危险操作", modifier = Modifier.padding(horizontal = RujiuSpacing.lg))
                    RujiuCard(
                        contentPadding = 0.dp,
                        border = BorderStroke(1.dp, colors.destructive.copy(alpha = 0.35f)),
                        modifier = Modifier.padding(horizontal = RujiuSpacing.lg),
                    ) {
                        RujiuListRow(
                            title = "删除这个人物",
                            subtitle = "档案、聊天和只属于 TA 的记忆都会删掉",
                            leading = { ListLeadingIcon(Icons.Filled.Delete, tint = colors.destructive) },
                            onClick = onRequestDelete,
                            destructive = true,
                            enabled = !state.deleting,
                            showChevron = false,
                        )
                    }
                    Spacer(Modifier.height(RujiuSpacing.xxl))
                }
            }

            PersonaSubPage.PROFILE_EDIT -> {
                ProfileEditSubPage(
                    state = state,
                    modifier = modifier,
                    onBack = requestBack,
                    onNameChange = onNameChange,
                    onRelationChange = onRelationChange,
                    onProfileChange = onProfileChange,
                    onListDraftChange = onListDraftChange,
                    onSaveDossier = onSaveDossier,
                )
            }

            PersonaSubPage.PROMPT_EDIT -> {
                PromptEditSubPage(
                    state = state,
                    modifier = modifier,
                    onBack = requestBack,
                    onPromptChange = onPromptChange,
                    onSavePrompt = onSavePrompt,
                    onRebuildPromptDraft = onRebuildPromptDraft,
                    onRevertPromptToSaved = onRevertPromptToSaved,
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Home (reading view)
// ---------------------------------------------------------------------------

@Composable
private fun PersonaHomePage(
    state: PersonaDetailUiState,
    modifier: Modifier = Modifier,
    onBack: () -> Unit,
    onStartChat: () -> Unit,
    onNavigate: (PersonaSubPage) -> Unit,
    onRequestRegenerate: () -> Unit,
    noticeSlot: @Composable ColumnScope.() -> Unit,
) {
    val colors = LocalRujiuColors.current
    Column(modifier = modifier.fillMaxSize().background(colors.surface).statusBarsPadding()) {
        RujiuHeader(
            title = "TA 的档案",
            onBack = onBack,
            trailing = {
                RujiuIconButton(
                    icon = Icons.Filled.Edit,
                    contentDescription = "编辑基本资料",
                    onClick = { onNavigate(PersonaSubPage.PROFILE_EDIT) },
                    tint = colors.label,
                )
            },
        )
        when {
            state.loading -> {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    RujiuLoadingState(message = "正在翻开 TA 的档案…")
                }
            }

            state.missing -> {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    RujiuEmptyState(
                        title = "这个人已经不在了",
                        message = "档案可能被删掉了，返回人物列表看看吧。",
                        actionLabel = "返回人物列表",
                        onAction = onBack,
                    )
                }
            }

            else -> {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize().widthIn(max = 640.dp),
                        contentPadding = PaddingValues(bottom = RujiuSpacing.lg),
                    ) {
                        item {
                            Column(modifier = Modifier.padding(horizontal = RujiuSpacing.lg)) {
                                Column(content = noticeSlot)
                                if (state.busy) {
                                    Spacer(Modifier.height(RujiuSpacing.md))
                                    RujiuNotice(
                                        text = "正在整理：${state.stage.ifBlank { "分析聊天中" }}。整理完会自动保存新档案。",
                                        tone = NoticeTone.Neutral,
                                    )
                                }

                                Spacer(Modifier.height(RujiuSpacing.sm))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    PersonaAvatarBadge(
                                        name = state.name.ifBlank { "TA" },
                                        avatarUri = state.avatarUri,
                                        size = 72.dp,
                                    )
                                    Spacer(Modifier.width(RujiuSpacing.lg))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = state.name.ifBlank { "还没起名字" },
                                            style = RujiuType.largeTitle.copy(color = colors.label),
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (state.relation.isNotBlank()) {
                                            Spacer(Modifier.height(RujiuSpacing.xs))
                                            Text(
                                                text = state.relation.trim(),
                                                style = RujiuType.subhead.copy(color = colors.labelSecondary),
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }

                                Spacer(Modifier.height(RujiuSpacing.lg))
                                ExpandableSummary(profile = state.profile)

                                Spacer(Modifier.height(RujiuSpacing.xl))
                                RujiuButton(
                                    text = "开始聊天",
                                    onClick = onStartChat,
                                    modifier = Modifier.fillMaxWidth(),
                                    enabled = state.name.isNotBlank() && !state.busy,
                                )
                                if (state.promptCustomized) {
                                    Spacer(Modifier.height(RujiuSpacing.xs))
                                    Text(
                                        text = "正在用你手写的说话规则聊天",
                                        style = RujiuType.caption.copy(color = colors.labelTertiary),
                                    )
                                }
                            }
                        }

                        item {
                            Spacer(Modifier.height(RujiuSpacing.lg))
                            RujiuCard(
                                contentPadding = 0.dp,
                                modifier = Modifier.padding(horizontal = RujiuSpacing.lg),
                            ) {
                                RujiuListRow(
                                    title = "你们的故事",
                                    subtitle = storySubtitleFor(state.profile),
                                    onClick = { onNavigate(PersonaSubPage.STORY) },
                                    showChevron = true,
                                )
                                RujiuDivider()
                                RujiuListRow(
                                    title = "说话风格与原话",
                                    subtitle = styleSubtitleFor(state.profile),
                                    onClick = { onNavigate(PersonaSubPage.STYLE) },
                                    showChevron = true,
                                )
                                RujiuDivider()
                                RujiuListRow(
                                    title = "TA 的记忆（${state.memories.size} 条）",
                                    subtitle = if (state.memoryAvailable) "查看、添加或开关 TA 记住的事" else "TA 记住的重要事情",
                                    onClick = { onNavigate(PersonaSubPage.MEMORIES) },
                                    showChevron = true,
                                )
                                RujiuDivider()
                                RujiuListRow(
                                    title = "更多设置",
                                    subtitle = "基本资料、说话规则、重新整理或删除",
                                    onClick = { onNavigate(PersonaSubPage.SETTINGS) },
                                    showChevron = true,
                                )
                            }
                        }

                        item {
                            if (!state.hasSavedDossier && !state.busy) {
                                Spacer(Modifier.height(RujiuSpacing.xl))
                                RujiuCard(modifier = Modifier.padding(horizontal = RujiuSpacing.lg)) {
                                    Text(
                                        text = "这份档案还比较空",
                                        style = RujiuType.headline.copy(color = colors.label),
                                    )
                                    Spacer(Modifier.height(RujiuSpacing.xs))
                                    Text(
                                        text = "根据聊天记录整理一下，可以让 TA 说话更像本人。",
                                        style = RujiuType.footnote.copy(color = colors.labelSecondary),
                                    )
                                    Spacer(Modifier.height(RujiuSpacing.md))
                                    RujiuButton(
                                        text = "根据聊天记录整理 TA",
                                        onClick = onRequestRegenerate,
                                        style = RujiuButtonStyle.Tinted,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExpandableSummary(profile: PersonaProfile) {
    val colors = LocalRujiuColors.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    val text = personaHomeSummary(profile)
    if (text.isBlank()) {
        Text(
            text = "还没整理出 TA 的性格摘要。可以在「更多设置」里补充资料，或根据聊天记录整理 TA。",
            style = RujiuType.body.copy(color = colors.labelSecondary),
        )
        return
    }
    Text(
        text = text,
        style = RujiuType.body.copy(color = colors.label),
        maxLines = if (expanded) Int.MAX_VALUE else 4,
        overflow = if (expanded) TextOverflow.Clip else TextOverflow.Ellipsis,
    )
    if (text.length > 80 || text.count { it == '\n' } >= 3) {
        Spacer(Modifier.height(RujiuSpacing.xs))
        Text(
            text = if (expanded) "收起" else "展开全文",
            style = RujiuType.footnote.copy(color = colors.accent),
            modifier = Modifier.clickable { expanded = !expanded },
        )
    }
}

// ---------------------------------------------------------------------------
// Shared sub-page chrome with pinned bottom bar
// ---------------------------------------------------------------------------

@Composable
private fun SubPageScaffold(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    imePadding: Boolean = false,
    bottomBar: (@Composable ColumnScope.() -> Unit)? = null,
    noticeSlot: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = LocalRujiuColors.current
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(colors.surface)
                .statusBarsPadding()
                .then(if (imePadding) Modifier.imePadding() else Modifier),
    ) {
        RujiuHeader(title = title, onBack = onBack)
        if (noticeSlot != null) {
            Box(modifier = Modifier.widthIn(max = 640.dp)) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = RujiuSpacing.lg),
                    content = noticeSlot,
                )
            }
        }
        Box(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .widthIn(max = 640.dp)
                        .verticalScroll(rememberScrollState()),
                content = content,
            )
        }
        if (bottomBar != null) {
            Surface(
                color = colors.surface,
                shadowElevation = 8.dp,
            ) {
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                    Column(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .widthIn(max = 640.dp)
                                .navigationBarsPadding()
                                .padding(horizontal = RujiuSpacing.lg, vertical = RujiuSpacing.sm),
                        content = bottomBar,
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Story & style read-only pages
// ---------------------------------------------------------------------------

@Composable
private fun StoryContent(profile: PersonaProfile) {
    val colors = LocalRujiuColors.current
    val sections =
        listOf(
            "TA 的身份与背景" to profile.identity.trim(),
            "你们的关系由来" to profile.relationship.trim(),
            "一起经历过的事" to profile.sharedExperiences.trim(),
            "只有你们懂的梗与默契" to profile.insideJokes.trim(),
        ).filter { it.second.isNotEmpty() }

    Column(modifier = Modifier.padding(horizontal = RujiuSpacing.lg)) {
        if (sections.isEmpty()) {
            Spacer(Modifier.height(RujiuSpacing.xl))
            RujiuEmptyState(
                title = "还没有写下你们的故事",
                message = "在「更多设置 → 基本资料」里补充你们的经历，或根据聊天记录整理 TA。",
            )
        } else {
            sections.forEach { (heading, body) ->
                RujiuSectionHeader(text = heading)
                RujiuCard {
                    Text(text = body, style = RujiuType.body.copy(color = colors.label))
                }
            }
        }
        Spacer(Modifier.height(RujiuSpacing.xxl))
    }
}

@Composable
private fun StyleContent(profile: PersonaProfile) {
    val colors = LocalRujiuColors.current
    Column(modifier = Modifier.padding(horizontal = RujiuSpacing.lg)) {
        RujiuSectionHeader(text = "说话特点")
        val traits =
            buildList {
                if (profile.speakingStyle.isNotBlank()) add(profile.speakingStyle.trim())
                if (profile.replyHabits.isNotBlank()) add("回复习惯：" + profile.replyHabits.trim())
                if (profile.insideJokes.isNotBlank()) add("你们之间常开的玩笑：" + profile.insideJokes.trim())
            }
        if (traits.isEmpty()) {
            Text(
                text = "暂时还没总结出说话特点。",
                style = RujiuType.body.copy(color = colors.labelSecondary),
                modifier = Modifier.padding(vertical = RujiuSpacing.md),
            )
        } else {
            RujiuCard {
                traits.forEachIndexed { index, line ->
                    if (index > 0) Spacer(Modifier.height(RujiuSpacing.sm))
                    Text(text = line, style = RujiuType.body.copy(color = colors.label))
                }
            }
        }

        RujiuSectionHeader(text = "TA 的原话")
        if (profile.typicalQuotes.none { it.isNotBlank() }) {
            RujiuEmptyState(
                title = "还没有收录原话",
                message = "从聊天里整理 TA 后，这里会展示 TA 常说的原话。",
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(RujiuSpacing.sm)) {
                profile.typicalQuotes.filter { it.isNotBlank() }.forEach { quote ->
                    RujiuCard {
                        Row(verticalAlignment = Alignment.Top) {
                            Box(
                                modifier =
                                    Modifier
                                        .padding(top = 3.dp)
                                        .width(3.dp)
                                        .height(18.dp)
                                        .background(colors.accent),
                            )
                            Spacer(Modifier.width(RujiuSpacing.sm))
                            Text(
                                text = "“${quote.trim()}”",
                                style = RujiuType.body.copy(color = colors.label),
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(RujiuSpacing.xxl))
    }
}

// ---------------------------------------------------------------------------
// Memories sub-page
// ---------------------------------------------------------------------------

@Composable
private fun MemoriesSubPage(
    state: PersonaDetailUiState,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onToggleMemory: (MemoryItem, Boolean) -> Unit,
    onRequestDeleteMemory: (MemoryItem) -> Unit,
    onDismissDeleteMemory: () -> Unit,
    onConfirmDeleteMemory: () -> Unit,
    onNewMemoryTextChange: (String) -> Unit,
    onRequestAddMemory: () -> Unit,
    onDismissAddMemory: () -> Unit,
    onConfirmAddMemory: () -> Unit,
) {
    val colors = LocalRujiuColors.current
    SubPageScaffold(
        title = "TA 的记忆",
        onBack = onBack,
        modifier = modifier,
        bottomBar = {
            if (state.memoryAvailable) {
                RujiuButton(
                    text = "手动添加一条记忆",
                    onClick = onRequestAddMemory,
                    leading = {
                        Icon(
                            imageVector = Icons.Filled.Add,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = colors.onAccent,
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
    ) {
        Column(modifier = Modifier.padding(horizontal = RujiuSpacing.lg)) {
            if (!state.memoryAvailable) {
                RujiuNotice(
                    text = "暂时读不到记忆列表。可以在「更多设置 → 基本资料」里查看 TA 的背景与共同经历。",
                    tone = NoticeTone.Neutral,
                )
            } else {
                if (!state.memoryError.isNullOrBlank()) {
                    Spacer(Modifier.height(RujiuSpacing.xs))
                    RujiuNotice(text = state.memoryError, tone = NoticeTone.Danger)
                }
                Spacer(Modifier.height(RujiuSpacing.md))
                Text(
                    text = "共 ${state.memories.size} 条记忆。关掉开关后，聊天时不会再把这条记忆告诉模型，但记录会保留。",
                    style = RujiuType.footnote.copy(color = colors.labelSecondary),
                )
                Spacer(Modifier.height(RujiuSpacing.md))
                if (state.memoriesLoading && state.memories.isEmpty()) {
                    RujiuLoadingState(message = "正在读取记忆…")
                } else if (state.memories.isEmpty()) {
                    RujiuEmptyState(
                        title = "还没有 TA 专属的记忆",
                        message = "聊天中确认下来的重要事情，或你手动添加的事，会出现在这里。",
                    )
                } else {
                    RujiuCard(contentPadding = 0.dp) {
                        state.memories.forEachIndexed { index, item ->
                            if (index > 0) HorizontalDivider(color = colors.separator)
                            MemoryRow(
                                item = item,
                                onToggle = { enabled -> onToggleMemory(item, enabled) },
                                onDelete = { onRequestDeleteMemory(item) },
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(RujiuSpacing.xl))
        }
    }

    if (state.memoryPendingDelete != null) {
        val item = state.memoryPendingDelete
        RujiuConfirmDialog(
            title = "删掉这条记忆？",
            message = "「${item.text.take(80)}」将从 TA 的记忆里删掉，之后聊天不会再记得这件事。",
            confirmLabel = "删除",
            dismissLabel = "取消",
            destructive = true,
            onConfirm = onConfirmDeleteMemory,
            onDismiss = onDismissDeleteMemory,
        )
    }

    if (state.showAddMemory) {
        AlertDialog(
            onDismissRequest = onDismissAddMemory,
            containerColor = colors.surfaceElevated,
            title = { Text(text = "添加一条记忆", style = RujiuType.headline.copy(color = colors.label)) },
            text = {
                RujiuTextField(
                    value = state.newMemoryText,
                    onValueChange = onNewMemoryTextChange,
                    placeholder = "比如：TA 怕打雷，下雨天喜欢安静待着",
                    singleLine = false,
                    minHeight = 96.dp,
                    isError = state.memoryError != null,
                    supportingText = if (state.memoryError != null) state.memoryError else null,
                )
            },
            confirmButton = {
                RujiuButton(
                    text = if (state.addingMemory) "保存中…" else "保存",
                    onClick = onConfirmAddMemory,
                    style = RujiuButtonStyle.Primary,
                    enabled = !state.addingMemory,
                )
            },
            dismissButton = {
                RujiuButton(
                    text = "取消",
                    onClick = onDismissAddMemory,
                    style = RujiuButtonStyle.Text,
                    enabled = !state.addingMemory,
                )
            },
        )
    }
}

@Composable
private fun MemoryRow(
    item: MemoryItem,
    onToggle: (Boolean) -> Unit,
    onDelete: () -> Unit,
) {
    val colors = LocalRujiuColors.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = RujiuSpacing.md, vertical = RujiuSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = RujiuSpacing.md)) {
            Text(
                text = item.text,
                style = RujiuType.body.copy(color = if (item.enabled) colors.label else colors.labelSecondary),
            )
            Spacer(Modifier.height(RujiuSpacing.xs))
            val metaText =
                listOfNotNull(
                    memoryCategoryLabel(item.category),
                    if (item.scope == MemoryScope.PERSONA) null else memoryScopeLabel(item.scope),
                ).joinToString(" · ")
            if (metaText.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(text = metaText, style = RujiuType.caption.copy(color = colors.labelTertiary))
                }
            }
        }
        RujiuSwitch(
            checked = item.enabled,
            onCheckedChange = onToggle,
            contentDescription = "启用这条记忆",
        )
        RujiuIconButton(
            icon = Icons.Filled.Delete,
            contentDescription = "删除这条记忆",
            onClick = onDelete,
            tint = colors.destructive,
        )
    }
}

// ---------------------------------------------------------------------------
// Basic info / profile edit (grouped, pinned save)
// ---------------------------------------------------------------------------

@Composable
private fun ProfileEditSubPage(
    state: PersonaDetailUiState,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onNameChange: (String) -> Unit,
    onRelationChange: (String) -> Unit,
    onProfileChange: ((PersonaProfile) -> PersonaProfile) -> Unit,
    onListDraftChange: (PersonaListDraftField, String) -> Unit,
    onSaveDossier: () -> Unit,
) {
    val colors = LocalRujiuColors.current
    SubPageScaffold(
        title = "基本资料",
        onBack = onBack,
        modifier = modifier,
        imePadding = true,
        bottomBar = {
            RujiuButton(
                text = "保存基本资料",
                onClick = onSaveDossier,
                enabled = state.dossierDirty && !state.savingDossier,
                loading = state.savingDossier,
                loadingLabel = "保存中…",
                modifier = Modifier.fillMaxWidth(),
            )
        },
    ) {
        Column(modifier = Modifier.padding(horizontal = RujiuSpacing.lg)) {
            val err = state.actionError
            if (err is PersonaActionError.DossierSaveFailed) {
                Spacer(Modifier.height(RujiuSpacing.sm))
                RujiuNotice(text = err.message, tone = NoticeTone.Danger)
                Spacer(Modifier.height(RujiuSpacing.xs))
                RujiuButton(
                    text = "重试保存",
                    onClick = onSaveDossier,
                    style = RujiuButtonStyle.Tinted,
                    enabled = state.dossierDirty && !state.savingDossier,
                )
            }
            if (!state.notice.isNullOrBlank()) {
                Spacer(Modifier.height(RujiuSpacing.sm))
                RujiuNotice(text = state.notice, tone = NoticeTone.Success)
            }

            RujiuSectionHeader(text = "称呼与关系")
            RujiuCard {
                RujiuTextField(
                    value = state.name,
                    onValueChange = onNameChange,
                    label = "名字或称呼",
                    placeholder = "比如：阿哲",
                    isError = state.nameError != null,
                    supportingText = state.nameError,
                )
                Spacer(Modifier.height(RujiuSpacing.md))
                RujiuTextField(
                    value = state.relation,
                    onValueChange = onRelationChange,
                    label = "关系标签",
                    placeholder = "比如：高中同学、朋友、家人",
                )
                Spacer(Modifier.height(RujiuSpacing.md))
                DraftLinesField(
                    label = "其他称呼（一行一个）",
                    value = state.listDrafts.aliases,
                    onChange = { onListDraftChange(PersonaListDraftField.Aliases, it) },
                )
            }

            RujiuSectionHeader(text = "性格与说话")
            RujiuCard {
                ProfileTextField("性格特点", state.profile.personality, multiline = true) { v ->
                    onProfileChange { it.copy(personality = v) }
                }
                Spacer(Modifier.height(RujiuSpacing.md))
                ProfileTextField("说话方式", state.profile.speakingStyle, multiline = true) { v ->
                    onProfileChange { it.copy(speakingStyle = v) }
                }
                Spacer(Modifier.height(RujiuSpacing.md))
                ProfileTextField("回复习惯", state.profile.replyHabits, multiline = true) { v ->
                    onProfileChange { it.copy(replyHabits = v) }
                }
                Spacer(Modifier.height(RujiuSpacing.md))
                DraftLinesField(
                    label = "常说的话 / 典型原话（一行一条，输入换行不会被吞）",
                    value = state.listDrafts.typicalQuotes,
                    onChange = { onListDraftChange(PersonaListDraftField.TypicalQuotes, it) },
                )
            }

            RujiuSectionHeader(text = "背景与你们的故事")
            RujiuCard {
                ProfileTextField("TA 的身份与背景", state.profile.identity, multiline = true) { v ->
                    onProfileChange { it.copy(identity = v) }
                }
                Spacer(Modifier.height(RujiuSpacing.md))
                ProfileTextField("你们的关系由来", state.profile.relationship, multiline = true) { v ->
                    onProfileChange { it.copy(relationship = v) }
                }
                Spacer(Modifier.height(RujiuSpacing.md))
                ProfileTextField("一起经历过的事、共同回忆", state.profile.sharedExperiences, multiline = true) { v ->
                    onProfileChange { it.copy(sharedExperiences = v) }
                }
                Spacer(Modifier.height(RujiuSpacing.md))
                ProfileTextField("只有你们懂的梗与默契", state.profile.insideJokes, multiline = true) { v ->
                    onProfileChange { it.copy(insideJokes = v) }
                }
            }

            RujiuSectionHeader(text = "喜好与雷点")
            RujiuCard {
                ProfileTextField("TA 喜欢的东西", state.profile.likes, multiline = true) { v ->
                    onProfileChange { it.copy(likes = v) }
                }
                Spacer(Modifier.height(RujiuSpacing.md))
                ProfileTextField("TA 不喜欢的东西", state.profile.dislikes, multiline = true) { v ->
                    onProfileChange { it.copy(dislikes = v) }
                }
                Spacer(Modifier.height(RujiuSpacing.md))
                ProfileTextField("TA 在意的事与边界", state.profile.values, multiline = true) { v ->
                    onProfileChange { it.copy(values = v) }
                }
                Spacer(Modifier.height(RujiuSpacing.md))
                ProfileTextField("雷点与不想聊的话题", state.profile.tabooTopics, multiline = true) { v ->
                    onProfileChange { it.copy(tabooTopics = v) }
                }
                Spacer(Modifier.height(RujiuSpacing.md))
                ProfileTextField("情绪反应特点", state.profile.emotions, multiline = true) { v ->
                    onProfileChange { it.copy(emotions = v) }
                }
            }

            RujiuSectionHeader(text = "整理备注")
            RujiuCard {
                Text(
                    text = "下面这些内容来自聊天记录分析，不确定的部分可以留空。",
                    style = RujiuType.footnote.copy(color = colors.labelSecondary),
                )
                Spacer(Modifier.height(RujiuSpacing.md))
                DraftLinesField(
                    label = "直接观察到的特点",
                    value = state.listDrafts.observed,
                    onChange = { onListDraftChange(PersonaListDraftField.Observed, it) },
                )
                Spacer(Modifier.height(RujiuSpacing.md))
                DraftLinesField(
                    label = "推测出的特点",
                    value = state.listDrafts.inferred,
                    onChange = { onListDraftChange(PersonaListDraftField.Inferred, it) },
                )
                Spacer(Modifier.height(RujiuSpacing.md))
                DraftLinesField(
                    label = "还不确定、待补充的地方",
                    value = state.listDrafts.unknowns,
                    onChange = { onListDraftChange(PersonaListDraftField.Unknowns, it) },
                )
                val unsupportedLabels = state.profile.unsupportedModalities.mapNotNull { unsupportedModalityLabel(it) }
                if (unsupportedLabels.isNotEmpty()) {
                    Spacer(Modifier.height(RujiuSpacing.md))
                    Text(
                        text = "素材说明：" + unsupportedLabels.distinct().joinToString("；"),
                        style = RujiuType.footnote.copy(color = colors.labelSecondary),
                    )
                }
            }
            Spacer(Modifier.height(RujiuSpacing.xl))
        }
    }
}

@Composable
private fun ProfileTextField(
    label: String,
    value: String,
    multiline: Boolean = false,
    onChange: (String) -> Unit,
) {
    RujiuTextField(
        value = value,
        onValueChange = onChange,
        label = label,
        singleLine = !multiline,
        minHeight = if (multiline) 88.dp else 52.dp,
    )
}

/**
 * Binds directly to the ViewModel's raw string draft — never trims, splits, or reformats
 * while the user is typing, so Enter and trailing spaces work normally. Parsing happens on save.
 */
@Composable
private fun DraftLinesField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
) {
    RujiuTextField(
        value = value,
        onValueChange = onChange,
        label = label,
        singleLine = false,
        minHeight = 96.dp,
    )
}

// ---------------------------------------------------------------------------
// Prompt (speaking rules) edit
// ---------------------------------------------------------------------------

@Composable
private fun PromptEditSubPage(
    state: PersonaDetailUiState,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onPromptChange: (String) -> Unit,
    onSavePrompt: () -> Unit,
    onRebuildPromptDraft: () -> Unit,
    onRevertPromptToSaved: () -> Unit,
) {
    val colors = LocalRujiuColors.current
    var confirmRebuild by remember { mutableStateOf(false) }
    var confirmDefault by remember { mutableStateOf(false) }

    SubPageScaffold(
        title = "说话规则",
        onBack = onBack,
        modifier = modifier,
        imePadding = true,
        bottomBar = {
            RujiuButton(
                text = "保存提示词",
                onClick = onSavePrompt,
                enabled = state.promptDirty && !state.savingPrompt,
                loading = state.savingPrompt,
                loadingLabel = "保存中…",
                modifier = Modifier.fillMaxWidth(),
            )
        },
    ) {
        Column(modifier = Modifier.padding(horizontal = RujiuSpacing.lg)) {
            Text(
                text = "告诉模型该怎么像 TA 一样说话。这一段内容会在每次聊天时作为说明发给模型。",
                style = RujiuType.body.copy(color = colors.labelSecondary),
            )
            Spacer(Modifier.height(RujiuSpacing.sm))
            if (state.promptCustomized) {
                Text(
                    text = "当前是手动调整过的版本：修改基本资料不会覆盖这里的内容。",
                    style = RujiuType.footnote.copy(color = colors.accent),
                )
            } else {
                Text(
                    text = "当前跟随档案自动整理：修改基本资料后，这里会同步更新。",
                    style = RujiuType.footnote.copy(color = colors.labelSecondary),
                )
            }

            val promptErr = state.actionError
            if (promptErr is PersonaActionError.PromptSaveFailed) {
                Spacer(Modifier.height(RujiuSpacing.sm))
                RujiuNotice(text = promptErr.message, tone = NoticeTone.Danger)
                Spacer(Modifier.height(RujiuSpacing.xs))
                RujiuButton(
                    text = "重试保存",
                    onClick = onSavePrompt,
                    style = RujiuButtonStyle.Tinted,
                    enabled = state.promptDirty && !state.savingPrompt,
                )
            }
            if (!state.notice.isNullOrBlank()) {
                Spacer(Modifier.height(RujiuSpacing.sm))
                RujiuNotice(text = state.notice, tone = NoticeTone.Success)
            }

            Spacer(Modifier.height(RujiuSpacing.md))
            // Cap outer box at 140..280dp; inner field scrolls instead of stretching the whole page.
            RujiuTextField(
                value = state.prompt,
                onValueChange = onPromptChange,
                modifier = Modifier.heightIn(min = 140.dp, max = 280.dp),
                placeholder = "在这里写下 TA 该怎么说话、有哪些禁忌……",
                singleLine = false,
                isError = state.promptError != null,
                supportingText = null,
                minHeight = 140.dp,
            )
            state.promptError?.let { errMsg ->
                Spacer(Modifier.height(RujiuSpacing.xs))
                Text(text = errMsg, style = RujiuType.footnote.copy(color = colors.destructive))
            }

            Spacer(Modifier.height(RujiuSpacing.md))
            RujiuButton(
                text = "按最新档案重新整理提示词",
                onClick = { confirmRebuild = true },
                style = RujiuButtonStyle.Tinted,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(RujiuSpacing.sm))
            Row(horizontalArrangement = Arrangement.spacedBy(RujiuSpacing.sm)) {
                RujiuButton(
                    text = "恢复默认",
                    onClick = { confirmDefault = true },
                    style = RujiuButtonStyle.Text,
                    modifier = Modifier.weight(1f),
                )
                if (state.promptDirty) {
                    RujiuButton(
                        text = "还原到上次保存",
                        onClick = onRevertPromptToSaved,
                        style = RujiuButtonStyle.Text,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            Spacer(Modifier.height(RujiuSpacing.xxl))
        }
    }

    if (confirmRebuild) {
        RujiuConfirmDialog(
            title = "按最新档案重新整理提示词？",
            message = "会用当前档案里的性格、说话方式和原话，重新整理一份默认规则放进输入框，替换你现在框里的内容。替换后还没保存，不满意可以点「还原到上次保存」。",
            confirmLabel = "替换到输入框",
            dismissLabel = "取消",
            destructive = state.promptCustomized || state.promptDirty,
            onConfirm = {
                confirmRebuild = false
                onRebuildPromptDraft()
            },
            onDismiss = { confirmRebuild = false },
        )
    }

    if (confirmDefault) {
        RujiuConfirmDialog(
            title = "恢复默认说话规则？",
            message = "会把输入框里的内容替换成根据当前档案生成的默认版本。替换后还没保存，不满意可以点「还原到上次保存」。",
            confirmLabel = "恢复默认",
            dismissLabel = "取消",
            onConfirm = {
                confirmDefault = false
                onRebuildPromptDraft()
            },
            onDismiss = { confirmDefault = false },
        )
    }
}

@Composable
private fun ListLeadingIcon(
    icon: ImageVector,
    tint: androidx.compose.ui.graphics.Color? = null,
) {
    val color = tint ?: LocalRujiuColors.current.labelSecondary
    Icon(
        imageVector = icon,
        contentDescription = null,
        tint = color,
        modifier = Modifier.size(22.dp),
    )
}
