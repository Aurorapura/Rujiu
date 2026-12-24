@file:Suppress("ktlint:standard:max-line-length")

package app.rujiu.android.ingest

import app.rujiu.android.ingest.adapter.ImportParser
import app.rujiu.android.ingest.stats.ImportWarningAggregator
import app.rujiu.android.ingest.stats.WarningCollector
import app.rujiu.android.ingest.zip.SafeZip
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.charset.Charset
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ImportRobustnessTest {
    @Test
    fun gbkChineseTextDecodesWithoutMojibake() {
        val original = "时间,发送人,内容\n2026-01-01 10:00,张三,晚上一起吃饭吗\n2026-01-01 10:01,李四,好啊\n"
        val decoded = ImportParser.decodeText(original.toByteArray(Charset.forName("GBK")))
        assertEquals(original, decoded)

        // Pure GBK (no UTF-8 BOM) through the full parser should also yield intact Chinese names/messages.
        val doc = ImportParser.parse("聊天.csv", original.toByteArray(Charset.forName("GBK")))
        val conversation = doc.conversations.single()
        assertTrue(conversation.messages.any { it.text == "晚上一起吃饭吗" })
    }

    @Test
    fun utf8WithAndWithoutBomAndAsciiDecodeExactly() {
        val chinese = "你好，世界！张三和李四在聊天。"
        assertEquals(chinese, ImportParser.decodeText(chinese.toByteArray(Charsets.UTF_8)))
        val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + chinese.toByteArray(Charsets.UTF_8)
        assertEquals(chinese, ImportParser.decodeText(bom))

        val ascii = "Hello world, 2026-01-01 12:30 - plain ASCII only"
        assertEquals(ascii, ImportParser.decodeText(ascii.toByteArray(Charsets.US_ASCII)))
    }

    @Test
    fun utf16BomVariantsDecodeExactly() {
        val original = "张三: 你好 UTF16"
        val le = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + original.toByteArray(Charsets.UTF_16LE)
        val be = byteArrayOf(0xFE.toByte(), 0xFF.toByte()) + original.toByteArray(Charsets.UTF_16BE)
        assertEquals(original, ImportParser.decodeText(le))
        assertEquals(original, ImportParser.decodeText(be))
    }

    @Test
    fun zipWithTwoConversationsKeepsBothCandidatesAndDeduplicates() {
        val chat1 =
            """{"schema":"personachat.import.v1","account":{"id":"me","name":"我"},"chat":{"id":"chat-1","type":"direct","title":"第一个朋友"},"participants":[{"id":"p1","name":"第一个朋友"}],"messages":[{"id":"m1","time":1760000000000,"senderId":"p1","type":"text","text":"第一条"}]}"""
        val chat2 =
            """{"schema":"personachat.import.v1","account":{"id":"me","name":"我"},"chat":{"id":"chat-2","type":"direct","title":"第二个朋友"},"participants":[{"id":"p2","name":"第二个朋友"}],"messages":[{"id":"m1","time":1760000010000,"senderId":"p2","type":"text","text":"第二条"}]}"""
        val zip =
            zipWithCharset(
                mapOf(
                    "chat1.json" to chat1.toByteArray(Charsets.UTF_8),
                    "folder/chat2.json" to chat2.toByteArray(Charsets.UTF_8),
                    "folder/duplicate-of-chat1.json" to chat1.toByteArray(Charsets.UTF_8),
                    "images/a.png" to byteArrayOf(1, 2, 3),
                ),
                Charsets.UTF_8,
            )
        val doc = ImportParser.parse("bundle.zip", zip)
        assertEquals(2, doc.conversations.size)
        assertEquals(setOf("第一个朋友", "第二个朋友"), doc.conversations.map { it.title }.toSet())
        assertTrue(doc.media.containsKey("images/a.png"))
        assertFalse(doc.conversations.any { it.messages.isEmpty() })
    }

    @Test
    fun zipGbkEntryNamesAndUtf8FlagEntryNamesBothWork() {
        val canonical =
            """{"schema":"personachat.import.v1","chat":{"id":"gbk-chat","type":"direct","title":"老王"},"participants":[{"id":"p1","name":"老王"}],"messages":[{"id":"m1","time":1760000000000,"senderId":"p1","type":"text","text":"在吗"}]}"""
        // Charset("GBK") leaves the EFS UTF-8 flag unset so entry names are stored as raw GBK bytes.
        val gbkZip =
            zipWithCharset(
                mapOf("聊天导出/老王.json" to canonical.toByteArray(Charsets.UTF_8)),
                Charset.forName("GBK"),
            )
        val entries = SafeZip.read(gbkZip)
        assertEquals("聊天导出/老王.json", entries.single().name)
        val doc = ImportParser.parse("中文包.zip", gbkZip)
        assertEquals("老王", doc.conversations.single().title)

        // Default ZipOutputStream sets EFS UTF-8 flag: must stay UTF-8 despite GBK fallback charset.
        val utf8Zip = zipWithCharset(mapOf("导出/UTF8名字.json" to canonical.toByteArray(Charsets.UTF_8)), Charsets.UTF_8)
        assertEquals("导出/UTF8名字.json", SafeZip.read(utf8Zip).single().name)
    }

    @Test
    fun hugeWarningsListAggregatesIntoBoundedTopGroups() {
        val templates =
            listOf(
                "消息时间格式异常：第 123 条 time=1760000000000",
                "msgType 未知：localType=99 已保留",
                "昵称缺失，senderName 为空",
                "图片 media 文件缺失",
                "第 45 行解析失败已跳过",
            )
        val warnings = ArrayList<String>(100_000)
        repeat(100_000) { i ->
            warnings += templates[i % templates.size] + " (id=$i)"
        }
        val summary = ImportWarningAggregator.aggregate(warnings, maxGroups = 5)
        assertEquals(100_000, summary.totalCount)
        assertTrue(summary.groups.size <= 5)
        assertEquals(5, summary.groups.size)
        assertTrue(summary.groups.none { it.label.length > 80 })

        // Thousands of distinct free-form templates (non-digit suffixes) must also overflow into a bounded bucket.
        val chaotic =
            (0 until 50_000).map { index ->
                val n = index % 10000
                val s = 'a'.code + (n / 100)
                "罕见字段${'a' + (n % 26)}${s.toChar()}后缀出错了"
            } + (0 until 10_000).map { "独立后缀${'一' + (it % 50)}${'甲' + ((it / 50) % 50)}出了罕见状况" }
        val chaoticSummary = ImportWarningAggregator.aggregate(chaotic, maxGroups = 5)
        assertEquals(60_000, chaoticSummary.totalCount)
        assertTrue(chaoticSummary.groups.size <= 5)
        assertEquals(chaoticSummary.totalCount, chaoticSummary.groups.sumOf { it.count })
    }

    @Test
    fun warningCollectorKeepsFullTotalAndBoundedSamplesAndGroups() {
        val collector = WarningCollector(maxSamples = 200)
        repeat(100_000) { i ->
            collector.add(if (i % 2 == 0) "第 $i 条缺少有效时间，已跳过" else "第 $i 条类型「999」未知，已保留原样。")
        }
        assertEquals(100_000, collector.total)
        assertEquals(200, collector.samples.size)
        assertEquals(2, collector.groups(5).size)
        assertEquals(100_000, collector.groups(5).sumOf { it.count })
    }

    @Test
    fun parserDoesNotMaterialiseOneWarningStringPerBadMessage() {
        val messageCount = 1_000
        val messages =
            (1..messageCount).joinToString(",") { i ->
                """{"id":"m$i","time":${1_760_000_000_000L + i},"senderId":"p1","senderName":"甲","type":"mystery-$i","text":"x"}"""
            }
        val json =
            """{"schema":"personachat.import.v1","account":{"id":"me","name":"我"},"chat":{"id":"chat-warn","type":"direct","title":"告警测试"},"participants":[{"id":"p1","name":"甲"}],"messages":[$messages]}"""
        val conversation = ImportParser.parse("warn.json", json.toByteArray(Charsets.UTF_8)).conversations.single()
        assertEquals(messageCount, conversation.messages.size)
        // Raw samples are bounded, yet the true count and grouped summary remain exact.
        assertTrue(conversation.warnings.size <= 200)
        assertEquals(messageCount, conversation.warningTotal)
        val report =
            app.rujiu.android.ingest.stats.IngestStatsCalculator
                .report(conversation)
        assertEquals(messageCount, report.warningCount)
        assertTrue(report.warningGroups.isNotEmpty() && report.warningGroups.size <= 5)
        assertEquals(messageCount, report.warningGroups.sumOf { it.count })
    }

    private fun zipWithCharset(
        entries: Map<String, ByteArray>,
        charset: Charset,
    ): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out, charset).use { zip ->
            entries.forEach { (name, data) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(data)
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }
}
