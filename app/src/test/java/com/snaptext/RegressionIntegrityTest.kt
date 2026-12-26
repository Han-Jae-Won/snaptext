package com.snaptext

import com.snaptext.ocr.BatchPageOrder
import com.snaptext.ocr.CopyTextFormat
import com.snaptext.ocr.HandwritingQuality
import com.snaptext.ocr.OcrPiece
import com.snaptext.ocr.OcrResult
import com.snaptext.ocr.Pt
import com.snaptext.ocr.TextBox
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.MessageDigest

class RegressionIntegrityTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test
    fun handwritingModelMatchesRecordedBaselineHash() {
        val candidates = listOf(
            File("../models/handwriting-rec-2.onnx"),
            File("models/handwriting-rec-2.onnx"),
        )
        val model = candidates.firstOrNull { it.isFile }
        assertTrue("Expected models/handwriting-rec-2.onnx to exist", model != null)
        val digest = MessageDigest.getInstance("SHA-256")
        model!!.inputStream().use { input ->
            val buf = ByteArray(8192)
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                digest.update(buf, 0, n)
            }
        }
        val sha256 = digest.digest().joinToString("") { "%02x".format(it) }
        assertEquals(HandwritingQuality.RECORDED_MODEL_SHA256, sha256)
    }

    @Test
    fun characterErrorRateThresholdMatchesRecordedBenchmark() {
        assertEquals(0.0, HandwritingQuality.characterErrorRate("오늘 회의 메모", "오늘회의메모"), 1e-9)
        val ref = "가".repeat(186)
        val within = "가".repeat(166) + "나".repeat(20) // 20/186 = 0.107526...
        val over = "가".repeat(165) + "나".repeat(21) // 21/186 = 0.112903...
        assertTrue(HandwritingQuality.characterErrorRate(ref, within) <= HandwritingQuality.MAX_RECORDED_CER)
        assertFalse(HandwritingQuality.characterErrorRate(ref, over) <= HandwritingQuality.MAX_RECORDED_CER)
    }

    @Test
    fun copyTextFormatKeepsOrJoinsLineBreaks() {
        val raw = "첫 번째 줄\n두 번째 줄\r\n  세 번째\t줄  \n\n네 번째"
        assertEquals(raw, CopyTextFormat.format(raw, singleLine = false))
        assertEquals("첫 번째 줄 두 번째 줄 세 번째 줄 네 번째", CopyTextFormat.format(raw, singleLine = true))
    }

    @Test
    fun pdfScanTextAppliesEditedTextForSearchablePdf() {
        val box1 = TextBox(listOf(Pt(0f, 0f), Pt(200f, 0f), Pt(200f, 30f), Pt(0f, 30f)), 0.9f)
        val box2 = TextBox(listOf(Pt(0f, 40f), Pt(200f, 40f), Pt(200f, 70f), Pt(0f, 70f)), 0.9f)
        val ocr = OcrResult(
            text = "원본 첫 줄\n원본 둘째 줄",
            pieces = listOf(OcrPiece(box1, "원본 첫 줄"), OcrPiece(box2, "원본 둘째 줄")),
            boxCount = 2,
            imageWidth = 1000,
            imageHeight = 1400,
            elapsedMs = 10,
        )
        val scan = PdfScanText.of(ocr)!!
        val sameLines = PdfScanText.withEdits(scan, "고친 첫 줄\n고친 둘째 줄")
        assertEquals(listOf("고친 첫 줄", "고친 둘째 줄"), sameLines.lines.map { it.second })

        val changedLines = PdfScanText.withEdits(scan, "한 줄\n두 줄\n세 줄")
        assertEquals(listOf("한 줄", "두 줄", "세 줄"), changedLines.lines.map { it.second })
        assertTrue(changedLines.lines.all { it.first.height > 0f && it.first.width > 0f })
    }

    @Test
    fun batchPageOrderMoveAndRemoveKeepExactSequence() {
        val pages = listOf("p1", "p2", "p3", "p4")
        assertEquals(listOf("p2", "p1", "p3", "p4"), BatchPageOrder.move(pages, 1, -1))
        assertEquals(listOf("p1", "p3", "p2", "p4"), BatchPageOrder.move(pages, 1, 1))
        assertEquals(pages, BatchPageOrder.move(pages, 0, -1))
        assertEquals(pages, BatchPageOrder.move(pages, 3, 1))
        assertEquals(listOf("p1", "p3", "p4"), BatchPageOrder.removeAt(pages, 1))
    }

    @Test
    fun sampleDocumentDummyFieldsAreMaskedByPersonalInfo() {
        val masked = PersonalInfo.masked("연습용 연락처: 010-0000-0000\n연습용 이메일: sample@example.com")
        assertFalse(masked.contains("010-0000-0000"))
        assertFalse(masked.contains("sample@example.com"))
    }

    @Test
    fun replaceWithRedactedOverwritesOriginalAndDeletesExtraFiles() {
        val dir = File(tmp.root, "history").apply { mkdirs() }
        File(dir, "10.jpg").writeText("original photo")
        File(dir, "10.p1.jpg").writeText("second photo")
        File(dir, "10.parts.json").writeText("""["a","b"]""")
        File(dir, "10.pages").writeText("2")
        File(dir, "10.txt").writeText("010-1234-5678")
        File(dir, "10.chat.json").writeText("[]")
        val store = HistoryStore(tmp.root) { 0 }

        store.replaceWithRedactedTextAndCleanup(10L, "010-****-****") { out ->
            out.write("redacted photo".toByteArray())
        }

        val item = store.list().single()
        assertEquals("010-****-****", item.text)
        assertEquals("redacted photo", item.photo.readText())
        assertEquals(1, item.pages)
        assertTrue(item.photos.isEmpty())
        assertFalse(File(dir, "10.p1.jpg").exists())
        assertFalse(File(dir, "10.parts.json").exists())
        assertFalse(File(dir, "10.chat.json").exists())
    }
}
