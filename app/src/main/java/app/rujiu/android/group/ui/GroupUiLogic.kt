package app.rujiu.android.group.ui

/**
 * Pure JVM helpers for group screens: length checks never reject typing input, partial-failure
 * summaries never pretend success, and @mention insertion keeps spaces clean.
 */
object GroupUiLogic {
    const val DEFAULT_MAX_TITLE = 40
    const val DEFAULT_MAX_SCENE = 600

    fun lengthError(
        value: String,
        max: Int,
    ): String? = if (value.length > max) "超出最多 $max 字" else null

    fun titleError(
        title: String,
        max: Int = DEFAULT_MAX_TITLE,
    ): String? = lengthError(title, max) ?: if (title.isBlank()) "给这个群起一个名字吧。" else null

    fun canSubmitCreate(
        title: String,
        scene: String,
        selectedCount: Int,
        busy: Boolean,
        maxTitle: Int = DEFAULT_MAX_TITLE,
        maxScene: Int = DEFAULT_MAX_SCENE,
    ): Boolean =
        !busy &&
            selectedCount >= 2 &&
            title.isNotBlank() &&
            lengthError(title, maxTitle) == null &&
            lengthError(scene, maxScene) == null

    fun isSettingsDirty(
        currentTitle: String,
        currentScene: String,
        currentAliveIds: Set<String>,
        savedTitle: String,
        savedScene: String,
        savedAliveIds: Set<String>,
    ): Boolean =
        currentTitle != savedTitle ||
            currentScene != savedScene ||
            currentAliveIds != savedAliveIds

    fun insertMention(
        input: String,
        displayName: String,
    ): String {
        val cleanName = displayName.trim().trimStart('@')
        if (cleanName.isEmpty()) return input
        val token = "@$cleanName "
        val trimmedEnd = input.trimEnd()
        return when {
            trimmedEnd.endsWith("@") || trimmedEnd.endsWith("＠") -> {
                trimmedEnd.dropLast(1).let { head ->
                    val prefix = if (head.isNotEmpty() && !head.last().isWhitespace()) "$head " else head
                    "$prefix$token"
                }
            }

            trimmedEnd.isEmpty() -> {
                token
            }

            trimmedEnd.last().isWhitespace() -> {
                "$trimmedEnd$token"
            }

            else -> {
                "$trimmedEnd $token"
            }
        }
    }
}

data class GroupRoundSummary(
    val notice: String?,
    val isWarning: Boolean = false,
    val partialFailure: Boolean = false,
)

fun summarizeGroupRoundOutcome(
    sentBubbles: Int,
    failedSpeakerNames: List<String>,
): GroupRoundSummary {
    if (failedSpeakerNames.isEmpty()) {
        // Success stays in-place in the bubbles; never plaster a sticky 「已送达」 banner.
        return GroupRoundSummary(notice = null)
    }
    return if (sentBubbles > 0) {
        GroupRoundSummary(
            notice = "部分消息未发出（${failedSpeakerNames.joinToString("、")} 没说成）",
            isWarning = true,
            partialFailure = true,
        )
    } else {
        GroupRoundSummary(
            notice = "消息没发出去（${failedSpeakerNames.joinToString("、")} 没说成），请点重试",
            isWarning = true,
            partialFailure = true,
        )
    }
}
