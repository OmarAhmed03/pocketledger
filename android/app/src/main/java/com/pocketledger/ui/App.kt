package com.pocketledger.ui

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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.ReceiptLong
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.pocketledger.data.Fx
import com.pocketledger.data.Repository
import com.pocketledger.data.Transaction
import com.pocketledger.data.TxType
import com.pocketledger.data.Usual
import java.time.LocalDate
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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

private data class TabSpec(
    val tab: Tab,
    val labelKey: String,
    val selectedIcon: ImageVector,
    val icon: ImageVector,
)

private val tabSpecs = listOf(
    TabSpec(Tab.HOME, "home", Icons.Filled.Home, Icons.Outlined.Home),
    TabSpec(Tab.ACTIVITY, "transactions", Icons.Filled.ReceiptLong, Icons.Outlined.ReceiptLong),
    TabSpec(Tab.REPORTS, "reports", Icons.Filled.Insights, Icons.Outlined.Insights),
    TabSpec(Tab.MORE, "more", Icons.Filled.MoreHoriz, Icons.Outlined.MoreHoriz),
)

@Composable
fun PocketApp(
    repo: Repository,
    initialAddType: String? = null,
    initialAddNonce: Int = 0,
    // Testability seam for screenshot tests; null keeps normal behaviour.
    initialTabName: String? = null,
) {
    val data by repo.data.collectAsState()
    val settings = data.settings
    val lang = when (settings.language) {
        "ar" -> "ar"
        "en" -> "en"
        else -> if (Locale.getDefault().language == "ar") "ar" else "en"
    }

    var tabName by rememberSaveable { mutableStateOf(initialTabName ?: Tab.HOME.name) }
    val tab = runCatching { Tab.valueOf(tabName) }.getOrDefault(Tab.HOME)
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
            BackHandler(enabled = overlay == null && tab != Tab.HOME) { tabName = Tab.HOME.name }

            Box(Modifier.fillMaxSize()) {
                Scaffold(
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    bottomBar = {
                        NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                            tabSpecs.take(2).forEach { spec ->
                                NavigationBarItem(
                                    selected = tab == spec.tab,
                                    onClick = { tabName = spec.tab.name },
                                    icon = {
                                        Icon(
                                            if (tab == spec.tab) spec.selectedIcon else spec.icon,
                                            contentDescription = S.t(spec.labelKey, lang),
                                        )
                                    },
                                    label = { Text(S.t(spec.labelKey, lang)) },
                                )
                            }
                            // Prominent centre Add action.
                            Box(
                                modifier = Modifier.weight(1f),
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .offset(y = (-6).dp)
                                        .size(56.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primary)
                                        .clickable { overlay = Overlay.Add(TxType.EXPENSE) }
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
                            tabSpecs.drop(2).forEach { spec ->
                                NavigationBarItem(
                                    selected = tab == spec.tab,
                                    onClick = { tabName = spec.tab.name },
                                    icon = {
                                        Icon(
                                            if (tab == spec.tab) spec.selectedIcon else spec.icon,
                                            contentDescription = S.t(spec.labelKey, lang),
                                        )
                                    },
                                    label = { Text(S.t(spec.labelKey, lang)) },
                                )
                            }
                        }
                    },
                ) { padding ->
                    Column(
                        Modifier
                            .fillMaxSize()
                            .padding(padding),
                    ) {
                        if (settings.sampleData) {
                            SampleDataBanner(
                                lang = lang,
                                onRemove = { repo.clearSampleData() },
                            )
                        }
                        AnimatedContent(
                            targetState = tab,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            transitionSpec = {
                                (fadeIn(tween(180)) + slideInVertically(tween(220)) { it / 32 })
                                    .togetherWith(fadeOut(tween(120)))
                            },
                            label = "tab",
                        ) { current ->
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
                        }
                    }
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
