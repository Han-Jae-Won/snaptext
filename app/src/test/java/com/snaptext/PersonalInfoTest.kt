package com.snaptext

import com.snaptext.PersonalInfo.Kind
import com.snaptext.ocr.OcrPiece
import com.snaptext.ocr.OcrWord
import com.snaptext.ocr.Pt
import com.snaptext.ocr.TextBox
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonalInfoTest {
    private fun kinds(text: String) = PersonalInfo.find(text).map { it.kind }
    private fun box(l: Float, t: Float, r: Float, b: Float) = TextBox(listOf(Pt(l, t), Pt(r, t), Pt(r, b), Pt(l, b)), 0.9f)

    @Test fun residentNumbers() {
        assertEquals(listOf(Kind.ID), kinds("주민등록번호 900101-1234567"))
        assertEquals(listOf(Kind.ID), kinds("900101 - 2234567"))
        assertEquals(listOf(Kind.ID), kinds("9001011234567"))
        assertEquals(listOf(Kind.ID), kinds("900101-1******"))
        assertEquals(emptyList<Kind>(), kinds("991301-1234567".replace("-", "/")))
    }

    @Test fun phones() {
        for (t in listOf("010-1234-5678", "010.1234.5678", "010 1234 5678", "01012345678", "02-123-4567", "(031) 123-4567", "+82 10-1234-5678", "O1O-1234-5678", "070-1234-5678")) {
            assertEquals(t, listOf(Kind.PHONE), kinds("연락처 $t 입니다"))
        }
    }

    @Test fun cards() {
        assertEquals(listOf(Kind.CARD), kinds("카드 1234-5678-9012-3456"))
        assertEquals(listOf(Kind.CARD), kinds("1234 56** **** 3456"))
        assertEquals(listOf(Kind.CARD), kinds("1234567890123456"))
    }

    @Test fun accounts() {
        assertEquals(listOf(Kind.ACCOUNT), kinds("110-123-456789"))
        assertEquals(listOf(Kind.ACCOUNT), kinds("국민은행 12345678901234"))
        assertEquals("국민은행 **************", PersonalInfo.masked("국민은행 12345678901234"))
    }

    @Test fun ordinaryNumbersStay() {
        for (t in listOf("2026-12-24", "2026.12.24 14:30", "합계 1,234,500원", "123-45-67890", "제2026-1234호", "10,000 20,000 30,000", "1588-1234")) {
            assertEquals(t, emptyList<Kind>(), kinds(t))
        }
    }

    @Test fun masksOnlyTheHits() {
        val text = "홍길동 010-1234-5678 a.b@test.com 3층"
        assertEquals("홍길동 ***-****-**** *.*@****.*** 3층", PersonalInfo.masked(text))
        val phone = PersonalInfo.find(text).first { it.kind == Kind.PHONE }.key
        assertEquals("홍길동 010-1234-5678 *.*@****.*** 3층", PersonalInfo.masked(text, setOf(phone)))
    }

    @Test fun boxCoversTheNumberOnly() {
        val words = listOf(OcrWord(box(0f, 0f, 60f, 20f), "연락처"), OcrWord(box(70f, 0f, 200f, 20f), "010-1234-5678"))
        val spot = PersonalInfo.onPhoto(listOf(OcrPiece(box(0f, 0f, 200f, 20f), "연락처 010-1234-5678", words))).single()
        val b = spot.boxes.single()
        assertTrue(b.minX in 60f..70f && b.maxX > 200f && b.minY < 0f && b.maxY > 20f)
    }

    @Test fun boxWithoutMatchingWordsIsEstimated() {
        val b = PersonalInfo.onPhoto(listOf(OcrPiece(box(0f, 0f, 200f, 20f), "연락처 010-1234-5678"))).single().boxes.single()
        assertTrue("${b.minX}", b.minX in 40f..75f && b.maxX >= 200f)
    }

    @Test fun numberReadInTwoPieces() {
        val spot = PersonalInfo.onPhoto(
            listOf(OcrPiece(box(90f, 0f, 160f, 20f), "-5678"), OcrPiece(box(0f, 0f, 85f, 20f), "010-1234")),
        ).single()
        assertEquals(2, spot.boxes.size)
    }

    @Test fun sameNumberHasOneKey() {
        val a = PersonalInfo.find("010-1234-5678").single().key
        assertEquals(a, PersonalInfo.find("010 1234 5678").single().key)
    }

    @Test fun aGuessedEdgeCoversMoreThanASureOne() {
        val box = TextBox(listOf(Pt(100f, 0f), Pt(700f, 0f), Pt(700f, 50f), Pt(100f, 50f)), 1f)
        val piece = OcrPiece(box, "주민등록번호 900101-1234567")
        val part = PersonalInfo.part(piece, 7, 20)
        val whole = PersonalInfo.part(piece, 0, 20)
        val plain = 100f + 600f * (6 * 1.0f + 0.35f) / (6 * 1.0f + 0.35f + 13 * 0.55f + 0.35f)
        assertEquals(plain - 35f, part.corners[0].x, 1f)
        assertEquals(715f, part.corners[1].x, 1f)
        assertEquals(85f, whole.corners[0].x, 1f)
    }
}
