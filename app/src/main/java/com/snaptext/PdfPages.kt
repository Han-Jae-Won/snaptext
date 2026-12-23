package com.snaptext

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import java.io.Closeable
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** A PDF opened for reading: each page is drawn as a picture, then read like a photo. All on the phone. */
class PdfPages private constructor(private val fd: ParcelFileDescriptor, private val renderer: PdfRenderer) : Closeable {
    val count: Int get() = renderer.pageCount

    fun render(index: Int): Bitmap = renderer.openPage(index).use { page ->
        val (w, h) = renderSize(page.width, page.height)
        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also {
            // Pages have no background of their own.
            it.eraseColor(Color.WHITE)
            page.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        }
    }

    /** The text the page itself holds; empty for a scan, and before Android 15, which can't give it. */
    fun text(index: Int): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return ""
        return runCatching {
            renderer.openPage(index).use { page -> page.textContents.joinToString("\n") { it.text } }
        }.getOrDefault("")
    }

    override fun close() {
        renderer.close()
        runCatching { fd.close() }
    }

    companion object {
        /** Reading stops here: a whole book would keep the phone busy for many minutes. */
        const val MAX_PAGES = 50
        private const val DPI = 300f
        private const val MAX_PIXELS = 12_000_000f
        private const val MIN_LONG_SIDE = 1600f

        /** Looks at the content, because some apps hand over a PDF without saying that it is one. */
        fun isPdf(context: Context, uri: Uri): Boolean = runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val head = ByteArray(1024)
                var n = 0
                while (n < head.size) {
                    val read = input.read(head, n, head.size - n)
                    if (read < 0) break
                    n += read
                }
                looksLikePdf(head, n)
            }
        }.getOrNull() ?: false

        internal fun looksLikePdf(head: ByteArray, length: Int = head.size) =
            String(head, 0, length, Charsets.ISO_8859_1).contains("%PDF-")

        /** Throws [SecurityException] for a PDF with a password, IOException for a broken one. */
        fun open(context: Context, uri: Uri): PdfPages {
            // PdfRenderer needs a real file; what other apps share can be a stream.
            val copy = File.createTempFile("open", ".pdf", context.cacheDir)
            val fd = try {
                (context.contentResolver.openInputStream(uri) ?: error("no stream")).use { input ->
                    copy.outputStream().use { input.copyTo(it) }
                }
                ParcelFileDescriptor.open(copy, ParcelFileDescriptor.MODE_READ_ONLY)
            } finally {
                // The open descriptor keeps the content readable, so no copy is ever left behind.
                copy.delete()
            }
            return try {
                PdfPages(fd, PdfRenderer(fd))
            } catch (e: Throwable) {
                runCatching { fd.close() }
                throw e
            }
        }

        /** Pixels for a page of [width] x [height] points: scanner sharpness, within what a phone can hold. */
        internal fun renderSize(width: Int, height: Int): Pair<Int, Int> {
            val w = max(1, width).toFloat()
            val h = max(1, height).toFloat()
            val wanted = max(DPI / 72f, MIN_LONG_SIDE / max(w, h))
            val scale = min(wanted, sqrt(MAX_PIXELS / (w * h)))
            return max(1, (w * scale).roundToInt()) to max(1, (h * scale).roundToInt())
        }
    }
}
