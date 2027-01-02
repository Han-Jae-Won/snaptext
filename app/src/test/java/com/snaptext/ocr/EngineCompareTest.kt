package com.snaptext.ocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EngineCompareTest {
    @Test
    fun profilesCoverAllThreeOfflineEngines() {
        assertEquals(
            setOf(OfflineOcrEngine.ML_KIT, OfflineOcrEngine.PPOCR, OfflineOcrEngine.TESSERACT),
            EngineComparison.profiles.map { it.engine }.toSet(),
        )
        assertTrue(EngineComparison.profiles.all { it.strengths.isNotEmpty() && it.cautions.isNotEmpty() })
    }

    @Test
    fun recommendMatchesDocumentKind() {
        assertEquals(OfflineOcrEngine.ML_KIT, EngineComparison.recommend(DocumentKind.PRINT, false).engine)
        assertEquals(ReadMode.PRINT, EngineComparison.recommend(DocumentKind.PRINT, false).applyMode)
        assertEquals(OfflineOcrEngine.ML_KIT, EngineComparison.recommend(DocumentKind.RECEIPT, true).engine)
        assertEquals(OfflineOcrEngine.ML_KIT, EngineComparison.recommend(DocumentKind.MIXED_ENGLISH, false).engine)

        val handMissing = EngineComparison.recommend(DocumentKind.HANDWRITING, handwritingReady = false)
        assertEquals(OfflineOcrEngine.PPOCR, handMissing.engine)
        assertTrue(handMissing.reason.contains("받아 두면"))

        val handReady = EngineComparison.recommend(DocumentKind.HANDWRITING, handwritingReady = true)
        assertEquals(OfflineOcrEngine.PPOCR, handReady.engine)
        assertTrue(handReady.reason.contains("이미 준비"))
    }

    @Test
    fun statusLabelReflectsAvailability() {
        assertTrue(EngineComparison.statusLabel(OfflineOcrEngine.ML_KIT, false).contains("바로"))
        assertTrue(EngineComparison.statusLabel(OfflineOcrEngine.PPOCR, true).contains("준비됨"))
        assertTrue(EngineComparison.statusLabel(OfflineOcrEngine.PPOCR, false).contains("받으면"))
        assertTrue(EngineComparison.statusLabel(OfflineOcrEngine.TESSERACT, true).contains("미포함"))
    }

    @Test
    fun summarizePicksHigherScoreAndFormatsReport() {
        val box = TextBox(listOf(Pt(0f, 0f), Pt(100f, 0f), Pt(100f, 20f), Pt(0f, 20f)), 0.7f)
        val ml = EngineComparison.toRunResult(
            OfflineOcrEngine.ML_KIT,
            OcrResult(
                text = "오늘 메모",
                pieces = listOf(OcrPiece(box.copy(score = 0.6f), "오늘 메모")),
                boxCount = 1,
                imageWidth = 1000,
                imageHeight = 1000,
                elapsedMs = 320,
            ),
        )
        val pp = EngineComparison.toRunResult(
            OfflineOcrEngine.PPOCR,
            OcrResult(
                text = "오늘 회의 메모 정리",
                pieces = listOf(OcrPiece(box.copy(score = 0.9f), "오늘 회의 메모 정리")),
                boxCount = 1,
                imageWidth = 1000,
                imageHeight = 1000,
                elapsedMs = 890,
                handwriting = true,
            ),
        )

        val summary = EngineComparison.summarize(listOf(ml, pp), handwritingReady = true)
        assertEquals(OfflineOcrEngine.PPOCR, summary.clearer)
        assertTrue(summary.verdict.contains("PP-OCR"))

        val report = EngineComparison.buildReport(summary)
        assertTrue(report.contains("구글 ML Kit"))
        assertTrue(report.contains("PP-OCR"))
        assertTrue(report.contains("Tesseract4Android"))
        assertTrue(report.contains("0.32초"))
        assertTrue(report.contains("0.89초"))
        assertFalse(report.isBlank())
    }

    @Test
    fun summarizeHandlesEmptyResults() {
        val empty = EngineComparison.toRunResult(
            OfflineOcrEngine.ML_KIT,
            OcrResult("", emptyList(), 0, 100, 100, 100),
        )
        val summary = EngineComparison.summarize(listOf(empty), handwritingReady = false)
        assertNull(summary.clearer)
        assertTrue(summary.verdict.contains("없어요"))
    }
}
