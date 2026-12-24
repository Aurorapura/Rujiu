package app.rujiu.android.privacy

import java.net.URI

/**
 * The only network destination is a user-configured OpenAI-compatible base URL.
 * Release builds require HTTPS. Debug builds may use plain HTTP for localhost emulator hosts.
 */
class UrlPolicy(
    val allowInsecureLocalhost: Boolean = false,
) {
    /** Returns a normalized base URL without a trailing slash, or null when it is not permitted. */
    fun normalizeBaseUrl(input: String): String? {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return null
        val uri =
            try {
                URI(trimmed)
            } catch (e: Exception) {
                return null
            }
        if (uri.rawUserInfo != null || uri.rawQuery != null || uri.rawFragment != null) return null
        val scheme = uri.scheme?.lowercase() ?: return null
        val host = uri.host?.lowercase() ?: return null
        if (host.isBlank()) return null
        val secure = scheme == "https"
        val localDebug = scheme == "http" && allowInsecureLocalhost && isLocalDevHost(host)
        if (!secure && !localDebug) return null
        if (uri.port != -1 && (uri.port < 1 || uri.port > 65535)) return null
        val normalizedPath = uri.rawPath.orEmpty().trimEnd('/')
        if (normalizedPath.contains("..")) return null
        val port = if (uri.port == -1) "" else ":${uri.port}"
        return "$scheme://$host$port$normalizedPath"
    }

    /**
     * Both `https://api.example.com` and `https://api.example.com/v1` are accepted. A bare base
     * is upgraded to the conventional `/v1` API root; a value like `/chat/completions` is also
     * tolerated as a user-pasted full endpoint.
     */
    fun apiBaseUrl(input: String): String? {
        val normalized = normalizeBaseUrl(input) ?: return null
        val base = normalized.removeSuffix("/chat/completions")
        if (base.endsWith("/v1")) return base
        return "$base/v1"
    }

    fun modelsUrl(baseUrl: String): String? {
        val normalized = apiBaseUrl(baseUrl) ?: return null
        return "$normalized/models"
    }

    fun chatCompletionsUrl(baseUrl: String): String? {
        val normalized = apiBaseUrl(baseUrl) ?: return null
        return "$normalized/chat/completions"
    }

    fun audioTranscriptionsUrl(baseUrl: String): String? {
        val normalized = apiBaseUrl(baseUrl) ?: return null
        return "$normalized/audio/transcriptions"
    }

    fun isAllowed(url: String): Boolean {
        val normalized = normalizeBaseUrl(url) ?: return false
        return normalized == url.trim().trimEnd('/')
    }

    companion object {
        fun isLocalDevHost(host: String): Boolean {
            val h = host.lowercase().removePrefix("[").removeSuffix("]")
            return h == "localhost" || h == "127.0.0.1" || h == "10.0.2.2" || h == "::1"
        }
    }
}
