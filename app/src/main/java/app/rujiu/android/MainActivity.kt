package app.rujiu.android

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import app.rujiu.android.proactive.ProactiveNotifier

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as RujiuApplication).container
        if (savedInstanceState == null) handleOpenChat(intent)
        setContent { RujiuRoot(container) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleOpenChat(intent)
    }

    private fun handleOpenChat(intent: Intent?) {
        if (intent == null) return
        val container = (application as RujiuApplication).container
        val extra = intent.getStringExtra(ProactiveNotifier.EXTRA_CHAT_ID)
        val linked =
            if (intent.data?.scheme == "rujiu" && intent.data?.host == "chat") {
                intent.data?.lastPathSegment
            } else {
                null
            }
        val chatId = extra?.takeIf { it.isNotBlank() } ?: linked?.takeIf { it.isNotBlank() }
        if (chatId != null) container.pendingChatId.value = chatId
    }
}
