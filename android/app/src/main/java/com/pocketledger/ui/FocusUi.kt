package com.pocketledger.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pocketledger.data.ActiveFocus
import com.pocketledger.data.Digits
import com.pocketledger.data.LifeData
import com.pocketledger.data.PlanKind
import com.pocketledger.data.Prayer
import com.pocketledger.data.Repository
import com.pocketledger.notify.AlarmCenter
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.delay

internal val StudyBlue = Color(0xFF1D4B7C)
internal val WorkPurple = Color(0xFF553C9A)

@Composable
private fun rememberMillis(): State<Long> = produceState(System.currentTimeMillis()) {
    while (true) { value = System.currentTimeMillis(); delay(500) }
}

internal fun minutesText(min: Int, lang: String): String {
    val h = min / 60; val m = min % 60
    return if (lang != "ar") listOfNotNull(if (h > 0) "$h h" else null, if (m > 0 || h == 0) "$m min" else null).joinToString(" ")
    else listOfNotNull(if (h > 0) "${Digits.of(h, "ar")} س" else null, if (m > 0 || h == 0) "${Digits.of(m, "ar")} د" else null).joinToString(" ")
}

/** The running timer. Finishes by itself when it reaches zero, even if the app was closed meanwhile. */
@Composable
internal fun RunningFocusCard(repo: Repository, focus: ActiveFocus, lang: String, modifier: Modifier = Modifier) {
    val now by rememberMillis()
    val left = focus.leftSec(now)
    fun finish() {
        val day = Instant.ofEpochMilli(focus.startedAt).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()
        repo.updateLife { it.finishFocus(System.currentTimeMillis(), day) }
    }
    LaunchedEffect(left == 0L) { if (left == 0L) finish() }
    Surface(shape = RoundedCornerShape(Tokens.radiusL), color = if (focus.kind == PlanKind.STUDY) StudyBlue else WorkPurple,
        contentColor = Color.White, modifier = modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 20.dp, vertical = Tokens.spaceL), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(focus.title.ifBlank { loc(lang, "Focus", "تركيز") }, style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(Digits.localize("${left / 60}:${(left % 60).toString().padStart(2, '0')}", lang),
                    style = MaterialTheme.typography.displaySmall)
            }
            Button(onClick = ::finish, colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color(0xFF171B18)),
                modifier = Modifier.heightIn(min = 48.dp)) { Text(loc(lang, "Finish", "إنهاء")) }
        }
    }
}

internal fun startFocus(repo: Repository, kind: String, refId: String?, title: String, minutes: Int) = repo.updateLife {
    val now = System.currentTimeMillis()
    val day = java.time.LocalDate.now().toEpochDay()
    // Starting a new one logs whatever was already running.
    it.finishFocus(now, day).copy(activeFocus = ActiveFocus(kind, refId, title, now, minutes))
}

@Composable
internal fun StartFocusButton(label: String, onDark: Boolean = false, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Button(onClick = onClick, modifier = modifier.heightIn(min = 48.dp),
        colors = if (onDark) ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color(0xFF171B18))
        else ButtonDefaults.buttonColors()) {
        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(Tokens.spaceS))
        Text(label)
    }
}

/** Scrollable form in a dialog, with an optional delete. */
@Composable
internal fun FormSheet(
    title: String, lang: String, canSave: Boolean, onDismiss: () -> Unit, onSave: () -> Unit,
    onDelete: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Tokens.spaceM)) {
                content()
                if (onDelete != null) TextButton(onClick = onDelete, modifier = Modifier.heightIn(min = 48.dp)) {
                    Icon(Icons.Filled.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.width(Tokens.spaceS))
                    Text(S.t("delete", lang), color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = { Button(onClick = onSave, enabled = canSave) { Text(S.t("save", lang)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(S.t("cancel", lang)) } },
    )
}

@Composable
internal fun Field(value: String, label: String, lines: Int = 1, onChange: (String) -> Unit) {
    OutlinedTextField(value, onChange, label = { Text(label) }, singleLine = lines == 1, minLines = lines,
        modifier = Modifier.fillMaxWidth())
}

/** Runs [onReady] once notifications are allowed, asking first where Android requires it. */
@Composable
internal fun rememberNotificationGate(onResult: (Boolean) -> Unit): () -> Unit {
    val ctx = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { onResult(it) }
    return {
        if (AlarmCenter.canNotify(ctx)) onResult(true)
        else if (Build.VERSION.SDK_INT >= 33) launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        else onResult(false)
    }
}

/** One-time offer on Today; either answer puts it away for good. */
@Composable
internal fun AlertsOffer(repo: Repository, life: LifeData, lang: String) {
    if (life.alertsAsked || life.notifyPrayers.isNotEmpty()) return
    val ask = rememberNotificationGate { ok ->
        repo.updateLife { if (ok) it.copy(alertsAsked = true, notifyPrayers = Prayer.all.toSet(), notifyPlan = true) else it.copy(alertsAsked = true) }
    }
    AppCard(Modifier.fillMaxWidth().padding(top = Tokens.spaceM)) {
        Text(loc(lang, "Get prayer and task alerts?", "تحب تنبيهات للصلاة والمهام؟"), style = MaterialTheme.typography.titleSmall)
        Text(loc(lang, "At each prayer, and 10 minutes before anything with a time.", "مع كل صلاة، وقبل أي حاجة ليها ساعة بعشر دقايق."),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = { repo.updateLife { it.copy(alertsAsked = true) } }) { Text(loc(lang, "No thanks", "لا شكرًا")) }
            Button(onClick = ask) { Text(loc(lang, "Turn on", "فعّلها")) }
        }
    }
}
