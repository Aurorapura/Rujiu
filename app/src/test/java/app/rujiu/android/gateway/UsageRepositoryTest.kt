package app.rujiu.android.gateway

import app.rujiu.android.core.model.UsageKind
import app.rujiu.android.core.model.UsageRecord
import app.rujiu.android.core.time.Clock
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class UsageRepositoryTest {
    private val tempDirs = mutableListOf<File>()

    @After
    fun tearDown() {
        tempDirs.forEach { it.deleteRecursively() }
    }

    private fun newStorageFile(): File {
        val dir = Files.createTempDirectory("rujiu-usage-test").toFile()
        tempDirs.add(dir)
        return File(dir, "usage_ledger.json")
    }

    @Test
    fun `records and estimated flags survive a fresh repository instance`() {
        val file = newStorageFile()
        var now = 1_700_000_000_000L
        var idSeq = 0
        val first =
            UsageRepository(
                clock = Clock { now },
                idFactory = { "usage_${++idSeq}" },
                storageFile = file,
            )
        first.record(
            GatewayUsageEvent(
                purpose = GatewayPurpose.CHAT,
                usage = GatewayUsage(promptTokens = 1200, completionTokens = 300, totalTokens = 1500),
                model = "deepseek-chat",
                chatId = "chat_a",
            ),
        )
        now += 60_000L
        first.record(
            GatewayUsageEvent(
                purpose = GatewayPurpose.MEMORY,
                usage = GatewayUsage(promptTokens = 800, completionTokens = 200, totalTokens = 1000, estimated = true),
                model = "deepseek-chat",
            ),
        )

        val reloaded =
            UsageRepository(
                clock = Clock { now },
                idFactory = { "usage_${++idSeq}" },
                storageFile = file,
            )

        assertEquals(2, reloaded.records.value.size)
        val summary = reloaded.summary()
        assertEquals(2, summary.callCount)
        assertEquals(2000, summary.promptTokens)
        assertEquals(500, summary.completionTokens)
        assertEquals(2500, summary.totalTokens)
        assertTrue(reloaded.isEstimated("usage_2"))
        assertFalse(reloaded.isEstimated("usage_1"))
        assertTrue(file.exists())
    }

    @Test
    fun `period filtering and kind breakdown only count matching records`() {
        val file = newStorageFile()
        val monthStart = 1_700_000_000_000L
        val repo = UsageRepository(storageFile = file)
        repo.add(
            UsageRecord(
                id = "old",
                chatId = "chat_a",
                kind = UsageKind.CHAT,
                promptTokens = 100,
                completionTokens = 50,
                totalTokens = 150,
                createdAt = monthStart - 1,
            ),
        )
        repo.add(
            UsageRecord(
                id = "recent_chat",
                chatId = "chat_a",
                kind = UsageKind.CHAT,
                promptTokens = 200,
                completionTokens = 100,
                totalTokens = 300,
                createdAt = monthStart + 10_000,
            ),
            estimated = true,
        )
        repo.add(
            UsageRecord(
                id = "recent_sched",
                chatId = "chat_b",
                kind = UsageKind.SCHEDULING,
                promptTokens = 40,
                completionTokens = 10,
                totalTokens = 50,
                createdAt = monthStart + 20_000,
            ),
        )

        val monthSummary = repo.summary(sinceMs = monthStart)
        assertEquals(2, monthSummary.callCount)
        assertEquals(350, monthSummary.totalTokens)

        val monthByKind = repo.summaryByKind(sinceMs = monthStart)
        assertEquals(300, monthByKind[UsageKind.CHAT]?.totalTokens)
        assertEquals(50, monthByKind[UsageKind.SCHEDULING]?.totalTokens)
        assertFalse(monthByKind.containsKey(UsageKind.SUMMARY))
    }

    @Test
    fun `clear and clearChat persist removals`() {
        val file = newStorageFile()
        val repo = UsageRepository(storageFile = file)
        repo.add(UsageRecord(id = "r1", chatId = "chat_a", totalTokens = 10, createdAt = 1L), estimated = true)
        repo.add(UsageRecord(id = "r2", chatId = "chat_b", totalTokens = 20, createdAt = 2L))

        repo.clearChat("chat_a")
        val afterChatClear =
            UsageRepository(storageFile = file)
        assertEquals(listOf("r2"), afterChatClear.records.value.map { it.id })
        assertTrue(afterChatClear.estimatedIds.value.isEmpty())

        afterChatClear.clear()
        val afterFullClear = UsageRepository(storageFile = file)
        assertTrue(afterFullClear.records.value.isEmpty())
        assertEquals(0, afterFullClear.summary().callCount)
    }
}
