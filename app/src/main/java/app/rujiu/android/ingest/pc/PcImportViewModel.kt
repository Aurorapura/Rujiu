package app.rujiu.android.ingest.pc

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.rujiu.android.ingest.ui.PickedImportFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale

enum class PcImportMode { SCAN, PASTE }

data class PcImportUiState(
    val mode: PcImportMode = PcImportMode.SCAN,
    val linkText: String = "",
    val busy: Boolean = false,
    val statusText: String = "",
    val receivedBytes: Long = 0L,
    val totalBytes: Long = -1L,
    val error: String? = null,
    val errorDetail: String? = null,
    val noticeText: String? = null,
    val downloaded: PickedImportFile? = null,
) {
    val progressFraction: Float?
        get() =
            if (totalBytes > 0L) {
                (receivedBytes.toDouble() / totalBytes.toDouble()).toFloat().coerceIn(0f, 1f)
            } else {
                null
            }

    fun statusTextWithBytes(): String {
        val mb = formatMegabytes(receivedBytes)
        if (receivedBytes > 0L && totalBytes > 0L) {
            val percent = ((receivedBytes.toDouble() / totalBytes.toDouble()) * 100.0).toInt().coerceIn(0, 100)
            return "正在接收文件… 已收到 $mb MB（$percent%）"
        }
        if (receivedBytes > 0L) return "正在接收文件… 已收到 $mb MB"
        return statusText.ifBlank { "正在连接电脑助手…" }
    }
}

internal fun formatMegabytes(bytes: Long): String = String.format(Locale.ROOT, "%.1f", bytes / (1024.0 * 1024.0))

/**
 * The phone's side of the one-time LAN import. No bytes are written to the import database here;
 * a successful download stays on screen briefly before being handed to ImportFlowViewModel.
 */
class PcImportViewModel(
    private val client: PcImportClient = PcImportClient(),
) : ViewModel() {
    private val _state = MutableStateFlow(PcImportUiState())
    val state: StateFlow<PcImportUiState> = _state.asStateFlow()

    private var job: Job? = null
    private var lastProgressUpdateAtMs: Long = 0L

    fun setMode(mode: PcImportMode) {
        if (_state.value.busy) return
        _state.update { it.copy(mode = mode, error = null, errorDetail = null) }
    }

    fun updateLinkText(value: String) {
        if (_state.value.busy) return
        _state.update { it.copy(linkText = value, error = null, errorDetail = null) }
    }

    fun acceptScan(raw: String) {
        if (_state.value.busy) return
        _state.update { it.copy(linkText = raw, mode = PcImportMode.PASTE, error = null, errorDetail = null) }
        submit()
    }

    fun submit() {
        if (_state.value.busy) return
        val link =
            try {
                PcImportUrl.parse(_state.value.linkText)
            } catch (error: PcImportLinkException) {
                _state.update { it.copy(error = error.message, errorDetail = null, noticeText = null, statusText = "") }
                return
            }
        job?.cancel()
        lastProgressUpdateAtMs = 0L
        job =
            viewModelScope.launch {
                _state.update {
                    it.copy(
                        busy = true,
                        error = null,
                        errorDetail = null,
                        noticeText = null,
                        statusText = "正在连接电脑助手…",
                        receivedBytes = 0L,
                        totalBytes = -1L,
                        downloaded = null,
                    )
                }
                try {
                    val file =
                        client.download(link) { received, total ->
                            val now = System.currentTimeMillis()
                            if (received == 0L || (total > 0 && received >= total) || now - lastProgressUpdateAtMs >= 150L) {
                                lastProgressUpdateAtMs = now
                                _state.update { current ->
                                    if (current.busy) current.copy(receivedBytes = received, totalBytes = total) else current
                                }
                            }
                        }
                    _state.update {
                        it.copy(
                            busy = false,
                            statusText = "已安全收到「${file.name}」，正在读取…",
                            receivedBytes = file.bytes.size.toLong(),
                            downloaded = file,
                        )
                    }
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (error: PcImportException) {
                    _state.update {
                        it.copy(
                            busy = false,
                            statusText = "",
                            receivedBytes = 0L,
                            totalBytes = -1L,
                            error = error.message,
                            errorDetail = error.technicalDetail,
                        )
                    }
                } catch (error: Exception) {
                    _state.update {
                        it.copy(
                            busy = false,
                            statusText = "",
                            receivedBytes = 0L,
                            totalBytes = -1L,
                            error = "接收没有成功，请检查网络后再试一次。",
                            errorDetail = error.message?.take(200),
                        )
                    }
                }
            }
    }

    fun cancel() {
        val wasBusy = _state.value.busy
        job?.cancel()
        job = null
        _state.update {
            it.copy(
                busy = false,
                statusText = "",
                receivedBytes = 0L,
                totalBytes = -1L,
                noticeText = if (wasBusy) "已取消接收，没有写入任何数据。" else it.noticeText,
            )
        }
    }

    fun consumeDownloaded() {
        _state.update { it.copy(downloaded = null, linkText = "", busy = false, statusText = "", noticeText = null) }
    }

    fun dismissError() {
        _state.update { it.copy(error = null, errorDetail = null) }
    }

    /** Non-error notice (e.g. camera permission not granted). Never rendered as a red error. */
    fun reportNotice(message: String) {
        _state.update { it.copy(noticeText = message, statusText = "") }
    }

    /** Kept for compatibility; camera permission prompts should prefer [reportNotice]. */
    fun reportError(message: String) {
        reportNotice(message)
    }

    override fun onCleared() {
        job?.cancel()
        super.onCleared()
    }
}
