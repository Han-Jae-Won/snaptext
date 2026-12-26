package com.snaptext

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import com.snaptext.ocr.OcrPiece
import com.snaptext.ocr.OcrResult
import com.snaptext.ocr.Pt
import com.snaptext.ocr.TextBox

/**
 * Generates a personal-info-free example document so users can try reading text,
 * editing, redacting dummy fields, and exporting a searchable PDF without a camera.
 */
object SampleDocument {
    private const val WIDTH = 1080
    private const val HEIGHT = 1440
    private const val MARGIN_X = 88f

    data class Line(val text: String, val y: Float, val size: Float = 44f, val bold: Boolean = false)

    val lines: List<Line> = listOf(
        Line("스냅텍스트 예시 문서", y = 170f, size = 60f, bold = true),
        Line("개인정보 없는 연습용 안내문입니다.", y = 260f, size = 38f),
        Line("1. 일시: 2026년 12월 26일 오후 2시", y = 410f),
        Line("2. 장소: 서울 연습실 3층", y = 500f),
        Line("3. 내용: 글자 읽기, 수정, 가리기, PDF 저장 시험", y = 590f),
        Line("연습용 연락처: 010-0000-0000", y = 740f),
        Line("연습용 이메일: sample@example.com", y = 830f),
        Line("위 번호와 주소는 모두 가짜 예시입니다.", y = 940f, size = 36f),
        Line("직접 고친 글이 PDF 검색에도 반영됩니다.", y = 1080f, size = 38f),
        Line("도움말에서 언제든 다시 열 수 있어요.", y = 1170f, size = 38f),
    )

    val fullText: String
        get() = lines.joinToString("\n") { it.text }

    fun createBitmapAndResult(): Pair<Bitmap, OcrResult> {
        val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(215, 222, 230)
            style = Paint.Style.STROKE
            strokeWidth = 4f
        }
        canvas.drawRect(40f, 40f, WIDTH - 40f, HEIGHT - 40f, borderPaint)

        val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(200, 210, 220)
            strokeWidth = 3f
        }
        canvas.drawLine(MARGIN_X, 315f, WIDTH - MARGIN_X, 315f, dividerPaint)

        val pieces = lines.map { line ->
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(24, 28, 34)
                textSize = line.size
                typeface = if (line.bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            }
            canvas.drawText(line.text, MARGIN_X, line.y, paint)
            val width = paint.measureText(line.text).coerceAtLeast(100f)
            val top = line.y - line.size * 0.9f
            val bottom = line.y + line.size * 0.2f
            val box = TextBox(
                corners = listOf(
                    Pt(MARGIN_X, top),
                    Pt(MARGIN_X + width, top),
                    Pt(MARGIN_X + width, bottom),
                    Pt(MARGIN_X, bottom),
                ),
                score = 0.99f,
            )
            OcrPiece(box = box, text = line.text)
        }

        val result = OcrResult(
            text = fullText,
            pieces = pieces,
            boxCount = pieces.size,
            imageWidth = WIDTH,
            imageHeight = HEIGHT,
            elapsedMs = 0L,
            blurry = false,
            handwriting = false,
        )
        return bitmap to result
    }
}
