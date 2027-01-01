package com.pocketledger

import com.pocketledger.data.SafeStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SafeStoreTest {
    @get:Rule val tmp = TemporaryFolder()
    private val parse: (String) -> String = { require(it.startsWith("ok")) { "bad" }; it }
    private fun file(n: String) = File(tmp.root, n)

    @Test fun firstRunHasNothing() {
        val l = SafeStore(tmp.root, "d").load(parse)
        assertNull(l.value); assertFalse(l.damaged)
    }

    @Test fun savesAndLoads() {
        val s = SafeStore(tmp.root, "d"); s.save("ok 1"); s.save("ok 2")
        assertEquals("ok 2", s.load(parse).value)
        assertFalse(file("d.tmp").exists())
    }

    @Test fun damagedFileFallsBackAndIsKept() {
        val s = SafeStore(tmp.root, "d"); s.save("ok 1"); s.load(parse)
        file("d").writeText("{ half a fi")
        val l = s.load(parse)
        assertEquals("ok 1", l.value); assertEquals(SafeStore.Source.BACKUP, l.source); assertTrue(l.damaged)
        assertEquals("{ half a fi", file("d.damaged").readText())
        s.save("ok 3") // starting again must not destroy the evidence
        assertEquals("{ half a fi", file("d.damaged").readText())
    }

    @Test fun emptyFileCountsAsDamaged() {
        val s = SafeStore(tmp.root, "d"); s.save("ok 1"); s.load(parse); file("d").writeText("")
        assertEquals("ok 1", s.load(parse).value)
    }

    @Test fun missingMainUsesBackup() {
        val s = SafeStore(tmp.root, "d"); s.save("ok 1"); s.load(parse); file("d").delete()
        assertEquals("ok 1", s.load(parse).value); assertEquals("ok 1", s.peek(parse))
    }

    @Test fun damagedWithNoBackupIsReported() {
        file("d").writeText("nope")
        val l = SafeStore(tmp.root, "d").load(parse)
        assertNull(l.value); assertTrue(l.damaged); assertEquals("nope", file("d.damaged").readText())
    }
}
