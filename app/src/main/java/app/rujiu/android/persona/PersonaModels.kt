package app.rujiu.android.persona

import app.rujiu.android.core.error.AppErrorKind
import app.rujiu.android.core.model.MemoryItem
import app.rujiu.android.core.model.MemoryScope
import app.rujiu.android.core.model.Message
import app.rujiu.android.core.model.MessageKind
import app.rujiu.android.core.model.MessageState
import app.rujiu.android.core.model.SenderType
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * The editable, human-readable persona dossier. Field names intentionally mirror the sections
 * promised by PER-03. "observed" means the records state it explicitly; "inferred" is a guess
 * and must be labelled as such in the UI. Unknown things stay in `unknowns` instead of guesses.
 */
@Serializable
data class PersonaProfile(
    val name: String = "",
    val aliases: List<String> = emptyList(),
    val relationship: String = "",
    val identity: String = "",
    val personality: String = "",
    val values: String = "",
    val emotions: String = "",
    val speakingStyle: String = "",
    val replyHabits: String = "",
    val sharedExperiences: String = "",
    val likes: String = "",
    val dislikes: String = "",
    val tabooTopics: String = "",
    val insideJokes: String = "",
    val typicalQuotes: List<String> = emptyList(),
    val unknowns: List<String> = emptyList(),
    val observed: List<String> = emptyList(),
    val inferred: List<String> = emptyList(),
    val usedModalities: List<String> = emptyList(),
    val unsupportedModalities: List<String> = emptyList(),
) {
    fun isBlank(): Boolean =
        listOf(
            name,
            relationship,
            identity,
            personality,
            values,
            emotions,
            speakingStyle,
            replyHabits,
            sharedExperiences,
            likes,
            dislikes,
            tabooTopics,
            insideJokes,
        ).all { it.isBlank() } &&
            aliases.isEmpty() &&
            typicalQuotes.isEmpty() &&
            observed.isEmpty() &&
            inferred.isEmpty()
}

object PersonaProfileCodec {
    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            isLenient = true
        }

    fun encode(profile: PersonaProfile): String = json.encodeToString(profile)

    /**
     * Accepts plain JSON or a fenced JSON block. Returns null for invalid (or effectively empty)
     * output so the analyst can retry instead of saving a half-written dossier.
     */
    fun decode(raw: String): PersonaProfile? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val fenced = Regex("```(?:json)?\\s*([\\s\\S]*?)```", RegexOption.IGNORE_CASE).find(trimmed)
        val body = (fenced?.groupValues?.getOrNull(1) ?: trimmed).trim()
        val start = body.indexOf('{')
        val end = body.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        val decoded =
            runCatching {
                json.decodeFromString<PersonaProfile>(body.substring(start, end + 1))
            }.getOrNull() ?: return null
        if (decoded.isBlank()) return null
        return decoded
    }
}

/** Joins list items for a multi-line editor WITHOUT trailing/inner filtering while typing. */
fun formatLinesForEdit(list: List<String>): String = list.joinToString(separator = "\n")

/**
 * Parses a raw multi-line draft ONLY when saving. Typing spaces or pressing Enter updates the
 * untouched raw draft; blank lines are dropped at commit time, never mid-edit.
 */
fun parseLinesForSave(raw: String): List<String> =
    raw
        .replace("\r\n", "\n")
        .replace('\r', '\n')
        .split('\n')
        .map { it.trim() }
        .filter { it.isNotEmpty() }

enum class PersonaListDraftField {
    Aliases,
    TypicalQuotes,
    Observed,
    Inferred,
    Unknowns,
}

/** Raw multi-line strings for list fields; kept verbatim while the user types. */
data class PersonaListDrafts(
    val aliases: String = "",
    val typicalQuotes: String = "",
    val observed: String = "",
    val inferred: String = "",
    val unknowns: String = "",
) {
    operator fun get(field: PersonaListDraftField): String =
        when (field) {
            PersonaListDraftField.Aliases -> aliases
            PersonaListDraftField.TypicalQuotes -> typicalQuotes
            PersonaListDraftField.Observed -> observed
            PersonaListDraftField.Inferred -> inferred
            PersonaListDraftField.Unknowns -> unknowns
        }

    fun withField(
        field: PersonaListDraftField,
        value: String,
    ): PersonaListDrafts =
        when (field) {
            PersonaListDraftField.Aliases -> copy(aliases = value)
            PersonaListDraftField.TypicalQuotes -> copy(typicalQuotes = value)
            PersonaListDraftField.Observed -> copy(observed = value)
            PersonaListDraftField.Inferred -> copy(inferred = value)
            PersonaListDraftField.Unknowns -> copy(unknowns = value)
        }
}

fun listDraftsFromProfile(profile: PersonaProfile): PersonaListDrafts =
    PersonaListDrafts(
        aliases = formatLinesForEdit(profile.aliases),
        typicalQuotes = formatLinesForEdit(profile.typicalQuotes),
        observed = formatLinesForEdit(profile.observed),
        inferred = formatLinesForEdit(profile.inferred),
        unknowns = formatLinesForEdit(profile.unknowns),
    )

fun applyListDrafts(
    profile: PersonaProfile,
    drafts: PersonaListDrafts,
): PersonaProfile =
    profile.copy(
        aliases = parseLinesForSave(drafts.aliases),
        typicalQuotes = parseLinesForSave(drafts.typicalQuotes),
        observed = parseLinesForSave(drafts.observed),
        inferred = parseLinesForSave(drafts.inferred),
        unknowns = parseLinesForSave(drafts.unknowns),
    )

private fun firstShortClause(
    text: String,
    maxChars: Int = 30,
): String? {
    val first =
        text
            .split('\n', '。', '！', '!', '；', ';')
            .firstOrNull { it.isNotBlank() }
            ?.trim()
            ?.trimEnd('，', ',', '、')
            .orEmpty()
    if (first.isEmpty()) return null
    return if (first.length > maxChars) first.take(maxChars) + "…" else first
}

/** One short personality / catchphrase summary for a compact list card. */
fun personaListSummary(profile: PersonaProfile): String? =
    firstShortClause(profile.personality)
        ?: firstShortClause(profile.speakingStyle)
        ?: firstShortClause(profile.relationship)

/** One representative quote for a list card subtitle; never machine statistics. */
fun personaListQuote(profile: PersonaProfile): String? {
    val quote = profile.typicalQuotes.firstOrNull { it.isNotBlank() }?.trim() ?: return null
    return if (quote.length > 36) quote.take(36) + "…" else quote
}

/** Narrative personality + speaking/relationship summary for the home hero card. */
fun personaHomeSummary(profile: PersonaProfile): String {
    val parts =
        listOf(profile.personality.trim(), profile.speakingStyle.trim())
            .filter { it.isNotEmpty() }
            .distinct()
    if (parts.isNotEmpty()) return parts.joinToString(" ")
    return profile.relationship.trim()
}

private fun shortClause(
    text: String,
    maxChars: Int,
): String? = firstShortClause(text, maxChars)

internal fun storySubtitleFor(profile: PersonaProfile): String? {
    val pieces =
        listOf(profile.relationship, profile.sharedExperiences, profile.insideJokes)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
    if (pieces.isEmpty()) return null
    return pieces.joinToString(" · ").let { shortClause(it, 36) ?: it.take(36) }
}

internal fun styleSubtitleFor(profile: PersonaProfile): String? {
    val quote = profile.typicalQuotes.firstOrNull { it.isNotBlank() }?.trim()
    if (quote != null) return "“${quote.take(20)}”"
    return shortClause(profile.speakingStyle.ifBlank { profile.replyHabits }, 36)
}

/** Maps raw/legacy coverage strings into plain Chinese without metadata jargon. */
fun modalityLabel(raw: String): String? {
    val value = raw.trim().lowercase()
    if (value.isEmpty()) return null
    return when {
        "图片" in value || "image" in value || "photo" in value -> {
            "图片"
        }

        "表情包" in value || "贴纸" in value || "sticker" in value || "emoji" in value -> {
            "表情包"
        }

        "语音" in value || "voice" in value || "audio" in value -> {
            "语音"
        }

        "视频" in value || "video" in value -> {
            "视频"
        }

        "文件" in value || "链接" in value || "file" in value || "link" in value -> {
            "文件和链接"
        }

        "位置" in value || "location" in value -> {
            "位置消息"
        }

        "通话" in value || "call" in value -> {
            "通话记录"
        }

        "合并转发" in value || "forward" in value -> {
            "合并转发的聊天"
        }

        "红包" in value || "转账" in value || "transfer" in value -> {
            "转账和红包"
        }

        "未知" in value || value == "unknown" -> {
            "其他内容"
        }

        "文本" in value || "文字" in value || value == "text" -> {
            "文字聊天"
        }

        "时间" in value || "time" in value -> {
            "聊天时间"
        }

        value.any { it in 'a'..'z' } -> {
            null
        }

        else -> {
            value
                .substringBefore('（')
                .substringBefore('(')
                .trim()
                .ifBlank { null }
        }
    }
}

/** Explains in plain language what a non-analyzed content type means for the profile. */
fun unsupportedModalityLabel(raw: String): String? =
    when (modalityLabel(raw)) {
        "图片" -> "图片里的内容这次没法看"
        "表情包" -> "表情包只参考了它旁边的文字"
        "语音" -> "语音还没转成文字，这次没听"
        "视频" -> "视频里的画面这次没看"
        "文件和链接" -> "文件和链接只看了文字说明"
        "位置消息" -> "位置消息只记下了大概内容"
        "通话记录" -> "通话只记下了时间和时长"
        "合并转发的聊天" -> "合并转发的记录只按文字参考"
        "转账和红包" -> "转账红包只记下了往来"
        else -> modalityLabel(raw)?.let { "$it 这次只参考了文字" }
    }

/** Friendly generation error copy; strips API Key jargon and never leaks raw exception text. */
fun friendlyGenerationError(kind: AppErrorKind): String =
    when (kind) {
        AppErrorKind.UNAUTHORIZED, AppErrorKind.FORBIDDEN -> {
            "模型服务没通过验证或权限不够，请到「我的 → 模型连接」检查连接设置。"
        }

        AppErrorKind.BAD_REQUEST, AppErrorKind.UNSUPPORTED_FIELD -> {
            "模型服务没有接受这次请求，请到「我的 → 模型连接」检查服务地址和模型名称。"
        }

        AppErrorKind.UNSUPPORTED_MODALITY -> {
            "当前选的模型不支持图片、语音这类内容，可以在模型连接里换一个常用模型再试。"
        }

        AppErrorKind.CONTEXT_OVERFLOW -> {
            "聊天记录内容太长了，超出了模型一次能读的范围。请到「我的 → 模型连接」调整「记住的聊天长度」后再试。"
        }

        AppErrorKind.NETWORK -> {
            "网络好像断了，连不上模型服务。检查一下网络后再试一次。"
        }

        AppErrorKind.TIMEOUT -> {
            "模型回应太慢，这次超时了。稍后再试一次。"
        }

        AppErrorKind.RATE_LIMITED -> {
            "模型服务现在有点忙，过一会儿再试一次。"
        }

        AppErrorKind.SERVER -> {
            "模型服务那边出了点问题，稍后再试一次。"
        }

        AppErrorKind.CANCELLED -> {
            "已取消这次整理，原来的内容没有改动。"
        }

        AppErrorKind.MALFORMED -> {
            "模型这次整理的内容格式没对上，再试一次通常就好了。"
        }

        AppErrorKind.UNKNOWN -> {
            "这次整理没有完成，请稍后再试一次。"
        }
    }

/** Keeps PERSONA memories for this person plus CHAT memories attached to their source chat. */
fun filterMemoriesForPersona(
    items: List<MemoryItem>,
    personaId: String,
    sourceChatId: String?,
): List<MemoryItem> =
    items
        .filter { item ->
            (item.scope == MemoryScope.PERSONA && item.personaId == personaId) ||
                (item.scope == MemoryScope.CHAT && sourceChatId != null && item.chatId == sourceChatId)
        }.sortedByDescending { it.updatedAt }

fun memoryCategoryLabel(category: String): String? =
    when (category.trim().lowercase()) {
        "general" -> "日常"
        "preference", "preferences", "likes" -> "喜好"
        "fact" -> "事实"
        "boundary", "taboo", "dislike" -> "在意的事"
        "event" -> "发生的事"
        "relationship" -> "你们的关系"
        else -> null
    }

fun memoryScopeLabel(scope: MemoryScope): String =
    when (scope) {
        MemoryScope.PERSONA -> "关于 TA"
        MemoryScope.CHAT -> "这段聊天"
        MemoryScope.GLOBAL -> "全局"
    }

/** Picks a few representative real quotes from this person's own sent text messages. */
fun selectQuoteSamples(
    messages: List<Message>,
    limit: Int = 8,
): List<String> {
    if (limit <= 0) return emptyList()
    val candidates =
        messages
            .asSequence()
            .filter {
                it.senderType == SenderType.PERSONA &&
                    it.kind == MessageKind.TEXT &&
                    it.state == MessageState.SENT
            }.map { it.text.trim() }
            .filter { it.length in 2..80 && !it.startsWith("[") }
            .distinct()
            .toList()
    if (candidates.size <= limit) return candidates
    val step = candidates.size.toDouble() / limit
    return (0 until limit)
        .map { index -> candidates[(index * step).toInt().coerceAtMost(candidates.lastIndex)] }
        .distinct()
}
