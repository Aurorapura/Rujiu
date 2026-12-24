package app.rujiu.android.chat.reply

/** Human-scale pauses between bubbles; never so long that a long reply feels stalled. */
object ReplyRhythm {
    fun delayFor(text: String): Long = (450L + text.codePointCount(0, text.length) * 28L).coerceIn(500L, 2500L)
}
