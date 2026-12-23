package com.snaptext

import org.junit.Assert.assertEquals
import org.junit.Test

class PdfExporterTest {
    @Test
    fun sanitizesFileNameAndAppendsPdfExtension() {
        assertEquals("회의록_2026.pdf", PdfExporter.sanitizeFileName("회의록/2026"))
        assertEquals("report.pdf", PdfExporter.sanitizeFileName("report.pdf"))
        assertEquals("report.pdf", PdfExporter.sanitizeFileName("report.PDF"))
        assertEquals("fallback.pdf", PdfExporter.sanitizeFileName("   ", fallback = "fallback"))
        assertEquals("report.txt", PdfExporter.sanitizeFileName("report.pdf", extension = "txt"))
    }
}
