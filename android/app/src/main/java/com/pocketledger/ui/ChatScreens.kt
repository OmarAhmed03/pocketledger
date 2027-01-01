package com.pocketledger.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.pocketledger.data.*

internal val ChatTeal = Color(0xFF0C5A5E)
private const val LINKS = "links"

@Composable
internal fun chatTone(): SectionTone =
    if (isDarkTheme()) SectionTone(Color(0xFF0F3A3C), Color(0xFFB5E3E4), Color(0xFF8FD3D5))
    else SectionTone(Color(0xFFD5EEEE), Color(0xFF0C5A5E), Color(0xFF0C5A5E))

internal fun sourceOf(p: ChatProvider) = when (p) { ChatProvider.CLAUDE -> "C"; ChatProvider.CHATGPT -> "G"; ChatProvider.GEMINI -> "Ge" }

@Composable
private fun Who(p: ChatProvider, size: Dp = 40.dp) {
    val (bg, fg) = when (p) {
        ChatProvider.CLAUDE -> Color(0xFFF3D9CB) to Color(0xFF6E2F13)
        ChatProvider.CHATGPT -> Color(0xFF1E2A28) to Color.White
        ChatProvider.GEMINI -> Color(0xFFD9E3FC) to Color(0xFF21428F)
    }
    Box(Modifier.size(size).clip(CircleShape).background(bg).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
        Text(sourceOf(p), color = fg, style = MaterialTheme.typography.labelLarge) }
}

/** [start] is a chat id, "links", or null for the list; going back from it leaves the section. */
@Composable
internal fun ChatSection(hub: AiHub, repo: Repository, lang: String, start: String?, onBack: () -> Unit) {
    var dest by rememberSaveable(start) { mutableStateOf(start) }
    fun back() { if (dest == start) onBack() else dest = start.takeIf { dest == LINKS && it != LINKS } }
    val chats by hub.chats.collectAsState()
    BackHandler { back() }
    val open = chats.firstOrNull { it.id == dest }
    when {
        dest == LINKS -> LinksScreen(hub, lang, ::back)
        open != null -> key(open.id) { ChatScreen(hub, open, lang, ::back, onLinks = { dest = LINKS }, onDelete = { back(); hub.delete(open.id) }) }
        else -> ChatList(hub, chats, lang, onBack = onBack, onLinks = { dest = LINKS }) { dest = it }
    }
}

@Composable
private fun ChatList(hub: AiHub, chats: List<Chat>, lang: String, onBack: () -> Unit, onLinks: () -> Unit, onOpen: (String) -> Unit) {
    val live by hub.live.collectAsState()
    val kept = chats.filter { it.messages.isNotEmpty() }.sortedByDescending { it.updatedAt }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(Tokens.spaceL), verticalArrangement = Arrangement.spacedBy(Tokens.spaceS)) {
        item { LifeHeader(loc(lang, "Chat", "الشات"), lang = lang, onBack = onBack) {
            IconButton(onClick = onLinks, modifier = Modifier.size(48.dp)) { Icon(Icons.Filled.Tune, contentDescription = loc(lang, "Links and keys", "الربط والمفاتيح")) } } }
        item {
            Surface(shape = RoundedCornerShape(Tokens.radiusL), color = ChatTeal, contentColor = Color.White, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(Tokens.spaceL), verticalArrangement = Arrangement.spacedBy(Tokens.spaceM)) {
                    Text(loc(lang, "Start a chat with", "ابدأ شات مع"), style = MaterialTheme.typography.titleMedium)
                    Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(Tokens.spaceS)) { ChatProvider.entries.forEach { p ->
                        Surface(onClick = { onOpen(hub.newChat(p, study = false)) }, shape = RoundedCornerShape(20.dp), color = Color(0x26FFFFFF), contentColor = Color.White,
                            modifier = Modifier.weight(1f).fillMaxHeight()) {
                            Column(Modifier.padding(vertical = Tokens.spaceM), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Who(p); Text(p.label, style = MaterialTheme.typography.labelLarge, maxLines = 1) } }
                    } }
                }
            }
        }
        item { SectionHeader(loc(lang, "Your chats", "شاتاتك")) }
        if (kept.isEmpty()) item { GroupCard { EmptyState(Icons.Filled.Forum, loc(lang, "No chats yet", "لسه مفيش شاتات"),
            loc(lang, "Chats stay on this phone. Only the ones marked Study go into the study file.", "الشاتات بتفضل على الموبايل ده. واللي عليها «مذاكرة» بس هي اللي بتدخل ملف المذاكرة.")) } }
        else item { GroupCard { kept.forEachIndexed { i, c ->
            if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { onOpen(c.id) }.heightIn(min = 64.dp).padding(horizontal = Tokens.spaceL, vertical = Tokens.spaceS),
                verticalAlignment = Alignment.CenterVertically) {
                Who(c.provider); Spacer(Modifier.width(Tokens.spaceM))
                Column(Modifier.weight(1f)) {
                    Text(c.title, style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(if (c.id in live) loc(lang, "Writing…", "بيكتب…") else c.provider.label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (c.study) { Spacer(Modifier.width(Tokens.spaceS)); TonePill(loc(lang, "Study", "مذاكرة"), studyTone()) }
            }
        } } }
    }
}

@Composable
private fun ChatScreen(hub: AiHub, chat: Chat, lang: String, onBack: () -> Unit, onLinks: () -> Unit, onDelete: () -> Unit) {
    val live by hub.live.collectAsState()
    val failed by hub.failed.collectAsState()
    val ready by hub.ready.collectAsState()
    var text by rememberSaveable { mutableStateOf("") }
    var editing by remember { mutableStateOf(false) }
    DisposableEffect(chat.id) { hub.opened(chat.id); onDispose { hub.left(chat.id) } }
    val writing = live[chat.id]
    val fail = failed[chat.id]
    val name = chat.provider.label
    Column(Modifier.fillMaxSize().imePadding().padding(horizontal = Tokens.spaceL)) {
        Spacer(Modifier.height(Tokens.spaceL))
        LifeHeader(name, chat.title, lang, onBack) {
            if (chat.messages.isNotEmpty()) IconButton(onClick = { editing = true }, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Filled.Edit, contentDescription = loc(lang, "Rename or delete", "تغيير الاسم أو مسح")) } }
        Spacer(Modifier.height(Tokens.spaceXs))
        Surface(shape = RoundedCornerShape(Tokens.radiusL), color = ChatTeal, contentColor = Color.White, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = Tokens.spaceL, vertical = Tokens.spaceS)) {
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(chat.study, role = Role.Switch) { hub.setStudy(chat.id, it) }, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(loc(lang, "Study chat", "شات مذاكرة"), style = MaterialTheme.typography.titleSmall)
                        Text(if (chat.study) loc(lang, "Its summary goes into the study file", "ملخصه بيتضاف لملف المذاكرة") else loc(lang, "Not in the study file", "مش بيدخل ملف المذاكرة"),
                            style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(chat.study, null, colors = SwitchDefaults.colors(checkedTrackColor = Color(0xFFB5E3E4), checkedThumbColor = ChatTeal,
                        uncheckedTrackColor = Color(0x26FFFFFF), uncheckedThumbColor = Color.White, uncheckedBorderColor = Color.White))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(Tokens.spaceS)) { listOf(false to loc(lang, "Light", "خفيف"), true to loc(lang, "Strong, costs more", "قوي، أغلى")).forEach { (v, l) ->
                    val on = chat.strong == v
                    Box(Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp)).clickable(role = Role.RadioButton) { hub.setStrong(chat.id, v) }, contentAlignment = Alignment.Center) {
                        Text(l, style = MaterialTheme.typography.labelLarge, color = if (on) ChatTeal else Color.White, maxLines = 1,
                            modifier = Modifier.background(if (on) Color.White else Color(0x26FFFFFF), RoundedCornerShape(18.dp)).padding(horizontal = 14.dp, vertical = 8.dp)) }
                } }
            }
        }
        // Newest at the bottom, and it stays there while a reply is being written.
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), reverseLayout = true, contentPadding = PaddingValues(vertical = Tokens.spaceM), verticalArrangement = Arrangement.spacedBy(Tokens.spaceM)) {
            if (chat.provider !in ready && writing == null) item { NeedsKey(name, lang, onLinks) }
            else if (fail != null) item { AppCard(Modifier.fillMaxWidth()) {
                Text(fail.text(name, lang), style = MaterialTheme.typography.bodyMedium)
                Row { if (fail == AiFail.BAD_KEY || fail == AiFail.NO_KEY) TextButton(onClick = onLinks) { Text(loc(lang, "Open links and keys", "افتح الربط والمفاتيح")) }
                    TextButton(onClick = { hub.answer(chat.id) }) { Text(loc(lang, "Try again", "جرّب تاني")) } }
            } }
            if (writing != null) item(key = "live") { Bubble(ChatMessage(false, writing.ifBlank { loc(lang, "Thinking…", "بيفكر…") }), lang) }
            chat.messages.asReversed().forEachIndexed { i, m -> item(key = chat.messages.size - i) { Bubble(m, lang) } }
            if (chat.messages.isEmpty()) item { Text(loc(lang, "Write your question to $name", "اكتب سؤالك لـ $name"), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = Tokens.spaceXl)) }
        }
        Row(Modifier.fillMaxWidth().padding(bottom = Tokens.spaceS), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(Tokens.spaceS)) {
            OutlinedTextField(text, { text = it }, modifier = Modifier.weight(1f), maxLines = 6, shape = RoundedCornerShape(26.dp),
                placeholder = { Text(loc(lang, "Write a message", "اكتب رسالة")) }, textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
            val colors = IconButtonDefaults.filledIconButtonColors(containerColor = ChatTeal, contentColor = Color.White)
            if (writing != null) FilledIconButton(onClick = { hub.stop(chat.id) }, colors = colors, modifier = Modifier.size(56.dp)) {
                Icon(Icons.Filled.Stop, contentDescription = loc(lang, "Stop", "وقّف")) }
            else FilledIconButton(onClick = { hub.send(chat.id, text); text = "" }, enabled = text.isNotBlank() && chat.provider in ready, colors = colors, modifier = Modifier.size(56.dp)) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = loc(lang, "Send", "ابعت")) }
        }
    }
    if (editing) {
        var title by remember { mutableStateOf(chat.title) }
        FormSheet(loc(lang, "Chat", "الشات"), lang, title.isNotBlank(), { editing = false }, onSave = { hub.rename(chat.id, title); editing = false }, onDelete = { editing = false; onDelete() }) {
            Field(title, loc(lang, "Name", "الاسم")) { title = it }
            if (chat.study) Text(loc(lang, "Deleting the chat keeps its summary in the study file.", "مسح الشات بيسيب ملخصه في ملف المذاكرة."), style = MaterialTheme.typography.bodySmall) }
    }
}

@Composable
private fun NeedsKey(name: String, lang: String, onLinks: () -> Unit) = AppCard(Modifier.fillMaxWidth()) {
    Text(loc(lang, "$name needs your key", "$name محتاج المفتاح بتاعك"), style = MaterialTheme.typography.titleSmall)
    Text(loc(lang, "Chatting here runs on an API key, billed apart from a Claude or ChatGPT subscription.", "الشات هنا بيشتغل بمفتاح API، وحسابه منفصل عن اشتراك Claude أو ChatGPT."),
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(Tokens.spaceS))
    Button(onClick = onLinks, modifier = Modifier.heightIn(min = 48.dp)) { Text(loc(lang, "Add the key", "ضيف المفتاح")) }
}

@Composable
private fun Bubble(m: ChatMessage, lang: String) {
    Box(Modifier.fillMaxWidth(), contentAlignment = if (m.mine) Alignment.CenterStart else Alignment.CenterEnd) {
        Surface(shape = RoundedCornerShape(22.dp), color = if (m.mine) chatTone().container else MaterialTheme.colorScheme.surface, contentColor = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.fillMaxWidth(if (m.mine) 0.86f else 0.94f).wrapContentWidth(if (m.mine) Alignment.Start else Alignment.End)) {
            SelectionContainer { Column(Modifier.padding(horizontal = Tokens.spaceL, vertical = Tokens.spaceM), verticalArrangement = Arrangement.spacedBy(Tokens.spaceS)) {
                if (m.mine) Text(m.text, style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content)) else LightMarkdown(m.text)
                if (m.cut) Text(loc(lang, "The reply stopped here.", "الرد وقف هنا."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } }
        }
    }
}

/** Headings, bullets, bold and code; anything else stays as written. Each paragraph takes its own direction. */
@Composable
internal fun LightMarkdown(text: String) {
    val parts = remember(text) { text.split("```") }
    parts.forEachIndexed { i, part ->
        if (i % 2 == 1) CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Text(part.substringAfter('\n', part).trimEnd(), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium, softWrap = false,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.background).horizontalScroll(rememberScrollState()).padding(Tokens.spaceM))
        } else part.trim().split(Regex("\n\\s*\n")).filter { it.isNotBlank() }.forEach { p ->
            Text(remember(p) { inline(p) }, style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content)) }
    }
}

private val marks = Regex("\\*\\*(.+?)\\*\\*|`([^`\n]+)`")

internal fun inline(p: String): AnnotatedString = buildAnnotatedString {
    p.lines().forEachIndexed { n, raw ->
        if (n > 0) append('\n')
        val heading = Regex("^#{1,6}\\s+").find(raw)
        val line = when { heading != null -> raw.substring(heading.range.last + 1)
            else -> raw.replace(Regex("^(\\s*)[-*]\\s+"), "$1• ") }
        val write: AnnotatedString.Builder.() -> Unit = {
            var at = 0
            marks.findAll(line).forEach { m ->
                append(line.substring(at, m.range.first)); at = m.range.last + 1
                if (m.groups[1] != null) withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(m.groupValues[1]) }
                else withStyle(SpanStyle(fontFamily = FontFamily.Monospace)) { append(m.groupValues[2]) }
            }
            append(line.substring(at))
        }
        if (heading != null) withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { write() } else write()
    }
}
