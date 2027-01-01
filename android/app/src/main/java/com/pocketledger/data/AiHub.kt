package com.pocketledger.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Everything that talks to an assistant: the chats, the study file's summaries,
 * the AI plan and the mailbox. It outlives the screens, so a reply keeps coming
 * while the user looks at something else. Chats stay in a file of their own on
 * this phone and are not part of backups.
 */
class AiHub private constructor(private val ctx: Context) {
    data class Work(val busy: Boolean = false, val error: String? = null, val doneAt: Long? = null)

    private val repo = Repository.get(ctx)
    private val keys = AiKeys(ctx)
    private val store = SafeStore(ctx.filesDir, FILE_NAME)
    private val saver = Executors.newSingleThreadExecutor { r -> Thread(r, "chat-saver") }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val replies = ConcurrentHashMap<String, Job>()
    private val summarising = ConcurrentHashMap.newKeySet<String>()
    @Volatile private var openChat: String? = null

    /** Replaced in tests. */
    internal var transport: ChatTransport = HttpChatTransport
    internal var mailboxFor: (String, String) -> Mailbox = { url, password -> Mailbox(url, password) }

    private val _chats = MutableStateFlow(store.load(ChatCodec::decode).value ?: emptyList())
    val chats: StateFlow<List<Chat>> = _chats
    private val _live = MutableStateFlow<Map<String, String>>(emptyMap())
    /** Replies being written now, by chat. */
    val live: StateFlow<Map<String, String>> = _live
    private val _failed = MutableStateFlow<Map<String, AiFail>>(emptyMap())
    val failed: StateFlow<Map<String, AiFail>> = _failed
    private val _ready = MutableStateFlow(ChatProvider.entries.filter { keys.get(name(it)) != null }.toSet())
    /** Providers that have a key. */
    val ready: StateFlow<Set<ChatProvider>> = _ready
    private val _plan = MutableStateFlow(Work())
    val plan: StateFlow<Work> = _plan
    private val _mailbox = MutableStateFlow(keys.get(MAILBOX_URL))
    /** The mailbox address, or null when there is none. */
    val mailbox: StateFlow<String?> = _mailbox
    private val _sync = MutableStateFlow(Work())
    val sync: StateFlow<Work> = _sync

    /** Apart from the keys Money uses, so adding one here never turns on cloud reading of money entries. */
    private fun name(p: ChatProvider) = "chat_${p.key}"

    private val lang: String get() = when (repo.data.value.settings.language) {
        "ar" -> "ar"; "en" -> "en"; else -> if (Locale.getDefault().language == "ar") "ar" else "en" }

    private fun change(f: (List<Chat>) -> List<Chat>) {
        _chats.update(f)
        saver.execute { runCatching { store.save(ChatCodec.encode(_chats.value)) } }
    }
    private fun changeChat(id: String, f: (Chat) -> Chat) = change { l -> l.map { if (it.id == id) f(it) else it } }
    fun chat(id: String): Chat? = _chats.value.firstOrNull { it.id == id }

    // ---- Keys ----

    fun setKey(p: ChatProvider, key: String) {
        keys.set(name(p), key)
        _ready.update { if (key.isBlank()) it - p else it + p }
        _failed.value = emptyMap()
    }
    fun maskedKey(p: ChatProvider): String? = keys.get(name(p))?.let { AiKeys.mask(it) }

    // ---- Chats ----

    fun newChat(p: ChatProvider, study: Boolean, courseId: String? = null): String {
        // An empty chat left behind is not worth keeping.
        val last = _chats.value.filter { it.provider == p }.maxByOrNull { it.updatedAt }
        val chat = Chat(provider = p, study = study, courseId = courseId, strong = last?.strong ?: false)
        change { l -> l.filter { it.messages.isNotEmpty() } + chat }
        return chat.id
    }

    /** Who to study with: the last one used, or the first that has a key. */
    fun studyProvider(): ChatProvider = _chats.value.filter { it.study && it.messages.isNotEmpty() }.maxByOrNull { it.updatedAt }?.provider
        ?: ChatProvider.entries.firstOrNull { it in _ready.value } ?: ChatProvider.CLAUDE

    /** The latest study chat about [courseId] from the last day, or a new one. */
    fun studyChat(courseId: String?): String = _chats.value
        .filter { it.study && it.courseId == courseId && it.messages.isNotEmpty() && it.updatedAt > System.currentTimeMillis() - 86_400_000 }
        .maxByOrNull { it.updatedAt }?.id ?: newChat(studyProvider(), true, courseId)

    fun setStudy(id: String, on: Boolean) {
        changeChat(id) { it.copy(study = on, noted = 0) }
        if (!on) repo.updateLife { it.withChatNote(id, null) }
    }
    fun setStrong(id: String, on: Boolean) = changeChat(id) { it.copy(strong = on) }
    fun rename(id: String, title: String) = changeChat(id) { it.copy(title = title.trim()) }

    /** What the chat put in the study file stays there. */
    fun delete(id: String) { stop(id); change { l -> l.filter { it.id != id } } }

    fun send(id: String, text: String) {
        if (text.isBlank() || replies[id]?.isActive == true) return
        changeChat(id) { it.plus(ChatMessage(true, text.trim())) }
        answer(id)
    }

    fun answer(id: String) {
        val chat = chat(id) ?: return
        if (chat.messages.lastOrNull()?.mine != true || replies[id]?.isActive == true) return
        _failed.update { it - id }
        val key = keyOf(chat.provider) ?: run { _failed.update { it + (id to AiFail.NO_KEY) }; return }
        _live.update { it + (id to "") }
        val reply = scope.launch(start = CoroutineStart.LAZY) {
            val job = this
            val request = ChatApi.request(chat.provider, chat.strong, key, ChatApi.system(repo.data.value.life, chat, lang), chat.messages)
            val reply = ChatApi.ask(chat.provider, request, transport, live = { job.isActive }) { t -> if (job.isActive) _live.update { it + (id to t) } }
            replies.remove(id) ?: return@launch // stopped: stop() kept what had arrived
            if (reply.fail == null) changeChat(id) { it.plus(ChatMessage(false, reply.text, cut = reply.cut)) }
            else _failed.update { it + (id to reply.fail) }
            _live.update { it - id }
            if (openChat != id) note(id)
        }
        replies[id] = reply
        reply.start()
    }

    fun stop(id: String) {
        val job = replies.remove(id) ?: return
        job.cancel()
        val soFar = _live.value[id].orEmpty().trim()
        _live.update { it - id }
        if (soFar.isNotEmpty()) changeChat(id) { it.plus(ChatMessage(false, soFar, cut = true)) }
    }

    fun opened(id: String) { openChat = id }

    /** Leaving a study chat writes what it covered into the study file. */
    fun left(id: String) {
        if (openChat == id) openChat = null
        if (replies[id]?.isActive != true) scope.launch { note(id) }
    }

    /** Catches up with chats left before their summary was written. */
    fun noteAll() { scope.launch { _chats.value.filter { it.needsNote && it.id != openChat }.forEach { note(it.id) } } }

    /** True when the study file is up to date with the chat. */
    private fun note(id: String): Boolean {
        val chat = chat(id) ?: return true
        if (!chat.needsNote) return true
        val key = keyOf(chat.provider) ?: return false
        if (!summarising.add(id)) return false
        try {
            val life = repo.data.value.life
            val request = ChatApi.request(chat.provider, false, key, StudyWire.notePrompt(life, lang), listOf(ChatMessage(true, ChatApi.transcript(chat))), quick = true)
            val reply = ChatApi.ask(chat.provider, request, transport)
            val day = java.time.Instant.ofEpochMilli(chat.updatedAt).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()
            val note = StudyWire.note(reply.text, life, chat.provider.noteSource, day, chat.courseId) ?: return false
            // Switched off or deleted while the summary was being written.
            if (chat(id)?.study != true) return true
            repo.updateLife { it.withChatNote(id, note) }
            changeChat(id) { it.copy(noted = chat.messages.size) }
            return true
        } finally { summarising.remove(id) }
    }

    private fun keyOf(p: ChatProvider): String? = if (p in _ready.value) keys.get(name(p)) ?: testKey else null
    internal var testKey: String? = null
    internal fun readyForTest(vararg p: ChatProvider) { testKey = "test"; _ready.value = p.toSet() }
    internal fun chatsForTest(list: List<Chat>) { _chats.value = list }

    // ---- The plan ----

    fun makePlan(today: LocalDate) {
        if (_plan.value.busy) return
        val p = ChatProvider.entries.firstOrNull { it in _ready.value }
        val key = p?.let { keyOf(it) }
        if (p == null || key == null) { _plan.value = Work(error = AiFail.NO_KEY.text("AI", lang)); return }
        _plan.value = Work(busy = true)
        scope.launch {
            _chats.value.filter { it.needsNote }.forEach { note(it.id) }
            val life = repo.data.value.life
            val request = ChatApi.request(p, true, key, "You plan study sessions for one person. Follow the format exactly.",
                listOf(ChatMessage(true, StudyWire.planPrompt(life, today, lang))))
            val reply = ChatApi.ask(p, request, transport)
            val sessions = if (reply.fail == null) StudyWire.plan(reply.text, life, today, p.noteSource) else null
            _plan.value = if (sessions == null) Work(error = (reply.fail ?: AiFail.EMPTY).text(p.label, lang)) else {
                repo.updateLife { it.withAiPlan(sessions) }; Work(doneAt = System.currentTimeMillis()) }
        }
    }

    // ---- The mailbox ----

    /** Made once and kept until the mailbox is disconnected, so it can be pasted into Cloudflare first. */
    fun mailboxPassword(): String = keys.get(MAILBOX_PASSWORD) ?: Mailbox.newPassword().also { keys.set(MAILBOX_PASSWORD, it) }

    private fun box(): Mailbox? { return mailboxFor(_mailbox.value ?: return null, keys.get(MAILBOX_PASSWORD) ?: return null) }

    fun connectMailbox(pasted: String) {
        val address = Mailbox.address(pasted) ?: run { _sync.value = Work(error = Mailbox.errorText(IllegalArgumentException(), lang)); return }
        val password = mailboxPassword()
        runSync(mailboxFor(address, password)) { keys.set(MAILBOX_URL, address); _mailbox.value = address }
    }

    fun syncNow() { box()?.let { runSync(it) {} } }

    private fun runSync(box: Mailbox, onOk: () -> Unit) {
        if (_sync.value.busy) return
        _sync.update { it.copy(busy = true, error = null) }
        scope.launch {
            _sync.value = runCatching {
                val life = repo.data.value.life
                box.sync(StudyWire.snapshot(life, LocalDate.now(), ZoneId.systemDefault().id, lang)) { got ->
                    repo.updateLife { it.withSuggestions(StudyWire.suggestions(got, it)) }
                    if (!repo.flush()) throw java.io.IOException("not saved")
                }
                onOk()
                Work(doneAt = System.currentTimeMillis())
            }.getOrElse { Work(error = Mailbox.errorText(it, lang)) }
        }
    }

    /** The code goes to [onCode], or null with the reason in [sync]. */
    fun mailboxCode(onCode: (Pair<String, Int>) -> Unit) {
        val box = box() ?: return
        scope.launch { runCatching { box.code() }.onSuccess(onCode).onFailure { e -> _sync.value = Work(error = Mailbox.errorText(e, lang)) } }
    }

    /** Empties the mailbox first; [force] forgets it here even when it cannot be reached. */
    fun disconnectMailbox(force: Boolean) {
        val box = box()
        _sync.value = Work(busy = true)
        scope.launch {
            val error = runCatching { box?.wipe() }.exceptionOrNull()
            if (error != null && !force) { _sync.value = Work(error = Mailbox.errorText(error, lang)); return@launch }
            keys.clear(MAILBOX_URL); keys.clear(MAILBOX_PASSWORD)
            _mailbox.value = null; _sync.value = Work()
        }
    }

    private fun erase() {
        scope.coroutineContext.cancelChildren(); replies.clear(); summarising.clear()
        _live.value = emptyMap(); _failed.value = emptyMap(); _plan.value = Work(); _sync.value = Work()
        _chats.value = emptyList()
        // After any save already in line, so nothing is written back.
        saver.submit { remove(ctx) }.get()
    }

    companion object {
        private const val FILE_NAME = "pocketledger-chats.json"
        private const val MAILBOX_URL = "mailbox_url"
        private const val MAILBOX_PASSWORD = "mailbox_password"
        @Volatile private var instance: AiHub? = null
        fun get(ctx: Context): AiHub = instance ?: synchronized(this) {
            instance ?: AiHub(ctx.applicationContext ?: ctx).also { instance = it } }

        private fun remove(ctx: Context) { java.io.File(ctx.filesDir, FILE_NAME).delete(); SafeStore(ctx.filesDir, FILE_NAME).deleteCopies() }
        fun eraseChats(ctx: Context) { instance?.erase() ?: remove(ctx) }
    }
}
