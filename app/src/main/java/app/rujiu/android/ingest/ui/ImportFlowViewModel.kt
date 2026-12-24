package app.rujiu.android.ingest.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.rujiu.android.core.model.ChatKind
import app.rujiu.android.core.model.ImportJob
import app.rujiu.android.ingest.adapter.ImportErrorFormatter
import app.rujiu.android.ingest.adapter.ImportErrorInfo
import app.rujiu.android.ingest.adapter.ImportParser
import app.rujiu.android.ingest.adapter.ParsedImportDocument
import app.rujiu.android.ingest.model.NormalizedConversation
import app.rujiu.android.ingest.model.NormalizedParticipant
import app.rujiu.android.ingest.stats.ImportReport
import app.rujiu.android.ingest.stats.ImportWarningAggregator
import app.rujiu.android.ingest.stats.WarningAggregation
import app.rujiu.android.ingest.work.ImportPlanner
import app.rujiu.android.ingest.work.IngestRepository
import app.rujiu.android.ingest.work.MediaImporter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class ImportStep { INTRO, PARSING, CANDIDATES, CONFIGURE, IMPORTING, REPORT, ERROR }

enum class ImportErrorOrigin { PARSE, IMPORT }

/** Unified destination for system back gesture, header ‹ and in-page back buttons. */
enum class ImportBackTarget {
    EXIT_TO_SOURCE,
    BACK_TO_CANDIDATES,
    BACK_TO_INTRO,
    CANCEL_PARSE_TO_INTRO,
    CONFIRM_CANCEL_IMPORT,
    FINISH_TO_MESSAGES,
    BACK_FROM_ERROR,
}

fun resolveImportBackTarget(
    step: ImportStep,
    errorOrigin: ImportErrorOrigin? = null,
): ImportBackTarget =
    when (step) {
        ImportStep.INTRO -> ImportBackTarget.EXIT_TO_SOURCE
        ImportStep.CONFIGURE -> ImportBackTarget.BACK_TO_CANDIDATES
        ImportStep.CANDIDATES -> ImportBackTarget.BACK_TO_INTRO
        ImportStep.PARSING -> ImportBackTarget.CANCEL_PARSE_TO_INTRO
        ImportStep.IMPORTING -> ImportBackTarget.CONFIRM_CANCEL_IMPORT
        ImportStep.REPORT -> ImportBackTarget.FINISH_TO_MESSAGES
        ImportStep.ERROR -> ImportBackTarget.BACK_FROM_ERROR
    }

data class PickedImportFile(
    val name: String,
    val bytes: ByteArray,
)

data class ImportCandidateRow(
    val index: Int,
    val docIndex: Int,
    val convIndex: Int,
    val fileName: String,
    val title: String,
    val formatLabel: String,
    val sourceTool: String,
    val kind: ChatKind,
    val messageCount: Int,
    val dateFrom: Long?,
    val dateTo: Long?,
    val hasKnownSelf: Boolean,
)

data class ImportParticipantRow(
    val id: String,
    val name: String,
    val messageCount: Int,
    val isSelf: Boolean = false,
)

data class ImportUiState(
    val step: ImportStep = ImportStep.INTRO,
    val progressText: String = "",
    val progressFraction: Float? = null,
    val candidates: List<ImportCandidateRow> = emptyList(),
    val fileErrors: List<String> = emptyList(),
    val selectedIndex: Int? = null,
    val participants: List<ImportParticipantRow> = emptyList(),
    val selfId: String? = null,
    /** Never pre-populated for groups: members opt in explicitly by tapping. */
    val aliveSourceIds: Set<String> = emptySet(),
    /** Bounded sample (<=20) retained for diagnostics; UI renders [warningSummary] instead. */
    val warnings: List<String> = emptyList(),
    val warningSummary: WarningAggregation = WarningAggregation(),
    val report: ImportReport? = null,
    val history: List<ImportJob> = emptyList(),
    val error: String? = null,
    val errorInfo: ImportErrorInfo? = null,
    val errorOrigin: ImportErrorOrigin? = null,
    val notice: String? = null,
    /** Inline validation error under the "我是谁" section when "开始导入" is tapped without choosing self. */
    val configError: String? = null,
    val selfSectionHighlighted: Boolean = false,
    val importedChatId: String? = null,
    val importedTitle: String = "",
    val remainingImportCount: Int = 0,
)

private const val MAX_SAMPLE_WARNINGS = 20

/**
 * Import flow state. Parsing and database I/O happen on Dispatchers.IO, while the state is
 * published on main. Nothing is committed until media and planning have both finished, and a
 * cancelled coroutine can never advance to REPORT.
 */
class ImportFlowViewModel(
    private val repository: IngestRepository,
    private val mediaImporter: MediaImporter,
    private val readFile: (Uri) -> PickedImportFile,
) : ViewModel() {
    private val _state = MutableStateFlow(ImportUiState())
    val state: StateFlow<ImportUiState> = _state.asStateFlow()

    private val documents = mutableListOf<ParsedImportDocument>()
    private val completedCandidateIndices = mutableSetOf<Int>()
    private var candidateRows: List<ImportCandidateRow> = emptyList()
    private var selectedDocument: ParsedImportDocument? = null
    private var selectedConversation: NormalizedConversation? = null
    private var selectedTitle: String = ""
    private var parseJob: Job? = null
    private var importJob: Job? = null

    init {
        refreshHistory()
    }

    fun refreshHistory() {
        viewModelScope.launch {
            val jobs =
                withContext(Dispatchers.IO) {
                    runCatching { repository.recentJobs(20) }.getOrDefault(emptyList())
                }
            _state.update { it.copy(history = jobs) }
        }
    }

    fun onFilePicked(uri: Uri) = onFilesPicked(listOf(uri))

    fun onFilesPicked(uris: List<Uri>) {
        if (uris.isEmpty()) return
        prepareNewSource("正在读取文件…")
        parseJob =
            viewModelScope.launch {
                val parsed = mutableListOf<ParsedImportDocument>()
                val errors = mutableListOf<String>()
                uris.forEachIndexed { position, uri ->
                    _state.update { it.copy(progressText = "正在读取文件 ${position + 1} / ${uris.size}…") }
                    try {
                        val file = withContext(Dispatchers.IO) { readFile(uri) }
                        _state.update { it.copy(progressText = "正在本地解析「${file.name}」…") }
                        val document =
                            withContext(Dispatchers.IO) {
                                ImportParser.parse(file.name, file.bytes)
                            }
                        parsed.add(document)
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (error: Exception) {
                        val fileName = uri.lastPathSegment ?: "文件 ${position + 1}"
                        errors.add(ImportErrorFormatter.skippedFileMessage(fileName, error))
                    }
                }
                publishParsedDocuments(parsed, errors)
            }
    }

    /** Accept bytes received from the PC helper without a document picker. */
    fun onDownloadedFile(file: PickedImportFile) {
        prepareNewSource("正在解析「${file.name}」…")
        parseJob =
            viewModelScope.launch {
                val parsed =
                    try {
                        withContext(Dispatchers.IO) { ImportParser.parse(file.name, file.bytes) }
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (error: Exception) {
                        val info = ImportErrorFormatter.fromThrowable(error, file.name)
                        _state.update {
                            it.copy(
                                step = ImportStep.ERROR,
                                error = info.reason,
                                errorInfo = info,
                                errorOrigin = ImportErrorOrigin.PARSE,
                                progressText = "",
                            )
                        }
                        return@launch
                    }
                publishParsedDocuments(listOf(parsed), emptyList())
            }
    }

    private fun prepareNewSource(initialProgress: String) {
        parseJob?.cancel()
        importJob?.cancel()
        importJob = null
        parseJob = null
        documents.clear()
        completedCandidateIndices.clear()
        candidateRows = emptyList()
        selectedDocument = null
        selectedConversation = null
        selectedTitle = ""
        _state.value =
            ImportUiState(
                step = ImportStep.PARSING,
                progressText = initialProgress,
                progressFraction = null,
                history = _state.value.history,
            )
    }

    private fun publishParsedDocuments(
        parsed: List<ParsedImportDocument>,
        errors: List<String>,
    ) {
        if (parsed.isEmpty()) {
            val info =
                ImportErrorInfo(
                    reason = "这份文件里没有能识别的聊天记录，或格式不支持。",
                    suggestion = "请确认文件来自聊天记录导出工具，或重新导出为 JSON / CSV / TXT 后再试。",
                    technicalDetail = errors.firstOrNull()?.take(ImportErrorFormatter.MAX_TECHNICAL_CHARS),
                )
            _state.update {
                it.copy(
                    step = ImportStep.ERROR,
                    error = info.reason,
                    errorInfo = info,
                    errorOrigin = ImportErrorOrigin.PARSE,
                    fileErrors = errors.take(5),
                    progressText = "",
                )
            }
            return
        }
        documents.addAll(parsed)
        val rows = mutableListOf<ImportCandidateRow>()
        var index = 0
        documents.forEachIndexed { docIndex, document ->
            document.conversations.forEachIndexed { convIndex, conversation ->
                if (conversation.messages.isNotEmpty()) {
                    rows.add(
                        ImportCandidateRow(
                            index = index++,
                            docIndex = docIndex,
                            convIndex = convIndex,
                            fileName = document.fileName,
                            title = conversation.title.ifBlank { "未命名聊天" },
                            formatLabel = document.format.label,
                            sourceTool = conversation.sourceTool,
                            kind = conversation.kind,
                            messageCount = conversation.messages.size,
                            dateFrom = conversation.dateFrom,
                            dateTo = conversation.dateTo,
                            hasKnownSelf = !conversation.selfId.isNullOrBlank(),
                        ),
                    )
                }
            }
        }
        candidateRows = rows
        _state.update {
            it.copy(
                step = ImportStep.CANDIDATES,
                candidates = rows,
                fileErrors = errors.take(5),
                progressText = "",
                progressFraction = null,
            )
        }
    }

    fun selectCandidate(index: Int) {
        val row = candidateRows.firstOrNull { it.index == index } ?: return
        val document = documents.getOrNull(row.docIndex) ?: return
        val conversation = document.conversations.getOrNull(row.convIndex) ?: return
        selectedDocument = document
        selectedConversation = conversation
        selectedTitle = row.title
        val participants = participantRows(conversation, conversation.selfId)
        val knownSelf = conversation.selfId?.takeIf { id -> participants.any { it.id == id } }
        val boundedWarnings = conversation.warnings.take(MAX_SAMPLE_WARNINGS)
        _state.update {
            it.copy(
                step = ImportStep.CONFIGURE,
                selectedIndex = index,
                participants = participants,
                selfId = knownSelf,
                // Group chats NEVER pre-select everyone to be revived.
                aliveSourceIds = emptySet(),
                warnings = boundedWarnings,
                warningSummary =
                    if (conversation.warningGroups.isNotEmpty()) {
                        WarningAggregation(
                            totalCount = maxOf(conversation.warningTotal, conversation.warnings.size),
                            groups = conversation.warningGroups.take(5),
                        )
                    } else {
                        ImportWarningAggregator.aggregate(conversation.warnings, maxGroups = 5)
                    },
                notice = null,
                configError = null,
                selfSectionHighlighted = false,
                error = null,
                errorInfo = null,
                errorOrigin = null,
            )
        }
    }

    fun chooseSelf(id: String) {
        _state.update { state ->
            state.copy(
                selfId = id,
                participants = state.participants.map { it.copy(isSelf = it.id == id) },
                aliveSourceIds = state.aliveSourceIds - id,
                configError = null,
                selfSectionHighlighted = false,
            )
        }
    }

    fun toggleAlive(id: String) {
        _state.update { state ->
            if (id == state.selfId) return@update state
            val next = if (id in state.aliveSourceIds) state.aliveSourceIds - id else state.aliveSourceIds + id
            state.copy(aliveSourceIds = next)
        }
    }

    fun selectAllAlive() {
        _state.update { state ->
            state.copy(
                aliveSourceIds =
                    state.participants
                        .map { it.id }
                        .filter { it != state.selfId }
                        .toSet(),
            )
        }
    }

    fun clearAlive() {
        _state.update { it.copy(aliveSourceIds = emptySet()) }
    }

    fun backToCandidates() {
        if (_state.value.step == ImportStep.IMPORTING) return
        selectedDocument = null
        selectedConversation = null
        _state.update {
            it.copy(
                step = ImportStep.CANDIDATES,
                selectedIndex = null,
                participants = emptyList(),
                selfId = null,
                aliveSourceIds = emptySet(),
                warnings = emptyList(),
                warningSummary = WarningAggregation(),
                notice = null,
                configError = null,
                selfSectionHighlighted = false,
                error = null,
                errorInfo = null,
                errorOrigin = null,
            )
        }
    }

    fun cancelParsing() {
        if (_state.value.step == ImportStep.PARSING) resetToIntro()
    }

    /** Resets the flow and drops in-memory parsed candidates, keeping loaded history cards. */
    fun resetToIntro() {
        parseJob?.cancel()
        importJob?.cancel()
        parseJob = null
        importJob = null
        documents.clear()
        completedCandidateIndices.clear()
        candidateRows = emptyList()
        selectedDocument = null
        selectedConversation = null
        selectedTitle = ""
        _state.value = ImportUiState(history = _state.value.history)
        refreshHistory()
    }

    fun startImport() {
        val conversation = selectedConversation ?: return
        val document = selectedDocument ?: return
        val current = _state.value
        val selfId = current.selfId
        if (importJob?.isActive == true || current.step == ImportStep.IMPORTING) return
        if (selfId.isNullOrBlank()) {
            _state.update {
                it.copy(
                    configError = "请先点选消息记录里哪一位是你（可在下方搜索或点选成员）。",
                    selfSectionHighlighted = true,
                    notice = null,
                )
            }
            return
        }
        if (current.step != ImportStep.CONFIGURE) return

        val chosenIndex = current.selectedIndex
        importJob =
            viewModelScope.launch {
                _state.update {
                    it.copy(
                        step = ImportStep.IMPORTING,
                        notice = null,
                        error = null,
                        errorInfo = null,
                        errorOrigin = null,
                        configError = null,
                        selfSectionHighlighted = false,
                        // Underlying repository/media stages report no byte callbacks -> indeterminate.
                        progressFraction = null,
                        progressText = "正在准备媒体文件…",
                    )
                }
                try {
                    val reportAndChat =
                        withContext(Dispatchers.IO) {
                            ensureActive()
                            val mediaPaths = ImportPlanner.mediaPaths(conversation)
                            val media = mediaImporter.import(mediaPaths, document.media)
                            ensureActive()
                            _state.update {
                                it.copy(progressText = "正在整理 ${conversation.messages.size} 条消息…")
                            }
                            val planned =
                                ImportPlanner.plan(
                                    conversation = conversation,
                                    selfId = selfId,
                                    aliveSourceIds =
                                        if (conversation.kind == ChatKind.GROUP) current.aliveSourceIds else emptySet(),
                                    mediaBySourcePath = media.mediaBySourcePath,
                                )
                            ensureActive()
                            _state.update { it.copy(progressText = "正在写入聊天记录…") }
                            val plan = planned.plan.copy(job = planned.plan.job.copy(fileName = document.fileName))
                            repository.commit(plan)
                            ensureActive()
                            Pair(plan.report, plan.chat.id)
                        }
                    val (report, chatId) = reportAndChat
                    if (chosenIndex != null) completedCandidateIndices.add(chosenIndex)
                    val remaining = candidateRows.count { it.index !in completedCandidateIndices }
                    _state.update {
                        it.copy(
                            step = ImportStep.REPORT,
                            report = report,
                            importedChatId = chatId,
                            importedTitle = selectedTitle,
                            remainingImportCount = remaining,
                            progressFraction = null,
                            progressText = "",
                        )
                    }
                    refreshHistory()
                } catch (cancel: CancellationException) {
                    if (_state.value.step == ImportStep.IMPORTING) {
                        _state.update {
                            it.copy(
                                step = ImportStep.CONFIGURE,
                                progressFraction = null,
                                progressText = "",
                                notice = "已取消导入，没有写入任何数据。",
                            )
                        }
                    }
                    throw cancel
                } catch (error: Exception) {
                    val info = ImportErrorFormatter.fromThrowable(error, document.fileName)
                    _state.update {
                        it.copy(
                            step = ImportStep.ERROR,
                            error = info.reason,
                            errorInfo = info,
                            errorOrigin = ImportErrorOrigin.IMPORT,
                            progressFraction = null,
                            progressText = "",
                        )
                    }
                } finally {
                    if (kotlin.coroutines.coroutineContext[kotlinx.coroutines.Job] === importJob) {
                        importJob = null
                    }
                }
            }
    }

    /** Jumps straight from REPORT into the next unparsed/unimported candidate already in memory. */
    fun continueNextCandidate() {
        if (_state.value.step != ImportStep.REPORT) return
        val next = candidateRows.firstOrNull { it.index !in completedCandidateIndices } ?: return
        selectCandidate(next.index)
    }

    /** Cancel remains available on the progress screen (only after confirmation in UI). */
    fun cancelImport() {
        val job = importJob
        importJob = null
        job?.cancel()
        if (_state.value.step == ImportStep.IMPORTING) {
            _state.update {
                it.copy(
                    step = ImportStep.CONFIGURE,
                    progressFraction = null,
                    progressText = "",
                    notice = "已取消导入，没有写入任何数据。",
                )
            }
        }
    }

    fun retry() {
        when (_state.value.errorOrigin) {
            ImportErrorOrigin.IMPORT -> startImport()
            else -> resetToIntro()
        }
    }

    /** Shared by ERROR secondary button and ERROR header/system back: IMPORT->CONFIGURE, PARSE->INTRO. */
    fun dismissError() {
        if (_state.value.errorOrigin == ImportErrorOrigin.IMPORT && selectedConversation != null) {
            _state.update {
                it.copy(
                    step = ImportStep.CONFIGURE,
                    error = null,
                    errorInfo = null,
                    errorOrigin = null,
                    progressText = "",
                    progressFraction = null,
                )
            }
        } else {
            resetToIntro()
        }
    }

    private fun participantRows(
        conversation: NormalizedConversation,
        selfId: String?,
    ): List<ImportParticipantRow> {
        val counts = conversation.messages.groupingBy { it.senderId }.eachCount()
        val byId = linkedMapOf<String, NormalizedParticipant>()
        conversation.participants.forEach { byId[it.id] = it }
        conversation.messages.forEach { message ->
            if (!byId.containsKey(message.senderId)) {
                byId[message.senderId] = NormalizedParticipant(message.senderId, message.senderName.ifBlank { message.senderId })
            }
        }
        if (selfId != null && !byId.containsKey(selfId)) {
            val name =
                conversation.messages
                    .firstOrNull { it.senderId == selfId }
                    ?.senderName
                    ?.ifBlank { "我" } ?: "我"
            byId[selfId] = NormalizedParticipant(selfId, name)
        }
        return byId.values
            .map { participant ->
                ImportParticipantRow(
                    id = participant.id,
                    name = participant.remark?.takeIf { it.isNotBlank() } ?: participant.name.ifBlank { participant.id },
                    messageCount = counts[participant.id] ?: 0,
                    isSelf = participant.id == selfId,
                )
            }.sortedWith(compareByDescending<ImportParticipantRow> { it.messageCount }.thenBy { it.name })
    }
}
