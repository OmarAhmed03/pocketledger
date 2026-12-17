package com.pocketledger.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.pocketledger.data.AiKeys
import com.pocketledger.data.AiProvider
import com.pocketledger.data.CloudAi
import kotlinx.coroutines.launch

private fun trAi(lang: String, en: String, ar: String): String = if (lang == "ar") ar else en

private sealed interface KeyTestState {
    data object Idle : KeyTestState
    data object Testing : KeyTestState
    data class Done(val ok: Boolean, val message: String) : KeyTestState
}

/**
 * Settings → AI: optional Gemini/Groq API keys (the user's own), stored
 * encrypted on-device. Gemini is tried first, Groq is the fallback. Without
 * keys, natural-language input uses the offline rule parser as before.
 */
@Composable
fun AiSettingsSection(lang: String) {
    val context = LocalContext.current
    val keys = remember { AiKeys(context) }
    var refresh by remember { mutableStateOf(0) }

    AppCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Filled.AutoAwesome, contentDescription = null,
                tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.width(Tokens.spaceM))
            Column(Modifier.weight(1f)) {
                Text(
                    trAi(lang, "Smart sentence input", "فهم الجمل بالذكاء الاصطناعي"),
                    style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
                )
                Text(
                    trAi(
                        lang,
                        "Optional. Paste your own free API key and sentences like " +
                            "“سلفت أحمد ٥٠٠ واشتريت قهوة ٨٥” are understood by AI. " +
                            "Gemini is tried first, Groq is the backup.",
                        "اختياري. الصق مفتاح API المجاني بتاعك وجمل زي " +
                            "«سلفت أحمد ٥٠٠ واشتريت قهوة ٨٥» هتتفهم بالذكاء الاصطناعي. " +
                            "بنجرب Gemini الأول وGroq احتياطي.",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(Tokens.spaceM))
        Text(
            trAi(
                lang,
                "Privacy: only the sentence you type (or speak) plus your account, " +
                    "category and person names are sent to the provider. Your ledger, " +
                    "balances and history never leave this phone, and your keys are " +
                    "stored encrypted on the device. Nothing is saved without your " +
                    "confirmation on the preview screen.",
                "الخصوصية: الجملة اللي بتكتبها (أو بتقولها) وأسماء حساباتك وفئاتك " +
                    "والأشخاص بس هي اللي بتتبعت لمقدم الخدمة. سجلاتك وأرصدتك وتاريخك " +
                    "مش بيخرجوا من التليفون، ومفاتيحك متخزنة مشفرة على الجهاز. " +
                    "ومفيش حاجة بتتحفظ من غير تأكيدك في شاشة المعاينة.",
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(Tokens.spaceM))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        key(refresh) {
            AiKeyRow(
                provider = AiProvider.GEMINI,
                title = trAi(lang, "Gemini API key", "مفتاح Gemini"),
                hint = trAi(lang, "From Google AI Studio (aistudio.google.com)",
                    "من Google AI Studio (aistudio.google.com)"),
                lang = lang, keys = keys, onChanged = { refresh++ },
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            AiKeyRow(
                provider = AiProvider.GROQ,
                title = trAi(lang, "Groq API key (backup)", "مفتاح Groq (احتياطي)"),
                hint = trAi(lang, "From console.groq.com — used if Gemini is busy",
                    "من console.groq.com — بيشتغل لو Gemini مشغول"),
                lang = lang, keys = keys, onChanged = { refresh++ },
            )
        }
        Spacer(Modifier.height(Tokens.spaceS))
        Text(
            trAi(
                lang,
                "No key? Sentence input still works offline with the built-in parser.",
                "من غير مفتاح؟ إدخال الجمل هيشتغل برضه أوفلاين بالمفسر المدمج.",
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun AiKeyRow(
    provider: AiProvider,
    title: String,
    hint: String,
    lang: String,
    keys: AiKeys,
    onChanged: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val saved = remember(provider) { keys.get(provider) }
    var editing by remember(provider) { mutableStateOf(saved == null) }
    var input by remember(provider) { mutableStateOf("") }
    var visible by remember(provider) { mutableStateOf(false) }
    var test by remember(provider) { mutableStateOf<KeyTestState>(KeyTestState.Idle) }

    Column(Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
        Spacer(Modifier.height(Tokens.spaceS))
        Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
        Text(
            hint, style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(Tokens.spaceS))
        if (!editing && saved != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Filled.CheckCircle, contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(Tokens.spaceS))
                Text(
                    AiKeys.mask(saved),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.weight(1f)
                        .semantics { contentDescription = title },
                )
                OutlinedButton(
                    onClick = { editing = true; input = ""; test = KeyTestState.Idle },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text(trAi(lang, "Replace", "استبدال")) }
                IconButton(
                    onClick = { keys.clear(provider); onChanged() },
                    modifier = Modifier.size(48.dp)
                        .semantics {
                            contentDescription = trAi(lang, "Delete key", "حذف المفتاح")
                        },
                ) {
                    Icon(
                        Icons.Filled.Delete, contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                    )
                }
            }
        } else {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it; test = KeyTestState.Idle },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(title) },
                placeholder = { Text(trAi(lang, "Paste your key", "الصق المفتاح هنا")) },
                singleLine = true,
                visualTransformation = if (visible) VisualTransformation.None
                    else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                trailingIcon = {
                    IconButton(
                        onClick = { visible = !visible },
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(
                            if (visible) Icons.Filled.VisibilityOff
                            else Icons.Filled.Visibility,
                            contentDescription = trAi(lang, "Show or hide key",
                                "إظهار أو إخفاء المفتاح"),
                        )
                    }
                },
            )
            Spacer(Modifier.height(Tokens.spaceS))
            Row(
                horizontalArrangement = Arrangement.spacedBy(Tokens.spaceS),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(
                    onClick = {
                        keys.set(provider, input)
                        input = ""
                        onChanged()
                    },
                    enabled = input.isNotBlank(),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text(trAi(lang, "Save key", "حفظ المفتاح")) }
                if (saved != null) {
                    OutlinedButton(
                        onClick = { editing = false; input = "" },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) { Text(S.t("cancel", lang)) }
                }
            }
        }
        Spacer(Modifier.height(Tokens.spaceS))
        Row(
            horizontalArrangement = Arrangement.spacedBy(Tokens.spaceS),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val testKeyValue = if (editing) input.trim().ifBlank { null } else saved
            OutlinedButton(
                onClick = {
                    val k = testKeyValue ?: return@OutlinedButton
                    test = KeyTestState.Testing
                    scope.launch {
                        val code = CloudAi.testKey(provider, k)
                        test = KeyTestState.Done(
                            ok = code in 200..299,
                            message = when {
                                code in 200..299 -> trAi(lang,
                                    "${provider.label} key works.",
                                    "مفتاح ${provider.label} شغال.")
                                code == 400 || code == 401 || code == 403 -> trAi(lang,
                                    "The provider rejected this key. Check you pasted the whole key.",
                                    "مقدم الخدمة رفض المفتاح. اتأكد إنك لصقت المفتاح كامل.")
                                code == 429 -> trAi(lang,
                                    "Key accepted, but the free limit is busy right now. Try again in a bit.",
                                    "المفتاح مقبول بس الحد المجاني مشغول دلوقتي. جرّب بعد شوية.")
                                code == -1 -> trAi(lang,
                                    "No connection. Check your internet and try again.",
                                    "مفيش اتصال. اتأكد من الإنترنت وجرّب تاني.")
                                else -> trAi(lang,
                                    "Test failed (HTTP $code). Try again later.",
                                    "الاختبار فشل (HTTP $code). جرّب بعدين.")
                            },
                        )
                    }
                },
                enabled = testKeyValue != null && test != KeyTestState.Testing,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                if (test == KeyTestState.Testing) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(Tokens.spaceS))
                    Text(trAi(lang, "Testing…", "بنجرب…"))
                } else {
                    Text(trAi(lang, "Test", "تجربة"))
                }
            }
            when (val t = test) {
                is KeyTestState.Done -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        if (t.ok) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline,
                        contentDescription = null,
                        tint = if (t.ok) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(Tokens.spaceS))
                    Text(
                        t.message, style = MaterialTheme.typography.bodySmall,
                        color = if (t.ok) MaterialTheme.colorScheme.onSurfaceVariant
                            else MaterialTheme.colorScheme.error,
                    )
                }
                else -> Spacer(Modifier.weight(1f))
            }
        }
        Spacer(Modifier.height(Tokens.spaceS))
    }
}
