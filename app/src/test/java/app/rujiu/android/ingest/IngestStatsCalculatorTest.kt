package app.rujiu.android.ingest

import app.rujiu.android.core.model.MessageKind
import app.rujiu.android.ingest.model.NormalizedConversation
import app.rujiu.android.ingest.model.NormalizedMessage
import app.rujiu.android.ingest.model.NormalizedParticipant
import app.rujiu.android.ingest.stats.IngestStatsCalculator
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

class IngestStatsCalculatorTest {
    private val zone = ZoneId.of("Asia/Shanghai")

    private fun time(text: String): Long =
        java.time.OffsetDateTime
            .parse(text)
            .toInstant()
            .toEpochMilli()

    private val messages =
        listOf(
            NormalizedMessage("m1", "a", "甲", time("2026-12-17T02:00:30+08:00"), MessageKind.TEXT, "你好 😀"),
            NormalizedMessage("m2", "b", "乙", time("2026-12-17T02:01:00+08:00"), MessageKind.TEXT, "好的"),
            NormalizedMessage("m3", "b", "乙", time("2026-12-17T02:01:10+08:00"), MessageKind.TEXT, "嗯"),
            NormalizedMessage("m4", "a", "甲", time("2026-12-17T03:00:00+08:00"), MessageKind.TEXT, "😀"),
        )

    @Test
    fun histogramsCanBeSerializedWithoutTreeMapPolymorphismFailure() {
        val stats = IngestStatsCalculator.compute("chat-1", messages, zone)
        val hours = Json.decodeFromString<Map<Int, Int>>(stats.hourHistogramJson)
        val weekdays = Json.decodeFromString<Map<Int, Int>>(stats.weekdayHistogramJson)
        assertEquals(3, hours[2])
        assertEquals(1, hours[3])
        assertEquals(4, weekdays[4])
        assertTrue(stats.replyLatencyMedianMs != null)
        assertTrue(stats.avgMessageLength > 0)
    }

    @Test
    fun reportCountsMessagesAndParticipants() {
        val conversation =
            NormalizedConversation(
                sourceTool = "weflow",
                stableKey = "chat-1",
                title = "陌生人一号",
                kind = app.rujiu.android.core.model.ChatKind.DIRECT,
                participants = listOf(NormalizedParticipant("a", "甲"), NormalizedParticipant("b", "乙")),
                messages = messages,
                selfId = "a",
            )
        val report = IngestStatsCalculator.report(conversation, zone = zone)
        assertEquals(4, report.totalMessages)
        assertEquals(mapOf("TEXT" to 4), report.kindCounts)
        assertEquals(2, report.totalParticipants)
        assertNotNull(report.topParticipants.firstOrNull { it.name == "甲" })
        assertTrue(report.topEmojis.isNotEmpty())
    }

    @Test
    fun totalParticipantsIsNotCappedAtTenAndWarningsAreGrouped() {
        val groupMessages =
            (1..45).map { index ->
                NormalizedMessage(
                    sourceId = "gm$index",
                    senderId = "u$index",
                    senderName = "成员$index",
                    timeMs = time("2026-12-18T10:00:00+08:00") + index * 1000L,
                    kind = MessageKind.TEXT,
                    text = "大家好",
                )
            }
        val conversation =
            NormalizedConversation(
                sourceTool = "weflow",
                stableKey = "group-1",
                title = "45 人群",
                kind = app.rujiu.android.core.model.ChatKind.GROUP,
                participants = (1..45).map { NormalizedParticipant("u$it", "成员$it") },
                messages = groupMessages,
                selfId = "u1",
                warnings = listOf("第 1 条时间格式异常", "第 2 条时间格式异常", "msgType=999 未知类型"),
            )
        val report = IngestStatsCalculator.report(conversation, zone = zone)
        assertEquals(45, report.totalParticipants)
        assertEquals(10, report.topParticipants.size)
        assertEquals(3, report.warningCount)
        assertEquals(2, report.warningGroups.size)
        assertEquals(3, report.warningGroups.sumOf { it.count })
    }
}
