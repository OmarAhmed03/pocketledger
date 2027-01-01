package com.pocketledger.ui

import androidx.compose.foundation.layout.height
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.NightsStay
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.pocketledger.data.AiHub
import com.pocketledger.data.Fx
import com.pocketledger.data.NoteSource
import com.pocketledger.data.StudyNote
import com.pocketledger.data.withNote
import com.pocketledger.data.FocusLog
import com.pocketledger.data.PlanItem
import com.pocketledger.data.PlanKind
import com.pocketledger.data.QuickPart
import com.pocketledger.data.QuickSentence
import com.pocketledger.data.Repository
import com.pocketledger.data.Transaction
import com.pocketledger.data.TxType
import com.pocketledger.data.Usual
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Bottom bar. */
private enum class Section { TODAY, MONEY, WORSHIP, SECTIONS }

/** The first line names it when it is short enough to be a title. */
internal fun sharedNote(text: String, today: LocalDate): StudyNote {
    val t = text.trim().take(6000)
    val first = t.lineSequence().first().trim().trimStart('#', ' ').replace("**", "")
    val named = first.length in 1..80 && '\n' in t
    return StudyNote(title = if (named) first else "", summary = if (named) t.substringAfter('\n').trim() else t, source = NoteSource.SHARED, epochDay = today.toEpochDay())
}

/** Inside Money: what used to be the whole app. */
private enum class Tab { HOME, ACTIVITY, REPORTS, MORE }

private sealed interface Overlay {
    data class Add(
        val type: String,
        val instanceKey: String = UUID.randomUUID().toString(),
        // null = open in the input mode this user reaches for most.
        val mode: String? = null,
        val sentence: String? = null,
        val sentenceSource: String? = null,
        val prefill: Usual? = null,
    ) : Overlay
    data class Edit(val tx: Transaction) : Overlay
    object Sms : Overlay
}

private data class SectionSpec(
    val section: Section, val en: String, val ar: String,
    val selectedIcon: ImageVector, val icon: ImageVector,
)

private val sectionSpecs = listOf(
    SectionSpec(Section.TODAY, "Today", "اليوم", Icons.Filled.WbSunny, Icons.Outlined.WbSunny),
    SectionSpec(Section.MONEY, "Money", "الفلوس", Icons.Filled.AccountBalanceWallet, Icons.Outlined.AccountBalanceWallet),
    SectionSpec(Section.WORSHIP, "Worship", "العبادات", Icons.Filled.NightsStay, Icons.Outlined.NightsStay),
    SectionSpec(Section.SECTIONS, "Sections", "الأقسام", Icons.Filled.GridView, Icons.Outlined.GridView),
)

@Composable
fun PocketApp(
    repo: Repository,
    initialAddType: String? = null,
    initialAddNonce: Int = 0,
    // Testability seam for screenshot tests; null keeps normal behaviour.
    // A money tab name (HOME, ACTIVITY, REPORTS, MORE) or a Section name.
    initialTabName: String? = null,
    fixedNow: LocalDateTime? = null,
    // From a notification or widget: a Section name or "ADD".
    openTarget: String? = null,
    openNonce: Int = 0,
    // Text shared from another app, for the study file.
    shared: String? = null,
    onSharedDone: () -> Unit = {},
) {
    val data by repo.data.collectAsState()
    val settings = data.settings
    val lang = when (settings.language) {
        "ar" -> "ar"
        "en" -> "en"
        else -> if (Locale.getDefault().language == "ar") "ar" else "en"
    }

    val startsInMoney = Tab.entries.any { it.name == initialTabName }
    var sectionName by rememberSaveable {
        mutableStateOf(if (startsInMoney) Section.MONEY.name else initialTabName ?: Section.TODAY.name)
    }
    val section = runCatching { Section.valueOf(sectionName) }.getOrDefault(Section.TODAY)
    var tabName by rememberSaveable { mutableStateOf(if (startsInMoney) initialTabName!! else Tab.HOME.name) }
    val tab = runCatching { Tab.valueOf(tabName) }.getOrDefault(Tab.HOME)
    var worshipDest by rememberSaveable { mutableStateOf(WorshipDest.MAIN) }
    // Inside Sections: a PlanKind, "gym", "chats", "review", "settings", or null for the grid.
    var sectionsDest by rememberSaveable { mutableStateOf<String?>(null) }
    // A chat opened from Study: its id or "links". Going back returns to Study, which stays as it was.
    var studyChat by rememberSaveable { mutableStateOf<String?>(null) }
    var showAddSheet by remember { mutableStateOf(false) }
    val today = fixedNow?.toLocalDate() ?: LocalDate.now()
    LaunchedEffect(openNonce) {
        if (openNonce == 0 || openTarget == null) return@LaunchedEffect
        if (openTarget == "ADD") showAddSheet = true
        else if (Section.entries.any { it.name == openTarget }) { sectionName = openTarget; worshipDest = WorshipDest.MAIN }
    }
    var editingItem by remember { mutableStateOf<PlanItem?>(null) }
    var workItemId by rememberSaveable { mutableStateOf<String?>(null) }
    fun openMoney(t: Tab) { tabName = t.name; sectionName = Section.MONEY.name }
    fun openWorship(d: WorshipDest) { worshipDest = d; sectionName = Section.WORSHIP.name }
    fun openSection(target: Section) {
        // Tapping the current section again goes back to its first screen.
        if (target == section && target == Section.MONEY) tabName = Tab.HOME.name
        if (target == Section.WORSHIP) worshipDest = WorshipDest.MAIN
        if (target == Section.SECTIONS) { sectionsDest = null; workItemId = null; studyChat = null }
        sectionName = target.name
    }
    fun openItem(item: PlanItem) {
        if (item.kind != PlanKind.WORK) { editingItem = item; return }
        workItemId = item.id; sectionsDest = PlanKind.WORK; sectionName = Section.SECTIONS.name
    }
    fun newItem(kind: String, courseId: String? = null) {
        editingItem = PlanItem(title = "", kind = kind, courseId = courseId, epochDay = (fixedNow?.toLocalDate() ?: LocalDate.now()).toEpochDay())
    }
    var overlay by remember { mutableStateOf<Overlay?>(null) }
    var lastOverlay by remember { mutableStateOf<Overlay?>(null) }
    if (overlay != null) lastOverlay = overlay

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { repo.processRecurring() }
    }
    LaunchedEffect(initialAddNonce, settings.onboarded) {
        if (initialAddNonce > 0 && initialAddType != null && settings.onboarded) {
            // Widget "+ Income" opens the form; "+ Expense" opens the mode the user prefers.
            overlay = Overlay.Add(
                initialAddType,
                mode = if (initialAddType == TxType.EXPENSE) null else "manual",
            )
        }
    }

    LaunchedEffect(Unit) {
        if (repo.restoredFromBackup) snackbarHostState.showSnackbar(
            loc(lang, "The data file was damaged, so the last good copy was restored.",
                "ملف البيانات كان فيه مشكلة، فرجّعنا آخر نسخة سليمة."),
            withDismissAction = true, duration = SnackbarDuration.Indefinite,
        )
    }

    fun showMessage(message: String) {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message, duration = SnackbarDuration.Short)
        }
    }

    /** Add [tx] now and offer to take it back (usuals, "repeat today"). */
    fun addWithUndo(tx: Transaction, message: String) {
        repo.addTransaction(tx)
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            val result = snackbarHostState.showSnackbar(
                message = message,
                actionLabel = S.t("undo", lang),
                withDismissAction = true,
                duration = SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed) repo.deleteTransaction(tx.id)
        }
    }

    /** One tap on a usual: add it as-is today, or open it when the amount varies. */
    fun addUsual(u: Usual) {
        val data = repo.data.value
        val fromCur = Fx.accountCurrency(data, u.accountId)
        val foreign = fromCur != Fx.code(data.settings.currency)
        val toCur = u.toAccountId?.let { Fx.accountCurrency(data, it) }
        val toAmount = if (toCur != null && toCur != fromCur)
            Fx.convert(u.amountCents, fromCur, toCur, data.settings) else null
        // Varying amounts, or a currency with no rate yet, go through the editor.
        if (!u.fixedAmount || (foreign && Fx.rate(data.settings, fromCur) == null) ||
            (toCur != null && toCur != fromCur && toAmount == null)
        ) {
            overlay = Overlay.Add(u.type, prefill = u)
            return
        }
        val isRoute = u.type == TxType.TRANSFER && u.toAccountId != null
        val tx = Transaction(
            type = u.type, amountCents = u.amountCents,
            categoryId = if (isRoute) "cat_other" else u.categoryId,
            accountId = u.accountId, toAccountId = if (isRoute) u.toAccountId else null,
            merchant = if (isRoute) "" else u.merchant.ifBlank { u.label },
            note = if (isRoute) u.note else if (u.note.equals(u.merchant, ignoreCase = true)) "" else u.note,
            source = "manual",
            toAmountCents = toAmount,
            baseCents = Fx.baseCentsFor(data, u.accountId, u.amountCents),
        )
        val label = if (isRoute) "${data.account(u.accountId)?.name} → ${data.account(u.toAccountId)?.name}" else u.label
        addWithUndo(tx, "${S.t("added_usual", lang)} · $label · ${fmtMoney(u.amountCents, fromCur, lang)}")
    }

    fun repeatToday(tx: Transaction) {
        val now = System.currentTimeMillis()
        addWithUndo(
            tx.copy(
                id = UUID.randomUUID().toString(), dateEpochDay = LocalDate.now().toEpochDay(),
                createdAt = now, updatedAt = now, deleted = false, source = "manual",
                recurringId = null, linkId = null,
                // Today's rate for today's entry.
                baseCents = Fx.baseCentsFor(repo.data.value, tx.accountId, tx.amountCents) ?: tx.baseCents,
            ),
            S.t("added_again", lang),
        )
    }

    fun deleteWithUndo(tx: Transaction) {
        repo.deleteTransaction(tx.id)
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            val result = snackbarHostState.showSnackbar(
                message = S.t("deleted_tx", lang),
                actionLabel = S.t("undo", lang),
                withDismissAction = true,
                duration = SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed) repo.restoreTransaction(tx.id)
        }
    }

    fun deleteItemWithUndo(item: PlanItem) {
        repo.updateLife { it.withItemDeleted(item.id) }
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            val result = snackbarHostState.showSnackbar(
                message = S.t("deleted_tx", lang), actionLabel = S.t("undo", lang),
                withDismissAction = true, duration = SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed) repo.updateLife { it.withItemDeleted(item.id, false) }
        }
    }

    PocketTheme(themeSetting = settings.theme, language = lang) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            if (!settings.onboarded) {
                OnboardingScreen(repo, lang) {}
                return@Surface
            }

            BackHandler(enabled = overlay != null) { overlay = null }
            BackHandler(enabled = overlay == null && section != Section.TODAY) {
                when {
                    section == Section.MONEY && tab != Tab.HOME -> tabName = Tab.HOME.name
                    section == Section.SECTIONS && sectionsDest != null -> sectionsDest = null
                    else -> sectionName = Section.TODAY.name
                }
            }

            // Screens that start with a picture run it up behind the status bar.
            val pictureOnTop = remember { mutableStateOf(true) }
            val bleeds = section == Section.TODAY || (section == Section.WORSHIP && worshipDest != WorshipDest.SETTINGS)
            StatusBarIcons(light = isDarkTheme() || (overlay == null && bleeds && pictureOnTop.value))
            Box(Modifier.fillMaxSize()) {
                Scaffold(
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    bottomBar = {
                        LifeTheme { NavigationBar(containerColor = MaterialTheme.colorScheme.background) {
                            sectionSpecs.take(2).forEach { spec -> SectionNavItem(spec, section, lang, ::openSection) }
                            // Prominent centre Add action.
                            Box(
                                modifier = Modifier.weight(1f),
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .offset(y = (-6).dp)
                                        .size(56.dp)
                                        .clip(RoundedCornerShape(20.dp))
                                        .background(MaterialTheme.colorScheme.primary)
                                        .clickable {
                                            // In Money, + stays the one-tap expense it always was.
                                            if (section == Section.MONEY) overlay = Overlay.Add(TxType.EXPENSE)
                                            else showAddSheet = true
                                        }
                                        .semantics { contentDescription = S.t("add", lang) },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        Icons.Filled.Add,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(28.dp),
                                    )
                                }
                            }
                            sectionSpecs.drop(2).forEach { spec -> SectionNavItem(spec, section, lang, ::openSection) }
                        } }
                    },
                ) { padding ->
                    Column(
                        Modifier
                            .fillMaxSize()
                            .padding(bottom = padding.calculateBottomPadding())
                            .consumeWindowInsets(PaddingValues(bottom = padding.calculateBottomPadding())),
                    ) {
                        val top = padding.calculateTopPadding()
                        if (section == Section.MONEY) Spacer(Modifier.height(top))
                        if (section == Section.MONEY && settings.sampleData) {
                            SampleDataBanner(
                                lang = lang,
                                onRemove = { repo.clearSampleData() },
                            )
                        }
                        if (section == Section.MONEY) SegmentedChoice(
                            listOf(
                                Tab.HOME.name to S.t("home", lang), Tab.ACTIVITY.name to S.t("transactions", lang),
                                Tab.REPORTS.name to S.t("reports", lang), Tab.MORE.name to S.t("more", lang),
                            ),
                            tab.name, { tabName = it },
                            Modifier.fillMaxWidth().padding(horizontal = Tokens.spaceL).padding(top = Tokens.spaceM),
                        )
                        AnimatedContent(
                            targetState = section to tab,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            transitionSpec = {
                                (fadeIn(tween(180)) + slideInVertically(tween(220)) { it / 32 })
                                    .togetherWith(fadeOut(tween(120)))
                            },
                            label = "section",
                        ) { (shown, current) ->
                            SectionFrame(money = shown == Section.MONEY, pictureOnTop) { when (shown) {
                                Section.TODAY -> TodayScreen(
                                    repo = repo, lang = lang,
                                    onOpenWorship = { openWorship(WorshipDest.MAIN) },
                                    onOpenQuran = { openWorship(WorshipDest.QURAN) },
                                    onOpenMoney = { openMoney(Tab.HOME) },
                                    onAddItem = { newItem(PlanKind.WORK) },
                                    onEditItem = { openItem(it) },
                                    fixedNow = fixedNow,
                                )
                                Section.WORSHIP -> Box(Modifier.padding(top = if (worshipDest == WorshipDest.SETTINGS) top else 0.dp)) {
                                    WorshipSection(repo, lang, worshipDest, { worshipDest = it }, fixedNow)
                                }
                                Section.SECTIONS -> Box(Modifier.padding(top = top)) { when (val dest = sectionsDest) {
                                    null -> SectionsScreen(
                                        repo = repo, lang = lang,
                                        onMoney = { openMoney(Tab.HOME) },
                                        onWorship = { openWorship(WorshipDest.MAIN) },
                                        onPlan = { sectionsDest = it },
                                        onReview = { sectionsDest = "review" },
                                        onReports = { openMoney(Tab.REPORTS) },
                                        onSettings = { sectionsDest = "settings" },
                                        fixedNow = fixedNow,
                                    )
                                    "chats" -> ChatSection(AiHub.get(LocalContext.current), repo, lang, null) { sectionsDest = null }
                                    "settings" -> SettingsScreen(repo, lang) { sectionsDest = null }
                                    "review" -> ReviewScreen(repo, lang, today) { sectionsDest = null }
                                    "gym" -> GymSection(repo, lang, today) { sectionsDest = null }
                                    PlanKind.WORK -> WorkSection(repo, lang, today, workItemId, { workItemId = it },
                                        onBack = { sectionsDest = null }, onAdd = { newItem(PlanKind.WORK) }, onEditItem = { editingItem = it })
                                    PlanKind.STUDY -> {
                                        val kept = rememberSaveableStateHolder()
                                        val chat = studyChat
                                        if (chat != null) ChatSection(AiHub.get(LocalContext.current), repo, lang, chat) { studyChat = null }
                                        else kept.SaveableStateProvider("study") { StudySection(repo, lang, today, onBack = { sectionsDest = null },
                                            onAddSession = { newItem(PlanKind.STUDY, it) }, onEditItem = { editingItem = it }, onChat = { studyChat = it }) }
                                    }
                                    else -> PlanListScreen(
                                        repo, lang, dest, today,
                                        onBack = { sectionsDest = null }, onAdd = { newItem(dest) },
                                        onEdit = { editingItem = it },
                                    )
                                } }
                                Section.MONEY ->
                                when (current) {
                                    Tab.HOME -> HomeScreen(
                                        repo = repo,
                                        lang = lang,
                                        onAdd = { overlay = Overlay.Add(TxType.EXPENSE) },
                                        onEditTx = { overlay = Overlay.Edit(it) },
                                        onSeeAll = { tabName = Tab.ACTIVITY.name },
                                        onOpenReports = { tabName = Tab.REPORTS.name },
                                        // Income/transfer buttons mean "the form", not a sentence.
                                        onAddType = { overlay = Overlay.Add(it, mode = "manual") },
                                        onSentence = { text, source ->
                                            overlay = Overlay.Add(
                                                TxType.EXPENSE, sentence = text, sentenceSource = source,
                                            )
                                        },
                                        onUsual = { addUsual(it) },
                                        onUsualEdit = { overlay = Overlay.Add(it.type, prefill = it) },
                                    )
                                    Tab.ACTIVITY -> TransactionsScreen(
                                        repo = repo,
                                        lang = lang,
                                        onEditTx = { overlay = Overlay.Edit(it) },
                                        onAdd = { overlay = Overlay.Add(TxType.EXPENSE) },
                                        onImportSms = { overlay = Overlay.Sms },
                                        onDeleted = { deleteWithUndo(it) },
                                    )
                                    Tab.REPORTS -> ReportsScreen(repo, lang)
                                    Tab.MORE -> MoreScreen(repo, lang)
                                }
                            } }
                        }
                    }
                }

                if (showAddSheet) LifeTheme { AddSheet(
                    lang = lang, onDismiss = { showAddSheet = false },
                    onMoney = { type ->
                        showAddSheet = false
                        // Expense opens the input mode the user prefers; the others open the form.
                        overlay = Overlay.Add(type, mode = if (type == TxType.EXPENSE) null else "manual")
                    },
                    onPlan = { kind -> showAddSheet = false; newItem(kind) },
                    onWird = { showAddSheet = false; openWorship(WorshipDest.QURAN) },
                    parse = { QuickSentence.parse(it, LocalDateTime.now(), repo.data.value.life) },
                    onSentence = { r ->
                        showAddSheet = false
                        val day = LocalDate.now().toEpochDay()
                        repo.updateLife { start -> r.parts.fold(start) { l, p -> when (p) {
                            is QuickPart.Task -> l.withItem(p.item)
                            is QuickPart.Studied -> l.copy(focus = l.focus + FocusLog(epochDay = p.epochDay, minutes = p.minutes, kind = PlanKind.STUDY))
                            is QuickPart.Wird -> l.withWird(day, p.pages)
                            is QuickPart.Prayed -> l.withPrayer(day, p.prayer, p.status)
                        } } }
                        if (r.moneyText.isNotBlank()) overlay = Overlay.Add(TxType.EXPENSE, sentence = r.moneyText, sentenceSource = "nl")
                        else showMessage(S.t("saved_tx", lang))
                    },
                ) }
                if (shared != null) key(shared) { LifeTheme {
                    val note = remember { sharedNote(shared, today) }
                    NoteDialog(note, data.life, lang, onSharedDone, onDelete = null) { n ->
                        repo.updateLife { it.withNote(n) }; onSharedDone(); showMessage(loc(lang, "Added to the study file", "اتضاف لملف المذاكرة")) }
                } }
                editingItem?.let { item ->
                    key(item.id) { LifeTheme {
                        PlanItemDialog(
                            initial = item, isNew = item.title.isEmpty(), lang = lang,
                            today = fixedNow?.toLocalDate() ?: LocalDate.now(),
                            onDismiss = { editingItem = null },
                            onSave = { saved -> repo.updateLife { it.withItem(saved) }; editingItem = null },
                            onDelete = { editingItem = null; deleteItemWithUndo(item) },
                        )
                    } }
                }

                AnimatedVisibility(
                    visible = overlay != null,
                    enter = fadeIn(tween(180)) + slideInVertically(tween(240)) { it / 16 },
                    exit = fadeOut(tween(140)) + slideOutVertically(tween(200)) { it / 16 },
                ) {
                    when (val current = lastOverlay) {
                        is Overlay.Add -> key(current.instanceKey) {
                            AddEditScreen(
                                repo = repo,
                                lang = lang,
                                existing = null,
                                initialType = current.type,
                                onDone = {
                                    overlay = null
                                    showMessage(S.t("saved_tx", lang))
                                },
                                onClose = { overlay = null },
                                initialMode = current.mode,
                                initialSentence = current.sentence,
                                initialSentenceSource = current.sentenceSource,
                                prefill = current.prefill,
                            )
                        }
                        is Overlay.Edit -> key(current.tx.id) {
                            AddEditScreen(
                                repo = repo,
                                lang = lang,
                                existing = current.tx,
                                initialType = current.tx.type,
                                onDone = {
                                    overlay = null
                                    showMessage(S.t("updated_tx", lang))
                                },
                                onDelete = { tx ->
                                    overlay = null
                                    deleteWithUndo(tx)
                                },
                                onClose = { overlay = null },
                                onRepeat = { tx ->
                                    overlay = null
                                    repeatToday(tx)
                                },
                            )
                        }
                        Overlay.Sms -> SmsImportScreen(
                            repo = repo,
                            lang = lang,
                            onBack = { overlay = null },
                        )
                        null -> Box(Modifier.fillMaxSize())
                    }
                }
            }
        }
    }
}

/** Money keeps the look it had; every other section gets the new one. */
@Composable
private fun SectionFrame(money: Boolean, pictureOnTop: MutableState<Boolean>, content: @Composable () -> Unit) {
    if (money) content() else LifeTheme {
        CompositionLocalProvider(LocalPictureOnTop provides pictureOnTop) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { content() }
        }
    }
}

@Composable
private fun RowScope.SectionNavItem(spec: SectionSpec, current: Section, lang: String, onOpen: (Section) -> Unit) {
    val label = loc(lang, spec.en, spec.ar)
    NavigationBarItem(
        selected = current == spec.section,
        onClick = { onOpen(spec.section) },
        icon = { Icon(if (current == spec.section) spec.selectedIcon else spec.icon, contentDescription = null) },
        label = { Text(label, maxLines = 1) },
    )
}

@Composable
private fun SampleDataBanner(lang: String, onRemove: () -> Unit) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Tokens.spaceL)
            .padding(top = Tokens.spaceM),
        shape = RoundedCornerShape(Tokens.radiusM),
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
    ) {
        Row(
            Modifier.padding(start = Tokens.spaceL, end = Tokens.spaceS, top = Tokens.spaceS, bottom = Tokens.spaceS),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Start,
        ) {
            Icon(Icons.Filled.Info, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(Tokens.spaceS))
            Text(
                S.t("sample_banner", lang),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onRemove) { Text(S.t("remove_sample", lang)) }
        }
    }
}
