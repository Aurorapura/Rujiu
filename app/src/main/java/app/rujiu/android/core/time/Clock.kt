package app.rujiu.android.core.time

/** Injectable wall clock. All persisted times are UTC milliseconds. */
fun interface Clock {
    fun nowMs(): Long
}

object SystemClock : Clock {
    override fun nowMs(): Long = System.currentTimeMillis()
}
