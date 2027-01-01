package com.pocketledger

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.pocketledger.data.AiHub
import com.pocketledger.data.Reminders
import com.pocketledger.data.Repository
import com.pocketledger.notify.AlarmCenter
import com.pocketledger.ui.PocketApp

class MainActivity : ComponentActivity() {

    // Widget quick-add deep link ("quick" extra: "expense" / "income").
    private var quickAddType by mutableStateOf<String?>(null)
    private var quickAddNonce by mutableIntStateOf(0)

    // From a notification or the Today widget: a section name, or "ADD" for the add sheet.
    private var openTarget by mutableStateOf<String?>(null)
    private var openNonce by mutableIntStateOf(0)

    // Text shared from another app, waiting to be added to the study file.
    private var sharedText by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) Thread { runCatching { AlarmCenter.sync(applicationContext) } }.start()
        runCatching {
            val repo = Repository.get(this)
            val lang = when (repo.data.value.settings.language) {
                "ar" -> "ar"; "en" -> "en"
                else -> if (resources.configuration.locales[0].language == "ar") "ar" else "en"
            }
            Reminders.maybeNotify(this, repo.data.value, lang)
        }
        // A recreated activity still carries the old intent; do not act on it twice.
        if (savedInstanceState == null) readQuickAdd(intent)
        setContent {
            PocketApp(
                repo = Repository.get(this),
                initialAddType = quickAddType,
                initialAddNonce = quickAddNonce,
                openTarget = openTarget,
                openNonce = openNonce,
                shared = sharedText,
                onSharedDone = { sharedText = null },
            )
        }
    }

    override fun onStart() {
        super.onStart()
        // Off the main thread: it reads the chats file the first time. Does nothing without a mailbox.
        Thread { runCatching { AiHub.get(this).syncNow() } }.start()
    }

    override fun onStop() {
        super.onStop()
        runCatching { Repository.get(this).flush() }
        runCatching { AiHub.get(this).syncNow() }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readQuickAdd(intent)
    }

    private fun readQuickAdd(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND) intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.takeIf { it.isNotBlank() }?.let { sharedText = it }
        intent?.getStringExtra("open")?.let { openTarget = it; openNonce++ }
        val quick = intent?.getStringExtra("quick") ?: return
        if (quick == "expense" || quick == "income" || quick == "transfer") {
            quickAddType = quick
            quickAddNonce++
        }
    }
}
