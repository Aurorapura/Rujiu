package app.rujiu.android.memory.data

import android.content.Context
import androidx.core.content.edit

/** Small local switch only; the real memories and edits live in the encrypted database. */
class MemorySettings(
    context: Context,
) {
    private val prefs = context.applicationContext.getSharedPreferences("rujiu_memory", Context.MODE_PRIVATE)

    fun autoMemoryEnabled(): Boolean = prefs.getBoolean("auto_memory_enabled", true)

    fun setAutoMemoryEnabled(enabled: Boolean) {
        prefs.edit { putBoolean("auto_memory_enabled", enabled) }
    }

    fun reset() {
        prefs.edit { clear() }
    }
}
