@file:Suppress("ktlint:standard:function-naming")

package app.rujiu.android.ingest.pc

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.rujiu.android.design.components.NoticeTone
import app.rujiu.android.design.components.RujiuButton
import app.rujiu.android.design.components.RujiuButtonStyle
import app.rujiu.android.design.components.RujiuCard
import app.rujiu.android.design.components.RujiuConfirmDialog
import app.rujiu.android.design.components.RujiuIconButton
import app.rujiu.android.design.components.RujiuNotice
import app.rujiu.android.design.components.RujiuSegmentedControl
import app.rujiu.android.design.components.RujiuTextField
import app.rujiu.android.design.theme.LocalRujiuColors
import app.rujiu.android.design.theme.RujiuType
import app.rujiu.android.design.tokens.RujiuRadii
import app.rujiu.android.design.tokens.RujiuSpacing
import app.rujiu.android.ingest.ui.PickedImportFile
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.delay

/** How long the "已安全收到" completion card stays visible before handing off to file parsing. */
internal const val PC_COMPLETION_HOLD_MS: Long = 650L

@Composable
fun PcImportRoute(
    onBack: () -> Unit,
    onFileReceived: (PickedImportFile) -> Unit,
) {
    val viewModel: PcImportViewModel =
        viewModel(
            key = "pc_import",
            factory =
                viewModelFactory {
                    initializer { PcImportViewModel() }
                },
        )
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    var cameraGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED,
        )
    }
    var permissionRequested by remember { mutableStateOf(false) }
    var confirmCancel by remember { mutableStateOf(false) }

    val scanOptions =
        remember {
            ScanOptions()
                .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                .setPrompt("对准电脑上的二维码")
                .setBeepEnabled(false)
                .setOrientationLocked(false)
                .setBarcodeImageEnabled(false)
        }
    val scanner =
        rememberLauncherForActivityResult(ScanContract()) { result ->
            result.contents?.takeIf { it.isNotBlank() }?.let(viewModel::acceptScan)
        }
    val permission =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            cameraGranted = granted
            permissionRequested = true
            if (granted) {
                scanner.launch(scanOptions)
            } else {
                viewModel.reportNotice("没有相机权限，暂时不能扫码。可以去系统设置开启，或改用「粘贴链接」。")
            }
        }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, activity) {
        val observer =
            LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) {
                    cameraGranted =
                        ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                        PackageManager.PERMISSION_GRANTED
                }
            }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val permanentlyDenied =
        !cameraGranted &&
            permissionRequested &&
            activity != null &&
            !activity.shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)

    val openAppSettings: () -> Unit = {
        val intent =
            Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                "package:${context.packageName}".toUri(),
            )
        context.startActivity(intent)
    }

    val scan: () -> Unit = {
        if (cameraGranted) {
            scanner.launch(scanOptions)
        } else {
            permission.launch(Manifest.permission.CAMERA)
        }
    }

    // Keep the completed page mounted briefly so "已安全收到" is actually seen before parsing starts.
    LaunchedEffect(state.downloaded) {
        val file = state.downloaded ?: return@LaunchedEffect
        delay(PC_COMPLETION_HOLD_MS)
        viewModel.consumeDownloaded()
        onFileReceived(file)
    }

    // Single back entry shared by the header ‹ icon and the system back gesture.
    val handleBack: () -> Unit = {
        if (state.busy) confirmCancel = true else onBack()
    }

    if (confirmCancel) {
        RujiuConfirmDialog(
            title = "取消接收？",
            message = "正在接收电脑上的聊天记录，取消后需要重新扫码或粘贴链接。",
            confirmLabel = "取消接收",
            dismissLabel = "继续接收",
            onConfirm = {
                confirmCancel = false
                viewModel.cancel()
            },
            onDismiss = { confirmCancel = false },
        )
    }

    PcImportScreen(
        state = state,
        onBack = handleBack,
        onModeChange = viewModel::setMode,
        onScan = scan,
        onLinkChange = viewModel::updateLinkText,
        onSubmit = viewModel::submit,
        onCancel = { if (state.busy) confirmCancel = true else viewModel.cancel() },
        onDismissError = viewModel::dismissError,
        cameraPermanentlyDenied = permanentlyDenied,
        onOpenCameraSettings = openAppSettings,
        onUsePasteMode = { viewModel.setMode(PcImportMode.PASTE) },
    )
}

@Composable
fun PcImportScreen(
    state: PcImportUiState,
    onBack: () -> Unit,
    onScan: () -> Unit,
    onLinkChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onCancel: () -> Unit,
    onDismissError: () -> Unit,
    onModeChange: (PcImportMode) -> Unit = {},
    cameraPermanentlyDenied: Boolean = false,
    onOpenCameraSettings: () -> Unit = {},
    onUsePasteMode: () -> Unit = { onModeChange(PcImportMode.PASTE) },
) {
    val colors = LocalRujiuColors.current
    val clipboard = LocalClipboardManager.current
    BackHandler(onBack = onBack)

    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .background(colors.surface)
                .statusBarsPadding()
                .imePadding(),
    ) {
        // Compact header
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = RujiuSpacing.screenGutter)
                    .padding(top = RujiuSpacing.sm, bottom = RujiuSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RujiuIconButton(
                icon = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "返回",
                onClick = onBack,
            )
            Spacer(Modifier.size(RujiuSpacing.sm))
            Text(
                text = "从电脑接收",
                style = RujiuType.title.copy(fontSize = 20.sp),
                color = colors.label,
            )
        }

        // Scrollable middle area: never scrolls the sticky bottom CTA off-screen.
        Column(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = RujiuSpacing.screenGutter),
        ) {
            if (state.downloaded != null) {
                PcReceivedCard(state)
                Spacer(Modifier.height(RujiuSpacing.lg))
            }

            RujiuSegmentedControl(
                options = listOf("扫码接收", "粘贴链接"),
                selectedIndex = if (state.mode == PcImportMode.SCAN) 0 else 1,
                onSelect = { index ->
                    onModeChange(if (index == 0) PcImportMode.SCAN else PcImportMode.PASTE)
                },
            )
            Spacer(Modifier.height(RujiuSpacing.lg))

            when (state.mode) {
                PcImportMode.SCAN -> {
                    RujiuCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Filled.QrCodeScanner,
                                contentDescription = null,
                                tint = colors.accent,
                                modifier = Modifier.size(32.dp),
                            )
                            Spacer(Modifier.size(RujiuSpacing.md))
                            Column {
                                Text(text = "对准电脑屏幕上的二维码", style = RujiuType.subheadStrong, color = colors.label)
                                Spacer(Modifier.height(RujiuSpacing.xs))
                                Text(
                                    text = "扫码后自动接收，无需下载文件再导入。",
                                    style = RujiuType.footnote,
                                    color = colors.labelSecondary,
                                )
                            }
                        }
                        Spacer(Modifier.height(RujiuSpacing.md))
                        Text(
                            text = "1. 电脑打开「如旧 · 导出助手」，选好聊天点「发送到手机」。\n2. 手机和电脑连同一个 Wi-Fi，链接 15 分钟内有效。",
                            style = RujiuType.subhead,
                            color = colors.labelSecondary,
                        )
                    }
                    if (cameraPermanentlyDenied) {
                        Spacer(Modifier.height(RujiuSpacing.md))
                        RujiuNotice(
                            text = "相机权限已被关闭。开启后就能扫码，或改用粘贴链接。",
                            tone = NoticeTone.Neutral,
                        )
                        Spacer(Modifier.height(RujiuSpacing.sm))
                        RujiuButton(
                            text = "去系统设置开启相机",
                            onClick = onOpenCameraSettings,
                            style = RujiuButtonStyle.Tinted,
                            enabled = !state.busy,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(RujiuSpacing.xs))
                        RujiuButton(
                            text = "改用粘贴链接",
                            onClick = onUsePasteMode,
                            style = RujiuButtonStyle.Text,
                            enabled = !state.busy,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                PcImportMode.PASTE -> {
                    RujiuTextField(
                        value = state.linkText,
                        onValueChange = onLinkChange,
                        label = "电脑助手的导入链接",
                        placeholder = "http://192.168.x.x:端口/import/…",
                        enabled = !state.busy,
                        isError = state.error != null,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        RujiuButton(
                            text = "一键粘贴",
                            onClick = {
                                val copied = clipboard.getText()?.text?.trim()
                                if (!copied.isNullOrEmpty()) onLinkChange(copied)
                            },
                            style = RujiuButtonStyle.Text,
                            enabled = !state.busy,
                        )
                    }
                    Text(
                        text = "请确认手机和电脑连的是同一个 Wi-Fi；链接应是电脑的局域网地址。",
                        style = RujiuType.footnote,
                        color = colors.labelSecondary,
                    )
                }
            }

            if (state.noticeText != null) {
                Spacer(Modifier.height(RujiuSpacing.md))
                RujiuNotice(text = state.noticeText, tone = NoticeTone.Neutral)
                if (state.mode == PcImportMode.SCAN && !cameraPermanentlyDenied) {
                    Spacer(Modifier.height(RujiuSpacing.xs))
                    RujiuButton(
                        text = "改用粘贴链接",
                        onClick = onUsePasteMode,
                        style = RujiuButtonStyle.Text,
                        enabled = !state.busy,
                    )
                }
            }

            if (state.error != null) {
                Spacer(Modifier.height(RujiuSpacing.md))
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .background(colors.destructiveSoft, RoundedCornerShape(RujiuRadii.card))
                            .padding(RujiuSpacing.lg),
                ) {
                    Text(
                        text = state.error,
                        style = RujiuType.subheadStrong,
                        color = colors.destructive,
                    )
                    state.errorDetail?.let { detail ->
                        Spacer(Modifier.height(RujiuSpacing.xs))
                        Text(
                            text = detail,
                            style = RujiuType.caption,
                            color = colors.labelSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.height(RujiuSpacing.xs))
                    RujiuButton(
                        text = "知道了",
                        onClick = onDismissError,
                        style = RujiuButtonStyle.Text,
                    )
                }
            }

            if (state.busy) {
                Spacer(Modifier.height(RujiuSpacing.lg))
                RujiuCard {
                    Text(
                        text = state.statusTextWithBytes(),
                        style = RujiuType.subheadStrong,
                        color = colors.label,
                    )
                    Spacer(Modifier.height(RujiuSpacing.md))
                    val fraction = state.progressFraction
                    if (fraction != null) {
                        LinearProgressIndicator(
                            progress = { fraction },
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
                    Spacer(Modifier.height(RujiuSpacing.sm))
                    Text(
                        text = "文件只走局域网。接收完成后还要由你确认「我是谁」才会写入。",
                        style = RujiuType.footnote,
                        color = colors.labelSecondary,
                    )
                }
            }

            Spacer(Modifier.height(RujiuSpacing.lg))
        }

        // Sticky bottom action area
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = RujiuSpacing.screenGutter)
                    .padding(top = RujiuSpacing.sm, bottom = RujiuSpacing.md),
        ) {
            if (state.busy) {
                RujiuButton(
                    text = "取消接收",
                    onClick = onCancel,
                    style = RujiuButtonStyle.Tinted,
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                when (state.mode) {
                    PcImportMode.SCAN -> {
                        RujiuButton(
                            text = "打开相机扫码",
                            onClick = onScan,
                            style = RujiuButtonStyle.Primary,
                            enabled = state.downloaded == null,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    PcImportMode.PASTE -> {
                        RujiuButton(
                            text = "接收",
                            onClick = onSubmit,
                            style = RujiuButtonStyle.Primary,
                            enabled = !state.busy && state.linkText.isNotBlank() && state.downloaded == null,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PcReceivedCard(state: PcImportUiState) {
    val colors = LocalRujiuColors.current
    val file = state.downloaded ?: return
    val mb = formatMegabytes(file.bytes.size.toLong())
    RujiuCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = null,
                tint = colors.success,
                modifier = Modifier.size(24.dp),
            )
            Spacer(Modifier.size(RujiuSpacing.sm))
            Column {
                Text(
                    text = "已安全收到（$mb MB），正在读取…",
                    style = RujiuType.subheadStrong,
                    color = colors.label,
                )
                Text(
                    text = file.name,
                    style = RujiuType.footnote,
                    color = colors.labelSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.height(RujiuSpacing.md))
        LinearProgressIndicator(
            modifier = Modifier.fillMaxWidth(),
            color = colors.accent,
            trackColor = colors.fillStrong,
        )
    }
}

private tailrec fun Context.findActivity(): Activity? =
    when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
