package com.snaptext

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OnDeviceProofreaderTest {
    private fun rejoin(pieces: List<OnDeviceProofreader.Piece>) = pieces.joinToString("") { it.text + it.sepAfter }

    @Test
    fun shortTextIsOnePiece() {
        val pieces = OnDeviceProofreader.chunk("첫 줄\n둘째 줄")
        assertEquals(1, pieces.size)
        assertEquals("첫 줄\n둘째 줄", rejoin(pieces))
    }

    @Test
    fun groupsLinesUnderLimitAndKeepsLineBreaks() {
        val text = (1..20).joinToString("\n") { "줄 번호 $it 입니다" }
        val pieces = OnDeviceProofreader.chunk(text, max = 40)
        assertTrue(pieces.size > 1)
        assertTrue(pieces.all { it.text.length <= 40 })
        assertEquals(text, rejoin(pieces))
    }

    @Test
    fun splitsLongLineAtSpaces() {
        val longLine = (1..30).joinToString(" ") { "단어$it" }
        val text = "머리\n$longLine\n꼬리"
        val pieces = OnDeviceProofreader.chunk(text, max = 30)
        assertTrue(pieces.all { it.text.length <= 30 })
        assertEquals(text, rejoin(pieces))
    }

    @Test
    fun keepsBlankLinesAcrossPieces() {
        val text = "가".repeat(30) + "\n\n" + "나".repeat(30) + "\n\n\n끝"
        assertEquals(text, rejoin(OnDeviceProofreader.chunk(text, max = 30)))
    }
}
