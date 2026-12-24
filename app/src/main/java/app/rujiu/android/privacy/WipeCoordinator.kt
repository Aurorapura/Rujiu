package app.rujiu.android.privacy

import kotlinx.coroutines.CancellationException
import java.util.concurrent.CopyOnWriteArrayList

/** Central registry for "clear all" cleanup. Clear order is deterministic; every action must be idempotent. */
class WipeCoordinator {
    private val actions = CopyOnWriteArrayList<suspend () -> Unit>()

    fun register(action: suspend () -> Unit) {
        actions += action
    }

    /** Returns true only when every registered action completed. */
    suspend fun clearAll(onFailure: (Throwable) -> Unit = {}): Boolean {
        var ok = true
        for (action in actions.toList()) {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ok = false
                onFailure(e)
            }
        }
        return ok
    }
}
