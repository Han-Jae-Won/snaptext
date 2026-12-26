package com.snaptext

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import com.snaptext.ocr.OcrResult
import com.snaptext.ocr.TextBox
import com.snaptext.ocr.angle
import java.io.File
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.min

enum class PdfContentMode(val label: String, val description: String) {
    TEXT_ONLY("텍스트만", "편집한 글자를 A4 문서로 깔끔하게 저장"),
    PHOTO_AND_TEXT("사진 + 텍스트", "사진과 인식된 글자를 함께 저장"),
    PHOTO_ONLY("사진만", "사진만 스캔본으로 저장. 글자 검색도 돼요"),
}

data class PdfSourcePage(
    val text: String,
    val photoFile: File?,
    /** What was read from the photo and where, so its text can be searched and copied in the PDF. */
    val scan: PdfScanText? = null,
    /** The history record of this page alone. */
    val historyId: Long? = null,
)

/** Lines of text with their boxes, in pixels of an image [width] x [height]. */
class PdfScanText(val width: Int, val height: Int, val lines: List<Pair<TextBox, String>>) {
    companion object {
        fun of(result: OcrResult): PdfScanText? =
            if (result.imageWidth <= 0 || result.imageHeight <= 0) null
            else PdfScanText(result.imageWidth, result.imageHeight, result.pieces.map { it.box to it.text })

        /**
         * Returns a searchable layer reflecting [editedText].
         * If line count matches the OCR lines, keeps each original bounding box;
         * otherwise distributes the edited lines evenly across the page area.
         */
        fun withEdits(scan: PdfScanText, editedText: String): PdfScanText {
            val editedLines = editedText.lines().map { it.trimEnd() }.filter { it.isNotBlank() }
            if (editedLines.isEmpty()) return scan
            if (editedLines.size == scan.lines.size) {
                return PdfScanText(
                    scan.width,
                    scan.height,
                    scan.lines.mapIndexed { i, (box, _) -> box to editedLines[i] },
                )
            }
            val left = scan.lines.minOfOrNull { it.first.minX } ?: (scan.width * 0.05f)
            val right = scan.lines.maxOfOrNull { it.first.maxX } ?: (scan.width * 0.95f)
            val top = scan.lines.minOfOrNull { it.first.minY } ?: (scan.height * 0.05f)
            val bottom = scan.lines.maxOfOrNull { it.first.maxY } ?: (scan.height * 0.95f)
            val step = ((bottom - top) / editedLines.size).coerceAtLeast(12f)
            val newLines = editedLines.mapIndexed { i, line ->
                val y0 = top + i * step
                val y1 = (y0 + step * 0.85f).coerceAtLeast(y0 + 1f)
                val box = TextBox(
                    listOf(
                        com.snaptext.ocr.Pt(left, y0),
                        com.snaptext.ocr.Pt(right, y0),
                        com.snaptext.ocr.Pt(right, y1),
                        com.snaptext.ocr.Pt(left, y1),
                    ),
                    score = 1f,
                )
                box to line
            }
            return PdfScanText(scan.width, scan.height, newLines)
        }
    }
}

object PdfExporter {
    private const val A4_WIDTH = 595
    private const val A4_HEIGHT = 842
    private const val MARGIN = 44f
    private const val FOOTER_HEIGHT = 24f
    private const val MAX_PHOTO_SIDE = 1600

    fun defaultBaseName(nowMillis: Long = System.currentTimeMillis(), firstLineSource: String = ""): String {
        val dateStamp = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(nowMillis))
        val firstLine = firstLineSource
            .lineSequence()
            .map { it.trim() }
            .firstOrNull { it.isNotEmpty() }
            ?.replace(Regex("""[\\/:*?"<>|]+"""), " ")
            ?.replace(Regex("""\s+"""), " ")
            ?.trim()
            ?.take(32)
            .orEmpty()
        if (firstLine.isNotEmpty()) return "${dateStamp}_$firstLine"
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(nowMillis))
        return "SnapText_$stamp"
    }

    /** A safe file name ending in [extension] ("pdf" or "txt"). */
    fun sanitizeFileName(raw: String, fallback: String = defaultBaseName(), extension: String = "pdf"): String {
        val cleaned = raw.trim()
            .replace(Regex("""\.(?:pdf|txt)$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""[\\/:*?"<>|]+"""), "_")
            .trim()
        val base = if (cleaned.isBlank()) fallback else cleaned.take(80)
        return "$base.$extension"
    }

    /** Writes the result as a PDF, or as plain text when [mode] is null. */
    fun write(out: OutputStream, pages: List<PdfSourcePage>, editedText: String, textEdited: Boolean, mode: PdfContentMode?) {
        if (mode == null) out.write(editedText.toByteArray()) else writePdf(out, pages, editedText, textEdited, mode)
    }

    /** Creates the file in cacheDir/pdf, to be handed to [share]. */
    fun createShareable(
        context: Context,
        safeName: String,
        pages: List<PdfSourcePage>,
        editedText: String,
        textEdited: Boolean,
        mode: PdfContentMode?,
    ): File? = runCatching {
        TempFileRules.clearShareCache(context)
        val dir = File(context.cacheDir, "pdf").apply { mkdirs() }
        val file = File(dir, safeName)
        file.outputStream().use { out -> write(out, pages, editedText, textEdited, mode) }
        file
    }.getOrNull()

    fun share(context: Context, file: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = if (file.extension == "txt") "text/plain" else "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, file.nameWithoutExtension)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun writePdf(
        out: OutputStream,
        pages: List<PdfSourcePage>,
        editedText: String,
        textEdited: Boolean,
        mode: PdfContentMode,
    ) {
        val doc = PdfDocument()
        try {
            var pageNumber = 1
            val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                textSize = 11.5f
                typeface = Typeface.DEFAULT
            }
            val headerPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.DKGRAY
                textSize = 9.5f
                typeface = Typeface.DEFAULT_BOLD
            }
            val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.GRAY
                textSize = 9f
                textAlign = Paint.Align.CENTER
            }
            val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

            fun drawFooter(canvas: android.graphics.Canvas, pageW: Int, pageH: Int, num: Int) {
                canvas.drawText("- $num -", pageW / 2f, pageH - MARGIN / 2f, footerPaint)
            }

            val scanPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                typeface = Typeface.DEFAULT
            }

            /** Puts each line where it is in the photo. The photo is drawn over it, so it can be found but not seen. */
            fun drawScanText(canvas: android.graphics.Canvas, scan: PdfScanText, left: Float, top: Float, drawW: Float) {
                val s = drawW / scan.width
                for ((box, text) in scan.lines) {
                    val lineW = box.width * s
                    val lineH = box.height * s
                    if (text.isBlank() || lineW < 1f || lineH < 1f) continue
                    scanPaint.textSize = lineH * 0.8f
                    scanPaint.textScaleX = 1f
                    val natural = scanPaint.measureText(text)
                    if (natural <= 0f) continue
                    scanPaint.textScaleX = lineW / natural
                    canvas.save()
                    canvas.translate(left + box.corners[0].x * s, top + box.corners[0].y * s)
                    canvas.rotate(Math.toDegrees(box.angle().toDouble()).toFloat())
                    canvas.drawText(text, 0f, lineH * 0.8f, scanPaint)
                    canvas.restore()
                }
            }

            fun addPhotoPage(file: File, caption: String?, scan: PdfScanText?) {
                val bm = HistoryStore.thumbnail(file, maxSide = MAX_PHOTO_SIDE) ?: return
                try {
                    val landscape = bm.width > bm.height
                    val pageW = if (landscape) A4_HEIGHT else A4_WIDTH
                    val pageH = if (landscape) A4_WIDTH else A4_HEIGHT
                    val info = PdfDocument.PageInfo.Builder(pageW, pageH, pageNumber).create()
                    val page = doc.startPage(info)
                    val canvas = page.canvas
                    canvas.drawColor(Color.WHITE)

                    val topOffset = if (caption != null) {
                        canvas.drawText(caption, MARGIN, MARGIN + 10f, headerPaint)
                        MARGIN + 22f
                    } else {
                        MARGIN
                    }
                    val availW = pageW - MARGIN * 2f
                    val availH = pageH - topOffset - MARGIN - FOOTER_HEIGHT
                    val scale = min(availW / bm.width, availH / bm.height)
                    val drawW = bm.width * scale
                    val drawH = bm.height * scale
                    val left = MARGIN + (availW - drawW) / 2f
                    val top = topOffset + (availH - drawH) / 2f
                    if (scan != null) drawScanText(canvas, scan, left, top, drawW)
                    canvas.drawBitmap(bm, null, RectF(left, top, left + drawW, top + drawH), bitmapPaint)
                    drawFooter(canvas, pageW, pageH, pageNumber)
                    doc.finishPage(page)
                    pageNumber++
                } finally {
                    bm.recycle()
                }
            }

            fun addTextPages(text: String, title: String?) {
                val clean = text.trim()
                if (clean.isEmpty()) return
                val contentW = (A4_WIDTH - MARGIN * 2f).toInt()
                val layout = StaticLayout.Builder.obtain(clean, 0, clean.length, bodyPaint, contentW)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setLineSpacing(4f, 1.15f)
                    .setIncludePad(false)
                    .build()

                var line = 0
                var firstChunk = true
                while (line < layout.lineCount) {
                    val info = PdfDocument.PageInfo.Builder(A4_WIDTH, A4_HEIGHT, pageNumber).create()
                    val page = doc.startPage(info)
                    val canvas = page.canvas
                    canvas.drawColor(Color.WHITE)

                    var topY = MARGIN
                    if (firstChunk && title != null) {
                        canvas.drawText(title, MARGIN, topY + 10f, headerPaint)
                        topY += 24f
                    }
                    val maxH = A4_HEIGHT - topY - MARGIN - FOOTER_HEIGHT
                    val startTop = layout.getLineTop(line)
                    var endLine = line
                    while (endLine < layout.lineCount) {
                        val lineBottom = layout.getLineBottom(endLine) - startTop
                        if (lineBottom > maxH && endLine > line) break
                        endLine++
                    }
                    val clipBottom = (layout.getLineBottom(endLine - 1) - startTop).toFloat()

                    canvas.save()
                    canvas.translate(MARGIN, topY)
                    canvas.clipRect(0f, 0f, contentW.toFloat(), clipBottom)
                    canvas.translate(0f, -startTop.toFloat())
                    layout.draw(canvas)
                    canvas.restore()

                    drawFooter(canvas, A4_WIDTH, A4_HEIGHT, pageNumber)
                    doc.finishPage(page)
                    pageNumber++
                    line = endLine
                    firstChunk = false
                }
            }

            when (mode) {
                PdfContentMode.TEXT_ONLY -> {
                    addTextPages(editedText, title = null)
                }
                PdfContentMode.PHOTO_ONLY -> {
                    pages.forEachIndexed { idx, p ->
                        val scan = if (textEdited && pages.size == 1 && p.scan != null) {
                            PdfScanText.withEdits(p.scan, editedText)
                        } else p.scan
                        p.photoFile?.takeIf { it.exists() }?.let {
                            addPhotoPage(it, caption = if (pages.size > 1) "${idx + 1} / ${pages.size}" else null, scan = scan)
                        }
                    }
                    // Fallback if no photo files exist
                    if (pageNumber == 1) addTextPages(editedText, title = null)
                }
                PdfContentMode.PHOTO_AND_TEXT -> {
                    if (textEdited) {
                        pages.forEachIndexed { idx, p ->
                            val scan = if (pages.size == 1 && p.scan != null) {
                                PdfScanText.withEdits(p.scan, editedText)
                            } else p.scan
                            p.photoFile?.takeIf { it.exists() }?.let {
                                addPhotoPage(it, caption = "사진 ${idx + 1} / ${pages.size}", scan = scan)
                            }
                        }
                        addTextPages(editedText, title = "인식된 텍스트 (편집됨)")
                    } else {
                        pages.forEachIndexed { idx, p ->
                            val label = if (pages.size > 1) "페이지 ${idx + 1} / ${pages.size}" else null
                            p.photoFile?.takeIf { it.exists() }?.let { addPhotoPage(it, caption = label, scan = p.scan) }
                            addTextPages(p.text, title = label)
                        }
                    }
                }
            }

            // Ensure valid non-empty PDF even if input was somehow blank
            if (pageNumber == 1) {
                val info = PdfDocument.PageInfo.Builder(A4_WIDTH, A4_HEIGHT, 1).create()
                val page = doc.startPage(info)
                page.canvas.drawColor(Color.WHITE)
                doc.finishPage(page)
            }

            doc.writeTo(out)
        } finally {
            doc.close()
        }
    }
}
