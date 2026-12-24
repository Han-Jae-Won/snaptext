package com.snaptext

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TextDiffTest {
    /** Each change as "old>new". */
    private fun diff(before: String, after: String) = TextDiff.compare(before, after).changes.map { c ->
        (c.before?.let(before::substring) ?: "") + ">" + (c.after?.let(after::substring) ?: "")
    }

    @Test
    fun findsAChangedAmount() {
        assertEquals(listOf("1,000,000원을>1,500,000원을"), diff("갑은 을에게 1,000,000원을 지급한다.", "갑은 을에게 1,500,000원을 지급한다."))
    }

    @Test
    fun spacingLineBreaksAndLoosePunctuationDontCount() {
        assertEquals(emptyList<String>(), diff("제 1 조 (목적)\n이 계약은 “갑”과", "제1조 (목적) 이 계약은 \"갑\"과."))
        assertEquals(1f, TextDiff.compare("제 1 조", "제1조").same)
    }

    @Test
    fun aChangeNextToOtherSpacing() {
        assertEquals(listOf("갑은>병은"), diff("제 1 조 갑은 을 에게 준다", "제1조 병은 을에게 준다"))
        assertEquals(listOf("100>1100"), diff("금 100 만원 정", "금 1100 만원정"))
    }

    @Test
    fun insertedAndRemoved() {
        assertEquals(listOf(">즉시"), diff("계약을 해지한다", "계약을 즉시 해지한다"))
        assertEquals(listOf("서면으로>"), diff("계약을 서면으로 해지한다", "계약을 해지한다"))
        assertEquals(listOf("끝>"), diff("계약 끝", "계약"))
        assertEquals(listOf(">전부"), diff("", "전부"))
    }

    @Test
    fun aMinusSignCounts() {
        assertEquals(listOf("-5도>5도"), diff("기온 -5도", "기온 5도"))
    }

    @Test
    fun partsPutBothTextsTogether() {
        val before = "가 나나 다다 라라"
        val after = "가 나나 마마 라라 바바"
        val parts = TextDiff.parts(before, after, TextDiff.compare(before, after).changes)
        assertEquals("가 나나 [-다다][+마마] 라라 [+바바]", parts.joinToString("") {
            when (it.kind) {
                TextDiff.Kind.SAME -> it.text
                TextDiff.Kind.REMOVED -> "[-${it.text}]"
                TextDiff.Kind.ADDED -> "[+${it.text}]"
            }
        })
        val gone = TextDiff.parts("가 나나 다다", "가 다다", TextDiff.compare("가 나나 다다", "가 다다").changes)
        assertEquals(listOf("가 ", "나나", "다다"), gone.map { it.text })
    }

    @Test
    fun theNewTextIsAlwaysWhole() {
        val random = java.util.Random(7)
        repeat(300) {
            fun text() = (0 until random.nextInt(14)).joinToString(" ") { listOf("가", "나나", "다다다", "가나", "1", ".", "나").let { w -> w[random.nextInt(w.size)] } }
            val before = text()
            val after = text()
            val result = TextDiff.compare(before, after)
            val parts = TextDiff.parts(before, after, result.changes)
            assertEquals(after, parts.filter { it.kind != TextDiff.Kind.REMOVED }.joinToString("") { it.text })
            // What both have is the same on both sides, whatever the spacing.
            fun bare(s: String) = s.filterNot { it.isWhitespace() || it == '.' }
            var old = before
            result.changes.asReversed().forEach { c -> c.before?.let { old = old.removeRange(it) } }
            assertEquals("$before | $after", bare(old), bare(parts.filter { it.kind == TextDiff.Kind.SAME }.joinToString("") { it.text }))
        }
    }

    @Test
    fun differentDocumentsShareLittle() {
        assertTrue(TextDiff.compare("오늘 점심은 김치찌개", "제1조 계약의 목적").same < 0.2f)
        assertEquals(0f, TextDiff.compare("", "글").same)
        assertEquals(1f, TextDiff.compare("", "").same)
    }

    @Test
    fun longDocuments() {
        val words = List(12_000) { "낱말${it % 5000}${if (it % 7 == 0) "고유$it" else ""}" }
        val other = words.toMutableList().apply {
            this[100] = "바뀜"
            this[6000] = "바뀜"
            removeAt(11_000)
            addAll(3000, List(5) { "추가$it" })
        }
        val started = System.nanoTime()
        assertEquals(4, diff(words.joinToString(" "), other.joinToString(" ")).size)
        assertTrue((System.nanoTime() - started) / 1_000_000_000 < 10)
    }
}
