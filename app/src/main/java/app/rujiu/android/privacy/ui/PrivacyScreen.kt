@file:OptIn(ExperimentalMaterial3Api::class)
@file:Suppress("ktlint:standard:function-naming")

package app.rujiu.android.privacy.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.rujiu.android.AppContainer
import app.rujiu.android.design.components.NoticeTone
import app.rujiu.android.design.components.RujiuBottomSheet
import app.rujiu.android.design.components.RujiuButton
import app.rujiu.android.design.components.RujiuButtonStyle
import app.rujiu.android.design.components.RujiuCard
import app.rujiu.android.design.components.RujiuConfirmDialog
import app.rujiu.android.design.components.RujiuDivider
import app.rujiu.android.design.components.RujiuHeader
import app.rujiu.android.design.components.RujiuListRow
import app.rujiu.android.design.components.RujiuNotice
import app.rujiu.android.design.components.RujiuSectionHeader
import app.rujiu.android.design.components.RujiuTextField
import app.rujiu.android.design.theme.LocalRujiuColors
import app.rujiu.android.design.theme.RujiuType
import app.rujiu.android.design.tokens.RujiuRadii
import app.rujiu.android.design.tokens.RujiuSpacing

private const val CONFIRM_WIPE_TEXT = "确认清除"

@Composable
fun PrivacyRoute(
    container: AppContainer,
    onBack: () -> Unit,
    onOpenManageChats: (() -> Unit)? = null,
    onOpenManagePeople: (() -> Unit)? = null,
) {
    val vm: PrivacyViewModel =
        viewModel(
            key = "privacy_settings",
            factory =
                viewModelFactory {
                    initializer { PrivacyViewModel(container) }
                },
        )
    val state by vm.state.collectAsStateWithLifecycle()
    PrivacyScreen(
        state = state,
        onBack = onBack,
        onClearApiKey = vm::clearApiKey,
        onClearAll = vm::clearAll,
        onDismissError = vm::dismissError,
        onOpenManageChats = onOpenManageChats,
        onOpenManagePeople = onOpenManagePeople,
    )
}

@Composable
fun PrivacyScreen(
    state: PrivacyUiState,
    onBack: () -> Unit,
    onClearApiKey: () -> Unit,
    onClearAll: () -> Unit,
    onDismissError: () -> Unit = {},
    onOpenManageChats: (() -> Unit)? = null,
    onOpenManagePeople: (() -> Unit)? = null,
) {
    val colors = LocalRujiuColors.current
    var confirmClearKey by remember { mutableStateOf(false) }
    var confirmClearAll by remember { mutableStateOf(false) }
    var wipeConfirmInput by rememberSaveable { mutableStateOf("") }
    var detailsExpanded by rememberSaveable { mutableStateOf(false) }

    BackHandler(enabled = state.working || state.wipeFailed) {
        if (state.wipeFailed && !state.working) onDismissError()
    }

    Box(modifier = Modifier.fillMaxSize().background(colors.surface)) {
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = RujiuSpacing.screenGutter)
                    .padding(bottom = RujiuSpacing.xl),
        ) {
            RujiuHeader(
                title = "数据与隐私",
                onBack = { if (!state.working) onBack() },
            )
            Text(
                text = "数据先留在这台设备，只有你指定的模型服务会收到生成所需的内容。",
                style = RujiuType.subhead,
                color = colors.labelSecondary,
                modifier = Modifier.padding(top = RujiuSpacing.xs),
            )

            state.notice?.let { notice ->
                Spacer(Modifier.height(RujiuSpacing.sm))
                RujiuNotice(text = notice, tone = NoticeTone.Success)
            }
            state.error?.let { error ->
                if (!state.wipeFailed) {
                    Spacer(Modifier.height(RujiuSpacing.sm))
                    RujiuNotice(text = error, tone = NoticeTone.Warning)
                    if (state.busyConflict) {
                        Spacer(Modifier.height(RujiuSpacing.xs))
                        Text(
                            text = "稍等片刻再回来查看即可，不用重复点击。",
                            style = RujiuType.footnote,
                            color = colors.labelSecondary,
                        )
                    }
                }
            }
            if (state.cleared) {
                Spacer(Modifier.height(RujiuSpacing.sm))
                RujiuNotice(text = "已清除所有数据，正在回到首次使用画面。", tone = NoticeTone.Success)
            }

            RujiuSectionHeader("说明")
            RujiuCard(contentPadding = RujiuSpacing.xs) {
                RujiuListRow(
                    title = "数据存放在哪里、会发给谁？",
                    subtitle = if (detailsExpanded) "点这里收起说明" else "密钥加密、云备份与联网范围说明",
                    onClick = { detailsExpanded = !detailsExpanded },
                    showChevron = false,
                    trailing = {
                        Text(
                            text = if (detailsExpanded) "收起" else "展开",
                            style = RujiuType.subhead,
                            color = colors.accent,
                        )
                    },
                )
            }
            if (detailsExpanded) {
                Spacer(Modifier.height(RujiuSpacing.md))
            }

            if (detailsExpanded) {
                RujiuSectionHeader("数据在哪里")
                RujiuCard {
                    Text(
                        text = "对话、人物、记忆、摘要、用量和导入的文件都保存在只有如旧能读取的私密空间里，数据库也做了加密保护。",
                        style = RujiuType.subhead,
                        color = colors.label,
                    )
                    Spacer(Modifier.height(RujiuSpacing.sm))
                    Text(
                        text = "API 密钥由手机系统自带的安全区加密保管，不会写进日志或导出文件。",
                        style = RujiuType.subhead,
                        color = colors.labelSecondary,
                    )
                    Spacer(Modifier.height(RujiuSpacing.sm))
                    Text(
                        text = "手机系统的自动云备份已关闭；如旧没有自己的服务器，也不带广告、统计或崩溃上报这类第三方追踪工具。",
                        style = RujiuType.subhead,
                        color = colors.labelSecondary,
                    )
                }

                RujiuSectionHeader("联网范围")
                RujiuCard {
                    Text(
                        text = "只有你在「模型连接」中填写的服务地址会被访问。为了生成回复，聊天内容、人物信息和回忆可能会发送给该模型服务处理。",
                        style = RujiuType.subhead,
                        color = colors.label,
                    )
                    Spacer(Modifier.height(RujiuSpacing.sm))
                    Text(
                        text = "导入文件只在本地读取；里面的链接不会被自动打开。除了你选的模型服务，如旧不会把聊天内容上传到任何地方。",
                        style = RujiuType.subhead,
                        color = colors.labelSecondary,
                    )
                }
            }

            if (onOpenManageChats != null || onOpenManagePeople != null) {
                RujiuSectionHeader("按内容清理")
                RujiuCard(contentPadding = RujiuSpacing.xs) {
                    if (onOpenManageChats != null) {
                        RujiuListRow(
                            title = "管理聊天会话",
                            subtitle = "去「消息」页找到某个会话，单独删除或清空消息",
                            onClick = { if (!state.working) onOpenManageChats() },
                            enabled = !state.working,
                            showChevron = true,
                        )
                    }
                    if (onOpenManageChats != null && onOpenManagePeople != null) {
                        RujiuDivider()
                    }
                    if (onOpenManagePeople != null) {
                        RujiuListRow(
                            title = "管理人物与记忆",
                            subtitle = "去「人物」页进入人物详情，管理或删除该人物的数据",
                            onClick = { if (!state.working) onOpenManagePeople() },
                            enabled = !state.working,
                            showChevron = true,
                        )
                    }
                }
            }

            RujiuSectionHeader("清除")
            RujiuCard(contentPadding = RujiuSpacing.xs) {
                RujiuListRow(
                    title = "移除密钥（API Key）",
                    subtitle = if (state.hasApiKey) "只移除密钥，其他数据保留；下次调用模型前需要重新填写。" else "当前还没有保存密钥",
                    onClick = { confirmClearKey = true },
                    enabled = state.hasApiKey && !state.working,
                    destructive = true,
                    showChevron = false,
                )
                RujiuDivider()
                RujiuListRow(
                    title = "清除所有数据",
                    subtitle = "删除聊天、人物、记忆、密钥和设置，回到刚安装好的状态。",
                    onClick = {
                        wipeConfirmInput = ""
                        confirmClearAll = true
                    },
                    enabled = !state.working && !state.cleared,
                    destructive = true,
                    showChevron = true,
                )
            }
            Spacer(Modifier.height(RujiuSpacing.sm))
            Text(
                text = "删除后无法恢复。需要再次使用时，请重新导入记录并连接模型。",
                style = RujiuType.footnote,
                color = colors.labelSecondary,
            )
        }

        if (state.working || state.wipeFailed) {
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .background(colors.surface.copy(alpha = 0.97f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {},
                        ).padding(RujiuSpacing.xxl),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .background(
                                colors.surfaceElevated,
                                RoundedCornerShape(RujiuRadii.card),
                            ).padding(RujiuSpacing.xl),
                ) {
                    if (state.working) {
                        CircularProgressIndicator(color = colors.accent, modifier = Modifier.size(36.dp))
                        Spacer(Modifier.height(RujiuSpacing.lg))
                        Text(text = "正在清理这台设备上的数据…", style = RujiuType.headline, color = colors.label)
                        Spacer(Modifier.height(RujiuSpacing.sm))
                        Text(
                            text = "请不要关闭应用，清完后会自动回到首次使用画面。",
                            style = RujiuType.subhead,
                            color = colors.labelSecondary,
                        )
                    } else {
                        Text(
                            text = "还有一部分没清干净",
                            style = RujiuType.title.copy(fontWeight = FontWeight.Bold),
                            color = colors.label,
                        )
                        Spacer(Modifier.height(RujiuSpacing.md))
                        Text(
                            text = state.error ?: "部分数据没能删除。",
                            style = RujiuType.subhead,
                            color = colors.labelSecondary,
                        )
                        Spacer(Modifier.height(RujiuSpacing.xl))
                        RujiuButton(
                            text = "重试清理剩余数据",
                            onClick = onClearAll,
                            style = RujiuButtonStyle.Destructive,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(RujiuSpacing.sm))
                        RujiuButton(
                            text = "返回",
                            onClick = onDismissError,
                            style = RujiuButtonStyle.Text,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }

    if (confirmClearKey) {
        RujiuConfirmDialog(
            title = "移除这台设备上的密钥？",
            message = "移除后，如旧暂时不能替你生成回复，但聊天记录和人物都会原样保留。下次填入密钥就能继续使用。",
            confirmLabel = "移除密钥",
            destructive = false,
            onConfirm = {
                confirmClearKey = false
                onClearApiKey()
            },
            onDismiss = { confirmClearKey = false },
        )
    }

    if (confirmClearAll) {
        RujiuBottomSheet(
            onDismissRequest = {
                if (!state.working) confirmClearAll = false
            },
            title = "确定要清空如旧吗？",
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = RujiuSpacing.lg),
                verticalArrangement = Arrangement.spacedBy(RujiuSpacing.md),
            ) {
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .background(colors.destructiveSoft, RoundedCornerShape(RujiuRadii.small))
                            .padding(RujiuSpacing.md),
                ) {
                    Text(text = "会被删除", style = RujiuType.subheadStrong, color = colors.destructive)
                    Spacer(Modifier.height(RujiuSpacing.xs))
                    Text(
                        text = "聊天与导入记录、人物与记忆、模型密钥、个人设置，以及首次使用提示状态。",
                        style = RujiuType.footnote,
                        color = colors.label,
                    )
                }
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .background(colors.fill, RoundedCornerShape(RujiuRadii.small))
                            .padding(RujiuSpacing.md),
                ) {
                    Text(text = "不会改变", style = RujiuType.subheadStrong, color = colors.label)
                    Spacer(Modifier.height(RujiuSpacing.xs))
                    Text(
                        text = "手机相册里的照片、电脑或其他设备上的导出文件。",
                        style = RujiuType.footnote,
                        color = colors.labelSecondary,
                    )
                }
                RujiuTextField(
                    value = wipeConfirmInput,
                    onValueChange = { wipeConfirmInput = it },
                    label = "确认操作",
                    placeholder = "请输入「确认清除」",
                    supportingText = "输入「确认清除」4 个字后才能继续",
                    isError = wipeConfirmInput.isNotEmpty() && wipeConfirmInput.trim() != CONFIRM_WIPE_TEXT,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(RujiuSpacing.md),
                ) {
                    RujiuButton(
                        text = "取消",
                        onClick = { confirmClearAll = false },
                        style = RujiuButtonStyle.Text,
                        modifier = Modifier.weight(1f),
                    )
                    RujiuButton(
                        text = "清空",
                        onClick = {
                            confirmClearAll = false
                            onClearAll()
                        },
                        style = RujiuButtonStyle.Destructive,
                        enabled = wipeConfirmInput.trim() == CONFIRM_WIPE_TEXT && !state.working,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}
