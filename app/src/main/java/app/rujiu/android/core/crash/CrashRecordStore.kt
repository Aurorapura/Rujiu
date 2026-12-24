package app.rujiu.android.core.crash

import kotlinx.serialization.json.Json
import java.io.File

/**
 * Owns the single, small, app-private `filesDir/crash/last-crash.json` file.
 *
 * Every method is best-effort and never throws: a crash record must never be the reason the app
 * crashes again. A corrupt, oversized, unreadable or unparseable file is deleted silently and
 * reported as "no pending crash".
 */
class CrashRecordStore(
    private val root: File,
) {
    val recordFile: File
        get() = File(root, FILE_NAME)

    /** Cheap existence check; does not parse or touch the file contents. */
    fun hasPending(): Boolean = runCatching { recordFile.isFile }.getOrDefault(false)

    /**
     * Returns the pending record if it exists and decodes correctly. Any failure (I/O, parse,
     * absurdly large file, unusable content) clears the record and returns null.
     */
    fun read(): CrashRecord? {
        val file = recordFile
        return try {
            if (!file.isFile) {
                null
            } else {
                val text = file.readText(Charsets.UTF_8)
                if (text.length > MAX_FILE_CHARS) {
                    consume()
                    null
                } else {
                    val decoded = json.decodeFromString(CrashRecord.serializer(), text)
                    if (!decoded.isUsable()) {
                        consume()
                        null
                    } else {
                        CrashSanitizer.sanitize(decoded)
                    }
                }
            }
        } catch (_: Throwable) {
            consume()
            null
        }
    }

    /**
     * Writes [record] atomically-ish through a sibling temp file. Returns false (never throws) if
     * the private directory is unavailable or the write fails; the caller then simply skips the
     * record and lets the previous handler terminate the process as usual.
     */
    fun write(record: CrashRecord): Boolean {
        val tmp = File(root, "$FILE_NAME.tmp")
        return try {
            if (!root.isDirectory && !root.mkdirs() && !root.isDirectory) {
                false
            } else {
                val text = json.encodeToString(CrashRecord.serializer(), CrashSanitizer.sanitize(record))
                tmp.writeText(text, Charsets.UTF_8)
                val target = recordFile
                if (target.exists()) target.delete()
                if (!tmp.renameTo(target)) {
                    tmp.copyTo(target, overwrite = true)
                    tmp.delete()
                }
                target.isFile
            }
        } catch (_: Throwable) {
            try {
                tmp.delete()
            } catch (_: Throwable) {
                // The temp file is best-effort cleanup only.
            }
            false
        }
    }

    /** Deletes the pending record. Idempotent; returns true when nothing remains. */
    fun consume(): Boolean {
        val file = recordFile
        return try {
            !file.exists() || file.delete()
        } catch (_: Throwable) {
            false
        }
    }

    companion object {
        const val DIR_NAME: String = "crash"
        const val FILE_NAME: String = "last-crash.json"

        /** A pending file bigger than this is not a record we produced; treat as corrupt. */
        const val MAX_FILE_CHARS: Int = 64 * 1024

        /** The app-private crash directory under `filesDir`. */
        fun under(filesDir: File): CrashRecordStore = CrashRecordStore(File(filesDir, DIR_NAME))

        private val json =
            Json {
                ignoreUnknownKeys = true
                encodeDefaults = true
                isLenient = false
            }
    }
}
