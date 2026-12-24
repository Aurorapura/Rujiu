package app.rujiu.android.core.crash

import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.IdentityHashMap

/** Schema version written next to every record so future code can evolve without crashing. */
object CrashRecordSchema {
    const val VERSION: Int = 1
}

/**
 * The small, local, privacy-bounded description of the last uncaught exception.
 *
 * It intentionally carries no device identifiers, no request/response bodies and no chat rows.
 * `message` and `stackTrace` are sanitized by [CrashSanitizer] before they are ever written, and
 * again when read back (defense in depth for hand-edited or older files).
 */
@Serializable
data class CrashRecord(
    val schema: Int = CrashRecordSchema.VERSION,
    val occurredAtMillis: Long = 0L,
    val threadName: String = "",
    val exceptionClass: String = "",
    val message: String = "",
    val stackTrace: String = "",
    val appVersionName: String = "",
    val appVersionCode: Long = 0L,
) {
    /** A decoded file that cannot identify any failure is treated as corrupt and cleaned up. */
    fun isUsable(): Boolean = exceptionClass.isNotBlank() || stackTrace.isNotBlank()
}

/**
 * Pure-JVM sanitizing and bounding for crash diagnostics. No Android types live here so the
 * privacy rules and size caps can be unit-tested on the host JVM.
 */
object CrashSanitizer {
    const val REDACTED: String = "[REDACTED]"
    const val MAX_MESSAGE_CHARS: Int = 300
    const val MAX_STACK_TRACE_LINES: Int = 40
    const val MAX_STACK_TRACE_CHARS: Int = 8 * 1024
    const val MAX_THREAD_NAME_CHARS: Int = 64
    const val MAX_EXCEPTION_CLASS_CHARS: Int = 180
    const val MAX_VERSION_NAME_CHARS: Int = 40
    const val TRUNCATED_MARKER: String = "\n…（记录已截断）"

    /** Bound the raw input before running regexes so a hostile/huge exception cannot stall a crash. */
    private const val MAX_MESSAGE_RAW_CHARS: Int = 4 * 1024

    private const val MAX_STACK_RAW_CHARS: Int = 64 * 1024
    private const val MAX_CAUSE_DEPTH: Int = 4
    private const val MAX_FRAMES_PER_CAUSE: Int = 12

    // Order matters: URL credentials and explicit "Bearer …" forms go first, then key/value pairs.
    private val urlUserInfo = Regex("(?i)(https?://)[^\\s/@\"'<>]+@")
    private val bearer = Regex("(?i)\\bBearer\\s+[A-Za-z0-9._~+/=\\-]+")
    private val basicAuth = Regex("(?i)\\bBasic\\s+[A-Za-z0-9+/=]{8,}")
    private val openAiStyleKey = Regex("(?i)\\bsk-[A-Za-z0-9_-]{8,}")

    // Any query or fragment on an absolute URL is dropped as one unit (parameter names included),
    // so base URLs survive for diagnosis but tokens/keys in the query string never hit disk.
    private val urlQueryOrFragment = Regex("(?i)(https?://[^\\s\"'<>?#]+)[?#][^\\s\"'<>]*")
    private val relativeQueryParam = Regex("(?i)([?&][A-Za-z0-9_.\\-]+=)[^\\s&\"'<>]+")

    // Known credential key names followed by '=' or ':'; quoted JSON values keep their quotes.
    private val keyValue =
        Regex(
            "(?i)(?<![A-Za-z0-9_])" +
                "([\"']?(?:" +
                "authorization|proxy-authorization|x-api-key|" +
                "api[_-]?key|apikey|" +
                "access[_-]?token|refresh[_-]?token|id[_-]?token|auth[_-]?token|session[_-]?token|token|" +
                "client[_-]?secret|secret[_-]?key|private[_-]?key|secret|" +
                "password|passwd|pwd|key" +
                ")[\"']?\\s*[:=]\\s*)" +
                "([\"']?)([^\\s,;\"'}<>]+)([\"']?)",
        )

    /**
     * `Authorization: Token abc`, `Authorization: Bearer abc`, `Authorization: abc` and their
     * `=` / `x-authorization` variants. The whole value, including an auth scheme word, is replaced.
     */
    private val authorizationHeader =
        Regex("(?i)\\b(authorization\\s*[:=]\\s*)[^\\s,;\"'}]+(?:\\s+[^\\s,;\"'}]+)?")

    private val lineBreaks = Regex("[\\r\\n\\t]+")

    /**
     * Replaces credential-shaped substrings while leaving ordinary diagnostics readable.
     * Safe to call repeatedly; `redact(redact(x)) == redact(x)`.
     */
    fun redact(input: String): String {
        if (input.isEmpty()) return input
        var safe = input
        safe = urlUserInfo.replace(safe, "$1$REDACTED@")
        safe = bearer.replace(safe, REDACTED)
        safe = basicAuth.replace(safe, REDACTED)
        safe = authorizationHeader.replace(safe, "$1$REDACTED")
        safe = openAiStyleKey.replace(safe, REDACTED)
        safe = urlQueryOrFragment.replace(safe, "$1?$REDACTED")
        safe = relativeQueryParam.replace(safe, "$1$REDACTED")
        safe =
            keyValue.replace(safe) { match ->
                val prefix = match.groupValues[1]
                val openQuote = match.groupValues[2]
                val closeQuote = match.groupValues[4]
                if (openQuote.isEmpty()) {
                    "$prefix$REDACTED"
                } else {
                    "$prefix$openQuote$REDACTED$closeQuote"
                }
            }
        return safe
    }

    /** Single-line, redacted, bounded exception message. */
    fun sanitizeMessage(raw: String?): String {
        if (raw.isNullOrEmpty()) return ""
        val bounded = raw.take(MAX_MESSAGE_RAW_CHARS)
        val flat = lineBreaks.replace(redact(bounded), " ").filter { it.code >= 0x20 }.trim()
        if (flat.isEmpty()) return ""
        return if (flat.length > MAX_MESSAGE_CHARS) {
            flat.take(MAX_MESSAGE_CHARS - 1).trimEnd() + "…"
        } else {
            flat
        }
    }

    /** Redacts first, then applies both the line cap and the character cap. */
    fun sanitizeStackTrace(raw: String?): String {
        if (raw.isNullOrEmpty()) return ""
        val wasCut = raw.length > MAX_STACK_RAW_CHARS
        val bounded = raw.take(MAX_STACK_RAW_CHARS)
        val safe = redact(bounded).replace("\r\n", "\n").replace('\r', '\n')
        val lines =
            safe
                .split('\n')
                .map { line -> line.filter { it == '\t' || it.code >= 0x20 }.trimEnd() }
                .filter { it.isNotBlank() }
        if (lines.isEmpty()) return ""

        val selected = ArrayList<String>(MAX_STACK_TRACE_LINES)
        var used = 0
        var truncated = wasCut
        for ((index, line) in lines.withIndex()) {
            if (index >= MAX_STACK_TRACE_LINES) {
                truncated = true
                break
            }
            val separator = if (selected.isEmpty()) 0 else 1
            val room = MAX_STACK_TRACE_CHARS - used - separator
            if (room <= 0) {
                truncated = true
                break
            }
            if (line.length > room) {
                selected += line.take(room)
                used += separator + room
                truncated = true
                break
            }
            selected += line
            used += separator + line.length
        }
        val body = selected.joinToString("\n")
        if (!truncated) return body
        val budget = MAX_STACK_TRACE_CHARS - TRUNCATED_MARKER.length
        val clipped = if (body.length > budget) body.take(budget) else body
        return clipped + TRUNCATED_MARKER
    }

    /** Redacted, flattened and bounded label such as a thread name or version name. */
    fun sanitizeLabel(
        raw: String?,
        maxChars: Int,
    ): String {
        if (raw.isNullOrEmpty()) return ""
        val flat = lineBreaks.replace(redact(raw.take(MAX_MESSAGE_RAW_CHARS)), " ").filter { it.code >= 0x20 }.trim()
        return if (flat.length > maxChars) flat.take((maxChars - 1).coerceAtLeast(0)) + "…" else flat
    }

    /** Re-applies every bound and redaction rule to a record read from disk. */
    fun sanitize(record: CrashRecord): CrashRecord =
        CrashRecord(
            schema = CrashRecordSchema.VERSION,
            occurredAtMillis = record.occurredAtMillis.coerceAtLeast(0L),
            threadName = sanitizeLabel(record.threadName, MAX_THREAD_NAME_CHARS),
            exceptionClass = sanitizeLabel(record.exceptionClass, MAX_EXCEPTION_CLASS_CHARS),
            message = sanitizeMessage(record.message),
            stackTrace = sanitizeStackTrace(record.stackTrace),
            appVersionName = sanitizeLabel(record.appVersionName, MAX_VERSION_NAME_CHARS),
            appVersionCode = record.appVersionCode.coerceAtLeast(0L),
        )

    /** Builds the record from a live exception. Never throws: a broken Throwable cannot block exit. */
    fun fromThrowable(
        thread: Thread,
        throwable: Throwable,
        occurredAtMillis: Long,
        versionName: String,
        versionCode: Long,
    ): CrashRecord {
        val exceptionClass = runCatching { throwable.javaClass.name }.getOrDefault("java.lang.Throwable")
        val rawMessage = runCatching { throwable.message }.getOrNull()
        val rawStack = runCatching { renderStackTrace(throwable) }.getOrElse { exceptionClass }
        return CrashRecord(
            schema = CrashRecordSchema.VERSION,
            occurredAtMillis = occurredAtMillis.coerceAtLeast(0L),
            threadName = sanitizeLabel(runCatching { thread.name }.getOrNull(), MAX_THREAD_NAME_CHARS),
            exceptionClass = sanitizeLabel(exceptionClass, MAX_EXCEPTION_CLASS_CHARS),
            message = sanitizeMessage(rawMessage),
            stackTrace = sanitizeStackTrace(rawStack),
            appVersionName = sanitizeLabel(versionName, MAX_VERSION_NAME_CHARS),
            appVersionCode = versionCode.coerceAtLeast(0L),
        )
    }

    /**
     * Renders only structural data (class names, message, frames) instead of calling a possibly
     * overridden `toString()`, so no request payload or chat text is pulled in via toString.
     */
    private fun renderStackTrace(root: Throwable): String {
        val out = StringBuilder()
        val seen = IdentityHashMap<Throwable, Boolean>()
        var current: Throwable? = root
        var depth = 0
        while (depth < MAX_CAUSE_DEPTH) {
            val t = current ?: break
            if (seen.containsKey(t)) {
                out.append("Caused by: [circular reference]\n")
                break
            }
            seen[t] = true
            if (depth > 0) out.append("Caused by: ")
            out.append(t.javaClass.name)
            val message = runCatching { t.message }.getOrNull()
            if (!message.isNullOrEmpty()) out.append(": ").append(message)
            out.append('\n')
            val frames = runCatching { t.stackTrace }.getOrNull() ?: emptyArray()
            val shown = minOf(frames.size, MAX_FRAMES_PER_CAUSE)
            for (index in 0 until shown) {
                out.append("\tat ").append(frames[index].toString()).append('\n')
            }
            if (frames.size > shown) {
                out.append("\t… ").append(frames.size - shown).append(" more frames\n")
            }
            current = runCatching { t.cause }.getOrNull()
            depth++
        }
        if (current != null) {
            out.append("Caused by: … (further causes omitted)\n")
        }
        return out.toString()
    }
}

/** User-facing time and clipboard text derived only from an already-sanitized [CrashRecord]. */
object CrashDiagnostics {
    private val formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

    fun formatTime(
        occurredAtMillis: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): String =
        runCatching {
            if (occurredAtMillis <= 0L) {
                "未知时间"
            } else {
                Instant.ofEpochMilli(occurredAtMillis).atZone(zone).format(formatter)
            }
        }.getOrDefault("未知时间")

    /** Full diagnostic text for the "查看技术信息" panel and the copy button. */
    fun clipboardText(
        record: CrashRecord,
        zone: ZoneId = ZoneId.systemDefault(),
    ): String {
        val safe = CrashSanitizer.sanitize(record)
        return buildString {
            appendLine("如旧 · 上次异常退出诊断信息（仅本机）")
            appendLine("时间：${formatTime(safe.occurredAtMillis, zone)}")
            appendLine("应用版本：${safe.appVersionName.ifBlank { "未知" }}（版本号 ${safe.appVersionCode}）")
            appendLine("线程：${safe.threadName.ifBlank { "未知" }}")
            appendLine("异常：${safe.exceptionClass.ifBlank { "未知" }}")
            if (safe.message.isNotBlank()) appendLine("消息：${safe.message}")
            appendLine()
            appendLine("堆栈（已脱敏、已截断）：")
            append(safe.stackTrace.ifBlank { "（没有可显示的堆栈）" })
        }
    }
}
