package app.rujiu.android.group.schedule

import app.rujiu.android.core.model.Message

/** Minimal description of a member that is allowed to speak in a group round. */
data class GroupSpeaker(
    val personaId: String,
    val displayName: String,
)

/**
 * Rules-only scheduler. It is intentionally deterministic so a failed optional model call (or no
 * call at all) can never block the user's message. Mentioned members are returned first, in the
 * order they appear in the text, and never repeated.
 */
object GroupScheduler {
    private const val MAX_SPEAKERS = 3

    fun selectSpeakers(
        userText: String,
        alive: List<GroupSpeaker>,
        recent: List<Message> = emptyList(),
    ): List<String> {
        val candidates = alive.distinctBy { it.personaId }.filter { it.displayName.isNotBlank() }
        if (candidates.isEmpty()) return emptyList()

        val mentioned =
            candidates
                .mapNotNull { candidate ->
                    val name = candidate.displayName.trim().trimStart('@')
                    if (name.isEmpty()) return@mapNotNull null
                    val index =
                        listOf("@$name", "＠$name")
                            .map { token -> userText.indexOf(token, ignoreCase = true) }
                            .filter { it >= 0 }
                            .minOrNull()
                    if (index == null) null else Mentioned(index, candidate)
                }.sortedBy { it.index }
                .distinctBy { it.speaker.personaId }
                .take(MAX_SPEAKERS)
                .map { it.speaker.personaId }
        if (mentioned.isNotEmpty()) return mentioned

        // Without an @, let one member answer. A deterministic rotation avoids the "everyone
        // replies at once" feel and keeps tests independent from wall-clock randomness.
        val seed = (recent.size * 31 + userText.hashCode()).let { if (it < 0) -it else it }
        return listOf(candidates[seed % candidates.size].personaId)
    }

    private data class Mentioned(
        val index: Int,
        val speaker: GroupSpeaker,
    )
}
