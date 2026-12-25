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
            )
        }
    }

    override fun onStop() {
        super.onStop()
        runCatching { Repository.get(this).flush() }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readQuickAdd(intent)
    }

    private fun readQuickAdd(intent: Intent?) {
        intent?.getStringExtra("open")?.let { openTarget = it; openNonce++ }
        val quick = intent?.getStringExtra("quick") ?: return
        if (quick == "expense" || quick == "income" || quick == "transfer") {
            quickAddType = quick
            quickAddNonce++
        }
    }
}
