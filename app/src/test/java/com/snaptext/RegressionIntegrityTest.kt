package com.snaptext

import com.snaptext.ocr.BatchPageOrder
import com.snaptext.ocr.CopyTextFormat
import com.snaptext.ocr.DocumentSearch
import com.snaptext.ocr.HandwritingQuality
import com.snaptext.ocr.OcrPiece
import com.snaptext.ocr.OcrResult
import com.snaptext.ocr.Pt
import com.snaptext.ocr.ResultCandidates
import com.snaptext.ocr.TextBox
import com.snaptext.ocr.ValueCandidate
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
    fun copyTextFormatKeepsOriginalOrCleansLineBreaksByParagraph() {
        val raw = "첫 번째 줄\n두 번째 줄\r\n  세 번째\t줄  \n\n네 번째 문단\n이어지는 문장"
        assertEquals(raw, CopyTextFormat.format(raw, CopyTextFormat.Mode.ORIGINAL))
        assertEquals(
            "첫 번째 줄 두 번째 줄 세 번째 줄\n\n네 번째 문단 이어지는 문장",
            CopyTextFormat.format(raw, CopyTextFormat.Mode.CLEAN_LINE_BREAKS),
        )
        assertEquals(
            "첫 번째 줄 두 번째 줄 세 번째 줄\n\n네 번째 문단 이어지는 문장",
            CopyTextFormat.format(raw, singleLine = true),
        )
    }

    @Test
    fun documentSearchFindsAllCaseInsensitiveMatches() {
        val text = "SnapText로 문서를 읽고\nsnaptext에서 PDF를 만듭니다."
        val ranges = DocumentSearch.findRanges(text, "snaptext")
        assertEquals(2, ranges.size)
        assertEquals("SnapText", text.substring(ranges[0]))
        assertEquals("snaptext", text.substring(ranges[1]))
        assertTrue(DocumentSearch.findRanges(text, "   ").isEmpty())
        assertTrue(DocumentSearch.findRanges(text, "없는낱말").isEmpty())
    }

    @Test
    fun pdfDefaultBaseNameUsesDateAndFirstLineOrFallsBack() {
        val named = PdfExporter.defaultBaseName(nowMillis = 0L, firstLineSource = "\n  회의록: 12/27 일정*  \n본문")
        assertTrue(named.endsWith("_회의록 12 27 일정"))
        assertTrue(Regex("""\d{4}-\d{2}-\d{2}_.+""").matches(named))
        val fallback = PdfExporter.defaultBaseName(nowMillis = 0L, firstLineSource = "   \n\t  ")
        assertTrue(fallback.startsWith("SnapText_"))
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

    @Test
    fun batchPageOrderReplaceAtChangesOnlyTargetPage() {
        val pages = listOf("p1", "p2", "p3", "p4")
        assertEquals(listOf("p1", "new2", "p3", "p4"), BatchPageOrder.replaceAt(pages, 1, "new2"))
        assertEquals(pages, BatchPageOrder.replaceAt(pages, -1, "x"))
        assertEquals(pages, BatchPageOrder.replaceAt(pages, 9, "x"))
    }

    @Test
    fun resultCandidatesExtractDatesAndAmountsWithTotalFirst() {
        val sample = """
            영수증
            날짜: 2026년 12월 27일
            아메리카노 4,500원
            합계 12,500원
        """.trimIndent()
        val found = ResultCandidates.extract(sample)
        assertTrue(found.any { it.kind == ValueCandidate.Kind.DATE && it.display.contains("2026년 12월 27일") })
        val amounts = found.filter { it.kind == ValueCandidate.Kind.AMOUNT }
        assertTrue(amounts.isNotEmpty())
        assertEquals("12,500원", amounts.first().display)
    }

    @Test
    fun historyStoreMigratesLegacyDirectoryToSchemaVersion1() {
        val dir = File(tmp.root, "history").apply { mkdirs() }
        File(dir, "42.jpg").writeText("legacy photo")
        File(dir, "42.txt").writeText("legacy text")
        assertFalse(File(dir, "schema.version").exists())

        val store = HistoryStore(tmp.root) { 0 }
        assertEquals(HistoryStore.SCHEMA_VERSION, store.schemaVersion())
        assertEquals("42.jpg", store.list().single().photo.name)
        assertEquals("legacy text", store.list().single().text)
    }

    @Test
    fun tempFileRulesDeletesFilesAndClearsDirectory() {
        val cache = File(tmp.root, "pdf_cache").apply { mkdirs() }
        val a = File(cache, "a.pdf").apply { writeText("a") }
        val b = File(cache, "b.txt").apply { writeText("b") }
        assertEquals(1, TempFileRules.deleteFiles(listOf(a, null, File(cache, "missing"))))
        assertFalse(a.exists())
        assertTrue(b.exists())
        assertEquals(1, TempFileRules.clearDirectoryContents(cache))
        assertTrue(cache.isDirectory)
        assertTrue(cache.listFiles().orEmpty().isEmpty())
    }
}
