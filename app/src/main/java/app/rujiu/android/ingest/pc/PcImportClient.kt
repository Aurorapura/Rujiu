package app.rujiu.android.ingest.pc

import app.rujiu.android.ingest.ui.PickedImportFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.Proxy
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

class PcImportException(
    message: String,
    cause: Throwable? = null,
    val technicalDetail: String? = null,
) : Exception(message, cause)

/** Receives the one-time, LAN-only JSON offer from the Windows companion. */
class PcImportClient(
    private val httpClient: OkHttpClient = defaultHttpClient(),
) {
    suspend fun download(
        link: PcImportLink,
        onProgress: (receivedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> },
    ): PickedImportFile =
        withContext(Dispatchers.IO) {
            val request =
                Request
                    .Builder()
                    .url(link.downloadUrl)
                    .header("Accept", "application/json")
                    .header("User-Agent", "Rujiu-Android/0.1.0")
                    .get()
                    .build()
            try {
                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        throw PcImportException(
                            when (response.code) {
                                410, 404 -> "这个链接已经失效、用过或过期了。请回到电脑助手重新生成二维码。"
                                else -> "电脑助手暂时没能发出文件。请回到电脑重新生成二维码后再试。"
                            },
                            technicalDetail = "HTTP ${response.code}",
                        )
                    }
                    val contentType = response.header("Content-Type").orEmpty()
                    if (!contentType.startsWith("application/json", ignoreCase = true)) {
                        throw PcImportException("电脑返回的不是聊天记录文件。请回到电脑助手重新导出。")
                    }
                    val body = response.body
                    val contentLength = body.contentLength().takeIf { it >= 0L } ?: -1L
                    if (contentLength > MAX_TRANSFER_BYTES) {
                        throw PcImportException("电脑传来的文件太大了，请缩小导出范围后再试。")
                    }
                    val output = ByteArrayOutputStream()
                    body.byteStream().use { input ->
                        val buffer = ByteArray(64 * 1024)
                        var total = 0L
                        onProgress(0L, contentLength)
                        while (true) {
                            coroutineContext.ensureActive()
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count
                            if (total > MAX_TRANSFER_BYTES) {
                                throw PcImportException("电脑传来的文件太大了，请缩小导出范围后再试。")
                            }
                            output.write(buffer, 0, count)
                            onProgress(total, contentLength)
                        }
                    }
                    if (output.size() == 0) throw PcImportException("电脑传来的聊天记录是空的。请重新导出。")
                    PickedImportFile(
                        name = safeFileName(response.header("Content-Disposition")),
                        bytes = output.toByteArray(),
                    )
                }
            } catch (error: PcImportException) {
                throw error
            } catch (error: IOException) {
                throw PcImportException(
                    "连不上电脑。请确认手机和电脑连的是同一个 Wi-Fi，且链接还没过期。",
                    error,
                    technicalDetail = error.javaClass.simpleName,
                )
            }
        }

    companion object {
        private const val MAX_TRANSFER_BYTES = 150L * 1024 * 1024

        fun defaultHttpClient(): OkHttpClient =
            OkHttpClient
                .Builder()
                .connectTimeout(6, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                .callTimeout(45, TimeUnit.SECONDS)
                .followRedirects(false)
                .followSslRedirects(false)
                .proxy(Proxy.NO_PROXY)
                .build()

        private fun safeFileName(header: String?): String {
            val quoted = Regex("filename=\"([^\"]+)\"").find(header.orEmpty())?.groupValues?.get(1) ?: return "电脑传回的聊天记录.json"
            val cleaned =
                quoted
                    .substringAfterLast('/')
                    .substringAfterLast('\\')
                    .trim()
                    .take(100)
            return cleaned.ifEmpty { "电脑传回的聊天记录.json" }
        }
    }
}
