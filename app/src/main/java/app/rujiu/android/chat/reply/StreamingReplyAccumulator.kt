package app.rujiu.android.chat.reply

/** Collects SSE text deltas until the reply is complete, then applies the same parser as non-stream. */
class StreamingReplyAccumulator {
    private val buffer = StringBuilder()

    val rawText: String
        get() = buffer.toString()

    fun append(delta: String) {
        buffer.append(delta)
    }

    fun snapshot(): List<ReplyDraft> = ReplyProtocolParser.parse(buffer.toString())

    fun finish(): List<ReplyDraft> = ReplyProtocolParser.parse(buffer.toString())

    fun reset() {
        buffer.setLength(0)
    }
}
