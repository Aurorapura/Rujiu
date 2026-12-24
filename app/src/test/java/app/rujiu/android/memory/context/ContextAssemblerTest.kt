package app.rujiu.android.memory.context

import app.rujiu.android.core.model.MemoryItem
import app.rujiu.android.core.model.Message
import app.rujiu.android.core.model.SenderType
import app.rujiu.android.core.model.Summary
import app.rujiu.android.gateway.ModelCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4

@RunWith(JUnit4::class)
class ContextAssemblerTest {
    private val assembler = ContextAssembler()

    @Test
    fun tokenEstimatorCountsCjkAndAsciiWithoutPretendingToBeExact() {
        assertTrue(TokenEstimator.estimate("你好") >= 2)
        assertEquals(1, TokenEstimator.estimate("abcd"))
        assertTrue(TokenEstimator.estimate("hello world") > 0)
        assertEquals(TokenEstimator.estimate("abc") + TokenEstimator.MESSAGE_OVERHEAD, TokenEstimator.estimateMessage("abc"))
        assertTrue(TokenEstimator.estimate("中文").let { it > TokenEstimator.estimate("ab") })
    }

    @Test
    fun outputReserveIsAtLeastFifteenPercentAnd512() {
        assertEquals(4916, ContextBudget.outputReserve(32_768))
        assertEquals(512, ContextBudget.outputReserve(1_000))
        assertEquals(512, ContextBudget.outputReserve(100))
        assertEquals(1000 - 100 - 5, ContextBudget.available(1000, 100, 5))
        assertEquals(ModelCatalog.DEFAULT_CONTEXT_WINDOW, ContextInput(systemPrompt = "x").windowTokens)
    }

    @Test
    fun l1IsNeverTrimmedAndIsAlwaysFirst() {
        val prompt = "规则".repeat(100)
        val out =
            assembler.assemble(
                ContextInput(
                    systemPrompt = prompt,
                    windowTokens = 1000,
                    outputReserve = 100,
                    memories = listOf(memory("m1", "用户喜欢喝美式")),
                ),
            )
        assertEquals(prompt, out.messages.first().content)
        assertEquals("system", out.messages.first().role)
        assertEquals(TokenEstimator.estimateMessage(prompt), out.layers.l1)
        assertEquals(out.usedTokens, out.layers.total)
    }

    @Test
    fun l1OverBudgetFailsWithActionableMessage() {
        val error =
            runCatching {
                assembler.assemble(ContextInput(systemPrompt = "长".repeat(2000), windowTokens = 1000, outputReserve = 100))
            }.exceptionOrNull()
        assertTrue(error is ContextBudgetException)
        assertTrue(error!!.message!!.contains("记住的聊天长度"))
        assertTrue(error.message!!.contains("精简人物背景资料"))
    }

    @Test
    fun trimmingHappensInL5L2L3L4OrderAndOrderIsRestoredInRequest() {
        val input =
            ContextInput(
                systemPrompt = "你是阿梨。",
                windowTokens = 1000,
                outputReserve = 100,
                retrieved = (1..3).map { RetrievedSnippet("r$it", "片段$it", "相关的旧话".repeat(20)) },
                memories = (1..3).map { memory("m$it", "长期记忆".repeat(20), updatedAt = it.toLong()) },
                summary = Summary("c", "s1", "更早对话摘要".repeat(120), updatedAt = 1),
                recent = (1..30).map { message("recent$it", SenderType.SELF, "最近消息".repeat(10)) },
            )
        val out = assembler.assemble(input)
        assertEquals(listOf("L5", "L2", "L3", "L4"), out.trimmed)
        assertTrue(out.layers.l5 > 0 && out.layers.l2 > 0 && out.layers.l3 > 0 && out.layers.l4 > 0)
        assertTrue(out.layers.l2 <= ContextBudget.memoryCap(1000))
        assertTrue(out.layers.l5 <= ContextBudget.retrievalCap(1000))
        assertTrue(out.usedTokens <= out.availableTokens)

        val memoryAt = out.messages.indexOfFirst { it.content.startsWith(ContextAssembler.MEMORY_PREFIX) }
        val summaryAt = out.messages.indexOfFirst { it.content.startsWith(ContextAssembler.SUMMARY_PREFIX) }
        val recentAt = out.messages.indexOfFirst { it.role == "user" || it.role == "assistant" }
        val retrievalAt = out.messages.indexOfFirst { it.content.startsWith(ContextAssembler.RETRIEVAL_PREFIX) }
        assertTrue(memoryAt in 1 until summaryAt)
        assertTrue(summaryAt < recentAt)
        assertTrue(recentAt < retrievalAt)
        assertEquals("recent30", out.recentMessageIds.last())
        assertTrue("recent1" !in out.recentMessageIds)
        assertTrue(out.retrieved.size < input.retrieved.size)
    }

    @Test
    fun recentMessagesAreKeptAsLiteralSuffixAndRolesAlternate() {
        val msgs =
            listOf(
                message("a1", SenderType.SELF, "今晚吃什么"),
                message("a2", SenderType.PERSONA, "火锅吧"),
                message("a3", SenderType.SELF, "走"),
            )
        val out =
            assembler.assemble(
                ContextInput(systemPrompt = "你是阿梨。", windowTokens = 32_768, recent = msgs),
            )
        assertEquals(listOf("a1", "a2", "a3"), out.recentMessageIds)
        assertEquals(listOf("user", "assistant", "user"), out.messages.takeLast(3).map { it.role })
        assertEquals(listOf("今晚吃什么", "火锅吧", "走"), out.messages.takeLast(3).map { it.content })
        assertTrue(out.trimmed.isEmpty())
    }

    private fun memory(
        id: String,
        text: String,
        updatedAt: Long = 1,
    ) = MemoryItem(id = id, personaId = "p1", text = text, updatedAt = updatedAt, createdAt = updatedAt)

    private fun message(
        id: String,
        senderType: SenderType,
        text: String,
    ) = Message(id = id, chatId = "chat", senderType = senderType, text = text, senderName = "阿梨")
}
