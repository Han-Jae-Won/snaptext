package com.snaptext

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfPagesTest {
    @Test
    fun knowsAPdfByItsContent() {
        assertTrue(PdfPages.looksLikePdf("%PDF-1.7\n".toByteArray()))
        // Some files have a few bytes before the header.
        assertTrue(PdfPages.looksLikePdf("\uFEFF\r\n%PDF-1.4".toByteArray()))
        assertFalse(PdfPages.looksLikePdf(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte())))
        assertFalse(PdfPages.looksLikePdf(ByteArray(0)))
    }

    @Test
    fun drawsPagesSharpButNotTooLarge() {
        // A4 at 300 dpi.
        assertEquals(2479 to 3508, PdfPages.renderSize(595, 842))
        // A business card is enlarged.
        assertEquals(1600, PdfPages.renderSize(144, 255).second)
        // A poster and a long receipt stay within memory, in shape.
        for ((w, h) in listOf(2384 to 3370, 200 to 6000)) {
            val (pw, ph) = PdfPages.renderSize(w, h)
            assertTrue(pw.toLong() * ph <= 12_100_000)
            assertEquals(w.toDouble() / h, pw.toDouble() / ph, 0.01)
        }
    }
}
