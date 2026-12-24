package com.snaptext

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class BackupTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun backup(photo: ByteArray): ByteArray {
        val file = tmp.newFile().apply { writeBytes(photo) }
        return ByteArrayOutputStream().also { out ->
            Backup.Writer(out).run {
                add("collection/quotes.json", "[]")
                add("history/12.jpg", file)
                add("history/12.txt", "안녕하세요")
                add("history/pinned.txt", "12")
                finish()
            }
        }.toByteArray()
    }

    private val noise = ByteArray(200_000).also { java.util.Random(1).nextBytes(it) }

    @Test
    fun whatGoesInComesOut() {
        val dir = tmp.newFolder()
        Backup.unpack(backup(noise).inputStream(), dir)
        assertTrue(File(dir, "history/12.jpg").readBytes().contentEquals(noise))
        assertEquals("안녕하세요", File(dir, "history/12.txt").readText())
        assertEquals("12", File(dir, "history/pinned.txt").readText())
        assertEquals("[]", File(dir, "collection/quotes.json").readText())
    }

    @Test
    fun aFileCutShortAnywhereIsRefused() {
        val whole = backup(noise)
        // Where the entries end is where a cut is easiest to miss, so the tail is tried byte by byte.
        val central = whole.size - 600
        for (length in (0 until central step 9973) + (central until whole.size - 400)) {
            val dir = tmp.newFolder()
            val complete = runCatching { Backup.unpack(whole.copyOf(length).inputStream(), dir) }
            if (complete.isSuccess) {
                assertTrue(File(dir, "history/12.jpg").readBytes().contentEquals(noise))
                assertEquals("12", File(dir, "history/pinned.txt").readText())
            } else {
                assertTrue("$length: ${complete.exceptionOrNull()}", complete.exceptionOrNull() is Backup.NotABackup)
            }
        }
    }

    @Test
    fun otherFilesAreRefused() {
        assertThrows(Backup.NotABackup::class.java) { Backup.unpack("hello".byteInputStream(), tmp.newFolder()) }
        val zip = ByteArrayOutputStream().also { out -> ZipOutputStream(out).use { it.putNextEntry(ZipEntry("a.txt")); it.closeEntry() } }
        assertThrows(Backup.NotABackup::class.java) { Backup.unpack(zip.toByteArray().inputStream(), tmp.newFolder()) }
    }

    @Test
    fun nothingIsWrittenOutsideItsFolder() {
        val out = ByteArrayOutputStream()
        Backup.Writer(out).run {
            add("history/../../evil.txt", "x")
            add("history/evil.sh", "x")
            add("../evil.jpg", "x")
            add("settings/1.jpg", "x")
            finish()
        }
        val root = tmp.newFolder()
        val dir = File(root, "in").apply { mkdirs() }
        Backup.unpack(out.toByteArray().inputStream(), dir)
        assertEquals(listOf(root, dir), root.walk().toList())
        assertFalse(Backup.isHistoryFile("../1.jpg"))
    }

    @Test
    fun onlyTheOldestUnpinnedRecordsAreOverTheLimit() {
        val items = (5L downTo 1L).map { HistoryItem(it, File("$it.jpg"), File("$it.txt"), pinned = it == 1L) }
        assertEquals(listOf(3L, 2L), HistoryStore.overLimit(items, 2).map { it.id })
        assertTrue(HistoryStore.overLimit(items, 4).isEmpty())
    }
}
