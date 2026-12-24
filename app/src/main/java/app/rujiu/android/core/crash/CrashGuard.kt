package app.rujiu.android.core.crash

/**
 * Process-wide installation of the uncaught-exception recorder. Pure JVM (java.lang.Thread only)
 * so chaining and idempotency can be tested on the host.
 *
 * The installed handler is deliberately a thin wrapper: write one small record (best effort),
 * then hand the ORIGINAL Thread/Throwable to the previous default handler exactly once. It never
 * swallows the exception and never prevents the process from exiting.
 */
object CrashGuard {
    /**
     * Wraps the current default handler once. Calling again is a no-op that returns the already
     * installed [CrashUncaughtExceptionHandler], so the previous handler is never double-wrapped.
     */
    @Synchronized
    fun install(
        store: CrashRecordStore,
        versionName: String,
        versionCode: Long,
        previous: Thread.UncaughtExceptionHandler? = Thread.getDefaultUncaughtExceptionHandler(),
        clock: () -> Long = System::currentTimeMillis,
        fallback: ((Thread, Throwable) -> Unit)? = null,
    ): Thread.UncaughtExceptionHandler {
        val delegate = previous ?: Thread.getDefaultUncaughtExceptionHandler()
        if (delegate is CrashUncaughtExceptionHandler) return delegate
        val handler =
            CrashUncaughtExceptionHandler(
                store = store,
                versionName = versionName,
                versionCode = versionCode,
                previous = delegate,
                clock = clock,
                fallback = fallback,
            )
        Thread.setDefaultUncaughtExceptionHandler(handler)
        return handler
    }
}

/**
 * Records the failure, then delegates to [previous] (typically Android's KillApplicationHandler).
 * If there is no previous handler, [fallback] is used when supplied; otherwise the throwable is
 * rethrown so the JVM still reports it and the thread still dies.
 */
class CrashUncaughtExceptionHandler(
    private val store: CrashRecordStore,
    private val versionName: String,
    private val versionCode: Long,
    private val previous: Thread.UncaughtExceptionHandler?,
    private val clock: () -> Long = System::currentTimeMillis,
    private val fallback: ((Thread, Throwable) -> Unit)? = null,
) : Thread.UncaughtExceptionHandler {
    override fun uncaughtException(
        thread: Thread,
        throwable: Throwable,
    ) {
        // This is a crash path: absolutely nothing here may prevent delegation below.
        try {
            val record =
                CrashSanitizer.fromThrowable(
                    thread = thread,
                    throwable = throwable,
                    occurredAtMillis = clock(),
                    versionName = versionName,
                    versionCode = versionCode,
                )
            store.write(record)
        } catch (_: Throwable) {
            // Best effort only. The previous handler still gets the original crash.
        }

        if (previous != null) {
            previous.uncaughtException(thread, throwable)
        } else if (fallback != null) {
            fallback(thread, throwable)
        } else {
            throw throwable
        }
    }
}
