@file:Suppress("ktlint:standard:function-naming")

package app.rujiu.android.shell

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.rujiu.android.AppContainer
import app.rujiu.android.chat.ui.ChatListRoute
import app.rujiu.android.chat.ui.ChatRoute
import app.rujiu.android.core.model.ChatKind
import app.rujiu.android.design.components.RujiuBottomBar
import app.rujiu.android.design.components.RujiuCard
import app.rujiu.android.design.components.RujiuDivider
import app.rujiu.android.design.components.RujiuHeader
import app.rujiu.android.design.components.RujiuListRow
import app.rujiu.android.design.components.RujiuTab
import app.rujiu.android.design.theme.LocalReducedMotion
import app.rujiu.android.design.theme.LocalRujiuColors
import app.rujiu.android.design.tokens.RujiuSpacing
import app.rujiu.android.group.ui.GroupChatRoute
import app.rujiu.android.group.ui.GroupCreateRoute
import app.rujiu.android.group.ui.GroupSettingsRoute
import app.rujiu.android.ingest.ui.ImportFlowRoute
import app.rujiu.android.onboarding.ConnectModelRoute
import app.rujiu.android.persona.ui.PersonaDetailRoute
import app.rujiu.android.persona.ui.PersonasRoute
import app.rujiu.android.privacy.ui.PrivacyRoute
import app.rujiu.android.proactive.ui.ProactiveSettingsRoute
import kotlinx.coroutines.launch

private const val ROUTE_MAIN = "main"
private const val ROUTE_CONNECT = "connect_model_settings"
private const val ROUTE_USAGE = "usage"
private const val ROUTE_PRIVACY = "privacy"
private const val ROUTE_ABOUT = "about"
private const val ROUTE_IMPORT = "import"
private const val ROUTE_PERSONA = "persona"
private const val ROUTE_CHAT = "chat"
private const val ROUTE_GROUP_CREATE = "group_create"
private const val ROUTE_GROUP_CHAT = "group_chat"
private const val ROUTE_GROUP_SETTINGS = "group_settings"
private const val ROUTE_PROACTIVE = "proactive"

// Deliberately excludes the selected tab: tab switches animate only the content area so the
// bottom bar stays put, while a route change crossfades the whole screen. Keeping the tab in
// this key made the outer Crossfade replay the tab bar on every tab switch (two layers moving).
private data class ShellDestination(
    val route: String,
    val chatId: String = "",
    val personaId: String = "",
)

@Composable
fun MainShell(
    container: AppContainer,
    modifier: Modifier = Modifier,
) {
    // Lightweight back stack so secondary pages return to their real source:
    // chat -> model connection -> original chat (draft preserved), persona tab -> import -> persona tab.
    val backStack = remember { mutableStateListOf(ROUTE_MAIN) }
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var selectedChatId by rememberSaveable { mutableStateOf("") }
    var selectedPersonaId by rememberSaveable { mutableStateOf("") }
    val pendingChatId by container.pendingChatId.collectAsStateWithLifecycle()
    val reducedMotion = LocalReducedMotion.current
    val scope = rememberCoroutineScope()

    fun push(route: String) {
        if (backStack.lastOrNull() != route) backStack.add(route)
    }

    // Single back handler shared by system back gestures and every page's top-bar back button.
    fun handleBack() {
        if (backStack.size > 1) {
            backStack.removeAt(backStack.lastIndex)
        } else {
            selectedTab = 0
        }
    }

    LaunchedEffect(pendingChatId) {
        val target = pendingChatId ?: return@LaunchedEffect
        val chat = container.chatRepository.getChat(target)
        selectedTab = 0
        selectedChatId = target
        backStack.clear()
        backStack.add(ROUTE_MAIN)
        push(if (chat?.kind == ChatKind.GROUP) ROUTE_GROUP_CHAT else ROUTE_CHAT)
        container.pendingChatId.value = null
    }

    val currentRoute = backStack.lastOrNull() ?: ROUTE_MAIN
    val destination =
        ShellDestination(
            route = currentRoute,
            chatId = selectedChatId,
            personaId = selectedPersonaId,
        )
    BackHandler(enabled = currentRoute != ROUTE_MAIN || selectedTab != 0) { handleBack() }

    Crossfade(
        targetState = destination,
        animationSpec = if (reducedMotion) snap() else tween(durationMillis = 220),
        modifier = modifier.fillMaxSize(),
        label = "shell_route",
    ) { target ->
        when (target.route) {
            ROUTE_MAIN -> {
                MainScaffold(
                    selectedTab = selectedTab,
                    onSelectTab = { tab -> selectedTab = tab },
                    container = container,
                    onOpenChat = { chatId ->
                        scope.launch {
                            val chat = container.chatRepository.getChat(chatId)
                            selectedTab = 0
                            selectedChatId = chatId
                            push(if (chat?.kind == ChatKind.GROUP) ROUTE_GROUP_CHAT else ROUTE_CHAT)
                        }
                    },
                    onImport = { push(ROUTE_IMPORT) },
                    onCreateGroup = { push(ROUTE_GROUP_CREATE) },
                    onOpenPersona = { personaId ->
                        selectedPersonaId = personaId
                        push(ROUTE_PERSONA)
                    },
                    onOpenConnect = { push(ROUTE_CONNECT) },
                    onOpenUsage = { push(ROUTE_USAGE) },
                    onOpenProactive = { push(ROUTE_PROACTIVE) },
                    onOpenPrivacy = { push(ROUTE_PRIVACY) },
                    onOpenAbout = { push(ROUTE_ABOUT) },
                )
            }

            ROUTE_CONNECT -> {
                ConnectModelRoute(
                    container = container,
                    key = "connect_model_settings",
                    onContinue = { handleBack() },
                    onSkip = null,
                    onBack = { handleBack() },
                    heading = "模型连接",
                )
            }

            ROUTE_USAGE -> {
                UsageScreen(
                    usage = container.usageRepository,
                    onBack = { handleBack() },
                    onConnectModel = { push(ROUTE_CONNECT) },
                )
            }

            ROUTE_PROACTIVE -> {
                ProactiveSettingsRoute(
                    container = container,
                    onBack = { handleBack() },
                    onOpenConnect = { push(ROUTE_CONNECT) },
                    onImport = { push(ROUTE_IMPORT) },
                )
            }

            ROUTE_PRIVACY -> {
                PrivacyRoute(
                    container = container,
                    onBack = { handleBack() },
                    onOpenManageChats = {
                        backStack.clear()
                        backStack.add(ROUTE_MAIN)
                        selectedTab = 0
                    },
                    onOpenManagePeople = {
                        backStack.clear()
                        backStack.add(ROUTE_MAIN)
                        selectedTab = 1
                    },
                )
            }

            ROUTE_ABOUT -> {
                AboutScreen(onBack = { handleBack() })
            }

            ROUTE_IMPORT -> {
                ImportFlowRoute(
                    container = container,
                    onDone = { handleBack() },
                    onExit = { handleBack() },
                )
            }

            ROUTE_PERSONA -> {
                PersonaDetailRoute(
                    container = container,
                    personaId = target.personaId,
                    onBack = { handleBack() },
                    onStartChat = {
                        val personaId = target.personaId
                        scope.launch {
                            val chat = container.chatRepository.ensureDirectChat(personaId)
                            selectedTab = 0
                            if (chat != null) {
                                selectedChatId = chat.id
                                backStack.clear()
                                backStack.add(ROUTE_MAIN)
                                push(ROUTE_CHAT)
                            } else {
                                handleBack()
                            }
                        }
                    },
                )
            }

            ROUTE_CHAT -> {
                ChatRoute(
                    container = container,
                    chatId = target.chatId,
                    onBack = { handleBack() },
                    onOpenConnect = { push(ROUTE_CONNECT) },
                )
            }

            ROUTE_GROUP_CHAT -> {
                GroupChatRoute(
                    container = container,
                    chatId = target.chatId,
                    onBack = { handleBack() },
                    onOpenConnect = { push(ROUTE_CONNECT) },
                    onOpenSettings = { push(ROUTE_GROUP_SETTINGS) },
                )
            }

            ROUTE_GROUP_CREATE -> {
                GroupCreateRoute(
                    container = container,
                    onCreated = { chatId ->
                        selectedChatId = chatId
                        // Replace group_create with group_chat so back lands on the source tab.
                        if (backStack.lastOrNull() == ROUTE_GROUP_CREATE) {
                            backStack.removeAt(backStack.lastIndex)
                        }
                        push(ROUTE_GROUP_CHAT)
                    },
                    onBack = { handleBack() },
                    onImport = { push(ROUTE_IMPORT) },
                )
            }

            ROUTE_GROUP_SETTINGS -> {
                GroupSettingsRoute(
                    container = container,
                    chatId = target.chatId,
                    onBack = { handleBack() },
                    onSaved = { handleBack() },
                    onDeleted = {
                        if (backStack.lastOrNull() == ROUTE_GROUP_SETTINGS) {
                            backStack.removeAt(backStack.lastIndex)
                        }
                        if (backStack.lastOrNull() == ROUTE_GROUP_CHAT) {
                            backStack.removeAt(backStack.lastIndex)
                        }
                        if (backStack.isEmpty()) backStack.add(ROUTE_MAIN)
                    },
                )
            }
        }
    }
}

@Composable
private fun MainScaffold(
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    container: AppContainer,
    onOpenChat: (String) -> Unit,
    onImport: () -> Unit,
    onCreateGroup: () -> Unit,
    onOpenPersona: (String) -> Unit,
    onOpenConnect: () -> Unit,
    onOpenUsage: () -> Unit,
    onOpenProactive: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenAbout: () -> Unit,
) {
    val reducedMotion = LocalReducedMotion.current
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = LocalRujiuColors.current.surface,
        contentWindowInsets = WindowInsets(0.dp, 0.dp, 0.dp, 0.dp),
        bottomBar = {
            RujiuBottomBar(
                items =
                    listOf(
                        RujiuTab(label = "消息", icon = Icons.Filled.ChatBubble),
                        RujiuTab(label = "人物", icon = Icons.Filled.People),
                        RujiuTab(label = "我的", icon = Icons.Filled.Person),
                    ),
                selectedIndex = selectedTab,
                onSelect = onSelectTab,
            )
        },
    ) { padding ->
        Crossfade(
            targetState = selectedTab,
            animationSpec = if (reducedMotion) snap() else tween(durationMillis = 180),
            modifier = Modifier.fillMaxSize().padding(padding),
            label = "shell_tab",
        ) { tab ->
            when (tab) {
                0 -> {
                    ChatListRoute(
                        container = container,
                        onOpenChat = onOpenChat,
                        onImport = onImport,
                        onCreateGroup = onCreateGroup,
                    )
                }

                1 -> {
                    PersonasRoute(container = container, onOpen = onOpenPersona, onImport = onImport)
                }

                else -> {
                    MeTab(
                        container = container,
                        onOpenConnect = onOpenConnect,
                        onOpenUsage = onOpenUsage,
                        onOpenProactive = onOpenProactive,
                        onImport = onImport,
                        onOpenPrivacy = onOpenPrivacy,
                        onOpenAbout = onOpenAbout,
                    )
                }
            }
        }
    }
}

@Composable
private fun MeTab(
    container: AppContainer,
    onOpenConnect: () -> Unit,
    onOpenUsage: () -> Unit,
    onOpenProactive: () -> Unit,
    onImport: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenAbout: () -> Unit,
) {
    val config by container.settingsRepository.config.collectAsStateWithLifecycle()
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = RujiuSpacing.screenGutter)
                .navigationBarsPadding()
                .padding(bottom = RujiuSpacing.xl),
    ) {
        RujiuHeader(
            title = "我的",
            subtitle = "模型、偏好和这台手机上的数据",
        )
        MeGroup {
            RujiuListRow(
                title = "模型连接",
                subtitle = if (config.hasKey) "已保存密钥，点这里更换或调整模型" else "还没连接模型，点这里粘贴密钥",
                leading = { RowLeadingIcon(Icons.Filled.Settings) },
                onClick = onOpenConnect,
                showChevron = true,
            )
            RujiuDivider(Modifier.padding(start = 56.dp))
            RujiuListRow(
                title = "用量",
                subtitle = "看看模型帮忙读写文字的工作量",
                leading = { RowLeadingIcon(Icons.Filled.BarChart) },
                onClick = onOpenUsage,
                showChevron = true,
            )
        }

        MeGroup {
            RujiuListRow(
                title = "主动消息",
                subtitle = "设置人物什么时候可以主动来找你",
                leading = { RowLeadingIcon(Icons.Filled.Schedule) },
                onClick = onOpenProactive,
                showChevron = true,
            )
            RujiuDivider(Modifier.padding(start = 56.dp))
            RujiuListRow(
                title = "导入聊天记录",
                subtitle = "把微信、QQ 导出的记录加进来",
                leading = { RowLeadingIcon(Icons.Filled.Upload) },
                onClick = onImport,
                showChevron = true,
            )
        }

        MeGroup {
            RujiuListRow(
                title = "数据与隐私",
                subtitle = "密钥存在哪里，以及怎样彻底清空这台设备",
                leading = { RowLeadingIcon(Icons.Filled.Security) },
                onClick = onOpenPrivacy,
                showChevron = true,
            )
        }

        MeGroup {
            RujiuListRow(
                title = "关于如旧",
                subtitle = "版本、AI 模拟说明与使用边界",
                leading = { RowLeadingIcon(Icons.Filled.Info) },
                onClick = onOpenAbout,
                showChevron = true,
            )
        }
    }
}

@Composable
private fun MeGroup(content: @Composable () -> Unit) {
    RujiuCard(
        modifier = Modifier.fillMaxWidth().padding(bottom = RujiuSpacing.md),
        contentPadding = 0.dp,
        content = { Column(Modifier.fillMaxWidth()) { content() } },
    )
}

@Composable
private fun RowLeadingIcon(image: ImageVector) {
    Icon(imageVector = image, contentDescription = null, tint = LocalRujiuColors.current.accent)
}
