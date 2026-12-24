package app.rujiu.android.gateway

import android.content.Context
import app.rujiu.android.privacy.SecretStore
import app.rujiu.android.privacy.UrlPolicy
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** How much recent conversation the model is asked to remember. */
enum class ContextWindowBudget(
    val optionLabel: String,
    val tokens: Int,
    val hint: String,
) {
    SHORT("较短 · 省额度", 16_384, "只记得最近这一段聊天，最省模型额度。适合简单闲聊。"),
    STANDARD("适中 · 推荐", 32_768, "推荐选择。能记住最近聊的大部分内容，花费也比较合适。"),
    LONG("更长 · 记得多", 65_536, "能记住更多更早的聊天，但每句话消耗的模型额度也更多。"),
    ;

    companion object {
        val DEFAULT = STANDARD

        fun fromTokens(tokens: Int): ContextWindowBudget = entries.firstOrNull { it.tokens == tokens } ?: DEFAULT
    }
}

/**
 * Owns the model settings. The API key never leaves SecretStore; everything else is a
 * small non-sensitive preferences record. A save takes effect on the very next request.
 */
class GatewaySettingsRepository(
    context: Context,
    private val secrets: SecretStore,
    private val urlPolicy: UrlPolicy,
) {
    private val prefs =
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _config = MutableStateFlow(readConfig())
    val config: StateFlow<GatewayConfig> = _config.asStateFlow()

    private val _contextWindowBudget =
        MutableStateFlow(
            prefs.getInt(CONTEXT_WINDOW_NAME, ContextWindowBudget.DEFAULT.tokens).let {
                ContextWindowBudget.fromTokens(it)
            },
        )
    val contextWindowBudget: StateFlow<ContextWindowBudget> = _contextWindowBudget.asStateFlow()

    init {
        if (prefs.contains(CONTEXT_WINDOW_NAME)) {
            ModelCatalog.applyContextWindowOverride(_contextWindowBudget.value.tokens)
        }
    }

    fun apiKey(): String? = secrets.read(API_KEY_NAME)

    fun setContextWindowBudget(budget: ContextWindowBudget) {
        prefs.edit().putInt(CONTEXT_WINDOW_NAME, budget.tokens).apply()
        _contextWindowBudget.value = budget
        ModelCatalog.applyContextWindowOverride(budget.tokens)
    }

    fun save(
        baseUrlInput: String,
        modelInput: String,
        newApiKey: String? = null,
    ) {
        val normalizedBase =
            urlPolicy.normalizeBaseUrl(baseUrlInput)
                ?: throw IllegalArgumentException("服务地址需要以 https:// 开头（加密连接保护聊天隐私）")
        val model = modelInput.trim()
        if (model.isEmpty()) throw IllegalArgumentException("请填写模型名称。")
        if (newApiKey != null && newApiKey.isNotBlank()) {
            secrets.put(API_KEY_NAME, newApiKey.trim())
        }
        prefs
            .edit()
            .putString(BASE_URL_NAME, normalizedBase)
            .putString(MODEL_NAME, model)
            .apply()
        _config.value = GatewayConfig(normalizedBase, model, secrets.has(API_KEY_NAME))
        if (prefs.contains(CONTEXT_WINDOW_NAME)) {
            ModelCatalog.applyContextWindowOverride(_contextWindowBudget.value.tokens)
        }
    }

    fun clearApiKey() {
        secrets.remove(API_KEY_NAME)
        _config.value = _config.value.copy(hasKey = false)
    }

    fun resetToDefaults() {
        secrets.remove(API_KEY_NAME)
        prefs
            .edit()
            .remove(BASE_URL_NAME)
            .remove(MODEL_NAME)
            .remove(CONTEXT_WINDOW_NAME)
            .apply()
        _contextWindowBudget.value = ContextWindowBudget.DEFAULT
        ModelCatalog.applyContextWindowOverride(null)
        _config.value = DEFAULT_COPY
    }

    private fun readConfig(): GatewayConfig {
        val base = prefs.getString(BASE_URL_NAME, null) ?: DEFAULT_BASE_URL
        val model = prefs.getString(MODEL_NAME, null) ?: DEFAULT_MODEL
        return GatewayConfig(base, model, secrets.has(API_KEY_NAME))
    }

    companion object {
        const val DEFAULT_BASE_URL = "https://api.deepseek.com"
        const val DEFAULT_MODEL = "deepseek-chat"
        private const val PREFS_NAME = "rujiu_gateway"
        private const val BASE_URL_NAME = "base_url"
        private const val MODEL_NAME = "model"
        private const val CONTEXT_WINDOW_NAME = "context_window_budget_tokens"
        private const val API_KEY_NAME = "gateway_api_key_v1"
        private val DEFAULT_COPY = GatewayConfig(DEFAULT_BASE_URL, DEFAULT_MODEL, false)
    }
}
