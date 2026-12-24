package app.rujiu.android.ingest

import app.rujiu.android.ingest.adapter.ImportErrorFormatter
import app.rujiu.android.ingest.model.ImportFormatException
import kotlinx.serialization.SerializationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImportErrorFormatterTest {
    @Test
    fun serializationExceptionNeverLeaksSchemaJsonOffsetOrPathsIntoMainReason() {
        val rawMessage =
            """Unexpected JSON token at offset 1837: Expected class discriminator 'type' at path $.messages[42] in schema personachat.import.v1 msgType=3, file C:\Users\someone\Documents\export.json"""
        val info = ImportErrorFormatter.fromThrowable(SerializationException(rawMessage), "export.json")

        for (forbidden in listOf("personachat", "{", "offset", "msgType", "SerializationException", "C:\\")) {
            assertFalse("reason must not contain $forbidden: ${info.reason}", info.reason.contains(forbidden))
            assertFalse("suggestion must not contain $forbidden", info.suggestion.contains(forbidden))
        }
        assertEquals("文件内容不完整，可能没导出完。", info.reason)
        assertTrue(info.suggestion.isNotBlank())
        assertTrue(info.technicalDetail != null && info.technicalDetail!!.isNotBlank())
        assertTrue(info.technicalDetail!!.length <= ImportErrorFormatter.MAX_TECHNICAL_CHARS)
        assertFalse(info.technicalDetail!!.contains("C:\\Users"))
    }

    @Test
    fun importFormatExceptionWithTechnicalSchemaDetailKeepsHumanSummaryAndBoundedDetail() {
        val error =
            ImportFormatException(
                message = "这份文件的格式和常见导出格式对不上，不在支持范围内。",
                technicalDetail = "schema=personachat.import.v1 offset=512 " + "x".repeat(1_000),
            )
        val info = ImportErrorFormatter.fromThrowable(error, "weird.json")
        assertFalse(info.reason.contains("personachat"))
        assertTrue(info.reason.length <= 60)
        assertTrue(info.technicalDetail!!.length <= ImportErrorFormatter.MAX_TECHNICAL_CHARS)
    }

    @Test
    fun corruptZipMapsToZipSpecificAdvice() {
        val info =
            ImportErrorFormatter.fromThrowable(
                ImportFormatException("压缩包打不开，可能已损坏或包含不安全的路径。", "ZipException: unexpected EOF"),
                "bad.zip",
            )
        assertTrue(info.reason.contains("压缩包"))
        assertTrue(info.suggestion.contains("ZIP"))
    }
}
