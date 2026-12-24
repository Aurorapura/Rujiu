package app.rujiu.android.core.crash

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CrashGuardTest {
    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun `install wraps the default handler once writes a sanitized record and delegates once`() {
        val original = Thread.getDefaultUncaughtExceptionHandler()
        var delegated = 0
        var delegatedThread: Thread? = null
        var delegatedThrowable: Throwable? = null
        val delegate =
            Thread.UncaughtExceptionHandler { thread, error ->
                delegated++
                delegatedThread = thread
                delegatedThrowable = error
            }
        try {
            Thread.setDefaultUncaughtExceptionHandler(delegate)
            val store = CrashRecordStore.under(temp.root)
            val first = CrashGuard.install(store, "1.2.0", 12L, clock = { 1_700_000_000_000L })
            assertTrue(first is CrashUncaughtExceptionHandler)
            assertSame(first, Thread.getDefaultUncaughtExceptionHandler())

            // A second install must not wrap our handler again.
            val second = CrashGuard.install(store, "1.2.0", 12L)
            assertSame(first, second)
            assertSame(first, Thread.getDefaultUncaughtExceptionHandler())

            val worker = Thread("worker-7")
            val crash = IllegalStateException("boom Bearer tok-abcdef api_key=leak-me")
            first.uncaughtException(worker, crash)

            assertEquals(1, delegated)
            assertSame(worker, delegatedThread)
            assertSame(crash, delegatedThrowable)
            val record = store.read()
            assertNotNull(record)
            record!!
            assertEquals(1_700_000_000_000L, record.occurredAtMillis)
            assertEquals("worker-7", record.threadName)
            assertEquals("java.lang.IllegalStateException", record.exceptionClass)
            assertEquals("1.2.0", record.appVersionName)
            assertEquals(12L, record.appVersionCode)
            assertTrue(record.message.contains("boom"))
            assertFalse(record.message.contains("tok-abcdef"))
            assertFalse(record.message.contains("leak-me"))
            assertFalse(record.stackTrace.contains("tok-abcdef"))
            assertFalse(record.stackTrace.contains("leak-me"))
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(original)
        }
    }

    @Test
    fun `handler still delegates when the record cannot be written`() {
        val blocker = temp.newFile("blocked")
        val store = CrashRecordStore(blocker)
        var delegated = 0
        val handler =
            CrashUncaughtExceptionHandler(
                store = store,
                versionName = "1.2.0",
                versionCode = 12L,
                previous = Thread.UncaughtExceptionHandler { _, _ -> delegated++ },
                clock = { 1_000L },
            )
        handler.uncaughtException(Thread("worker"), IllegalStateException("boom"))
        assertEquals(1, delegated)
        assertFalse(store.hasPending())
    }

    @Test
    fun `with no previous handler the fallback runs so the crash is never swallowed`() {
        val store = CrashRecordStore.under(temp.root)
        var fallbackCalls = 0
        var fallbackThread: Thread? = null
        var fallbackThrowable: Throwable? = null
        val handler =
            CrashUncaughtExceptionHandler(
                store = store,
                versionName = "1.2.0",
                versionCode = 12L,
                previous = null,
                clock = { 1_000L },
                fallback = { thread, error ->
                    fallbackCalls++
                    fallbackThread = thread
                    fallbackThrowable = error
                },
            )
        val error = IllegalStateException("boom")
        val thread = Thread("worker")
        handler.uncaughtException(thread, error)
        assertEquals(1, fallbackCalls)
        assertSame(thread, fallbackThread)
        assertSame(error, fallbackThrowable)
        assertNotNull(store.read())
    }

    @Test
    fun `a hostile throwable still produces a record and still delegates`() {
        val store = CrashRecordStore.under(temp.root)
        var delegated = 0
        val handler =
            CrashUncaughtExceptionHandler(
                store = store,
                versionName = "1.2.0",
                versionCode = 12L,
                previous = Thread.UncaughtExceptionHandler { _, _ -> delegated++ },
                clock = { 1_000L },
            )
        val hostile =
            object : RuntimeException("placeholder") {
                override val message: String?
                    get() = throw IllegalStateException("message getter exploded")

                override fun toString(): String = "chat body must never be persisted"
            }
        handler.uncaughtException(Thread("worker"), hostile)
        assertEquals(1, delegated)
        val record = store.read()
        assertNotNull(record)
        assertFalse(record!!.stackTrace.contains("chat body"))
        assertFalse(record.message.contains("placeholder"))
    }
}
