package com.snaptext

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class HistoryStoreTest {
    @get:Rule val tmp = TemporaryFolder()
    private val dir get() = File(tmp.root, "history")
    private fun store(limit: Int = 0) = HistoryStore(tmp.root) { limit }

    private fun record(id: Long, text: String = "글 $id") {
        dir.mkdirs()
        File(dir, "$id.jpg").writeText("photo $id")
        File(dir, "$id.txt").writeText(text)
    }

    @Test fun deletedRecordsComeBackWhole() {
        listOf(1L, 2L, 3L).forEach(::record)
        val store = store()
        store.togglePin(2)
        store.saveChat(2, "[]")
        store.setLabel(listOf(2), "영수증", true)
        val before = store.list()

        store.delete(listOf(1, 2))
        assertEquals(listOf(3L), store.list().map { it.id })
        store.undoDelete()
        assertEquals(before, store.list())
        assertEquals("[]", store.loadChat(2))
        assertEquals(listOf("영수증"), store.list().first { it.id == 2L }.labels)
        assertTrue(store.list().first { it.id == 2L }.pinned)
    }

    @Test fun afterTheTrashIsEmptiedNothingComesBack() {
        record(1)
        val store = store()
        store.delete(listOf(1))
        store.emptyTrash()
        store.undoDelete()
        assertTrue(store.list().isEmpty())
        assertEquals(emptyList<String>(), tmp.root.walk().filter { it.isFile && it.name != "schema.version" }.map { it.name }.toList())
    }

    @Test fun onlyTheLastDeletionIsUndone() {
        listOf(1L, 2L).forEach(::record)
        val store = store()
        store.delete(listOf(1))
        store.delete(listOf(2))
        store.undoDelete()
        assertEquals(listOf(2L), store.list().map { it.id })
    }

    @Test fun deletingOneRecordLeavesSimilarIdsAlone() {
        listOf(1L, 12L).forEach(::record)
        val store = store()
        store.delete(listOf(1))
        assertEquals(listOf(12L), store.list().map { it.id })
    }

    @Test fun pagesBecomeOneRecordInTheirOrder() {
        listOf(1L, 2L, 3L).forEach(::record)
        val store = store()
        store.setLabel(listOf(1), "공부", true)
        val (id, photos) = store.merge(listOf(3, 1, 2), listOf("셋", "하나", "둘"), "셋\n\n하나\n\n둘")!!
        val item = store.list().single()
        assertEquals(id, item.id)
        assertEquals("셋\n\n하나\n\n둘", item.text)
        assertEquals(listOf("photo 3", "photo 1", "photo 2"), item.photos.map { it.readText() })
        assertEquals(item.photos, photos)
        assertEquals(3, item.pages)
        assertEquals(listOf("공부"), item.labels)
        assertEquals(listOf("셋", "하나", "둘"), store.pageTexts(id))

        store.delete(listOf(id))
        assertTrue(store.list().isEmpty())
        store.undoDelete()
        assertEquals(3, store.list().single().photos.size)
    }

    @Test fun aPageWhoseRecordIsGoneIsLeftOut() {
        listOf(1L, 2L).forEach(::record)
        val store = store()
        val (id, photos) = store.merge(listOf(1, null, 9, 2), listOf("a", "b", "c", "d"), "abcd")!!
        assertEquals(listOf("photo 1", null, null, "photo 2"), photos.map { it?.readText() })
        assertEquals(listOf("a", "d"), store.pageTexts(id))
        assertNull(store.merge(listOf(9, 8), listOf("a", "b"), "ab"))
        assertEquals(1, store.list().size)
    }

    @Test fun labelsGoOnAndOff() {
        listOf(1L, 2L).forEach(::record)
        val store = store()
        store.setLabel(listOf(1, 2, 7), "명함", true)
        store.setLabel(listOf(1), "명함", true)
        store.setLabel(listOf(2), "명함", false)
        assertEquals(mapOf(1L to listOf("명함"), 2L to emptyList()), store.list().associate { it.id to it.labels })
        assertFalse(File(dir, "7.labels").exists())
    }

    @Test fun theLimitRemovesAllFilesOfOldRecords() {
        listOf(1L, 2L, 3L).forEach(::record)
        store().run { setLabel(listOf(1), "공부", true); saveChat(1, "[]") }
        store(limit = 2).trim()
        assertEquals(setOf("2.jpg", "2.txt", "3.jpg", "3.txt"), dir.list()!!.filter { it != "schema.version" }.toSet())
    }

    @Test fun backupTakesInTheNewFiles() {
        listOf("1.jpg", "1.p1.jpg", "1.p12.jpg", "1.parts.json", "1.labels", "1.pages", "1.txt").forEach { assertTrue(it, Backup.isHistoryFile(it)) }
        listOf("1.p1.txt", "1.px.jpg", "../1.labels", "1.labels.sh").forEach { assertFalse(it, Backup.isHistoryFile(it)) }
        // Only the first photo makes a record.
        assertFalse(Backup.isPhoto("1.p1.jpg"))
        listOf(1L, 2L).forEach(::record)
        val from = store()
        val (id, _) = from.merge(listOf(1, 2), listOf("a", "b"), "ab")!!
        from.setLabel(listOf(id), "공부", true)
        val unpacked = tmp.newFolder("unpacked")
        from.eachFile { it.copyTo(File(unpacked, it.name)) }
        val other = HistoryStore(tmp.newFolder("other")) { 0 }
        assertEquals(1, other.restore(unpacked))
        val item = other.list().single()
        assertEquals(listOf("photo 1", "photo 2"), item.photos.map { it.readText() })
        assertEquals(listOf("공부"), item.labels)
    }
}
