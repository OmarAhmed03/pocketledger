package com.pocketledger.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * In-app updates via GitHub Releases. Manual check only: nothing here runs
 * unless the user taps "Check for updates". This is the only network use in
 * the app; no financial data ever leaves the phone.
 */
data class ReleaseInfo(
    val version: String,        // tag without leading "v", e.g. "0.1.3"
    val tag: String,            // raw tag, e.g. "v0.1.3"
    val notes: String,
    val publishedAt: String,    // ISO-8601 from GitHub, may be blank
    val apkUrl: String?,
    val apkName: String?,
    val apkSizeBytes: Long,
)

sealed interface UpdateCheck {
    data class UpToDate(val latestVersion: String) : UpdateCheck
    data class Available(val release: ReleaseInfo) : UpdateCheck
    /** [noReleases] = repo has no releases yet (HTTP 404), not a real error. */
    data class Failed(val noReleases: Boolean = false) : UpdateCheck
}

object Updater {
    // The repository's permanent id, so renaming it never breaks updates in
    // copies that are already installed.
    const val LATEST_RELEASE_URL =
        "https://api.github.com/repositories/1498644027/releases/latest"

    /** Numeric dotted-version compare: negative if [a] < [b], 0 if equal. */
    fun compareVersions(a: String, b: String): Int {
        fun parts(v: String): List<Int> = v.trim().removePrefix("v").removePrefix("V")
            .substringBefore('-').substringBefore('+')
            .split('.').map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
        val pa = parts(a); val pb = parts(b)
        for (i in 0 until maxOf(pa.size, pb.size)) {
            val x = pa.getOrElse(i) { 0 }; val y = pb.getOrElse(i) { 0 }
            if (x != y) return x.compareTo(y)
        }
        return 0
    }

    fun isNewer(candidate: String, current: String): Boolean =
        compareVersions(candidate, current) > 0

    /** Parse a GitHub "latest release" JSON payload; null if unusable. */
    fun parseRelease(json: String): ReleaseInfo? = runCatching {
        val root = JSONObject(json)
        val tag = root.optString("tag_name").trim()
        if (tag.isBlank()) return null
        var apkUrl: String? = null
        var apkName: String? = null
        var apkSize = 0L
        val assets = root.optJSONArray("assets")
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name")
                if (name.endsWith(".apk", ignoreCase = true)) {
                    apkName = name
                    apkUrl = asset.optString("browser_download_url").ifBlank { null }
                    apkSize = asset.optLong("size", 0L)
                    break
                }
            }
        }
        ReleaseInfo(
            version = tag.removePrefix("v").removePrefix("V"),
            tag = tag,
            notes = root.optString("body").trim(),
            publishedAt = root.optString("published_at"),
            apkUrl = apkUrl,
            apkName = apkName,
            apkSizeBytes = apkSize,
        )
    }.getOrNull()

    /** Fetch and evaluate the latest release against [currentVersion]. */
    suspend fun check(currentVersion: String): UpdateCheck = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(LATEST_RELEASE_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 10_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "PocketLedger/$currentVersion")
            }
            when (conn.responseCode) {
                HttpURLConnection.HTTP_OK -> {
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    val release = parseRelease(body)
                        ?: return@withContext UpdateCheck.Failed()
                    if (isNewer(release.version, currentVersion) && release.apkUrl != null) {
                        UpdateCheck.Available(release)
                    } else {
                        // Same/older version, or a release with no APK asset.
                        UpdateCheck.UpToDate(release.version)
                    }
                }
                HttpURLConnection.HTTP_NOT_FOUND -> UpdateCheck.Failed(noReleases = true)
                else -> UpdateCheck.Failed()
            }
        } catch (e: Exception) {
            UpdateCheck.Failed()
        } finally {
            conn?.disconnect()
        }
    }
}
