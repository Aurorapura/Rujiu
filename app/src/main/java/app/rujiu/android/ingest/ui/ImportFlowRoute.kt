@file:Suppress("ktlint:standard:function-naming")

package app.rujiu.android.ingest.ui

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.rujiu.android.AppContainer
import app.rujiu.android.ingest.model.ImportFormatException
import app.rujiu.android.ingest.pc.PcImportRoute
import app.rujiu.android.ingest.work.MediaImporter
import java.io.ByteArrayOutputStream

private const val MAX_IMPORT_BYTES = 150 * 1024 * 1024

/** SAF is the only file access API used here: no broad storage permission is requested. */
class AndroidImportFileReader(
    private val resolver: ContentResolver,
) {
    fun read(uri: Uri): PickedImportFile {
        val name = displayName(uri) ?: uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { null } ?: "导入文件"
        val bytes =
            try {
                val input = resolver.openInputStream(uri) ?: throw ImportFormatException("无法打开「$name」，文件可能已被移除。")
                input.use { stream ->
                    val output = ByteArrayOutputStream()
                    val buffer = ByteArray(64 * 1024)
                    var total = 0
                    while (true) {
                        val count = stream.read(buffer)
                        if (count < 0) break
                        total += count
                        if (total > MAX_IMPORT_BYTES) {
                            throw ImportFormatException("「$name」超过 150 MiB；请缩小导出范围后再试。")
                        }
                        output.write(buffer, 0, count)
                    }
                    output.toByteArray()
                }
            } catch (error: ImportFormatException) {
                throw error
            } catch (error: SecurityException) {
                throw ImportFormatException("没有读取「$name」的权限，请重新选择文件。")
            } catch (error: Exception) {
                throw ImportFormatException("读取「$name」失败：${error.message ?: "未知错误"}")
            }
        if (bytes.isEmpty()) throw ImportFormatException("「$name」是空文件。")
        return PickedImportFile(name = name, bytes = bytes)
    }

    private fun displayName(uri: Uri): String? =
        runCatching {
            resolver
                .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0)?.trim()?.takeIf { it.isNotEmpty() } else null
                }
        }.getOrNull()
}

@Composable
fun ImportFlowRoute(
    container: AppContainer,
    onDone: () -> Unit,
    onExit: () -> Unit,
    onOpenChat: ((String) -> Unit)? = null,
) {
    val appContext = LocalContext.current.applicationContext
    val viewModel: ImportFlowViewModel =
        viewModel(
            key = "import_flow",
            factory =
                viewModelFactory {
                    initializer {
                        val reader = AndroidImportFileReader(appContext.contentResolver)
                        ImportFlowViewModel(
                            repository = container.ingestRepository,
                            mediaImporter = MediaImporter(container.privateStorage),
                            readFile = reader::read,
                        )
                    }
                },
        )
    val state by viewModel.state.collectAsStateWithLifecycle()
    var showPcImport by rememberSaveable { mutableStateOf(false) }
    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            if (uri != null) viewModel.onFilePicked(uri)
        }
    val pickFiles =
        remember(picker) {
            { picker.launch(arrayOf("*/*")) }
        }
    if (showPcImport) {
        PcImportRoute(
            onBack = { showPcImport = false },
            onFileReceived = { file ->
                showPcImport = false
                viewModel.onDownloadedFile(file)
            },
        )
    } else {
        ImportFlowScreen(
            state = state,
            onPickFiles = pickFiles,
            onOpenPcImport = { showPcImport = true },
            onSelectCandidate = viewModel::selectCandidate,
            onChooseSelf = viewModel::chooseSelf,
            onToggleAlive = viewModel::toggleAlive,
            onSelectAllAlive = viewModel::selectAllAlive,
            onClearAlive = viewModel::clearAlive,
            onStartImport = viewModel::startImport,
            onCancelImport = viewModel::cancelImport,
            onCancelParsing = viewModel::cancelParsing,
            onBackToCandidates = viewModel::backToCandidates,
            onResetToIntro = viewModel::resetToIntro,
            onContinueNext = viewModel::continueNextCandidate,
            onRetry = viewModel::retry,
            onDismissError = viewModel::dismissError,
            onDone = {
                viewModel.resetToIntro()
                onDone()
            },
            onExit = {
                viewModel.resetToIntro()
                onExit()
            },
            onOpenChat = { chatId ->
                viewModel.resetToIntro()
                if (onOpenChat != null) {
                    onOpenChat(chatId)
                } else {
                    // MainShell already observes container.pendingChatId and navigates to the chat.
                    container.pendingChatId.value = chatId
                    onDone()
                }
            },
        )
    }
}
