package app.rujiu.android.core.crash

import android.app.Application
import android.os.Process
import app.rujiu.android.AppIdentity

/**
 * Android wiring for [CrashGuard]: resolves the real app version and supplies a terminating
 * fallback for the (practically unreachable) case where Android has no default handler.
 *
 * Call once from [Application.onCreate]. Installation failures are swallowed by the caller so the
 * recovery feature can never stop the app from launching. No network, no telemetry, no upload.
 */
object CrashHandler {
    fun install(app: Application) {
        val store = CrashRecordStore.under(app.filesDir)
        val (name, code) = readVersion(app)
        CrashGuard.install(
            store = store,
            versionName = name,
            versionCode = code,
            fallback = { _, _ ->
                Process.killProcess(Process.myPid())
                Runtime.getRuntime().halt(10)
            },
        )
    }

    private fun readVersion(app: Application): Pair<String, Long> =
        runCatching {
            @Suppress("DEPRECATION")
            val info = app.packageManager.getPackageInfo(app.packageName, 0)
            val name = info.versionName?.takeIf { it.isNotBlank() } ?: AppIdentity.VERSION_NAME
            Pair(name, info.longVersionCode)
        }.getOrElse { Pair(AppIdentity.VERSION_NAME, 0L) }
}
