@file:Suppress("ktlint:standard:max-line-length")

package app.rujiu.android.ingest

import app.rujiu.android.core.model.ChatKind
import app.rujiu.android.core.model.MessageKind
import app.rujiu.android.ingest.adapter.ImportParser
import app.rujiu.android.ingest.detect.FormatDetector
import app.rujiu.android.ingest.model.ImportFormat
import app.rujiu.android.ingest.model.ImportFormatException
import app.rujiu.android.ingest.zip.SafeZip
import app.rujiu.android.ingest.zip.ZipSafetyException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class IngestParserTest {
    private val canonical =
        """
        {
          "schema": "personachat.import.v1",
          "account": {"id": "me", "name": "我"},
          "chat": {"id": "chat-a", "type": "direct", "title": "张三"},
          "participants": [{"id": "p1", "name": "张三", "remark": "老张"}],
          "messages": [
            {"id": "m2", "time": 1760000005000, "senderId": "me", "type": "image", "media": "images/a.png"},
            {"id": "m1", "time": 1760000000000, "senderId": "p1", "type": "text", "text": "吃了吗"},
            {"id": "m3", "time": 1760000008000, "senderId": "p1", "type": "future_noise", "text": "新的类型", "payload": {"x": 1}}
          ]
        }
        """.trimIndent()

    @Test
    fun canonicalJsonNormalizesStableFields() {
        val doc = ImportParser.parse("export.txt", canonical.toByteArray())
        assertEquals(ImportFormat.CANONICAL_JSON_V1, doc.format)
        val c = doc.conversations.single()
        assertEquals("chat-a", c.stableKey)
        assertEquals(ChatKind.DIRECT, c.kind)
        assertEquals("me", c.selfId)
        assertEquals(3, c.messages.size)
        assertEquals(listOf("m1", "m2", "m3"), c.messages.map { it.sourceId })
        assertEquals(MessageKind.IMAGE, c.messages[1].kind)
        assertEquals("images/a.png", c.messages[1].mediaPath)
        assertEquals(MessageKind.UNKNOWN, c.messages[2].kind)
        assertEquals("future_noise", c.messages[2].rawType)
        assertTrue(c.messages[2].payloadJson!!.contains("payload"))
        assertEquals("老张", c.participants.first { it.id == "p1" }.remark)
    }

    @Test
    fun canonicalWithoutAccountRequiresUserSelection() {
        val text = canonical.replace("\"account\": {\"id\": \"me\", \"name\": \"我\"},", "")
        val c = ImportParser.parse("a.json", text.toByteArray()).conversations.single()
        assertNull(c.selfId)
        assertTrue(c.warnings.any { it.contains("选择") })
    }

    @Test
    fun everyCanonicalMessageKindSurvives() {
        val types =
            listOf(
                "text",
                "image",
                "sticker",
                "voice",
                "video",
                "file",
                "link",
                "location",
                "transfer",
                "red_packet",
                "call",
                "system",
                "merged_forward",
                "unknown",
            )
        val messageLines =
            types
                .mapIndexed {
                    i,
                    t,
                    ->
                    """{"id":"z$i","time":${1760000000000 + i},"senderId":"p1","type":"$t","text":"第${t}类"}"""
                }.joinToString(",")
        val doc = """{"schema":"personachat.import.v1","account":{"id":"me","name":"我"},"chat":{"id":"kinds","type":"group","title":"群"},"participants":[{"id":"p1","name":"甲"}],"messages":[$messageLines]}"""
        val c = ImportParser.parse("kinds.json", doc.toByteArray()).conversations.single()
        assertEquals(14, c.messages.size)
        assertEquals(
            types.size,
            c.messages
                .map { it.kind }
                .distinct()
                .size,
        )
        assertEquals(ChatKind.GROUP, c.kind)
    }

    @Test
    fun noSilentZeroAndBadSchemaAreErrors() {
        val empty = """{"schema":"personachat.import.v1","chat":{"id":"x"},"messages":[]}"""
        try {
            ImportParser.parse("empty.json", empty.toByteArray())
            fail("expected error")
        } catch (e: ImportFormatException) {
            assertTrue(e.message!!.contains("0 条") || e.message!!.contains("空数组"))
        }
        try {
            ImportParser.parse("x.json", """{"schema":"something.else","messages":[]}""".toByteArray())
            fail("expected error")
        } catch (e: ImportFormatException) {
            assertTrue(e.message!!.contains("支持"))
        }
    }

    @Test
    fun weflowEnvelopeDetectedByContentAndSecondsNormalized() {
        val text =
            """
            {"schema":"weflow-message/v1","source":"weflow-cli","messages":[
              {"localId":11,"serverId":"9001","localType":1,"createTime":1760000000,"isSend":0,"senderUsername":"wxid_other","senderName":"老王","parsedContent":"吃了么"},
              {"localId":12,"localType":3,"createTime":1760000005,"isSend":1,"parsedContent":"[图片]","media":"images/b.png"},
              {"localId":13,"localType":47,"createTime":1760000009,"isSend":0,"senderUsername":"wxid_other","senderName":"老王","parsedContent":"[表情]"}
            ]}
            """.trimIndent()
        assertEquals(ImportFormat.WEFLOW_JSON, FormatDetector.detect("not-really.md", text).format)
        val c = ImportParser.parse("wf.json", text.toByteArray()).conversations.single()
        assertEquals("weflow", c.sourceTool)
        assertEquals("__self__", c.selfId)
        assertEquals(1760000000000L, c.messages.first().timeMs)
        assertEquals(MessageKind.IMAGE, c.messages[1].kind)
        assertEquals("images/b.png", c.messages[1].mediaPath)
        assertEquals(MessageKind.STICKER, c.messages[2].kind)
    }

    @Test
    fun weflowV1SenderDisplayAndLongLocalTypesAreSupported() {
        val text =
            """
            {"schema":"weflow-message/v1","source":"weflow-cli","messages":[
              {"localId":1,"localType":244813135921,"createTime":1760000100,"isSend":0,"senderUsername":"wxid_other","senderDisplay":"陌生人一号","messageType":"other","parsedContent":"[引用] 你好 ｜ 引：在吗"},
              {"localId":2,"localType":25769803825,"createTime":1760000101,"isSend":0,"senderUsername":"wxid_other","senderDisplay":"陌生人一号","messageType":"other","parsedContent":"[文件] 示例.apk"},
              {"localId":3,"localType":1,"createTime":1760000102,"isSend":1,"senderUsername":"wxid_self","senderDisplay":"","messageType":"text","parsedContent":"嗯"}
            ]}
            """.trimIndent()
        val c = ImportParser.parse("陌生人一号.json", text.toByteArray()).conversations.single()
        assertEquals("weflow", c.sourceTool)
        assertEquals("wxid_self", c.selfId)
        assertEquals(MessageKind.TEXT, c.messages[0].kind)
        assertEquals(MessageKind.FILE, c.messages[1].kind)
        assertEquals("陌生人一号", c.participants.first { it.id == "wxid_other" }.name)
        assertEquals("我", c.participants.first { it.id == "wxid_self" }.name)
        assertEquals("wxid_self", c.messages[2].senderId)
    }

    @Test
    fun weflowWithoutTalkerKeepsStableIdentityAcrossRenamedFiles() {
        val text =
            """
            {"schema":"weflow-message/v1","source":"weflow-cli","messages":[
              {"localId":1,"localType":1,"createTime":1760000100,"isSend":0,"senderUsername":"wxid_peer","senderDisplay":"老王","messageType":"text","parsedContent":"在吗"},
              {"localId":2,"localType":1,"createTime":1760000102,"isSend":1,"senderUsername":"wxid_self","senderDisplay":"","messageType":"text","parsedContent":"在"}
            ]}
            """.trimIndent()
        val a = ImportParser.parse("wxid_peer_messages.json", text.toByteArray()).conversations.single()
        val b = ImportParser.parse("rujiu-export.json", text.toByteArray()).conversations.single()
        assertEquals("wxid_peer", a.stableKey)
        assertEquals(a.stableKey, b.stableKey)
        assertEquals("老王", a.title)
        assertEquals("wxid_self", a.selfId)
    }

    @Test
    fun realWeflowExportSmokeWhenAvailable() {
        val path = System.getenv("WEFLOW_REAL_EXPORT") ?: return
        val file = java.io.File(path)
        val c = ImportParser.parse(file.name, file.readBytes()).conversations.single()
        assertEquals("weflow", c.sourceTool)
        assertTrue(c.messages.size >= 400)
        assertTrue(c.participants.any { it.name == "陌生人一号" })
        assertNotNull(c.selfId)
        assertTrue(c.messages.none { it.kind == MessageKind.UNKNOWN })
        assertEquals("陌生人一号", c.title)
    }

    @Test
    fun chatlogArrayIsDetectedAndImported() {
        val text =
            """
            [{"localId":1,"talker":"wxid_friend","talkerName":"朋友","isSender":0,"createTime":1760000100,"msgType":1,"content":"在吗"},
             {"localId":2,"isSender":1,"createTime":1760000104,"msgType":1,"content":"在"},
             {"localId":3,"isSender":0,"createTime":1760000110,"msgType":34,"content":"[语音]"}]
            """.trimIndent()
        assertEquals(ImportFormat.CHATLOG_JSON, FormatDetector.detect("chat.txt", text).format)
        val c = ImportParser.parse("chat.txt", text.toByteArray()).conversations.single()
        assertEquals("chatlog", c.sourceTool)
        assertEquals("朋友", c.title)
        assertEquals(MessageKind.VOICE, c.messages.last().kind)
        assertEquals("__self__", c.selfId)
    }

    @Test
    fun csvWithBomAndQuotedContentWorks() {
        val text = "\uFEFFtime,sender,isSelf,type,content\r\n1760000200,我,1,text,\"你好，世界\"\r\n1760000201,小王,0,text,早\r\n"
        val detection = FormatDetector.detect("chat.csv", text)
        assertEquals(ImportFormat.TABLE_TEXT, detection.format)
        val c = ImportParser.parse("chat.csv", text.toByteArray()).conversations.single()
        assertEquals(2, c.messages.size)
        assertEquals("你好，世界", c.messages.first().text)
        assertEquals("__self__", c.selfId)
    }

    @Test
    fun zipReadsInnerExportAndMedia() {
        val zip = zipOf(mapOf("export/chat.json" to canonical.toByteArray(), "export/images/a.png" to byteArrayOf(1, 2, 3)))
        val doc = ImportParser.parse("export.zip", zip)
        assertEquals(ImportFormat.CANONICAL_JSON_V1, doc.format)
        assertEquals(
            3,
            doc.conversations
                .single()
                .messages.size,
        )
        assertTrue(doc.media.containsKey("export/images/a.png"))
    }

    @Test
    fun zipRejectsTraversalAndCorruptArchives() {
        try {
            SafeZip.read(zipOf(mapOf("../evil.txt" to "x".toByteArray())))
            fail("expected traversal rejection")
        } catch (e: ZipSafetyException) {
            assertTrue(e.message!!.contains("越界") || e.message!!.contains("路径"))
        }
        try {
            SafeZip.read(byteArrayOf(0x50, 0x4b, 0x03, 0x04, 0x00, 0x01, 0x02))
            fail("expected corrupt rejection")
        } catch (e: ZipSafetyException) {
            assertNotNull(e.message)
        }
        assertEquals("folder/a.txt", SafeZip.validateName("folder/a.txt"))
        assertTrue(!SafeZip.isSafeName("/etc/passwd"))
        assertTrue(!SafeZip.isSafeName("a/../../b"))
    }

    private fun zipOf(entries: Map<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            entries.forEach { (name, data) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(data)
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }
}
