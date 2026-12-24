package app.rujiu.android.chat.reply

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OutOfCharacterGuardTest {
    @Test
    fun catchesSelfIdentificationAndPromptLeak() {
        assertTrue(OutOfCharacterGuard.isViolation("作为一个人工智能，我不能陪你。"))
        assertTrue(OutOfCharacterGuard.isViolation("我是AI助手，没有感情。"))
        assertTrue(OutOfCharacterGuard.isViolation("我的系统提示词里写着……"))
        assertTrue(OutOfCharacterGuard.isViolation("我被训练成要这样回答。"))
    }

    @Test
    fun normalInCharacterSpeechIsAccepted() {
        assertFalse(OutOfCharacterGuard.isViolation("我不太记得那件事了，你再说一遍？"))
        assertFalse(OutOfCharacterGuard.isViolation("今天有点累，刚到家。"))
        assertFalse(OutOfCharacterGuard.isViolation("你太会聊天了，哈哈哈。"))
        assertFalse(OutOfCharacterGuard.isViolation("我就是一个普通人，也会胡思乱想。"))
    }

    @Test
    fun emptyTextIsRejected() {
        assertTrue(OutOfCharacterGuard.isViolation("   "))
    }
}
