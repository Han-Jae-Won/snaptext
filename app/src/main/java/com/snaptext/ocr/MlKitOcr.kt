package com.snaptext.ocr

import android.graphics.Bitmap
import android.os.SystemClock
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.snaptext.ShotClock
import com.snaptext.ShotStage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine
import kotlin.math.max
import kotlin.math.min

/** Lightweight live-preview detection result in upright image coordinates. */
data class LiveScanResult(
    val boxes: List<TextBox>,
    val imageWidth: Int,
    val imageHeight: Int,
    val codes: List<LiveCode> = emptyList(),
    /** The page the camera is looking at, if its outline is clear. */
    val page: PageQuad? = null,
)

/** A QR code or barcode seen in the live preview. */
data class LiveCode(
    val kind: Kind,
    val value: String,
    val label: String,
    val ssid: String? = null,
    val password: String? = null,
) {
    enum class Kind { URL, WIFI, TEXT }
}

/** Google ML Kit on-device text recognition (bundled models, works offline). */
object MlKitOcr {
    // Korean model also reads Latin letters and digits.
    private val korean by lazy { TextRecognition.getClient(KoreanTextRecognizerOptions.Builder().build()) }
    // Latin-only model: no Hangul guesses, better for codes, receipts and account numbers.
    private val latin by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
    private val barcodes by lazy { BarcodeScanning.getClient() }

    /**
     * Reads [src] with a few safety nets, all on the phone:
     * small text is re-read at full resolution; a poor pass is retried on a contrast-enhanced copy
     * (dark or washed-out pages) or a half-size copy (moiré on photographed screens); lines without
     * Hangul are compared with the Latin-only engine; low-confidence lines are cropped, enlarged
     * and read again; digit look-alikes inside numbers are fixed. Boxes come back in [src] pixels.
     * With [findTags], the page is also read at several sizes and the readings vote on each #tag.
     */
    suspend fun recognize(
        src: Bitmap,
        lang: OcrLanguage,
        mergeParagraphs: Boolean = true,
        findTags: Boolean = false,
        clock: ShotClock? = null,
    ): OcrResult = coroutineScope {
        val t0 = SystemClock.elapsedRealtime()
        val client = if (lang == OcrLanguage.ENGLISH) latin else korean
        // Measured while ML Kit is already reading.
        val measuring = async(Dispatchers.Default) { ImageQuality.stats(src) }

        // 1. Normal pass at a fast size; small text gets a second look at full resolution.
        var work = ImageQuality.scaledTo(src, BASE_SIDE)
        try {
            var pieces = read(work, client)
            currentCoroutineContext().ensureActive()
            if (work !== src && pieces.isNotEmpty() && medianLineHeight(pieces) < SMALL_TEXT_PX) {
                val big = ImageQuality.scaledTo(src, MAX_SIDE)
                val bigPieces = try {
                    read(big, client)
                } catch (e: Throwable) {
                    if (big !== src) big.recycle()
                    throw e
                }
                if (textScore(bigPieces) >= textScore(pieces)) {
                    work.recycle()
                    work = big
                    pieces = bigPieces
                } else if (big !== src) {
                    big.recycle()
                }
            }

            clock?.lap(ShotStage.READ)
            val stats = measuring.await()

            // 6 & 7. A poor pass: try an enhanced copy and/or a half-size copy, keep the best.
            if (looksPoor(pieces)) {
                currentCoroutineContext().ensureActive()
                if (stats.needsEnhance) {
                    val e = ImageQuality.enhanced(work, stats)
                    val p = try { read(e, client) } finally { e.recycle() }
                    if (textScore(p) > textScore(pieces) * 1.05f) pieces = p
                }
                if (looksFragmented(pieces) || pieces.isEmpty()) {
                    currentCoroutineContext().ensureActive()
                    val half = ImageQuality.scaledBy(work, 0.5f)
                    val p = try { read(half, client).scaled(2f) } finally { half.recycle() }
                    if (textScore(p) > textScore(pieces) * 1.05f) pieces = p
                }
            }

            // 3. Lines without Hangul: compare with the Latin-only engine.
            if (lang == OcrLanguage.KOREAN && pieces.any { !hasHangul(it.text) }) {
                currentCoroutineContext().ensureActive()
                pieces = mergeLatinLines(pieces, read(work, latin))
            }

            // 2. Low-confidence lines: crop, enlarge, read again.
            currentCoroutineContext().ensureActive()
            pieces = retryWeakLines(work, pieces, client)

            // 4. Digit look-alikes inside numbers.
            pieces = pieces.map { it.copy(text = fixDigits(it.text)) }

            // "# 태그만": one reading often loses a # or misreads a tag, so several readings vote.
            if (findTags) {
                currentCoroutineContext().ensureActive()
                pieces = voteTags(pieces, tagReadings(work, pieces, client))
            }

            val back = src.width.toFloat() / work.width
            pieces = pieces.scaled(back)

            val blurry = stats.blurVariance < ImageQuality.BLURRY_VARIANCE ||
                (stats.blurVariance < ImageQuality.SOFT_VARIANCE && looksPoor(pieces))
            val ms = SystemClock.elapsedRealtime() - t0
            clock?.lap(ShotStage.RECHECK)
            OcrResult(
                text = joinLines(pieces.map { it.box to it.text }, mergeParagraphs = mergeParagraphs).trim(),
                pieces = pieces,
                boxCount = pieces.size,
                imageWidth = src.width,
                imageHeight = src.height,
                elapsedMs = ms,
                blurry = blurry,
            )
        } finally {
            if (work !== src && !work.isRecycled) work.recycle()
        }
    }

    /**
     * The page in [src] cut out and flattened, or null when there is no clear page or cutting it out would
     * lose text. Takes one quick extra look at the text, only when a page was found.
     */
    suspend fun straightenPage(src: Bitmap, lang: OcrLanguage): Bitmap? {
        val page = withContext(Dispatchers.Default) { PageStraightener.find(src) } ?: return null
        return coroutineScope {
            // Flattening and the look at the text don't need each other, so they share the wait.
            val flat = async(Dispatchers.Default) { PageStraightener.flatten(src, page, wanted = { isActive }) }
            val small = ImageQuality.scaledTo(src, PAGE_CHECK_SIDE)
            val pieces = try {
                read(small, if (lang == OcrLanguage.ENGLISH) latin else korean).scaled(src.width.toFloat() / small.width)
            } finally {
                if (small !== src) small.recycle()
            }
            if (pageKeepsText(page, pieces, margin = max(src.width, src.height) * 0.01f)) return@coroutineScope flat.await()
            flat.cancel()
            null
        }
    }

    /**
     * Loads the models before the first photo needs them. The Latin one is otherwise loaded in the middle of
     * reading it, and the Korean one too when the live outlines are off.
     */
    suspend fun warmUp() {
        val blank = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        try {
            for (client in listOf(korean, latin)) runCatching { read(blank, client) }
        } finally {
            blank.recycle()
        }
    }

    /**
     * One ML Kit pass. ML Kit can't be stopped midway and keeps using [bitmap] until it finishes, so a
     * cancelled read still waits for it: callers recycle the bitmap as soon as this returns or throws.
     */
    private suspend fun read(bitmap: Bitmap, client: TextRecognizer): List<OcrPiece> {
        val text = try {
            suspendCoroutine { cont ->
                client.process(InputImage.fromBitmap(bitmap, 0))
                    .addOnSuccessListener { cont.resume(it) }
                    .addOnFailureListener { cont.resumeWithException(it) }
            }
        } finally {
            // Cancelled meanwhile: report the cancel, not the text or an ML Kit error.
            currentCoroutineContext().ensureActive()
        }
        return pieces(text)
    }

    private fun pieces(text: Text): List<OcrPiece> = text.textBlocks.flatMap { it.lines }.mapNotNull { line ->
        val pts = line.cornerPoints ?: return@mapNotNull null
        if (pts.size != 4 || line.text.isBlank()) return@mapNotNull null
        val words = line.elements.mapNotNull { e ->
            val c = e.cornerPoints?.takeIf { it.size == 4 } ?: return@mapNotNull null
            OcrWord(TextBox(c.map { Pt(it.x.toFloat(), it.y.toFloat()) }, e.confidence), e.text)
        }
        OcrPiece(TextBox(pts.map { Pt(it.x.toFloat(), it.y.toFloat()) }, line.confidence), line.text, words)
    }

    /**
     * "글자 찾기": looks for [words] in one live picture, and when they are not there, once more with the picture
     * turned, for the backs of books on a shelf. Frees [bitmap] when done; [onComplete] always comes last.
     */
    fun findLiveAsync(
        bitmap: Bitmap,
        rotationDegrees: Int,
        words: List<String>,
        onResult: (FindResult) -> Unit,
        onComplete: () -> Unit,
    ) {
        val rotated = rotationDegrees == 90 || rotationDegrees == 270
        val width = if (rotated) bitmap.height else bitmap.width
        val height = if (rotated) bitmap.width else bitmap.height
        fun end() {
            bitmap.recycle()
            onComplete()
        }
        // The Korean model reads Latin letters too.
        korean.process(InputImage.fromBitmap(bitmap, rotationDegrees)).addOnCompleteListener { upright ->
            val found = if (upright.isSuccessful) WordFinder.find(pieces(upright.result), words) else emptyList()
            if (found.isNotEmpty()) {
                onResult(FindResult(found, width, height))
                end()
                return@addOnCompleteListener
            }
            korean.process(InputImage.fromBitmap(bitmap, (rotationDegrees + 270) % 360)).addOnCompleteListener { turned ->
                val sideways = if (turned.isSuccessful) WordFinder.find(pieces(turned.result), words) else emptyList()
                onResult(FindResult(sideways.map { hit -> hit.copy(corners = hit.corners.map { WordFinder.turnedBack(it, width) }) }, width, height))
                end()
            }
        }
    }

    /**
     * Reads the page again with its text brought to a few small sizes, sharp and slightly softened
     * (which hides the pixel grid of a photographed screen). Two quick looks at the whole page
     * find where the tags are; only that part is read the remaining times.
     */
    private suspend fun tagReadings(work: Bitmap, pieces: List<OcrPiece>, client: TextRecognizer): List<List<OcrWord>> {
        val h = medianLineHeight(pieces)
        if (h <= 0f) return emptyList()

        suspend fun readAt(src: Bitmap, lineHeight: Float, soft: Boolean): List<OcrPiece> {
            currentCoroutineContext().ensureActive()
            val f = min(lineHeight / h, 1.5f)
            val sized = ImageQuality.scaledSmooth(src, f)
            val input = if (soft) ImageQuality.softened(sized) else sized
            try {
                return read(input, client).scaled(1f / f)
            } finally {
                if (input !== sized && !input.isRecycled) input.recycle()
                if (sized !== src && !sized.isRecycled) sized.recycle()
            }
        }

        val whole = listOf(readAt(work, 26f, soft = false), readAt(work, 30f, soft = true))
        val tagged = (whole.flatten() + pieces).filter { '#' in it.text }
        val readings = whole.map { page -> page.flatMap { it.words } }.toMutableList()
        if (tagged.isEmpty()) return readings

        val left = (tagged.minOf { it.box.minX } - 2f * h).toInt().coerceIn(0, work.width - 1)
        val top = (tagged.minOf { it.box.minY } - 1.5f * h).toInt().coerceIn(0, work.height - 1)
        val right = (tagged.maxOf { it.box.maxX } + 2f * h).toInt().coerceIn(left + 1, work.width)
        val bottom = (tagged.maxOf { it.box.maxY } + 1.5f * h).toInt().coerceIn(top + 1, work.height)
        val part = Bitmap.createBitmap(work, left, top, right - left, bottom - top)
        try {
            for ((lineHeight, soft) in listOf(22f to false, 22f to true, 26f to true, 30f to false)) {
                currentCoroutineContext().ensureActive()
                readings += readAt(part, lineHeight, soft).flatMap { it.words }
                    .map { OcrWord(it.box.shifted(left.toFloat(), top.toFloat()), it.text) }
            }
        } finally {
            if (part !== work && !part.isRecycled) part.recycle()
        }
        return readings
    }

    /** Re-reads up to [MAX_RETRIES] low-confidence lines from an enlarged crop; keeps the better text. */
    private suspend fun retryWeakLines(work: Bitmap, pieces: List<OcrPiece>, client: TextRecognizer): List<OcrPiece> {
        val weak = pieces.withIndex()
            .filter { it.value.box.score in 0.01f..WEAK_CONFIDENCE }
            .sortedBy { it.value.box.score }
            .take(MAX_RETRIES)
        if (weak.isEmpty()) return pieces
        val out = pieces.toMutableList()
        for ((i, p) in weak) {
            currentCoroutineContext().ensureActive()
            val b = p.box
            val h = b.height.coerceAtLeast(4f)
            val left = (b.minX - 0.6f * h).toInt().coerceIn(0, work.width - 1)
            val top = (b.minY - 0.4f * h).toInt().coerceIn(0, work.height - 1)
            val right = (b.maxX + 0.6f * h).toInt().coerceIn(left + 1, work.width)
            val bottom = (b.maxY + 0.4f * h).toInt().coerceIn(top + 1, work.height)
            val crop = runCatching { Bitmap.createBitmap(work, left, top, right - left, bottom - top) }.getOrNull() ?: continue
            val f = (RETRY_LINE_PX / h).coerceIn(1.5f, 4f)
            val big = ImageQuality.scaledBy(crop, f)
            if (big !== crop) crop.recycle()
            val again = try {
                runCatching { read(big, client) }.getOrDefault(emptyList())
            } finally {
                if (!big.isRecycled) big.recycle()
            }
            // runCatching above also catches a cancel; don't carry on with a result nobody wants.
            currentCoroutineContext().ensureActive()
            if (again.isEmpty()) continue
            val text = again.sortedBy { it.box.minX + it.box.centerY * 1000f }.joinToString(" ") { it.text }
            val scored = again.filter { it.box.score > 0f }
            val conf = if (scored.isEmpty()) 0f else scored.map { it.box.score }.average().toFloat()
            if (text.isNotBlank() && conf > b.score + 0.05f) out[i] = OcrPiece(b.copy(score = conf), text)
        }
        return out
    }

    private const val BASE_SIDE = 2560
    private const val PAGE_CHECK_SIDE = 1280
    private const val MAX_SIDE = 4096
    /** Median line height (px at BASE_SIDE) below which the text counts as small. */
    private const val SMALL_TEXT_PX = 24f
    private const val WEAK_CONFIDENCE = 0.6f
    private const val MAX_RETRIES = 8
    private const val RETRY_LINE_PX = 64f

    /** Fast non-blocking box detection for CameraX ImageAnalysis live preview. */
    fun detectLiveAsync(
        bitmap: Bitmap,
        rotationDegrees: Int,
        lang: OcrLanguage,
        findPage: Boolean,
        onResult: (LiveScanResult) -> Unit,
        onComplete: () -> Unit,
    ) {
        val client = if (lang == OcrLanguage.ENGLISH) latin else korean
        val rotated = rotationDegrees == 90 || rotationDegrees == 270
        val uprightW = if (rotated) bitmap.height else bitmap.width
        val uprightH = if (rotated) bitmap.width else bitmap.height
        val page = if (findPage) runCatching { PageStraightener.find(bitmap, rotationDegrees) }.getOrNull() else null
        val image = InputImage.fromBitmap(bitmap, rotationDegrees)
        // Codes first (fast), then text; the bitmap is freed once both are done.
        barcodes.process(image).continueWith { task ->
            if (task.isSuccessful) task.result.orEmpty().mapNotNull(::toLiveCode) else emptyList()
        }.addOnCompleteListener { codesTask ->
            val codes = if (codesTask.isSuccessful) codesTask.result.orEmpty() else emptyList()
            client.process(image)
                .addOnSuccessListener { text ->
                    val boxes = text.textBlocks.flatMap { it.lines }.mapNotNull { line ->
                        val pts = line.cornerPoints ?: return@mapNotNull null
                        if (pts.size != 4 || line.text.isBlank()) return@mapNotNull null
                        TextBox(pts.map { Pt(it.x.toFloat(), it.y.toFloat()) }, line.confidence)
                    }
                    onResult(LiveScanResult(boxes, uprightW, uprightH, codes, page))
                }
                .addOnCompleteListener {
                    bitmap.recycle()
                    onComplete()
                }
        }
    }

    private fun toLiveCode(b: Barcode): LiveCode? {
        val raw = b.rawValue?.takeIf { it.isNotBlank() } ?: return null
        b.wifi?.let { w ->
            val ssid = w.ssid.orEmpty()
            return LiveCode(LiveCode.Kind.WIFI, raw, "Wi-Fi 연결 · ${ssid.take(16)}", ssid.ifEmpty { null }, w.password.orEmpty())
        }
        // Only http(s) links open; the label shows the whole host so a look-alike address can't hide.
        val url = (b.url?.url ?: raw).trim()
        val host = qrLinkHost(url)
        if (host != null) return LiveCode(LiveCode.Kind.URL, url, "열기 · $host")
        return LiveCode(LiveCode.Kind.TEXT, raw, "복사 · ${raw.take(20)}")
    }
}
