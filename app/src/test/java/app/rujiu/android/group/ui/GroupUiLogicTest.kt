package app.rujiu.android.group.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GroupUiLogicTest {
    @Test
    fun `over limit text is flagged rather than truncated`() {
        val longTitle = "群".repeat(GroupCreateViewModel.MAX_TITLE_LENGTH + 2)
        assertEquals("超出最多 40 字", GroupUiLogic.lengthError(longTitle, GroupCreateViewModel.MAX_TITLE_LENGTH))
        assertEquals("超出最多 40 字", GroupUiLogic.titleError(longTitle))
        assertNull(GroupUiLogic.lengthError("周五小聚", 40))
    }

    @Test
    fun `create canSubmit rejects over-limit fields and too few members`() {
        val longTitle = "群".repeat(41)
        assertFalse(GroupUiLogic.canSubmitCreate(longTitle, "", 2, busy = false))
        assertFalse(GroupUiLogic.canSubmitCreate("周五小聚", "场".repeat(601), 2, busy = false))
        assertFalse(GroupUiLogic.canSubmitCreate("周五小聚", "", 1, busy = false))
        assertTrue(GroupUiLogic.canSubmitCreate("周五小聚", "", 2, busy = false))
        assertFalse(GroupUiLogic.canSubmitCreate("周五小聚", "", 2, busy = true))
    }

    @Test
    fun `settings dirty flag tracks unsaved edits so save stays disabled when clean`() {
        assertFalse(GroupUiLogic.isSettingsDirty("小群", "周末", setOf("a", "b"), "小群", "周末", setOf("b", "a")))
        assertTrue(GroupUiLogic.isSettingsDirty("小群改", "周末", setOf("a", "b"), "小群", "周末", setOf("a", "b")))
        assertTrue(GroupUiLogic.isSettingsDirty("小群", "周末", setOf("a"), "小群", "周末", setOf("a", "b")))
    }

    @Test
    fun `insertMention appends mention with space without duplicating`() {
        assertEquals("@阿明 ", GroupUiLogic.insertMention("", "阿明"))
        assertEquals("你好 @阿明 ", GroupUiLogic.insertMention("你好 ", "阿明"))
        assertEquals("@阿明 你好 @阿明 ", GroupUiLogic.insertMention("@阿明 你好 ", "阿明"))
    }

    @Test
    fun `round outcome never claims delivered and warns on partial failure`() {
        val clean = summarizeGroupRoundOutcome(sentBubbles = 2, failedSpeakerNames = emptyList())
        assertNull(clean.notice)
        assertFalse(clean.isWarning)
        assertFalse(clean.partialFailure)

        val partial = summarizeGroupRoundOutcome(sentBubbles = 1, failedSpeakerNames = listOf("小林"))
        assertTrue(partial.isWarning)
        assertTrue(partial.partialFailure)
        assertTrue(partial.notice!!.contains("部分消息未发出"))
        assertTrue(partial.notice.contains("小林"))
    }
}
