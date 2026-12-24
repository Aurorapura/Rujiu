package app.rujiu.android.ingest.zip

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.Charset
import java.util.zip.ZipException
import java.util.zip.ZipInputStream

class ZipSafetyException(
    message: String,
) : IllegalArgumentException(message)

data class SafeZipEntry(
    val name: String,
    val bytes: ByteArray,
)

/**
 * Reads the small number of export archives users actually have. It refuses path traversal,
 * absolute paths, duplicate names, encrypted entries, and archives that expand past a fixed
 * budget before they can exhaust memory. There is no filesystem extraction step in this reader.
 */
object SafeZip {
    const val MAX_ENTRIES: Int = 2_000
    const val MAX_ENTRY_BYTES: Long = 80L * 1024 * 1024
    const val MAX_TOTAL_BYTES: Long = 240L * 1024 * 1024
    const val MAX_NAME_LENGTH: Int = 400

    fun read(bytes: ByteArray): List<SafeZipEntry> {
        val entries = LinkedHashMap<String, SafeZipEntry>()
        var total = 0L
        try {
            // Entries with the EFS UTF-8 flag are still decoded as UTF-8 by the JDK; GBK is only
            // the fallback for legacy Windows archives that leave the flag unset.
            ZipInputStream(ByteArrayInputStream(bytes), Charset.forName("GBK")).use { zip ->
                var count = 0
                while (true) {
                    val entry = zip.nextEntry ?: break
                    count += 1
                    if (count > MAX_ENTRIES) throw ZipSafetyException("压缩包内文件过多（超过 $MAX_ENTRIES 项），已拒绝。")
                    val name = validateName(entry.name)
                    val normalizedName = name.trimEnd('/')
                    if (entry.isDirectory) continue
                    if (normalizedName in entries) throw ZipSafetyException("压缩包内有重复路径：$normalizedName")
                    val output = ByteArrayOutputStream()
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    var size = 0L
                    while (true) {
                        val read = zip.read(buffer)
                        if (read < 0) break
                        size += read
                        total += read
                        if (size > MAX_ENTRY_BYTES) throw ZipSafetyException("压缩包内单个文件过大，已拒绝。")
                        if (total > MAX_TOTAL_BYTES) throw ZipSafetyException("压缩包解压后过大，已拒绝。")
                        output.write(buffer, 0, read)
                    }
                    entries[normalizedName] =
                        SafeZipEntry(normalizedName, output.toByteArray())
                            .also { if (it.bytes.size.toLong() > MAX_ENTRY_BYTES) throw ZipSafetyException("压缩包内单个文件过大，已拒绝。") }
                }
            }
        } catch (e: ZipSafetyException) {
            throw e
        } catch (e: ZipException) {
            throw ZipSafetyException("这个 ZIP 已损坏或不是有效的压缩包。")
        } catch (e: IllegalArgumentException) {
            throw ZipSafetyException("压缩包内的路径无效：${e.message ?: "未知原因"}")
        } catch (e: java.io.IOException) {
            throw ZipSafetyException("无法读取压缩包，请确认文件完整后重试。")
        }
        if (entries.isEmpty()) throw ZipSafetyException("压缩包是空的，或者里面没有可读取的文件。")
        return entries.values.toList()
    }

    /** Returns the canonical relative name, or throws with a human readable reason. */
    fun validateName(rawName: String): String {
        if (rawName.isBlank()) throw ZipSafetyException("压缩包内存在空文件名。")
        if (rawName.length > MAX_NAME_LENGTH) throw ZipSafetyException("压缩包内的文件名过长。")
        if (rawName.contains('\u0000')) throw ZipSafetyException("压缩包内文件名包含非法字符。")
        if (rawName.startsWith("/") || rawName.startsWith("\\")) throw ZipSafetyException("压缩包内不允许绝对路径：$rawName")
        if (rawName.contains('\\')) throw ZipSafetyException("压缩包内不允许反斜杠路径：$rawName")
        if (Regex("^[A-Za-z]:").containsMatchIn(rawName)) throw ZipSafetyException("压缩包内不允许盘符路径：$rawName")
        val parts = rawName.split('/').filter { it.isNotEmpty() }
        if (parts.isEmpty()) throw ZipSafetyException("压缩包内存在空路径。")
        if (parts.any { it == "." || it == ".." }) throw ZipSafetyException("压缩包内存在越界路径：$rawName")
        return parts.joinToString("/") + if (rawName.endsWith('/')) "/" else ""
    }

    fun isSafeName(rawName: String): Boolean = runCatching { validateName(rawName) }.isSuccess

    /** Convenience for repeated imports from a user-selected SAF location already copied by caller. */
    fun read(file: File): List<SafeZipEntry> = read(file.readBytes())
}
