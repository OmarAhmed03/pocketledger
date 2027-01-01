package com.pocketledger.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.security.SecureRandom

/** The phone's side of the mailbox service in /mailbox: sends the study summary, collects what Claude suggests. */
class Mailbox(val address: String, private val password: String, private val post: (String, String, String) -> String = ::httpPost) {
    val connectorUrl: String get() = "$address/mcp"

    private fun call(path: String, body: JSONObject = JSONObject()): JSONObject = JSONObject(post("$address$path", password, body.toString()))

    /** [save] must have the suggestions safely on disk when it returns; only then does the mailbox let go of them. */
    fun sync(snapshot: JSONObject, save: (JSONArray) -> Unit) {
        val got = call("/app/sync", JSONObject().put("snapshot", snapshot)).optJSONArray("suggestions") ?: JSONArray()
        if (got.length() == 0) return
        save(got)
        val ids = JSONArray().also { a -> for (i in 0 until got.length()) got.optJSONObject(i)?.optString("id")?.let { a.put(it) } }
        call("/app/sync", JSONObject().put("taken", ids))
    }

    /** A short code to type on the page Claude opens, and the minutes it lasts. */
    fun code(): Pair<String, Int> = call("/app/code").let { it.getString("code") to it.optInt("minutes", 10) }

    /** Empties the mailbox and signs every assistant out of it. */
    fun wipe() { call("/app/wipe") }

    companion object {
        fun newPassword(): String {
            val b = ByteArray(32).also { SecureRandom().nextBytes(it) }
            return b.joinToString("") { "%02x".format(it) }
        }

        /** The address alone, from whatever was pasted; null unless it is https. */
        fun address(pasted: String): String? = runCatching {
            val t = pasted.trim().let { if ("://" in it) it else "https://$it" }
            val u = URI(t)
            if (u.scheme != "https" || u.host.isNullOrBlank() || '.' !in u.host || u.userInfo != null) null
            else "https://${u.host.lowercase()}" + if (u.port > 0) ":${u.port}" else ""
        }.getOrNull()

        fun errorText(e: Throwable, lang: String): String { val ar = lang == "ar"; return when {
            e is HttpFailure && e.code == 401 -> if (ar) "الصندوق مش قابل كلمة السر. اتأكد إنك حطيتها في OWNER_KEY." else "The mailbox did not accept the password. Check that it is saved as OWNER_KEY."
            e is HttpFailure && e.code == 503 -> if (ar) "الصندوق شغال، بس ناقص كلمة السر في OWNER_KEY." else "The mailbox is running but has no password yet. Add it as OWNER_KEY."
            e is HttpFailure -> if (ar) "الصندوق رد بمشكلة (${e.code}). جرّب تاني." else "The mailbox answered with a problem (${e.code}). Try again."
            e is IOException -> if (ar) "مش واصل للصندوق. اتأكد من النت والعنوان." else "Could not reach the mailbox. Check the internet and the address."
            else -> if (ar) "العنوان ده مش للصندوق." else "That address is not a mailbox."
        } }

        private fun httpPost(url: String, password: String, body: String): String {
            val c = URL(url).openConnection() as HttpURLConnection
            try {
                c.requestMethod = "POST"; c.connectTimeout = 15_000; c.readTimeout = 30_000; c.doOutput = true
                c.instanceFollowRedirects = false
                c.setRequestProperty("Content-Type", "application/json"); c.setRequestProperty("Authorization", "Bearer $password")
                c.outputStream.use { it.write(body.toByteArray()) }
                if (c.responseCode !in 200..299) throw HttpFailure(c.responseCode, "")
                return c.inputStream.bufferedReader().use { it.readText() }
            } finally { c.disconnect() }
        }
    }
}
