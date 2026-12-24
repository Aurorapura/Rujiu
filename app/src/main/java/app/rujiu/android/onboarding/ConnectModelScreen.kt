@file:Suppress("ktlint:standard:function-naming")

package app.rujiu.android.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.rujiu.android.design.components.NoticeTone
import app.rujiu.android.design.components.RujiuButton
import app.rujiu.android.design.components.RujiuButtonStyle
import app.rujiu.android.design.components.RujiuCard
import app.rujiu.android.design.components.RujiuHeader
import app.rujiu.android.design.components.RujiuNotice
import app.rujiu.android.design.components.RujiuSegmentedControl
import app.rujiu.android.design.components.RujiuTextField
import app.rujiu.android.design.theme.LocalRujiuColors
import app.rujiu.android.design.theme.RujiuType
import app.rujiu.android.design.tokens.RujiuRadii
import app.rujiu.android.design.tokens.RujiuSpacing
import app.rujiu.android.gateway.ContextWindowBudget

/**
 * Connection form shared by first run and "我的 → 模型连接". First run exposes only the key
 * input plus collapsible advanced settings and a pinned bottom action bar.
 */
@Composable
fun ConnectModelScreen(
    viewModel: ConnectModelViewModel,
    onContinue: () -> Unit,
    modifier: Modifier = Modifier,
    onSkip: (() -> Unit)? = null,
    onBack: (() -> Unit)? = null,
    heading: String = "连接你的模型",
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val colors = LocalRujiuColors.current
    var advancedExpanded by rememberSaveable { mutableStateOf(false) }
    var keyVisible by rememberSaveable { mutableStateOf(false) }
    val budgets = ContextWindowBudget.entries
    val selectedBudgetIndex = budgets.indexOf(state.contextBudget).coerceAtLeast(0)

    val saveAction = {
        viewModel.saveAndContinue(
            onSaved = onContinue,
            allowSkipHint = onSkip != null,
        )
    }

    Column(
        modifier = modifier.fillMaxSize().background(colors.surface).statusBarsPadding(),
    ) {
        RujiuHeader(
            title = heading,
            onBack = onBack,
            modifier = Modifier.padding(horizontal = RujiuSpacing.screenGutter),
        )
        Column(
            modifier =
                Modifier
                    .weight(1f, fill = true)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = RujiuSpacing.screenGutter)
                    .padding(top = RujiuSpacing.sm, bottom = RujiuSpacing.lg),
        ) {
            Text(
                text =
                    if (onSkip != null) {
                        "要让你想念的人「开口说话」，需要一个会思考的模型。聊天内容只会发给你填写的这家模型服务商。"
                    } else {
                        "填入服务商给你的密钥就能连接。密钥只加密存在这台手机里，随时可以更换或移除。"
                    },
                style = RujiuType.subhead,
                color = colors.labelSecondary,
            )

            Spacer(Modifier.height(RujiuSpacing.xl))
            RujiuCard {
                Text(text = "API 密钥（API Key）", style = RujiuType.headline, color = colors.label)
                Spacer(Modifier.height(RujiuSpacing.sm))
                ApiKeyField(
                    value = state.apiKeyInput,
                    onValueChange = viewModel::onApiKeyChange,
                    visible = keyVisible,
                    onToggleVisible = { keyVisible = !keyVisible },
                    enabled = !state.busy,
                    hasSavedKey = state.hasSavedKey,
                    onDone = saveAction,
                )
                Spacer(Modifier.height(RujiuSpacing.sm))
                Text(
                    text =
                        if (state.hasSavedKey) {
                            "已有一把密钥安全保存在这台手机里。不填新密钥就继续用原来的；粘贴新密钥则会替换。"
                        } else {
                            "密钥只加密存在这台手机里，不会写进聊天记录，也不会上传给别人。"
                        },
                    style = RujiuType.footnote,
                    color = colors.labelSecondary,
                )
            }

            Spacer(Modifier.height(RujiuSpacing.md))
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = RujiuSpacing.tapTarget)
                        .clip(RoundedCornerShape(RujiuRadii.small))
                        .clickable { advancedExpanded = !advancedExpanded }
                        .padding(vertical = RujiuSpacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(text = "服务地址与高级设置", style = RujiuType.subheadStrong, color = colors.label)
                    Text(
                        text = if (advancedExpanded) "收起后不影响已保存的内容" else "默认已填好，一般不用改",
                        style = RujiuType.caption,
                        color = colors.labelTertiary,
                    )
                }
                Icon(
                    imageVector = if (advancedExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = if (advancedExpanded) "收起高级设置" else "展开高级设置",
                    tint = colors.labelSecondary,
                    modifier = Modifier.size(22.dp),
                )
            }

            if (advancedExpanded) {
                Spacer(Modifier.height(RujiuSpacing.sm))
                RujiuCard {
                    RujiuTextField(
                        value = state.baseUrl,
                        onValueChange = viewModel::onBaseUrlChange,
                        label = "服务地址",
                        placeholder = "https://api.deepseek.com",
                        enabled = !state.busy,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                        supportingText = "Base URL · 默认已填好 DeepSeek 地址，通常不用改，结尾的 /v1 会自动处理。",
                    )
                    Spacer(Modifier.height(RujiuSpacing.lg))
                    RujiuTextField(
                        value = state.model,
                        onValueChange = viewModel::onModelChange,
                        label = "用哪个模型",
                        placeholder = "deepseek-chat",
                        enabled = !state.busy,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Next),
                        supportingText = "模型名 · 默认 deepseek-chat 适合日常聊天。换了服务商就把对方给的模型名粘贴到这里。",
                    )
                    Spacer(Modifier.height(RujiuSpacing.lg))
                    Text(
                        text = "记住的聊天长度（上下文窗口）",
                        style = RujiuType.footnote,
                        color = colors.labelSecondary,
                        modifier = Modifier.padding(start = RujiuSpacing.xs, bottom = RujiuSpacing.sm),
                    )
                    RujiuSegmentedControl(
                        options = budgets.map { it.optionLabel },
                        selectedIndex = selectedBudgetIndex,
                        onSelect = { viewModel.selectBudget(budgets[it]) },
                    )
                    Spacer(Modifier.height(RujiuSpacing.xs))
                    Text(
                        text = state.contextBudget.hint,
                        style = RujiuType.caption,
                        color = colors.labelSecondary,
                    )
                    Spacer(Modifier.height(RujiuSpacing.md))
                    Text(
                        text = "效果档位：最像",
                        style = RujiuType.footnote,
                        color = colors.labelTertiary,
                    )
                }
            }
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = colors.surface,
            tonalElevation = 0.dp,
        ) {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .imePadding()
                        .padding(horizontal = RujiuSpacing.screenGutter, vertical = RujiuSpacing.sm),
            ) {
                if (state.actionError != null) {
                    RujiuNotice(text = state.actionError.orEmpty(), tone = NoticeTone.Warning)
                    Spacer(Modifier.height(RujiuSpacing.sm))
                }
                state.testResult?.let { result ->
                    RujiuNotice(
                        text =
                            if (result.ok) {
                                result.message
                            } else {
                                result.message + (result.suggestion?.let { "\n$it" } ?: "")
                            },
                        tone = if (result.ok) NoticeTone.Success else NoticeTone.Warning,
                    )
                    Spacer(Modifier.height(RujiuSpacing.sm))
                }

                RujiuButton(
                    text = if (onSkip == null) "保存" else "连接并保存",
                    onClick = saveAction,
                    modifier = Modifier.fillMaxWidth(),
                    style = RujiuButtonStyle.Primary,
                    enabled = !state.busy,
                    loading = state.busyAction == ConnectBusyAction.SAVE,
                    loadingLabel = if (onSkip == null) "正在保存…" else "正在连接并保存…",
                )
                Spacer(Modifier.height(RujiuSpacing.xs))
                RujiuButton(
                    text = "先测试一下，暂不保存",
                    onClick = viewModel::testConnection,
                    modifier = Modifier.fillMaxWidth(),
                    style = RujiuButtonStyle.Text,
                    enabled = !state.busy,
                    loading = state.busyAction == ConnectBusyAction.TEST,
                    loadingLabel = "正在测试连接…",
                )
                if (onSkip != null) {
                    RujiuButton(
                        text = "暂时跳过",
                        onClick = onSkip,
                        modifier = Modifier.fillMaxWidth(),
                        style = RujiuButtonStyle.Text,
                        enabled = !state.busy,
                    )
                    Text(
                        text = "跳过不影响导入和看聊天；之后想生成回复时，到「我的 → 模型连接」填上密钥就行。",
                        style = RujiuType.caption,
                        color = colors.labelSecondary,
                        modifier = Modifier.padding(bottom = RujiuSpacing.xs),
                    )
                }
            }
        }
    }
}

@Composable
private fun ApiKeyField(
    value: String,
    onValueChange: (String) -> Unit,
    visible: Boolean,
    onToggleVisible: () -> Unit,
    enabled: Boolean,
    hasSavedKey: Boolean,
    onDone: () -> Unit,
) {
    val colors = LocalRujiuColors.current
    val clipboard = LocalClipboardManager.current
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(RujiuRadii.input)
    val borderColor =
        when {
            focused -> colors.accent
            else -> colors.outline
        }
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        enabled = enabled,
        textStyle = RujiuType.body.copy(color = colors.label),
        singleLine = true,
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        cursorBrush = SolidColor(colors.accent),
        modifier =
            Modifier
                .fillMaxWidth()
                .onFocusChanged { focused = it.isFocused }
                .semantics { contentDescription = "API 密钥输入框" },
        decorationBox = { innerTextField ->
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .clip(shape)
                        .background(if (enabled) colors.fill else colors.fill.copy(alpha = 0.5f))
                        .border(1.dp, borderColor, shape)
                        .padding(start = RujiuSpacing.lg, end = RujiuSpacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f)) {
                    if (value.isEmpty()) {
                        Text(
                            text = if (hasSavedKey) "已保存密钥，粘贴可替换" else "粘贴密钥（sk- 开头的一串字符）",
                            style = RujiuType.body,
                            color = colors.labelTertiary,
                        )
                    }
                    innerTextField()
                }
                Row(
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier =
                            Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(RujiuRadii.small))
                                .clickable(enabled = enabled) {
                                    clipboard.getText()?.text?.let { pasted -> onValueChange(pasted) }
                                },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ContentPaste,
                            contentDescription = "粘贴密钥",
                            tint = colors.labelSecondary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Spacer(Modifier.width(2.dp))
                    Box(
                        modifier =
                            Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(RujiuRadii.small))
                                .clickable(onClick = onToggleVisible),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = if (visible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                            contentDescription = if (visible) "隐藏密钥" else "显示密钥",
                            tint = colors.labelSecondary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        },
    )
}
