package com.pocketledger.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.pocketledger.data.ParsedReceipt
import com.pocketledger.data.ReceiptParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.max

/**
 * Voice input via the system speech recognizer. No RECORD_AUDIO permission is
 * requested by us: the recognizer activity handles the microphone itself.
 * Language follows the app language (ar-EG / en-US).
 */
@Composable
fun VoiceButton(lang: String, onText: (String) -> Unit) {
    val context = LocalContext.current
    var error by remember { mutableStateOf<String?>(null) }
    var listening by remember { mutableStateOf(false) }

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        listening = false
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull { it.isNotBlank() }
            if (spoken != null) {
                error = null
                onText(spoken.trim())
            }
        }
        // RESULT_CANCELED covers both "user backed out" and "heard nothing";
        // staying silent is kinder than an error for either.
    }

    Column {
        FilledTonalButton(
            enabled = !listening,
            onClick = {
                error = null
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(
                        RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                        RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
                    )
                    val localeTag = if (lang == "ar") "ar-EG" else "en-US"
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeTag)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, localeTag)
                    putExtra(RecognizerIntent.EXTRA_PROMPT, S.t("listening", lang))
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
                }
                if (intent.resolveActivity(context.packageManager) == null) {
                    error = S.t("voice_unavailable", lang)
                    return@FilledTonalButton
                }
                try {
                    listening = true
                    launcher.launch(intent)
                } catch (e: ActivityNotFoundException) {
                    listening = false
                    error = S.t("voice_unavailable", lang)
                } catch (e: SecurityException) {
                    listening = false
                    error = S.t("mic_denied", lang)
                }
            },
            modifier = Modifier.heightIn(min = 48.dp)
                .semantics { contentDescription = S.t("voice", lang) },
        ) {
            Icon(Icons.Filled.Mic, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(Tokens.spaceS))
            Text(if (listening) S.t("listening", lang) else S.t("voice", lang))
        }
        error?.let { msg ->
            Spacer(Modifier.height(Tokens.spaceXs))
            Text(
                msg, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = Tokens.spaceXs),
            )
        }
    }
}

/**
 * Receipt photo -> on-device ML Kit OCR -> ReceiptParser.
 * Camera goes through TakePicturePreview (system camera, no CAMERA permission),
 * gallery through GetContent (no storage permission). OCR runs off the main
 * thread and the recognizer is always closed.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReceiptButton(lang: String, onParsed: (ParsedReceipt) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showSheet by remember { mutableStateOf(false) }
    var processing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val sheetState = rememberModalBottomSheetState()

    fun processBitmap(bitmap: Bitmap) {
        processing = true
        error = null
        scope.launch {
            val parsed = withContext(Dispatchers.Default) {
                runCatching {
                    val scaled = downsample(bitmap, MAX_OCR_DIMENSION)
                    try {
                        val text = recognizeText(scaled)
                        ReceiptParser.parse(text)
                    } finally {
                        if (scaled !== bitmap) scaled.recycle()
                    }
                }.getOrNull()
            }
            processing = false
            if (parsed == null || (parsed.amountCents == null && parsed.merchant.isBlank())) {
                error = S.t("receipt_failed", lang)
            } else {
                onParsed(parsed)
            }
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicturePreview()
    ) { bitmap ->
        if (bitmap != null) processBitmap(bitmap)
        // Null = user cancelled the camera; no error needed.
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        processing = true
        error = null
        scope.launch {
            val bitmap = withContext(Dispatchers.IO) {
                runCatching { decodeDownsampled(context, uri, MAX_OCR_DIMENSION) }.getOrNull()
            }
            if (bitmap == null) {
                processing = false
                error = S.t("receipt_failed", lang)
            } else {
                processBitmap(bitmap)
            }
        }
    }

    Column {
        FilledTonalButton(
            enabled = !processing,
            onClick = { error = null; showSheet = true },
            modifier = Modifier.heightIn(min = 48.dp)
                .semantics { contentDescription = S.t("receipt", lang) },
        ) {
            if (processing) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp), strokeWidth = 2.dp,
                )
                Spacer(Modifier.width(Tokens.spaceS))
                Text(S.t("reading_receipt", lang))
            } else {
                Icon(Icons.Filled.ReceiptLong, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(Tokens.spaceS))
                Text(S.t("receipt", lang))
            }
        }
        error?.let { msg ->
            Spacer(Modifier.height(Tokens.spaceXs))
            Text(
                msg, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = Tokens.spaceXs),
            )
        }
    }

    if (showSheet) {
        ModalBottomSheet(
            onDismissRequest = { showSheet = false },
            sheetState = sheetState,
        ) {
            Column(
                Modifier.fillMaxWidth()
                    .padding(horizontal = Tokens.spaceXl, vertical = Tokens.spaceL),
                verticalArrangement = Arrangement.spacedBy(Tokens.spaceS),
            ) {
                Text(S.t("receipt", lang), style = MaterialTheme.typography.titleLarge)
                Text(
                    S.t("receipt_intro", lang), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(Tokens.spaceS))
                ReceiptOptionRow(
                    icon = Icons.Filled.PhotoCamera,
                    title = S.t("take_photo", lang),
                    subtitle = if (lang == "ar") "بكاميرا التليفون" else "Using the phone camera",
                ) {
                    showSheet = false
                    runCatching { cameraLauncher.launch(null) }
                        .onFailure { error = S.t("camera_denied", lang) }
                }
                ReceiptOptionRow(
                    icon = Icons.Filled.PhotoLibrary,
                    title = S.t("pick_photo", lang),
                    subtitle = if (lang == "ar") "صورة موجودة عندك" else "A photo you already have",
                ) {
                    showSheet = false
                    runCatching { galleryLauncher.launch("image/*") }
                        .onFailure { error = S.t("receipt_failed", lang) }
                }
                Spacer(Modifier.height(Tokens.spaceL))
            }
        }
    }
}

@Composable
private fun ReceiptOptionRow(
    icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp)
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(Tokens.radiusM))
            .clickable(onClick = onClick)
            .padding(horizontal = Tokens.spaceM, vertical = Tokens.spaceS)
            .semantics { contentDescription = title },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        androidx.compose.foundation.layout.Box(
            Modifier.size(48.dp).clip(CircleShape)
                .background(
                    MaterialTheme.colorScheme.primaryContainer
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(26.dp))
        }
        Spacer(Modifier.width(Tokens.spaceM))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private const val MAX_OCR_DIMENSION = 2048

/** Scale down (never up) so the longest side is at most [maxDimension]. */
private fun downsample(bitmap: Bitmap, maxDimension: Int): Bitmap {
    val longest = max(bitmap.width, bitmap.height)
    if (longest <= maxDimension) return bitmap
    val scale = maxDimension.toFloat() / longest
    return Bitmap.createScaledBitmap(
        bitmap,
        (bitmap.width * scale).toInt().coerceAtLeast(1),
        (bitmap.height * scale).toInt().coerceAtLeast(1),
        true,
    )
}

/** Decode a gallery image with bounds-first sampling so huge photos stay cheap. */
private fun decodeDownsampled(
    context: android.content.Context, uri: Uri, maxDimension: Int,
): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, bounds)
    } ?: return null
    var sample = 1
    while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxDimension) sample *= 2
    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    val decoded = context.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, options)
    } ?: return null
    return downsample(decoded, maxDimension)
}

/** ML Kit OCR as a suspend function; recognizer is always closed. */
private suspend fun recognizeText(bitmap: Bitmap): String {
    val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    try {
        return suspendCancellableCoroutine { cont ->
            recognizer.process(InputImage.fromBitmap(bitmap, 0))
                .addOnSuccessListener { result ->
                    if (cont.isActive) cont.resume(result.text)
                }
                .addOnFailureListener { e ->
                    if (cont.isActive) cont.resumeWithException(e)
                }
        }
    } finally {
        recognizer.close()
    }
}
