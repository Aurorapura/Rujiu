package app.rujiu.android.privacy

import android.util.Log
import app.rujiu.android.core.log.RedactingLogger

/** Thin Android Log facade; every line still passes through RedactingLogger.format. */
object AppLog {
    private const val TAG = "Rujiu"

    fun info(
        event: String,
        fields: Map<String, Any?> = emptyMap(),
    ) {
        runCatching { Log.i(TAG, RedactingLogger.format(event, fields)) }
    }

    fun warn(
        event: String,
        fields: Map<String, Any?> = emptyMap(),
    ) {
        runCatching { Log.w(TAG, RedactingLogger.format(event, fields)) }
    }

    fun error(
        event: String,
        fields: Map<String, Any?> = emptyMap(),
    ) {
        runCatching { Log.e(TAG, RedactingLogger.format(event, fields)) }
    }
}
