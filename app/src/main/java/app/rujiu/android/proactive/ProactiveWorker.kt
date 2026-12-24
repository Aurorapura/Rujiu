package app.rujiu.android.proactive

import android.content.Context
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import app.rujiu.android.AppContainer
import app.rujiu.android.RujiuApplication
import app.rujiu.android.chat.reply.ReplyProtocolParser
import app.rujiu.android.core.model.Chat
import app.rujiu.android.core.model.ChatKind
import app.rujiu.android.core.model.ChatMember
import app.rujiu.android.core.model.Message
import app.rujiu.android.core.model.MessageKind
import app.rujiu.android.core.model.Persona
import app.rujiu.android.gateway.GatewayMessage
import app.rujiu.android.gateway.GatewayPurpose
import app.rujiu.android.gateway.ModelCatalog
import app.rujiu.android.group.context.GroupContextAssembler
import app.rujiu.android.group.schedule.GroupScheduler
import app.rujiu.android.group.schedule.GroupSpeaker
import app.rujiu.android.memory.context.ContextAssembler
import app.rujiu.android.memory.context.ContextBudgetException
import app.rujiu.android.memory.context.ContextInput
import app.rujiu.android.persona.PersonaProfile
import app.rujiu.android.persona.PersonaProfileCodec
import app.rujiu.android.persona.SystemPromptBuilder
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * One proactive ping. The worker is deliberately self-contained: after a process death it opens the
 * same encrypted database, re-checks every gate, generates at most one persona message and then
 * schedules the next unique slot from the updated state.
 */
class ProactiveWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val chatId = inputData.getString(KEY_CHAT_ID) ?: return Result.failure()
        val container = (applicationContext as RujiuApplication).container
        if (container.wiping.get()) return Result.success()
        return try {
            runProactive(container, chatId)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: ContextBudgetException) {
            if (container.wiping.get()) return Result.success()
            // The context no longer fits. Do not spam retries; the chat screen explains how to widen it.
            container.proactiveScheduler.schedule(chatId)
            Result.success()
        } catch (_: Exception) {
            if (container.wiping.get()) return Result.success()
            if (runAttemptCount < MAX_ATTEMPTS - 1) {
                Result.retry()
            } else {
                container.proactiveScheduler.schedule(chatId)
                Result.failure()
            }
        }
    }

    private suspend fun runProactive(
        container: AppContainer,
        chatId: String,
    ): Result {
        val dao = container.database.rujiuDao()
        val chat = dao.getChat(chatId) ?: return Result.success()
        val repository = container.proactiveRepository
        val scheduler = container.proactiveScheduler
        val settings = repository.settingsFor(chat)
        val nowMs = System.currentTimeMillis()
        val apiKey = container.settingsRepository.apiKey()
        val gate =
            ProactiveGate.evaluate(
                nowMs = nowMs,
                settings = settings,
                state = repository.stateFor(chatId),
                globalEnabled = repository.isGlobalEnabled(),
                hasApiKey = !apiKey.isNullOrBlank(),
                networkAvailable = networkAvailable(),
                silent = isSilent(),
            )
        if (gate !is ProactiveGateResult.Allow) {
            scheduler.schedule(chatId)
            return Result.success()
        }
        if (apiKey.isNullOrBlank()) {
            scheduler.schedule(chatId)
            return Result.success()
        }

        val members = dao.members(chatId).filter { it.isAlive }
        if (members.isEmpty()) {
            scheduler.schedule(chatId)
            return Result.success()
        }
        val personaId =
            if (chat.kind == ChatKind.GROUP) {
                GroupScheduler
                    .selectSpeakers(
                        userText = "",
                        alive = members.map { GroupSpeaker(it.personaId, it.displayName) },
                        recent = dao.messages(chatId),
                    ).firstOrNull()
            } else {
                members.firstOrNull()?.personaId
            } ?: run {
                scheduler.schedule(chatId)
                return Result.success()
            }
        val member = members.firstOrNull { it.personaId == personaId } ?: return Result.success()
        val persona = dao.getPersona(personaId) ?: return Result.success()

        val drafts = generate(container, chat, persona, member, nowMs)
        if (container.wiping.get()) return Result.success()
        if (drafts.isEmpty()) {
            scheduler.schedule(chatId)
            return Result.success()
        }

        var latest: Message? = null
        for (draft in drafts) {
            latest =
                container.chatRepository.savePersonaMessage(
                    chatId = chatId,
                    personaId = personaId,
                    text = draft.text,
                    senderName = member.displayName,
                    proactive = true,
                )
        }
        latest?.let { message ->
            container.proactiveNotifier.notifyProactive(
                chatId = chatId,
                title = member.displayName,
                body = message.text,
            )
        }
        repository.recordProactive(chatId, nowMs)
        scheduler.schedule(chatId)
        return Result.success()
    }

    private suspend fun generate(
        container: AppContainer,
        chat: Chat,
        persona: Persona,
        member: ChatMember,
        nowMs: Long,
    ): List<app.rujiu.android.chat.reply.ReplyDraft> {
        val dao = container.database.rujiuDao()
        val config = container.settingsRepository.config.value
        val apiKey = container.settingsRepository.apiKey() ?: return emptyList()
        val recent = dao.messages(chat.id).takeLast(40)
        val summary = dao.getSummary(chat.id)
        val memories = container.memoryRepository.forContext(setOf(persona.id), chat.id)
        val trigger =
            recent
                .lastOrNull { it.kind == MessageKind.TEXT }
                ?.text
                ?.take(40)
                .orEmpty()
        val retrieved = container.memorySearch.search(chat.id, trigger, 4)
        val window = ModelCatalog.contextWindow(config.model)
        val messages = ArrayList<GatewayMessage>()
        if (chat.kind == ChatKind.GROUP) {
            messages +=
                GroupContextAssembler().assemble(
                    personaPrompt = promptFor(persona),
                    speakerId = persona.id,
                    speakerName = member.displayName,
                    chat = chat,
                    members = dao.members(chat.id).filter { it.isAlive },
                    memories = memories,
                    summary = summary,
                    retrieved = retrieved,
                    recent = recent,
                    windowTokens = window,
                )
        } else {
            messages +=
                ContextAssembler()
                    .assemble(
                        ContextInput(
                            systemPrompt = promptFor(persona),
                            memories = memories,
                            summary = summary,
                            recent = recent,
                            retrieved = retrieved,
                            windowTokens = window,
                        ),
                    ).messages
        }
        messages += GatewayMessage("user", proactiveInstruction(nowMs))
        val response =
            container.gatewayPolicy.complete(
                config = config,
                apiKey = apiKey,
                messages = messages,
                purpose = GatewayPurpose.PROACTIVE,
                chatId = chat.id,
            )
        return ReplyProtocolParser
            .parse(response.content)
            .filter { it.text.isNotBlank() }
            .take(3)
    }

    private fun promptFor(persona: Persona): String {
        if (persona.systemPrompt.isNotBlank()) return persona.systemPrompt
        val profile = PersonaProfileCodec.decode(persona.profileJson) ?: PersonaProfile()
        return SystemPromptBuilder.build(profile, persona.name)
    }

    private fun proactiveInstruction(nowMs: Long): String {
        val time =
            DateTimeFormatter
                .ofPattern("M月d日 HH:mm", Locale.SIMPLIFIED_CHINESE)
                .withZone(ZoneId.systemDefault())
                .format(Instant.ofEpochMilli(nowMs))
        return "【主动消息】现在是 $time。没有新的用户消息，你想起了对方，想自然地说句话。" +
            "请只根据你的档案、记忆、摘要和最近对话来判断，像微信聊天一样口语、简短。" +
            "不要提到系统、提示词、记忆、摘要或检索，不要道歉说打扰，不要像任务提醒。" +
            "按约定只输出 JSON：{\"messages\":[{\"text\":\"…\"}]}，1–3 条，每条不超过 60 字。"
    }

    private fun networkAvailable(): Boolean {
        val manager = applicationContext.getSystemService(ConnectivityManager::class.java) ?: return false
        val network = manager.activeNetwork ?: return false
        val capabilities = manager.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun isSilent(): Boolean {
        val audio = applicationContext.getSystemService(AudioManager::class.java) ?: return false
        return audio.ringerMode != AudioManager.RINGER_MODE_NORMAL
    }

    companion object {
        const val KEY_CHAT_ID = "chat_id"
        const val MAX_ATTEMPTS = 3
    }
}
