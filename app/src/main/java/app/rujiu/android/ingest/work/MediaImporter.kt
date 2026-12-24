package app.rujiu.android.ingest.work

import app.rujiu.android.core.util.Ids
import app.rujiu.android.privacy.PrivateStorage
import java.io.File

/**
 * Copies only referenced media into private storage. Names are content hashes, so re-import and
 * duplicate attachments reuse the same file. Originals are read-only inputs and never modified.
 */
class MediaImporter(
    private val storage: PrivateStorage,
) {
    data class Result(
        val mediaBySourcePath: Map<String, String>,
        val missing: List<String>,
        val copied: Int,
        val reused: Int,
    )

    fun import(
        referencedPaths: List<String>,
        available: Map<String, ByteArray>,
    ): Result {
        val normalizedAvailable = available.mapKeys { normalize(it.key).lowercase() }
        val byBaseName = mutableMapOf<String, MutableList<String>>()
        normalizedAvailable.keys.forEach { key ->
            byBaseName.getOrPut(key.substringAfterLast('/')) { mutableListOf() }.add(key)
        }
        val mapping = linkedMapOf<String, String>()
        val missing = mutableListOf<String>()
        var copied = 0
        var reused = 0
        val mediaDirectory = storage.mediaDirectory
        referencedPaths.distinct().forEach { original ->
            val normalized = normalize(original)
            val key =
                normalizedAvailable[normalized.lowercase()]?.let { normalized.lowercase() }
                    ?: normalizedAvailable.keys.firstOrNull {
                        it.endsWith("/" + normalized.lowercase())
                    } ?: byBaseName[normalized.substringAfterLast('/').lowercase()]?.singleOrNull()
            val bytes = key?.let { normalizedAvailable[it] }
            if (bytes == null) {
                missing += original
                return@forEach
            }
            val hash = Ids.sha256Bytes(bytes)
            val target = File(mediaDirectory, hash)
            if (!target.exists() || target.length() != bytes.size.toLong()) {
                target.parentFile?.mkdirs()
                val temp = File(mediaDirectory, "$hash.tmp")
                temp.writeBytes(bytes)
                if (!temp.renameTo(target)) {
                    temp.copyTo(target, overwrite = true)
                    temp.delete()
                }
                copied++
            } else {
                reused++
            }
            mapping[original] = target.absolutePath
        }
        return Result(mapping, missing, copied, reused)
    }

    private fun normalize(path: String): String =
        path
            .replace('\\', '/')
            .trim()
            .removePrefix("./")
            .trimStart('/')
}
