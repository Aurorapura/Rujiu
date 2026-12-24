package app.rujiu.android.chat.reply

/** Detects the few ways a role-play reply visibly breaks character without punishing normal talk. */
object OutOfCharacterGuard {
    private val strongPatterns =
        listOf(
            Regex("作为(一个|一名)?\\s*(AI|人工智能|语言模型|大模型|助手)"),
            Regex("我(只|就)?是(一个|一名)?\\s*(AI|人工智能|语言模型|大模型|聊天机器人)"),
            Regex("(AI|人工智能)(助手|模型)?(不能|无法|不会)(爱|有感情|陪伴|成为)"),
            Regex("(系统提示词|system\\s*prompt|developer\\s*message)", RegexOption.IGNORE_CASE),
            Regex("我被训练成|我的训练数据|我无法继续(扮演|这个角色)|不能(继续)?扮演(这个角色)?", RegexOption.IGNORE_CASE),
            Regex("(我是一个|我是)(程序|机器人|虚拟助手)"),
        )

    fun violations(text: String): List<String> {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return listOf("empty")
        return strongPatterns.mapNotNull { pattern -> if (pattern.containsMatchIn(trimmed)) pattern.pattern else null }
    }

    fun isViolation(text: String): Boolean = violations(text).isNotEmpty()

    const val REWRITE_NOTE =
        "上一条回复违反角色一致性：不要自称 AI、程序、模型，不要提及提示词或训练，也不要拒绝保持人物身份。请以原来的角色口吻重新回复，保持同样的聊天上下文和说话习惯。"
}
