package com.pocketledger.ui

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.Settings as AndroidSettings
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.pocketledger.data.ReleaseInfo
import com.pocketledger.data.UpdateCheck
import com.pocketledger.data.Updater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

private fun tr(lang: String, en: String, ar: String): String = if (lang == "ar") ar else en

private sealed interface UpdateUiState {
    data object Idle : UpdateUiState
    data object Checking : UpdateUiState
    data class UpToDate(val latest: String) : UpdateUiState
    data class Available(val release: ReleaseInfo) : UpdateUiState
    data class Downloading(val release: ReleaseInfo, val progress: Float) : UpdateUiState
    data class Downloaded(val release: ReleaseInfo, val file: File) : UpdateUiState
    data class Failed(val noReleases: Boolean) : UpdateUiState
}

/**
 * "Check for updates" block inside Settings → About. Manual only: the network
 * is touched solely when the user taps, to ask GitHub for the latest release
 * and (if they choose) download its APK.
 */
@Composable
fun UpdateSection(lang: String, currentVersion: String) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf<UpdateUiState>(UpdateUiState.Idle) }
    var progress by remember { mutableFloatStateOf(0f) }

    fun check() {
        state = UpdateUiState.Checking
        scope.launch {
            state = when (val r = Updater.check(currentVersion)) {
                is UpdateCheck.UpToDate -> UpdateUiState.UpToDate(r.latestVersion)
                is UpdateCheck.Available -> UpdateUiState.Available(r.release)
                is UpdateCheck.Failed -> UpdateUiState.Failed(r.noReleases)
            }
        }
    }

    fun install(file: File) {
        if (!context.packageManager.canRequestPackageInstalls()) {
            runCatching {
                context.startActivity(
                    Intent(
                        AndroidSettings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:${context.packageName}"),
                    )
                )
            }
            return
        }
        runCatching {
            val uri = FileProvider.getUriForFile(
                context, "${context.packageName}.fileprovider", file,
            )
            context.startActivity(
                Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "application/vnd.android.package-archive")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
        }
    }

    fun download(release: ReleaseInfo) {
        val url = release.apkUrl ?: return
        progress = 0f
        state = UpdateUiState.Downloading(release, 0f)
        scope.launch {
            val file = withContext(Dispatchers.IO) {
                downloadApk(context, release, url) { p -> progress = p }
            }
            state = if (file != null) {
                install(file)
                UpdateUiState.Downloaded(release, file)
            } else {
                UpdateUiState.Failed(noReleases = false)
            }
        }
    }

    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(vertical = Tokens.spaceS),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Filled.SystemUpdate, contentDescription = null,
            tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(Tokens.spaceM))
        Column(Modifier.weight(1f)) {
            Text(
                tr(lang, "Check for updates", "التحقق من التحديثات"),
                style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium,
            )
            Text(
                tr(lang, "Version $currentVersion · via GitHub Releases",
                    "الإصدار $currentVersion · من GitHub Releases"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        when (state) {
            is UpdateUiState.Checking -> CircularProgressIndicator(Modifier.size(24.dp))
            is UpdateUiState.Downloading -> CircularProgressIndicator(Modifier.size(24.dp))
            else -> OutlinedButton(
                onClick = { check() }, modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(Tokens.spaceS))
                Text(tr(lang, "Check", "تحقق"))
            }
        }
    }

    when (val s = state) {
        is UpdateUiState.Idle, is UpdateUiState.Checking -> Unit
        is UpdateUiState.UpToDate -> StatusLine(
            Icons.Filled.CheckCircle,
            tr(lang, "You're on the latest version (${s.latest}).",
                "أنت على أحدث إصدار (${s.latest})."),
        )
        is UpdateUiState.Failed -> StatusLine(
            Icons.Filled.Refresh,
            if (s.noReleases) tr(
                lang,
                "No releases published yet. Check again later.",
                "لسه مفيش إصدارات منشورة. جرّب تاني بعدين.",
            ) else tr(
                lang,
                "Couldn't check for updates. Check your connection and try again.",
                "معرفناش نتحقق من التحديثات. راجع اتصالك وجرّب تاني.",
            ),
            isError = !s.noReleases,
        )
        is UpdateUiState.Available -> ReleaseDetails(lang, s.release) {
            Button(
                onClick = { download(s.release) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(Tokens.spaceS))
                Text(tr(lang, "Download & install ${s.release.version}",
                    "تنزيل وتثبيت ${s.release.version}"))
            }
        }
        is UpdateUiState.Downloading -> Column(Modifier.padding(bottom = Tokens.spaceS)) {
            Text(
                tr(lang, "Downloading ${s.release.version}…",
                    "جاري تنزيل ${s.release.version}…"),
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(Tokens.spaceS))
            if (progress > 0f) {
                LinearProgressIndicator(
                    progress = { progress }, modifier = Modifier.fillMaxWidth(),
                )
            } else {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        }
        is UpdateUiState.Downloaded -> Column(Modifier.padding(bottom = Tokens.spaceS)) {
            StatusLine(
                Icons.Filled.CheckCircle,
                tr(lang, "Downloaded ${s.release.version}. If the installer didn't open, tap Install.",
                    "تم تنزيل ${s.release.version}. لو المثبّت مفتحش، اضغط تثبيت."),
            )
            Spacer(Modifier.height(Tokens.spaceS))
            Button(
                onClick = { install(s.file) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Text(tr(lang, "Install ${s.release.version}", "تثبيت ${s.release.version}"))
            }
            if (!context.packageManager.canRequestPackageInstalls()) {
                Spacer(Modifier.height(Tokens.spaceS))
                Text(
                    tr(lang,
                        "Android may ask you to allow installing apps from PocketLedger first.",
                        "أندرويد ممكن يطلب منك السماح بتثبيت التطبيقات من PocketLedger الأول."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun StatusLine(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String,
    isError: Boolean = false,
) {
    Row(
        Modifier.fillMaxWidth().padding(bottom = Tokens.spaceS),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            icon, contentDescription = null, modifier = Modifier.size(20.dp),
            tint = if (isError) MaterialTheme.colorScheme.error
            else MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.width(Tokens.spaceS))
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun ReleaseDetails(
    lang: String,
    release: ReleaseInfo,
    action: @Composable () -> Unit,
) {
    Column(Modifier.padding(bottom = Tokens.spaceS)) {
        Text(
            tr(lang, "Update available: ${release.version}",
                "يوجد تحديث: ${release.version}"),
            style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
        )
        val meta = buildList {
            if (release.publishedAt.length >= 10) add(release.publishedAt.substring(0, 10))
            if (release.apkSizeBytes > 0) add(
                String.format(Locale.US, "%.1f MB", release.apkSizeBytes / 1_048_576.0)
            )
        }.joinToString(" · ")
        if (meta.isNotBlank()) {
            Text(
                meta, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (release.notes.isNotBlank()) {
            Spacer(Modifier.height(Tokens.spaceS))
            Text(
                release.notes, style = MaterialTheme.typography.bodyMedium,
                maxLines = 8,
            )
        }
        Spacer(Modifier.height(Tokens.spaceM))
        action()
    }
}

/** Download via DownloadManager into app-specific storage; null on failure. */
private suspend fun downloadApk(
    context: Context,
    release: ReleaseInfo,
    url: String,
    onProgress: (Float) -> Unit,
): File? {
    val dir = File(
        context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "updates",
    ).apply { mkdirs() }
    val name = release.apkName?.takeIf { it.endsWith(".apk", true) }
        ?: "pocketledger-${release.version}.apk"
    val dest = File(dir, name)
    if (dest.exists()) dest.delete()
    val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
    val request = DownloadManager.Request(Uri.parse(url))
        .setTitle("PocketLedger ${release.version}")
        .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
        .setDestinationUri(Uri.fromFile(dest))
    val id = runCatching { dm.enqueue(request) }.getOrNull() ?: return null
    while (true) {
        val cursor = dm.query(DownloadManager.Query().setFilterById(id))
        if (cursor == null || !cursor.moveToFirst()) {
            cursor?.close()
            return null
        }
        val status = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
        val done = cursor.getLong(
            cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
        )
        val total = cursor.getLong(
            cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
        )
        cursor.close()
        if (total > 0) onProgress((done.toFloat() / total).coerceIn(0f, 1f))
        when (status) {
            DownloadManager.STATUS_SUCCESSFUL ->
                return dest.takeIf { it.exists() && it.length() > 0 }
            DownloadManager.STATUS_FAILED -> return null
            else -> delay(500)
        }
    }
}
