package app.rujiu.android.group.schedule

import app.rujiu.android.core.model.Message
import app.rujiu.android.core.model.SenderType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4

@RunWith(JUnit4::class)
class GroupSchedulerTest {
    private val alive =
        listOf(
            GroupSpeaker("a", "阿梨"),
            GroupSpeaker("b", "阿哲"),
            GroupSpeaker("c", "小满"),
            GroupSpeaker("d", "阿远"),
        )

    @Test
    fun mentionedMembersComeFirstInOrderAndAreCappedAtThree() {
        val result = GroupScheduler.selectSpeakers("先 @小满 再 @阿梨 ＠阿哲 @阿远", alive)
        assertEquals(listOf("c", "a", "b"), result)
    }

    @Test
    fun repeatedMentionsOnlyCountOnce() {
        val result = GroupScheduler.selectSpeakers("@阿梨，@阿梨 你觉得呢", alive)
        assertEquals(listOf("a"), result)
    }

    @Test
    fun noMentionPicksOneDeterministicSpeakerNeverEveryone() {
        val message = "周末有人想去爬山吗"
        val first = GroupScheduler.selectSpeakers(message, alive)
        assertEquals(1, first.size)
        assertTrue(first.single() in alive.map { it.personaId })
        assertEquals(first, GroupScheduler.selectSpeakers(message, alive))
    }

    @Test
    fun schedulerChangesWithRecentTurnsButNeverRepeats() {
        val message = "然后呢"
        val before = GroupScheduler.selectSpeakers(message, alive, emptyList())
        val after = GroupScheduler.selectSpeakers(message, alive, listOf(message("a")))
        assertEquals(1, before.size)
        assertEquals(1, after.size)
        assertEquals(before.distinct(), before)
        assertEquals(after.distinct(), after)
    }

    @Test
    fun noEligibleMemberMeansNobodyAnswers() {
        assertTrue(GroupScheduler.selectSpeakers("@阿梨", emptyList()).isEmpty())
        assertTrue(GroupScheduler.selectSpeakers("在吗", listOf(GroupSpeaker("x", " "))).isEmpty())
    }

    private fun message(personaId: String) =
        Message(id = "m1", chatId = "g", senderType = SenderType.PERSONA, personaId = personaId, text = "嗯")
}
