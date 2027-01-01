package com.pocketledger.ui

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PersistableBundle
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.pocketledger.data.*

private const val GUIDE = "https://github.com/OmarAhmed03/pocketledger/tree/main/mailbox"

internal fun Context.copyText(text: String, secret: Boolean = false) {
    val clip = ClipData.newPlainText("My Companion", text)
    if (secret && Build.VERSION.SDK_INT >= 33) clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
    getSystemService(ClipboardManager::class.java)?.setPrimaryClip(clip)
}

internal fun Context.openPage(url: String) { runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } }

private fun keyPage(p: ChatProvider) = when (p) {
    ChatProvider.CLAUDE -> "https://platform.claude.com/settings/keys"
    ChatProvider.CHATGPT -> "https://platform.openai.com/api-keys"
    ChatProvider.GEMINI -> "https://aistudio.google.com/apikey"
}

/** Rough cost of 20 messages a day, from the prices of 1 January 2027. */
private fun costs(p: ChatProvider, lang: String) = when (p) {
    ChatProvider.CLAUDE -> loc(lang, "About \$0.4 a month on Light, \$17 on Strong", "حوالي ٠٫٤ \$ في الشهر للخفيف، و١٧ \$ للقوي")
    ChatProvider.CHATGPT -> loc(lang, "About \$0.4 a month on Light, \$8 on Strong", "حوالي ٠٫٤ \$ في الشهر للخفيف، و٨ \$ للقوي")
    ChatProvider.GEMINI -> loc(lang, "Free up to a daily limit. On the free plan Google uses what you write to improve its products", "مجاني بحد يومي. وفي المجاني Google بتستخدم كلامك في تحسين منتجاتها")
}

@Composable
internal fun LinksScreen(hub: AiHub, lang: String, onBack: () -> Unit) {
    val ready by hub.ready.collectAsState()
    var editing by remember { mutableStateOf<ChatProvider?>(null) }
    LazyColumn(Modifier.fillMaxSize().imePadding(), contentPadding = PaddingValues(Tokens.spaceL), verticalArrangement = Arrangement.spacedBy(Tokens.spaceS)) {
        item { LifeHeader(loc(lang, "Links and keys", "الربط والمفاتيح"), lang = lang, onBack = onBack) }
        item { SectionHeader(loc(lang, "Chat inside the app", "الشات جوه التطبيق")) }
        item { GroupCard { ChatProvider.entries.forEachIndexed { i, p ->
            if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            val on = p in ready
            LifeRow(if (on) Icons.Filled.CheckCircle else Icons.Filled.Key, if (on) chatTone() else neutralTone(), p.label,
                (if (on) loc(lang, "Key saved. ", "المفتاح محفوظ. ") else "") + costs(p, lang), onClick = { editing = p }, chevron = true)
        } } }
        item { Note(loc(lang, "The estimate is for 20 messages a day at the prices of 1 January 2027; long answers cost more. A key is billed apart from a subscription, and is kept encrypted on this phone.",
            "التقدير لـ ٢٠ رسالة في اليوم بأسعار ١ يناير ٢٠٢٧، والردود الطويلة بتزوّده. المفتاح حسابه منفصل عن الاشتراك، ومحفوظ مشفّر على الموبايل ده.")) }
        item { SectionHeader(loc(lang, "The Claude app, with your subscription", "تطبيق Claude باشتراكك")) }
        item { MailboxCard(hub, lang) }
        item { SectionHeader(loc(lang, "The ChatGPT app", "تطبيق ChatGPT")) }
        item { GroupCard { LifeRow(Icons.Filled.Share, studyTone(), loc(lang, "Share to My Companion", "مشاركة لـ My Companion"),
            loc(lang, "Copy the study file into ChatGPT from its screen. When you finish, share the summary and choose this app.",
                "انسخ ملف المذاكرة لـ ChatGPT من شاشته. ولما تخلص، اعمل مشاركة للملخص واختار التطبيق ده.")) } }
    }
    editing?.let { p -> KeyDialog(p, hub.maskedKey(p), lang, { editing = null }, onDelete = { hub.setKey(p, ""); editing = null }) { hub.setKey(p, it); editing = null } }
}

@Composable
private fun Note(text: String) = Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun KeyDialog(p: ChatProvider, masked: String?, lang: String, onDismiss: () -> Unit, onDelete: () -> Unit, onSave: (String) -> Unit) {
    val ctx = LocalContext.current
    var key by remember { mutableStateOf("") }
    FormSheet(loc(lang, "${p.label} key", "مفتاح ${p.label}"), lang, key.trim().length >= 20, onDismiss, onSave = { onSave(key) }, onDelete = if (masked != null) onDelete else null) {
        if (masked != null) Note(loc(lang, "Saved: $masked", "المحفوظ: $masked"))
        OutlinedTextField(key, { key = it.trim() }, label = { Text(loc(lang, "Paste the key", "الصق المفتاح")) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            visualTransformation = PasswordVisualTransformation(), textStyle = LocalTextStyle.current.copy(textDirection = TextDirection.Ltr),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false))
        TextButton(onClick = { ctx.openPage(keyPage(p)) }, modifier = Modifier.heightIn(min = 48.dp)) { Text(loc(lang, "Get a key from ${p.label}", "هات مفتاح من ${p.label}")) }
        Note(loc(lang, "What you write goes from this phone straight to ${p.label}. Set a spending limit in your account there.", "اللي بتكتبه بيروح من الموبايل لـ ${p.label} على طول. وحط حد للصرف من حسابك هناك."))
    }
}

@Composable
private fun MailboxCard(hub: AiHub, lang: String) {
    val ctx = LocalContext.current
    val address by hub.mailbox.collectAsState()
    val sync by hub.sync.collectAsState()
    var setup by rememberSaveable { mutableStateOf(false) }
    var url by rememberSaveable { mutableStateOf("") }
    var code by remember { mutableStateOf<Pair<String, Int>?>(null) }
    var leaving by remember { mutableStateOf(false) }
    var copied by remember { mutableStateOf<String?>(null) }
    val wide = Modifier.fillMaxWidth().heightIn(min = 48.dp)
    AppCard(Modifier.fillMaxWidth()) { Column(verticalArrangement = Arrangement.spacedBy(Tokens.spaceS)) {
        Text(if (address == null) loc(lang, "Private mailbox", "الصندوق الوسيط") else loc(lang, "The mailbox is connected", "الصندوق متوصل"), style = MaterialTheme.typography.titleSmall)
        when {
            address != null -> {
                Note(loc(lang, "Claude reads your study file from it and leaves suggestions. Nothing changes here until you accept it.", "Claude بيقرا منه ملف المذاكرة ويسيب اقتراحات. ومفيش حاجة بتتغير هنا غير لما توافق."))
                sync.doneAt?.let { val t = java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneId.systemDefault())
                    Note(loc(lang, "Last synced ", "آخر مزامنة ") + Digits.time(t.hour * 60 + t.minute, lang)) }
                Button(onClick = { hub.syncNow() }, enabled = !sync.busy, modifier = wide) { Text(if (sync.busy) loc(lang, "Syncing…", "بيزامن…") else loc(lang, "Sync now", "زامن دلوقتي")) }
                OutlinedButton(onClick = { ctx.copyText("$address/mcp"); copied = "url" }, modifier = wide) {
                    Text(if (copied == "url") loc(lang, "Copied", "اتنسخ") else loc(lang, "Copy the address for Claude", "انسخ العنوان لـ Claude")) }
                OutlinedButton(onClick = { hub.mailboxCode { code = it } }, modifier = wide) { Text(loc(lang, "Show a sign-in code", "هات كود الدخول")) }
                code?.let { (c, min) ->
                    Text(c, style = MaterialTheme.typography.headlineMedium.copy(textDirection = TextDirection.Ltr), fontFamily = FontFamily.Monospace, modifier = Modifier.align(Alignment.CenterHorizontally))
                    Note(loc(lang, "Type it on the page Claude opens. It works for $min minutes.", "اكتبه في الصفحة اللي Claude بيفتحها. شغال ${Digits.of(min, "ar")} دقايق."))
                }
                TextButton(onClick = { leaving = true }, modifier = Modifier.heightIn(min = 48.dp)) { Text(loc(lang, "Disconnect", "افصل الصندوق"), color = MaterialTheme.colorScheme.error) }
            }
            !setup -> {
                Note(loc(lang, "A small service on your own free Cloudflare account. With it, Claude sees your study file and can suggest sessions, using your subscription.",
                    "خدمة صغيرة على حساب Cloudflare المجاني بتاعك. بيها Claude يشوف ملف المذاكرة ويقترح جلسات، باشتراكك."))
                Button(onClick = { setup = true }, modifier = wide) { Text(loc(lang, "Set it up", "ابدأ التجهيز")) }
            }
            else -> {
                Text(loc(lang, "1. Copy the password", "١. انسخ كلمة السر"), style = MaterialTheme.typography.labelLarge)
                OutlinedButton(onClick = { ctx.copyText(hub.mailboxPassword(), secret = true); copied = "key" }, modifier = wide) {
                    Text(if (copied == "key") loc(lang, "Copied", "اتنسخت") else loc(lang, "Copy the password", "انسخ كلمة السر")) }
                Text(loc(lang, "2. Put the mailbox on Cloudflare and paste the password as OWNER_KEY", "٢. شغّل الصندوق على Cloudflare والصق كلمة السر في OWNER_KEY"), style = MaterialTheme.typography.labelLarge)
                OutlinedButton(onClick = { ctx.openPage(GUIDE) }, modifier = wide) { Text(loc(lang, "Open the steps", "افتح الخطوات")) }
                Text(loc(lang, "3. Paste the address Cloudflare gives you", "٣. الصق العنوان اللي هيطلعلك من Cloudflare"), style = MaterialTheme.typography.labelLarge)
                OutlinedTextField(url, { url = it }, singleLine = true, modifier = Modifier.fillMaxWidth(), label = { Text(loc(lang, "Mailbox address", "عنوان الصندوق")) },
                    textStyle = LocalTextStyle.current.copy(textDirection = TextDirection.Ltr), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false))
                Button(onClick = { hub.connectMailbox(url) }, enabled = url.isNotBlank() && !sync.busy, modifier = wide) {
                    Text(if (sync.busy) loc(lang, "Connecting…", "بيوصّل…") else loc(lang, "Connect", "وصّل")) }
            }
        }
        sync.error?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
    } }
    if (leaving) AlertDialog(onDismissRequest = { leaving = false },
        title = { Text(loc(lang, "Disconnect the mailbox?", "تفصل الصندوق؟")) },
        text = { Text(if (sync.error != null) loc(lang, "It could not be emptied. You can forget it on this phone anyway; what it holds stays until you delete it on Cloudflare.",
            "ماعرفناش نفضّيه. ممكن تنساه من الموبايل ده برضه، واللي جواه هيفضل لحد ما تمسحه من Cloudflare.")
            else loc(lang, "It is emptied and Claude is signed out of it. Your study file stays here.", "هيتفضّى وClaude هيخرج منه. وملف المذاكرة هيفضل هنا.")) },
        confirmButton = { TextButton(onClick = { hub.disconnectMailbox(force = sync.error != null); leaving = false }) { Text(loc(lang, "Disconnect", "افصل"), color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = { leaving = false }) { Text(S.t("cancel", lang)) } })
}
