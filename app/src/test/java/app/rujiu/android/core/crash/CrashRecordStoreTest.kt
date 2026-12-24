package app.rujiu.android.core.crash

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CrashRecordStoreTest {
    @get:Rule
    val temp = TemporaryFolder()

    private fun store() = CrashRecordStore.under(temp.root)

    private fun sample(
        message: String = "读取本地数据时出错",
        stackTrace: String = "java.lang.IllegalStateException: 读取本地数据时出错\n\tat app.rujiu.android.Foo.bar(Foo.kt:42)",
    ) = CrashRecord(
        occurredAtMillis = 1_700_000_000_000L,
        threadName = "main",
        exceptionClass = "java.lang.IllegalStateException",
        message = message,
        stackTrace = stackTrace,
        appVersionName = "1.2.0",
        appVersionCode = 12L,
    )

    @Test
    fun `no crash file means no recovery and consume is harmless`() {
        val store = store()
        assertFalse(store.hasPending())
        assertNull(store.read())
        assertEquals(CrashRecoveryDecision.Continue, CrashRecoveryPolicy.decide(store))
        assertTrue(store.consume())
        assertFalse(store.hasPending())
        assertFalse(File(temp.root, CrashRecordStore.DIR_NAME).exists())
    }

    @Test
    fun `write then read round trips every recorded field`() {
        val store = store()
        assertTrue(store.write(sample()))
        assertTrue(store.hasPending())
        val record = store.read()
        assertNotNull(record)
        record!!
        assertEquals(1_700_000_000_000L, record.occurredAtMillis)
        assertEquals("main", record.threadName)
        assertEquals("java.lang.IllegalStateException", record.exceptionClass)
        assertEquals("读取本地数据时出错", record.message)
        assertTrue(record.stackTrace.contains("Foo.kt:42"))
        assertEquals("1.2.0", record.appVersionName)
        assertEquals(12L, record.appVersionCode)
        assertTrue(CrashRecoveryPolicy.decide(store) is CrashRecoveryDecision.Show)
    }

    @Test
    fun `only the primary action consumes the pending record`() {
        val store = store()
        assertTrue(store.write(sample()))
        // Reading / showing the page does not consume anything.
        assertNotNull(store.read())
        assertNotNull(store.read())
        assertTrue(store.hasPending())
        assertTrue(store.consume())
        assertFalse(store.hasPending())
        assertNull(store.read())
        assertEquals(CrashRecoveryDecision.Continue, CrashRecoveryPolicy.decide(store))
        // Idempotent second consume.
        assertTrue(store.consume())
    }

    @Test
    fun `a later crash overwrites the pending record with the latest one`() {
        val store = store()
        assertTrue(store.write(sample(message = "first failure")))
        assertTrue(store.write(sample(message = "second failure")))
        assertEquals("second failure", store.read()?.message)
    }

    @Test
    fun `secrets are already scrubbed on disk before read time`() {
        val store = store()
        val record =
            sample(
                message = "request failed Bearer disk-token-123 api_key=disk-leak sk-abcdefgh12345678",
                stackTrace = "java.lang.IllegalStateException: https://api.example.com/v1?token=disk-query-secret\n\tat Foo.bar(Foo.kt:42)",
            )
        assertTrue(store.write(record))
        val onDisk = store.recordFile.readText(Charsets.UTF_8)
        listOf("disk-token-123", "disk-leak", "sk-abcdefgh12345678", "disk-query-secret").forEach { secret ->
            assertFalse("leaked $secret on disk", onDisk.contains(secret))
        }
        assertTrue(onDisk.contains("[REDACTED]"))
        val readBack = store.read()!!
        assertFalse(readBack.message.contains("disk-leak"))
        assertFalse(readBack.stackTrace.contains("disk-query-secret"))
    }

    @Test
    fun `a hand edited or older record is re-sanitized and re-bounded on read`() {
        val dir = File(temp.root, CrashRecordStore.DIR_NAME).apply { mkdirs() }
        val file = File(dir, CrashRecordStore.FILE_NAME)
        val hugeStack = (1..500).joinToString("\\n") { "at Foo.bar(Foo.kt:$it) api_key=edited-leak-$it" }
        file.writeText(
            """{"occurredAtMillis":1700000000000,"threadName":"worker","exceptionClass":"java.lang.RuntimeException","message":"api_key=edited-leak Bearer edited-token-123","stackTrace":"$hugeStack","appVersionName":"1.2.0","appVersionCode":12}""",
            Charsets.UTF_8,
        )
        val record = store().read()
        assertNotNull(record)
        record!!
        assertFalse(record.message.contains("edited-leak"))
        assertFalse(record.message.contains("edited-token-123"))
        assertFalse(record.stackTrace.contains("edited-leak"))
        assertTrue(record.message.length <= CrashSanitizer.MAX_MESSAGE_CHARS)
        assertTrue(record.stackTrace.length <= CrashSanitizer.MAX_STACK_TRACE_CHARS)
    }

    @Test
    fun `corrupt json is cleaned silently`() {
        val dir = File(temp.root, CrashRecordStore.DIR_NAME).apply { mkdirs() }
        val file = File(dir, CrashRecordStore.FILE_NAME)
        file.writeText("{ this is not json", Charsets.UTF_8)
        val store = store()
        assertNull(store.read())
        assertFalse(file.exists())
        assertFalse(store.hasPending())
        assertEquals(CrashRecoveryDecision.Continue, CrashRecoveryPolicy.decide(store))
    }

    @Test
    fun `empty or unusable json is cleaned silently`() {
        val dir = File(temp.root, CrashRecordStore.DIR_NAME).apply { mkdirs() }
        val file = File(dir, CrashRecordStore.FILE_NAME)
        file.writeText("{}", Charsets.UTF_8)
        val store = store()
        assertNull(store.read())
        assertFalse(file.exists())

        file.writeText("", Charsets.UTF_8)
        assertNull(store.read())
        assertFalse(file.exists())
    }

    @Test
    fun `an oversized file is discarded without being decoded`() {
        val dir = File(temp.root, CrashRecordStore.DIR_NAME).apply { mkdirs() }
        val file = File(dir, CrashRecordStore.FILE_NAME)
        file.writeText("x".repeat(CrashRecordStore.MAX_FILE_CHARS + 1), Charsets.UTF_8)
        val store = store()
        assertNull(store.read())
        assertFalse(file.exists())
    }

    @Test
    fun `an unwritable location returns false and never throws`() {
        val blocker = temp.newFile("not-a-directory")
        val broken = CrashRecordStore(blocker)
        assertFalse(broken.write(sample()))
        assertFalse(broken.hasPending())
        assertNull(broken.read())
        assertEquals(CrashRecoveryDecision.Continue, CrashRecoveryPolicy.decide(broken))
        assertTrue(broken.consume())
    }
}
