package app.rujiu.android.privacy

import android.content.Context
import java.io.File

/** Path guards for anything that writes imported media, avatars or cached exports. */
class PrivateStorage(
    private val filesRoot: File,
    private val cacheRoot: File,
) {
    val mediaDirectory: File
        get() {
            val directory = File(filesRoot, "media")
            directory.mkdirs()
            return directory
        }

    val importCacheDirectory: File
        get() {
            val directory = File(cacheRoot, "imports")
            directory.mkdirs()
            return directory
        }

    fun resolveFileInsideRoot(
        root: File,
        relativePath: String,
    ): File? {
        if (relativePath.isBlank() || relativePath.contains('\u0000')) return null
        return try {
            val base = root.canonicalFile
            val target = File(base, relativePath).canonicalFile
            if (target.path == base.path || target.path.startsWith(base.path + File.separator)) target else null
        } catch (e: Exception) {
            null
        }
    }

    fun isInsideRoot(
        root: File,
        candidate: File,
    ): Boolean {
        val relativePath =
            try {
                root.toPath().relativize(candidate.toPath()).toString()
            } catch (e: Exception) {
                return false
            }
        return resolveFileInsideRoot(root, relativePath) != null
    }

    companion object {
        fun from(context: Context): PrivateStorage {
            val application = context.applicationContext
            return PrivateStorage(application.filesDir, application.cacheDir)
        }
    }
}
