package app.rujiu.android.core.crash

/** What the root should show before anything else on a normal launch. */
sealed interface CrashRecoveryDecision {
    /** A pending crash record exists: show the recovery page, ahead of onboarding or the shell. */
    data class Show(
        val record: CrashRecord,
    ) : CrashRecoveryDecision

    /** Nothing pending (or the file was unreadable/corrupt and has been cleaned up). */
    data object Continue : CrashRecoveryDecision
}

/**
 * Startup precedence, kept pure and testable: a readable pending crash ALWAYS wins over the
 * normal startup state machine if and only if the recovery page is acknowledged by the user.
 * There is no time-based auto-dismiss and no "skip" path.
 */
object CrashRecoveryPolicy {
    fun decide(store: CrashRecordStore): CrashRecoveryDecision =
        store.read()?.let { CrashRecoveryDecision.Show(it) } ?: CrashRecoveryDecision.Continue
}
