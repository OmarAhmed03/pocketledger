package com.pocketledger.data

import java.io.File
import java.io.FileOutputStream

/**
 * One JSON document on disk that is never lost to a bad write or a damaged file.
 *
 * - Writes go to a temp file, are synced, then renamed over the document.
 * - Every successful load refreshes a ".bak" copy of the last good document.
 * - An unreadable document is set aside as ".damaged", never overwritten, and
 *   the backup is used instead.
 */
class SafeStore(private val dir: File?, private val name: String) {
    enum class Source { MAIN, BACKUP, NONE }
    data class Loaded<T>(val value: T?, val source: Source, val damaged: Boolean)

    private val main get() = File(dir, name)
    private val backup get() = File(dir, "$name.bak")
    private val damagedCopy get() = File(dir, "$name.damaged")

    /** [parse] must throw on anything it cannot read. */
    fun <T> load(parse: (String) -> T): Loaded<T> {
        fun attempt(f: File): T? = if (!f.exists()) null else runCatching { parse(f.readText()) }.getOrNull()
        val value = attempt(main)
        if (value != null) {
            runCatching { copy(main, backup) }
            return Loaded(value, Source.MAIN, false)
        }
        val damaged = main.exists()
        if (damaged) runCatching { copy(main, damagedCopy) }
        val old = attempt(backup) ?: return Loaded(null, Source.NONE, damaged)
        return Loaded(old, Source.BACKUP, damaged)
    }

    /** Read without touching any file, for widgets and receivers. */
    fun <T> peek(parse: (String) -> T): T? =
        listOf(main, backup).firstNotNullOfOrNull { f -> if (f.exists()) runCatching { parse(f.readText()) }.getOrNull() else null }

    @Synchronized
    fun save(text: String) {
        val tmp = File(dir, "$name.tmp")
        FileOutputStream(tmp).use { it.write(text.toByteArray()); it.fd.sync() }
        if (!tmp.renameTo(main)) { copy(tmp, main); tmp.delete() }
    }

    fun deleteCopies() { backup.delete(); damagedCopy.delete() }

    private fun copy(from: File, to: File) {
        val tmp = File(dir, to.name + ".tmp")
        from.copyTo(tmp, overwrite = true)
        if (!tmp.renameTo(to)) { tmp.copyTo(to, overwrite = true); tmp.delete() }
    }
}
