package app.rujiu.android.persona

import app.rujiu.android.core.error.AppErrorKind
import app.rujiu.android.core.model.MemoryItem
import app.rujiu.android.core.model.MemoryScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonaEditingLogicTest {
    @Test
    fun formatLinesForEditKeepsEveryItemVerbatim() {
        assertEquals("", formatLinesForEdit(emptyList()))
        assertEquals("第一句\n第二句", formatLinesForEdit(listOf("第一句", "第二句")))
        assertEquals(
            listOf("第一句", "  带缩进的第二句  "),
            formatLinesForEdit(listOf("第一句", "  带缩进的第二句  ")).split("\n"),
        )
    }

    @Test
    fun rawDraftTypingDoesNotLoseEntersOrSpacesBeforeSave() {
        // Simulates keystrokes in a multi-line editor: trailing newline, blank line, trailing spaces.
        var draft = formatLinesForEdit(listOf("先睡啦", "晚安"))
        assertEquals("先睡啦\n晚安", draft)

        draft += "\n"
        assertEquals("先睡啦\n晚安\n", draft)
        draft += "\n"
        assertEquals("先睡啦\n晚安\n\n", draft)
        draft += "  刚"
        assertEquals("先睡啦\n晚安\n\n  刚", draft)

        // Nothing is trimmed or collapsed while typing.
        assertEquals("先睡啦\n晚安\n\n  刚", draft)

        // Only on save do blank lines and surrounding spaces collapse.
        assertEquals(listOf("先睡啦", "晚安", "刚"), parseLinesForSave(draft))
    }

    @Test
    fun parseLinesForSaveHandlesWindowsLineEndingsAndBlankInput() {
        assertEquals(emptyList<String>(), parseLinesForSave(""))
        assertEquals(emptyList<String>(), parseLinesForSave(" \n\n  \r\n "))
        assertEquals(listOf("甲", "乙", "丙"), parseLinesForSave(" 甲\r\n乙\n\n丙  \n"))
    }

    @Test
    fun listDraftsRoundTripAndApplyOnlyOnSave() {
        val profile =
            PersonaProfile(
                name = "阿梨",
                aliases = listOf("梨梨"),
                typicalQuotes = listOf("你先睡，我盯着。"),
            )
        val initial = listDraftsFromProfile(profile)
        assertEquals("梨梨", initial.aliases)

        val edited = initial.withField(PersonaListDraftField.TypicalQuotes, "第一句\n\n第二句  ")
        assertEquals("第一句\n\n第二句  ", edited[PersonaListDraftField.TypicalQuotes])

        val merged = applyListDrafts(profile, edited)
        assertEquals(listOf("第一句", "第二句"), merged.typicalQuotes)
        assertEquals(listOf("梨梨"), merged.aliases)
        assertEquals("阿梨", merged.name)
    }

    @Test
    fun summariesAreShortAndHumanReadableWithoutMachineStats() {
        val profile =
            PersonaProfile(
                personality = "嘴硬心软，特别护短。\n后面还有很长的一段话解释为什么护短",
                speakingStyle = "短句",
                typicalQuotes = listOf("  别熬夜了，快去睡觉。  "),
            )
        val summary = personaListSummary(profile)
        assertEquals("嘴硬心软，特别护短", summary)
        assertTrue((summary?.length ?: 99) <= 31)

        assertEquals("${profile.personality.trim()} 短句", personaHomeSummary(profile))
        assertEquals("“别熬夜了，快去睡觉。”", styleSubtitleFor(profile))
        assertNull(personaListSummary(PersonaProfile(name = "无名")))
    }

    @Test
    fun modalityLabelsNeverLeakRawEnglishIdentifiers() {
        assertEquals("语音", modalityLabel("voice_audio"))
        assertEquals("图片", modalityLabel("IMAGE"))
        assertNull(modalityLabel("unknown_binary_chunk"))
        assertNull(unsupportedModalityLabel("binary_packet_xyz"))
        assertEquals("语音还没转成文字，这次没听", unsupportedModalityLabel("语音消息"))
    }

    @Test
    fun friendlyGenerationErrorsContainNoRawCodesOrEnglishJargon() {
        for (kind in AppErrorKind.entries) {
            val message = friendlyGenerationError(kind)
            assertTrue(message.isNotBlank())
            assertFalse("error message leaked Latin letters: $message", message.any { it in 'A'..'Z' || it in 'a'..'z' })
            assertFalse(message.contains("token", ignoreCase = true))
        }
    }

    @Test
    fun memoryFilterAndLabelsUsePlainChinese() {
        val ownPersona = MemoryItem(id = "m1", personaId = "p1", scope = MemoryScope.PERSONA, text = "不吃香菜", updatedAt = 10)
        val ownChat = MemoryItem(id = "m2", chatId = "c1", scope = MemoryScope.CHAT, text = "约好周五见面", updatedAt = 20)
        val otherPersona = MemoryItem(id = "m3", personaId = "p2", scope = MemoryScope.PERSONA, text = "别人的记忆", updatedAt = 30)
        val global = MemoryItem(id = "m4", scope = MemoryScope.GLOBAL, text = "全局记忆", updatedAt = 40)

        val filtered = filterMemoriesForPersona(listOf(ownPersona, ownChat, otherPersona, global), "p1", "c1")
        assertEquals(listOf("m2", "m1"), filtered.map { it.id })

        val noChat = filterMemoriesForPersona(listOf(ownPersona, ownChat), "p1", null)
        assertEquals(listOf("m1"), noChat.map { it.id })

        assertEquals("日常", memoryCategoryLabel("general"))
        assertEquals("喜好", memoryCategoryLabel("preference"))
        assertNull(memoryCategoryLabel("custom_internal_code"))
        assertEquals("关于 TA", memoryScopeLabel(MemoryScope.PERSONA))
        assertEquals("这段聊天", memoryScopeLabel(MemoryScope.CHAT))
    }

    @Test
    fun promptCustomizationStoreTracksFlagPerPersona() {
        val store = InMemoryPromptCustomizationStore()
        assertFalse(store.isCustomized("p1"))
        store.setCustomized("p1", true)
        assertTrue(store.isCustomized("p1"))
        assertFalse(store.isCustomized("p2"))
        store.setCustomized("p1", false)
        assertFalse(store.isCustomized("p1"))
        store.setCustomized("p1", true)
        store.clear("p1")
        assertFalse(store.isCustomized("p1"))
    }
}
