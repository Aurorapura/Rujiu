package app.rujiu.android.ingest.adapter

import app.rujiu.android.core.model.ChatKind
import app.rujiu.android.core.model.MessageKind
import app.rujiu.android.core.util.Ids
import app.rujiu.android.ingest.detect.FormatDetector
import app.rujiu.android.ingest.model.ConversationCandidate
import app.rujiu.android.ingest.model.ImportFormat
import app.rujiu.android.ingest.model.ImportFormatException
import app.rujiu.android.ingest.model.NormalizedConversation
import app.rujiu.android.ingest.model.NormalizedMessage
import app.rujiu.android.ingest.model.NormalizedParticipant
import app.rujiu.android.ingest.model.SupportedFormats
import app.rujiu.android.ingest.stats.WarningCollector
import app.rujiu.android.ingest.zip.SafeZip
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class ParsedImportDocument(
    val fileName: String,
    val format: ImportFormat,
    val conversations: List<NormalizedConversation>,
    val media: Map<String, ByteArray> = emptyMap(),
    val warnings: List<String> = emptyList(),
) {
    fun candidates(): List<ConversationCandidate> = conversations.mapIndexed { index, it -> it.toCandidate(index) }
}

/**
 * One local parser facade for all supported tools. No network code lives anywhere below this
 * object; all failures become typed, human-readable messages rather than crashes.
 */
object ImportParser {
    private val json =
        Json {
            ignoreUnknownKeys = true
            isLenient = true
        }

    fun parse(
        fileName: String,
        bytes: ByteArray,
    ): ParsedImportDocument {
        if (bytes.isEmpty()) throw ImportFormatException("「$fileName」是空文件，里面没有聊天记录。", technicalDetail = fileName)
        val isZip = bytes.size >= 4 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4b.toByte()
        return if (isZip || fileName.lowercase().endsWith(".zip")) parseZip(fileName, bytes) else parseText(fileName, decodeText(bytes))
    }

    fun parseText(
        fileName: String,
        content: String,
    ): ParsedImportDocument {
        val detection = FormatDetector.detect(fileName, content)
        if (!detection.format.supported) {
            val truncated = detection.reason?.contains("截断") == true || detection.reason?.contains("损坏") == true
            throw ImportFormatException(
                if (truncated) "文件内容不完整，可能没导出完。" else "这份文件的格式和常见导出格式对不上，不在支持范围内。",
                technicalDetail = listOfNotNull(detection.reason, detection.detail).joinToString(" ").ifBlank { null },
            )
        }
        val parsed =
            try {
                when (detection.format) {
                    ImportFormat.CANONICAL_JSON_V1 -> parseCanonical(json.parseToJsonElement(content))
                    ImportFormat.WEFLOW_JSON -> parseWeFlow(json.parseToJsonElement(content), fileName)
                    ImportFormat.CHATLOG_JSON -> parseChatlog(json.parseToJsonElement(content), fileName)
                    ImportFormat.WECHATMSG_JSON -> parseFlexibleJson(json.parseToJsonElement(content), fileName, "wechatmsg")
                    ImportFormat.TABLE_TEXT -> parseTable(fileName, content, detection.detail)
                    ImportFormat.UNKNOWN -> throw ImportFormatException("无法识别这个文件的格式，不在支持范围内。")
                }
            } catch (e: ImportFormatException) {
                throw e
            } catch (e: Exception) {
                throw ImportFormatException("文件内容不完整，可能没导出完。", technicalDetail = e.message)
            }
        if (parsed.isEmpty() || parsed.all { it.messages.isEmpty() }) {
            throw ImportFormatException(
                "解析后没有任何可导入的消息（0 条有效消息）。",
                technicalDetail = SupportedFormats.rejection(fileName, "解析成功但没有任何消息，不会把 0 条当成成功。"),
            )
        }
        return ParsedImportDocument(fileName, detection.format, parsed)
    }

    private fun parseZip(
        fileName: String,
        bytes: ByteArray,
    ): ParsedImportDocument {
        val entries =
            try {
                SafeZip.read(bytes)
            } catch (e: IllegalArgumentException) {
                throw ImportFormatException("压缩包打不开，可能已损坏或包含不安全的路径。", technicalDetail = e.message)
            }
        val candidateEntries =
            entries.filter { it.name.substringAfterLast('.', "").lowercase() in setOf("json", "jsonl", "csv", "txt", "html", "htm") }
        if (candidateEntries.isEmpty()) {
            throw ImportFormatException("ZIP 里没有可读取的 JSON / CSV / TXT / HTML 导出文件。", technicalDetail = fileName)
        }
        val conversations = mutableListOf<NormalizedConversation>()
        val seenKeys = mutableSetOf<String>()
        val warnings = mutableListOf<String>()
        val usedExportNames = mutableSetOf<String>()
        var chosenFormat: ImportFormat? = null
        for (entry in candidateEntries) {
            try {
                val text = decodeText(entry.bytes)
                val detection = FormatDetector.detect(entry.name, text)
                if (!detection.format.supported) continue
                val docs = parseText(entry.name, text)
                val valid = docs.conversations.filter { it.messages.isNotEmpty() }
                if (valid.isNotEmpty()) {
                    chosenFormat = chosenFormat ?: docs.format
                    usedExportNames.add(entry.name.lowercase())
                    for (conversation in valid) {
                        val key = "${conversation.sourceTool}|${conversation.stableKey}"
                        if (seenKeys.add(key)) {
                            conversations.add(conversation)
                            warnings.addAll(conversation.warnings.take(MAX_ZIP_WARNINGS_PER_DOC))
                        }
                    }
                }
            } catch (e: ImportFormatException) {
                if (warnings.size < MAX_ZIP_WARNINGS_PER_DOC) {
                    warnings.add(
                        "${entry.name}：未导入（${e.message
                            ?.lineSequence()
                            ?.firstOrNull()
                            ?.take(80) ?: "不是可读取的导出"}）",
                    )
                }
            }
        }
        if (conversations.isEmpty() || chosenFormat == null) {
            throw ImportFormatException(
                "ZIP 内没有可识别的聊天导出文件。",
                technicalDetail = warnings.take(8).joinToString("；").ifBlank { fileName },
            )
        }
        val media =
            entries
                .filter { it.name.lowercase() !in usedExportNames }
                .associate { it.name to it.bytes }
        return ParsedImportDocument(
            fileName = fileName,
            format = chosenFormat,
            conversations = conversations,
            media = media,
            warnings = warnings.take(MAX_ZIP_WARNINGS_PER_DOC),
        )
    }

    private const val MAX_ZIP_WARNINGS_PER_DOC = 200

    /**
     * Decodes UTF-8 strictly first (never silently substituting U+FFFD), falling back to GB18030
     * for legacy Windows GBK/ANSI exports. BOMs for UTF-8 / UTF-16 LE / UTF-16 BE are honoured.
     */
    fun decodeText(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            return decodeStrict(bytes, 2, Charsets.UTF_16LE) ?: String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            return decodeStrict(bytes, 2, Charsets.UTF_16BE) ?: String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        }
        val hasUtf8Bom =
            bytes.size >= 3 &&
                bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()
        val utf8Offset = if (hasUtf8Bom) 3 else 0
        decodeStrict(bytes, utf8Offset, Charsets.UTF_8)?.let { return it.removePrefix("\uFEFF") }
        Charset.forName("GB18030").let { gb18030 ->
            decodeStrict(bytes, 0, gb18030)?.let { return it.removePrefix("\uFEFF") }
        }
        return String(bytes, utf8Offset, bytes.size - utf8Offset, Charsets.ISO_8859_1).removePrefix("\uFEFF")
    }

    private fun decodeStrict(
        bytes: ByteArray,
        offset: Int,
        charset: Charset,
    ): String? =
        runCatching {
            charset
                .newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes, offset, bytes.size - offset))
                .toString()
        }.getOrNull()

    // -------------------------------------------------------------------------
    // Canonical JSON v1
    // -------------------------------------------------------------------------

    fun parseCanonical(root: JsonElement): List<NormalizedConversation> {
        val obj = root as? JsonObject ?: throw ImportFormatException("标准 JSON 顶层必须是对象。")
        if (obj.str("schema") != "personachat.import.v1") throw ImportFormatException("schema 必须是 personachat.import.v1。")
        val chat = obj["chat"] as? JsonObject ?: throw ImportFormatException("标准 JSON 缺少必填的 chat。")
        val rawMessages = obj["messages"] as? JsonArray ?: throw ImportFormatException("标准 JSON 缺少必填的 messages 数组。")
        if (rawMessages.isEmpty()) throw ImportFormatException("messages 是空数组，没有可导入的消息。")
        val chatId = chat.str("id")?.takeIf { it.isNotBlank() } ?: throw ImportFormatException("chat.id 不能为空。")
        val title = chat.str("title")?.takeIf { it.isNotBlank() } ?: "未命名聊天"
        val kind = if (chat.str("type").equals("group", ignoreCase = true)) ChatKind.GROUP else ChatKind.DIRECT
        val warnings = WarningCollector()
        val account = obj["account"] as? JsonObject
        val accountId = account?.str("id")?.takeIf { it.isNotBlank() }
        val participantMap = LinkedHashMap<String, NormalizedParticipant>()
        val listedParticipants = obj["participants"] as? JsonArray
        listedParticipants?.forEach { element ->
            val p = element as? JsonObject ?: return@forEach
            val id = p.str("id")?.takeIf { it.isNotBlank() } ?: return@forEach
            participantMap[id] =
                NormalizedParticipant(
                    id = id,
                    name = p.str("name")?.takeIf { it.isNotBlank() } ?: p.str("remark")?.takeIf { it.isNotBlank() } ?: id,
                    remark = p.str("remark"),
                    avatarPath = p.str("avatar")?.takeIf { it.isNotBlank() },
                    signature = p.str("signature"),
                )
        }
        val inferredSelf =
            listedParticipants?.firstOrNull { (it as? JsonObject)?.bool("isSelf") == true }?.let { (it as JsonObject).str("id") }
        val selfId = accountId ?: inferredSelf
        if (accountId != null) {
            participantMap[accountId] =
                participantMap[accountId]?.copy(name = account?.str("name") ?: "我")
                    ?: NormalizedParticipant(accountId, account?.str("name") ?: "我")
        }
        val messages = mutableListOf<NormalizedMessage>()
        rawMessages.forEachIndexed { index, element ->
            val m =
                element as? JsonObject ?: run {
                    warnings.add("第 ${index + 1} 条消息不是对象，已跳过")
                    return@forEachIndexed
                }
            val time =
                parseTime(m["time"] ?: m["timestamp"]) ?: run {
                    warnings.add("第 ${index + 1} 条消息缺少有效 time，已跳过")
                    return@forEachIndexed
                }
            val senderId = m.str("senderId")?.takeIf { it.isNotBlank() } ?: "unknown-${index + 1}"
            if (participantMap[senderId] == null && senderId != accountId) {
                participantMap[senderId] = NormalizedParticipant(senderId, m.str("senderName")?.takeIf { it.isNotBlank() } ?: senderId)
            }
            val rawType = m.str("type")?.lowercase() ?: "text"
            val kindValue = canonicalKind(rawType)
            val text =
                when (kindValue) {
                    MessageKind.SYSTEM, MessageKind.TEXT -> m.str("text") ?: m.str("content") ?: ""
                    else -> m.str("text") ?: m.str("caption") ?: ""
                }
            val media = m.str("media") ?: m.str("mediaPath") ?: if (kindValue == MessageKind.VIDEO) m.str("thumb") else null
            if (kindValue == MessageKind.UNKNOWN) warnings.add("第 ${index + 1} 条消息类型「$rawType」未知，已保留原样。")
            messages +=
                NormalizedMessage(
                    sourceId = m.str("id")?.takeIf { it.isNotBlank() },
                    senderId = senderId,
                    senderName = participantMap[senderId]?.name.orEmpty(),
                    timeMs = time,
                    kind = kindValue,
                    text = text,
                    mediaPath = media?.takeIf { it.isNotBlank() },
                    quoteText = m.str("quoteText") ?: m.str("quote")?.takeIf { it.isNotBlank() },
                    replyToSourceId = m.str("replyTo")?.takeIf { it.isNotBlank() } ?: m.str("replyToId")?.takeIf { it.isNotBlank() },
                    rawType = rawType.takeIf { kindValue == MessageKind.UNKNOWN },
                    payloadJson = m.toString(),
                )
        }
        if (messages.isEmpty()) throw ImportFormatException("标准 JSON 中没有有效消息（每一条都被跳过或时间缺失）。")
        messages.sortWith(compareBy<NormalizedMessage> { it.timeMs }.thenBy { it.sourceId ?: "" })
        if (selfId == null) warnings.add("文件没有 account 字段，请在预览页选择哪一位是你。")
        val participants =
            participantMap.values.toList().let {
                if (it.isNotEmpty()) {
                    it
                } else {
                    listOf(
                        NormalizedParticipant("unknown", title),
                    )
                }
            }
        return listOf(
            NormalizedConversation(
                sourceTool = "canonical",
                stableKey = chatId,
                title = title,
                kind = kind,
                participants = participants,
                messages = messages,
                selfId = selfId,
                warnings = warnings.samples,
                warningTotal = warnings.total,
                warningGroups = warnings.groups(),
                mediaPaths = (messages.mapNotNull { it.mediaPath } + participants.mapNotNull { it.avatarPath }).distinct(),
            ),
        )
    }

    private fun canonicalKind(raw: String): MessageKind =
        when (raw.lowercase().replace('-', '_')) {
            "text", "quote" -> MessageKind.TEXT
            "image" -> MessageKind.IMAGE
            "sticker", "emoji" -> MessageKind.STICKER
            "voice", "audio" -> MessageKind.VOICE
            "video" -> MessageKind.VIDEO
            "file" -> MessageKind.FILE
            "link", "url" -> MessageKind.LINK
            "location" -> MessageKind.LOCATION
            "transfer" -> MessageKind.TRANSFER
            "red_packet", "redpacket" -> MessageKind.RED_PACKET
            "call" -> MessageKind.CALL
            "system" -> MessageKind.SYSTEM
            "merged_forward", "merge" -> MessageKind.MERGED_FORWARD
            else -> MessageKind.UNKNOWN
        }

    // -------------------------------------------------------------------------
    // WeFlow / chatlog / flexible JSON
    // -------------------------------------------------------------------------

    private fun parseWeFlow(
        root: JsonElement,
        fileName: String,
    ): List<NormalizedConversation> {
        val obj = root as? JsonObject
        val array =
            (obj?.get("messages") as? JsonArray) ?: (root as? JsonArray)
                ?: throw ImportFormatException("WeFlow JSON 中没有 messages 数组。")
        if (array.isEmpty()) throw ImportFormatException("WeFlow JSON 中没有消息。")
        val metaTitle =
            obj?.str("title")?.takeIf { it.isNotBlank() }
                ?: obj?.str("chatName")?.takeIf { it.isNotBlank() }
                ?: obj?.str("talkerName")?.takeIf { it.isNotBlank() }
        val talker = obj?.str("talker") ?: obj?.str("chatId")
        val isGroup =
            talker?.endsWith("@chatroom") == true || obj?.bool("isGroup") == true ||
                array.any { (it as? JsonObject)?.str("talker")?.endsWith("@chatroom") == true }
        val warnings = WarningCollector()
        val participants = LinkedHashMap<String, NormalizedParticipant>()
        val messages = mutableListOf<NormalizedMessage>()
        var selfEvidence: String? = null
        array.forEachIndexed { index, el ->
            val m = el as? JsonObject ?: return@forEachIndexed
            val isSelf = boolValue(m["isSend"]) ?: boolValue(m["isSelf"]) ?: false
            val rawSender = m.str("senderUsername") ?: m.str("senderId") ?: m.str("sender")
            val senderId = rawSender?.takeIf { it.isNotBlank() } ?: if (isSelf) "__self__" else "unknown-${index + 1}"
            if (isSelf) selfEvidence = senderId
            val senderName =
                m.str("senderName")?.takeIf { it.isNotBlank() }
                    ?: m.str("senderDisplayName")?.takeIf { it.isNotBlank() }
                    ?: m.str("senderDisplay")?.takeIf { it.isNotBlank() }
                    ?: if (isSelf) "我" else senderId
            if (participants[senderId] == null) participants[senderId] = NormalizedParticipant(senderId, senderName)
            val time =
                parseTime(m["createTime"] ?: m["time"] ?: m["timestamp"]) ?: run {
                    warnings.add("第 ${index + 1} 条缺少有效时间，已跳过")
                    return@forEachIndexed
                }
            val rawType = m.str("messageType")?.takeIf { it.isNotBlank() } ?: m.str("type")
            val localType = m.str("localType")?.toLongOrNull() ?: m.str("local_type")?.toLongOrNull()
            val kind = wechatNumberKind(localType, rawType, m)
            val text =
                when (kind) {
                    MessageKind.SYSTEM, MessageKind.TEXT -> m.str("parsedContent") ?: m.str("rawContent") ?: m.str("content") ?: ""
                    MessageKind.LINK -> m.str("appTitle") ?: m.str("appDescription") ?: m.str("parsedContent") ?: ""
                    MessageKind.FILE -> m.str("parsedContent") ?: m.str("fileName") ?: m.str("content") ?: ""
                    MessageKind.UNKNOWN -> m.str("parsedContent") ?: m.str("content") ?: ""
                    else -> m.str("parsedContent") ?: ""
                }
            if (kind == MessageKind.UNKNOWN) warnings.add("第 ${index + 1} 条类型「${rawType ?: localType}」未知，已保留原样。")
            val media = m.str("media") ?: m.str("mediaPath") ?: m.str("imageFileName")
            messages +=
                NormalizedMessage(
                    sourceId = m.str("localId") ?: m.str("serverId") ?: m.str("id"),
                    senderId = senderId,
                    senderName = senderName,
                    timeMs = time,
                    kind = kind,
                    text = text,
                    mediaPath = media?.takeIf { it.isNotBlank() },
                    quoteText = m.str("quoteText") ?: m.str("quote"),
                    replyToSourceId = m.str("replyTo") ?: m.str("replyToId"),
                    rawType = rawType ?: localType?.toString()?.takeIf { kind == MessageKind.UNKNOWN },
                    payloadJson = m.toString(),
                )
        }
        if (messages.isEmpty()) throw ImportFormatException("WeFlow JSON 中没有有效消息。")
        messages.sortWith(compareBy<NormalizedMessage> { it.timeMs }.thenBy { it.sourceId ?: "" })
        val peer = if (!isGroup) participants.values.singleOrNull { it.id != selfEvidence } else null
        val stable =
            talker ?: peer?.id
                ?: "weflow-participants:" +
                Ids.sha256(participants.keys.sorted().joinToString("|")).take(24)
        val title = metaTitle ?: peer?.name?.takeIf { it.isNotBlank() } ?: fileName.substringBeforeLast('.').ifBlank { "微信聊天" }
        return listOf(
            NormalizedConversation(
                sourceTool = "weflow",
                stableKey = stable,
                title = title,
                kind = if (isGroup) ChatKind.GROUP else ChatKind.DIRECT,
                participants = participants.values.toList(),
                messages = messages,
                selfId = selfEvidence,
                warnings = warnings.samples,
                warningTotal = warnings.total,
                warningGroups = warnings.groups(),
                mediaPaths = messages.mapNotNull { it.mediaPath }.distinct(),
            ),
        )
    }

    private fun parseChatlog(
        root: JsonElement,
        fileName: String,
    ): List<NormalizedConversation> {
        val array: JsonArray =
            when (root) {
                is JsonArray -> {
                    root
                }

                is JsonObject -> {
                    (root["messages"] as? JsonArray) ?: (root["data"] as? JsonArray)
                        ?: throw ImportFormatException("chatlog JSON 中没有消息数组。")
                }

                else -> {
                    throw ImportFormatException("chatlog JSON 结构不受支持。")
                }
            }
        val warnings = WarningCollector()
        val participants = LinkedHashMap<String, NormalizedParticipant>()
        val messages = mutableListOf<NormalizedMessage>()
        var selfEvidence: String? = null
        var talker: String? = null
        var title: String? = null
        var group = false
        array.forEachIndexed { index, el ->
            val m = el as? JsonObject ?: return@forEachIndexed
            talker = talker ?: m.str("talker")?.takeIf { it.isNotBlank() }
            title = title ?: m.str("talkerName")?.takeIf { it.isNotBlank() } ?: m.str("chatName")
            if (m.str("talker")?.endsWith("@chatroom") == true) group = true
            val isSelf = boolValue(m["isSender"]) ?: boolValue(m["isSend"]) ?: false
            val rawSender = m.str("sender") ?: m.str("senderId") ?: m.str("senderUsername")
            val senderId = rawSender?.takeIf { it.isNotBlank() } ?: if (isSelf) "__self__" else "unknown-${index + 1}"
            if (isSelf) selfEvidence = senderId
            val name = m.str("senderName") ?: m.str("senderDisplayName") ?: if (isSelf) "我" else senderId
            if (participants[senderId] == null) participants[senderId] = NormalizedParticipant(senderId, name)
            val time =
                parseTime(m["createTime"] ?: m["time"] ?: m["timestamp"]) ?: run {
                    warnings.add("第 ${index + 1} 条缺少有效时间，已跳过")
                    return@forEachIndexed
                }
            val localType = m.str("msgType")?.toLongOrNull() ?: m.str("localType")?.toLongOrNull()
            val rawType = m.str("type")
            val kind = wechatNumberKind(localType, rawType, m)
            val text = m.str("content") ?: m.str("text") ?: m.str("parsedContent") ?: ""
            messages +=
                NormalizedMessage(
                    sourceId = m.str("localId") ?: m.str("seq") ?: m.str("id"),
                    senderId = senderId,
                    senderName = name,
                    timeMs = time,
                    kind = kind,
                    text = text,
                    mediaPath = m.str("media") ?: m.str("mediaPath"),
                    quoteText = m.str("quoteText") ?: m.str("quote"),
                    replyToSourceId = m.str("replyTo") ?: m.str("replyToId"),
                    rawType = rawType ?: localType?.toString()?.takeIf { kind == MessageKind.UNKNOWN },
                    payloadJson = m.toString(),
                )
        }
        if (messages.isEmpty()) throw ImportFormatException("chatlog JSON 中没有有效消息。")
        messages.sortWith(compareBy<NormalizedMessage> { it.timeMs }.thenBy { it.sourceId ?: "" })
        val stable = talker ?: "chatlog:" + Ids.sha256(fileName + "|" + participants.keys.sorted().joinToString("|")).take(24)
        return listOf(
            NormalizedConversation(
                sourceTool = "chatlog",
                stableKey = stable,
                title = title ?: talker?.takeIf { !it.startsWith("wxid_") } ?: "微信聊天",
                kind = if (group || talker?.endsWith("@chatroom") == true) ChatKind.GROUP else ChatKind.DIRECT,
                participants = participants.values.toList(),
                messages = messages,
                selfId = selfEvidence,
                warnings = warnings.samples,
                warningTotal = warnings.total,
                warningGroups = warnings.groups(),
                mediaPaths = messages.mapNotNull { it.mediaPath }.distinct(),
            ),
        )
    }

    private fun parseFlexibleJson(
        root: JsonElement,
        fileName: String,
        sourceTool: String,
    ): List<NormalizedConversation> {
        val rows: List<JsonObject> =
            when (root) {
                is JsonArray -> {
                    root.mapNotNull { it as? JsonObject }
                }

                is JsonObject -> {
                    ((root["messages"] as? JsonArray) ?: (root["data"] as? JsonArray))?.mapNotNull { it as? JsonObject }
                        ?: throw ImportFormatException("没有找到 messages 数组。")
                }

                else -> {
                    emptyList()
                }
            }
        if (rows.isEmpty()) throw ImportFormatException("文件中没有消息对象。")
        val top = root as? JsonObject
        return parseFlexibleRows(
            rows = rows,
            fileName = fileName,
            sourceTool = sourceTool,
            title = top?.str("title") ?: top?.str("chatName") ?: fileName.substringBeforeLast('.').ifBlank { "聊天记录" },
            stable = top?.str("chatId") ?: top?.str("talker") ?: top?.str("id") ?: "$sourceTool:" + Ids.sha256(fileName).take(24),
            group = top?.str("type")?.equals("group", true) == true || top?.str("chatType")?.equals("group", true) == true,
        )
    }

    private fun parseFlexibleRows(
        rows: List<JsonObject>,
        fileName: String,
        sourceTool: String,
        title: String,
        stable: String,
        group: Boolean,
    ): List<NormalizedConversation> {
        val participants = LinkedHashMap<String, NormalizedParticipant>()
        val messages = mutableListOf<NormalizedMessage>()
        val warnings = WarningCollector()
        var selfEvidence: String? = null
        rows.forEachIndexed { index, m ->
            val isSelf = boolValue(m["isSelf"]) ?: boolValue(m["isSend"]) ?: boolValue(m["fromSelf"]) ?: false
            val rawSender = m.str("senderId") ?: m.str("sender") ?: m.str("from") ?: m.str("user") ?: m.str("wxid")
            val senderId = if (isSelf) "__self__" else rawSender?.takeIf { it.isNotBlank() } ?: "unknown-${index + 1}"
            if (isSelf) selfEvidence = senderId
            val senderName = m.str("senderName") ?: m.str("name") ?: if (isSelf) "我" else senderId
            if (participants[senderId] == null) participants[senderId] = NormalizedParticipant(senderId, senderName)
            val time =
                parseTime(m["time"] ?: m["timestamp"] ?: m["createTime"] ?: m["sentAt"] ?: m["date"]) ?: run {
                    warnings.add("第 ${index + 1} 条缺少有效时间，已跳过")
                    return@forEachIndexed
                }
            val rawType = m.str("type") ?: m.str("msgType") ?: m.str("kind")
            val localType = rawType?.toLongOrNull()
            val kind = wechatNumberKind(localType, rawType, m)
            val text = m.str("text") ?: m.str("content") ?: m.str("message") ?: m.str("body") ?: ""
            messages +=
                NormalizedMessage(
                    sourceId = m.str("id") ?: m.str("messageId") ?: m.str("msgId") ?: m.str("localId"),
                    senderId = senderId,
                    senderName = senderName,
                    timeMs = time,
                    kind = kind,
                    text = text,
                    mediaPath = m.str("media") ?: m.str("mediaPath") ?: m.str("image"),
                    quoteText = m.str("quoteText") ?: m.str("quote"),
                    replyToSourceId = m.str("replyTo") ?: m.str("replyToId"),
                    rawType = rawType?.takeIf { kind == MessageKind.UNKNOWN },
                    payloadJson = m.toString(),
                )
        }
        if (messages.isEmpty()) throw ImportFormatException("没有找到带有效时间的消息行。")
        messages.sortWith(compareBy<NormalizedMessage> { it.timeMs }.thenBy { it.sourceId ?: "" })
        return listOf(
            NormalizedConversation(
                sourceTool = sourceTool,
                stableKey = stable,
                title = title,
                kind = if (group) ChatKind.GROUP else ChatKind.DIRECT,
                participants = participants.values.toList(),
                messages = messages,
                selfId = selfEvidence,
                warnings = warnings.samples,
                warningTotal = warnings.total,
                warningGroups = warnings.groups(),
                mediaPaths = messages.mapNotNull { it.mediaPath }.distinct(),
            ),
        )
    }

    // -------------------------------------------------------------------------
    // CSV and HTML tables (best-effort universal adapters)
    // -------------------------------------------------------------------------

    private fun parseTable(
        fileName: String,
        content: String,
        detail: String?,
    ): List<NormalizedConversation> {
        val table =
            if (detail == "html") parseHtmlTable(content) else parseCsv(content)
        if (table.size < 2) throw ImportFormatException("表格中没有消息行（只有表头或为空）。")
        val headers = table.first().map { it.trim().lowercase().replace(" ", "_") }

        fun find(vararg names: String): Int = headers.indexOfFirst { it in names }
        val timeIdx = find("time", "timestamp", "createtime", "create_time", "time_ms", "时间", "发送时间")
        val contentIdx = find("content", "text", "message", "body", "msg", "内容", "消息")
        val senderIdx = find("sender", "senderid", "sender_id", "from", "发送人", "发送者", "昵称")
        val selfIdx = find("isself", "issend", "is_send", "fromself", "是否本人", "是否我")
        val typeIdx = find("type", "msgtype", "kind", "类型")
        val idIdx = find("id", "messageid", "msgid", "message_id", "消息id")
        if (timeIdx < 0 || contentIdx < 0) throw ImportFormatException("表格需要至少包含 time 和 content 两列。")
        val rows =
            table.drop(1).filter { it.any { cell -> cell.isNotBlank() } }.mapIndexed { rowIndex, cells ->
                fun cell(idx: Int): String = if (idx in cells.indices && idx < headers.size) cells[idx].trim() else ""
                buildJsonObject {
                    if (idIdx >= 0) put("id", JsonPrimitive(cell(idIdx)))
                    put("time", JsonPrimitive(cell(timeIdx)))
                    put("content", JsonPrimitive(cell(contentIdx)))
                    if (senderIdx >= 0) put("sender", JsonPrimitive(cell(senderIdx)))
                    if (selfIdx >= 0) put("isSelf", JsonPrimitive(selfValue(cell(selfIdx))))
                    if (typeIdx >= 0) put("type", JsonPrimitive(cell(typeIdx).ifBlank { "text" }))
                }
            }
        return parseFlexibleRows(
            rows,
            fileName,
            "table",
            fileName.substringBeforeLast('.').ifBlank { "导入的聊天记录" },
            "table:" + Ids.sha256(fileName + "|" + rows.joinToString("|") { it.toString() }).take(24),
            false,
        )
    }

    private fun parseCsv(content: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val cell = StringBuilder()
        var quoted = false
        var i = 0
        while (i < content.length) {
            val c = content[i]
            when {
                quoted && c == '"' && i + 1 < content.length && content[i + 1] == '"' -> {
                    cell.append('"')
                    i++
                }

                c == '"' -> {
                    quoted = !quoted
                }

                !quoted && c == ',' -> {
                    row.add(cell.toString())
                    cell.clear()
                }

                !quoted && (c == '\n' || c == '\r') -> {
                    if (c == '\r' && i + 1 < content.length && content[i + 1] == '\n') i++
                    row.add(cell.toString())
                    cell.clear()
                    if (row.any { it.isNotBlank() }) rows.add(row)
                    row = mutableListOf()
                }

                else -> {
                    cell.append(c)
                }
            }
            i++
        }
        if (cell.isNotEmpty() || row.isNotEmpty()) {
            row.add(cell.toString())
            if (row.any { it.isNotBlank() }) rows.add(row)
        }
        return rows
    }

    private fun parseHtmlTable(content: String): List<List<String>> {
        val rowRegex = Regex("(?is)<tr[^>]*>(.*?)</tr>")
        val cellRegex = Regex("(?is)<t[hd][^>]*>(.*?)</t[hd]>")
        val tagRegex = Regex("(?is)<[^>]+>")
        return rowRegex
            .findAll(content)
            .map { row ->
                cellRegex
                    .findAll(row.groupValues[1])
                    .map { cell ->
                        cell.groupValues[1]
                            .replace(tagRegex, " ")
                            .replace("&nbsp;", " ")
                            .replace("&amp;", "&")
                            .replace("&lt;", "<")
                            .replace("&gt;", ">")
                            .replace("&quot;", "\"")
                            .replace(Regex("\\s+"), " ")
                            .trim()
                    }.toList()
            }.filter { it.isNotEmpty() }
            .toList()
    }

    private fun selfValue(raw: String): String {
        val v = raw.trim().lowercase()
        return if (v in setOf("1", "true", "yes", "y", "是", "本人", "自己", "我")) "true" else "false"
    }

    // -------------------------------------------------------------------------
    // Small JSON helpers
    // -------------------------------------------------------------------------

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

    private fun JsonObject.bool(key: String): Boolean? = boolValue(this[key])

    private fun boolValue(element: JsonElement?): Boolean? {
        val p = element as? JsonPrimitive ?: return null
        if (p is JsonNull) return null
        return when (p.contentOrNull?.trim()?.lowercase()) {
            "true", "1", "yes", "是", "y" -> true
            "false", "0", "no", "否", "n" -> false
            else -> null
        }
    }

    private fun parseTime(element: JsonElement?): Long? {
        val p = element as? JsonPrimitive ?: return null
        val raw = p.contentOrNull?.trim() ?: return null
        if (raw.isEmpty()) return null
        raw.toLongOrNull()?.let { return normalizeEpoch(it) }
        raw.toDoubleOrNull()?.let { return normalizeEpoch(it.toLong()) }
        val patterns = listOf("yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd HH:mm", "yyyy/MM/dd HH:mm:ss", "yyyy-MM-dd'T'HH:mm:ss", "yyyy-MM-dd")
        for (pattern in patterns) {
            val parsed = runCatching { LocalDateTime.parse(raw, DateTimeFormatter.ofPattern(pattern)) }.getOrNull()
            if (parsed != null) return parsed.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        }
        return null
    }

    private fun normalizeEpoch(raw: Long): Long =
        when {
            raw <= 0L -> 0L
            raw < 100_000_000_000L -> raw * 1000L
            raw > 100_000_000_000_000L -> raw / 1000L
            else -> raw
        }

    private fun wechatNumberKind(
        localType: Long?,
        typeName: String?,
        m: JsonObject,
    ): MessageKind {
        val named = typeName?.lowercase()?.replace("-", "_")?.replace(" ", "_")
        if (named != null) {
            when (named) {
                "text", "quote" -> return MessageKind.TEXT
                "image", "pic" -> return MessageKind.IMAGE
                "voice", "audio" -> return MessageKind.VOICE
                "video" -> return MessageKind.VIDEO
                "file" -> return MessageKind.FILE
                "link", "url", "appmsg" -> return MessageKind.LINK
                "location" -> return MessageKind.LOCATION
                "transfer" -> return MessageKind.TRANSFER
                "red_packet", "redpacket" -> return MessageKind.RED_PACKET
                "call" -> return MessageKind.CALL
                "system" -> return MessageKind.SYSTEM
                "emoji", "sticker" -> return MessageKind.STICKER
                "merged_forward" -> return MessageKind.MERGED_FORWARD
                "other", "unknown" -> Unit
            }
        }
        return when (localType) {
            1L -> {
                MessageKind.TEXT
            }

            3L -> {
                MessageKind.IMAGE
            }

            34L -> {
                MessageKind.VOICE
            }

            42L -> {
                MessageKind.UNKNOWN
            }

            43L -> {
                MessageKind.VIDEO
            }

            47L -> {
                MessageKind.STICKER
            }

            48L -> {
                MessageKind.LOCATION
            }

            49L -> {
                if (!m.str("appUrl").isNullOrBlank()) {
                    MessageKind.LINK
                } else if (!m.str("appTitle").isNullOrBlank()) {
                    MessageKind.FILE
                } else {
                    MessageKind.LINK
                }
            }

            50L -> {
                MessageKind.CALL
            }

            10000L -> {
                MessageKind.SYSTEM
            }

            10002L -> {
                MessageKind.TEXT
            }

            // WeFlow messageType maps these two WeChat 4.1 common types to "other".
            244813135921L -> {
                MessageKind.TEXT
            }

            25769803825L -> {
                MessageKind.FILE
            }

            else -> {
                MessageKind.UNKNOWN
            }
        }
    }
}
