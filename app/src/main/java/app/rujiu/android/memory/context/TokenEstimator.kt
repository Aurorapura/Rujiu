package app.rujiu.android.memory.context

/**
 * Local, deliberately simple token estimator. It is shown with an "约" in the UI and never
 * replaces the provider's usage numbers. CJK characters count as roughly one token, Latin text
 * is tokenised in four-character runs and whitespace costs nothing.
 */
object TokenEstimator {
    /** Cheap per-message envelope (role markers) charged by the assembler. */
    const val MESSAGE_OVERHEAD = 4

    fun estimate(text: String): Int {
        if (text.isEmpty()) return 0
        var tokens = 0.0
        var asciiRun = 0

        fun flushAscii() {
            if (asciiRun > 0) {
                tokens += kotlin.math.ceil(asciiRun / 4.0)
                asciiRun = 0
            }
        }
        for (ch in text) {
            when {
                ch.isWhitespace() -> {
                    flushAscii()
                }

                ch.code < 128 -> {
                    asciiRun++
                }

                else -> {
                    flushAscii()
                    tokens += if (ch.code in 0x4E00..0x9FFF) 1.0 else 1.5
                }
            }
        }
        flushAscii()
        return tokens.toInt().coerceAtLeast(1)
    }

    fun estimateMessage(text: String): Int = estimate(text) + MESSAGE_OVERHEAD
}
