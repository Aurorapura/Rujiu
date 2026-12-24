package app.rujiu.android.core.error

/** Coarse, user-safe error classes. Raw provider bodies never reach this type's message. */
enum class AppErrorKind {
    UNAUTHORIZED,
    FORBIDDEN,
    RATE_LIMITED,
    NETWORK,
    TIMEOUT,
    SERVER,
    BAD_REQUEST,
    UNSUPPORTED_FIELD,
    CONTEXT_OVERFLOW,
    CANCELLED,
    MALFORMED,
    UNSUPPORTED_MODALITY,
    UNKNOWN,
}

data class AppError(
    val kind: AppErrorKind,
    val httpStatus: Int? = null,
    val retryAfterSeconds: Long? = null,
) {
    val userMessage: String
        get() =
            when (kind) {
                AppErrorKind.UNAUTHORIZED -> "你的 API Key（密钥）失效了或填错了，请去「我的 → 模型连接」重新粘贴一下。"
                AppErrorKind.FORBIDDEN -> "这把密钥没有使用当前模型的权限，请换一个密钥或模型试试。"
                AppErrorKind.RATE_LIMITED -> "模型服务这会儿太忙了，稍等片刻再试就好。"
                AppErrorKind.NETWORK -> "网络好像断开了。请检查手机的网络连接，再试一次。"
                AppErrorKind.TIMEOUT -> "等模型回应等得太久了。它可能正在忙，请稍后再试。"
                AppErrorKind.SERVER -> "模型服务商那边出了点小问题，稍后再试一次吧。"
                AppErrorKind.BAD_REQUEST -> "模型服务商拒绝了这次请求，可能是服务地址或模型名称填错了。请到「模型连接」里检查一下。"
                AppErrorKind.UNSUPPORTED_FIELD -> "当前选的这个模型不支持某项功能设置，换一个常用模型（如 deepseek-chat）试试。"
                AppErrorKind.CONTEXT_OVERFLOW -> "这次要记住的聊天内容太长了，刚才没能发出去。请到「模型连接 → 服务地址与高级设置」把「记住的聊天长度」调大或选「更长」，再试一次。"
                AppErrorKind.CANCELLED -> "已停止这次生成。"
                AppErrorKind.MALFORMED -> "模型这次回复的内容没能读懂，请再发一次试试。"
                AppErrorKind.UNSUPPORTED_MODALITY -> "当前选的这个模型不支持图片或语音这类内容，换一段文字或换一个模型试试。"
                AppErrorKind.UNKNOWN -> "这次操作没能完成，请稍后再试一次。"
            }

    val retryable: Boolean
        get() =
            kind in
                setOf(
                    AppErrorKind.RATE_LIMITED,
                    AppErrorKind.NETWORK,
                    AppErrorKind.TIMEOUT,
                    AppErrorKind.SERVER,
                )
}

object AppErrors {
    fun fromHttp(
        status: Int,
        body: String? = null,
        retryAfterSeconds: Long? = null,
    ): AppError {
        val lower = body?.lowercase().orEmpty()
        val kind =
            when {
                status == 401 -> {
                    AppErrorKind.UNAUTHORIZED
                }

                status == 403 -> {
                    AppErrorKind.FORBIDDEN
                }

                status == 429 -> {
                    AppErrorKind.RATE_LIMITED
                }

                status == 408 -> {
                    AppErrorKind.TIMEOUT
                }

                status in 500..599 -> {
                    AppErrorKind.SERVER
                }

                status == 400 || status == 422 -> {
                    val modalityMentioned =
                        listOf("modal", "vision", "image", "audio", "voice", "图片", "图像", "语音").any { it in lower }
                    val refusal =
                        listOf("not support", "unsupported", "does not support", "doesn't support", "can't", "cannot", "不支持").any {
                            it in lower
                        }
                    when {
                        "context" in lower && ("length" in lower || "maximum" in lower || "overflow" in lower || "too long" in lower) -> {
                            AppErrorKind.CONTEXT_OVERFLOW
                        }

                        modalityMentioned && refusal -> {
                            AppErrorKind.UNSUPPORTED_MODALITY
                        }

                        "unknown" in lower || "unsupported parameter" in lower || "unrecognized" in lower -> {
                            AppErrorKind.UNSUPPORTED_FIELD
                        }

                        else -> {
                            AppErrorKind.BAD_REQUEST
                        }
                    }
                }

                else -> {
                    AppErrorKind.BAD_REQUEST
                }
            }
        return AppError(kind, status, retryAfterSeconds)
    }
}
