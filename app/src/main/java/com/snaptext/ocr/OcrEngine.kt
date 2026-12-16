package com.snaptext.ocr

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.os.SystemClock
import android.util.Log
import java.nio.FloatBuffer
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class OcrTimings(
    val detMs: Long,
    val clsMs: Long,
    val recMs: Long,
    val totalMs: Long,
)

/** One detected text line with its location in the source image. */
data class OcrPiece(val box: TextBox, val text: String)

data class OcrResult(
    val text: String,
    val pieces: List<OcrPiece>,
    val boxCount: Int,
    val imageWidth: Int,
    val imageHeight: Int,
    val timings: OcrTimings,
)

/**
 * RapidOCR pipeline (PP-OCR det + cls + rec ONNX models) on ONNX Runtime.
 * Call [recognize] from a background thread; the engine is not thread-safe.
 */
/** Recognition language. Each one has its own rec model; det/cls are shared. */
enum class OcrLanguage(val modelFile: String) {
    KOREAN("rec.onnx"),
    ENGLISH("rec_en.onnx"),
}

private class RecModel(val session: OrtSession, val chars: List<String>, val height: Int)

class OcrEngine private constructor(
    private val context: Context,
    private val env: OrtEnvironment,
    private val opts: OrtSession.SessionOptions,
    private val det: OrtSession,
    private val cls: OrtSession,
) : AutoCloseable {

    private val recModels = HashMap<OcrLanguage, RecModel>()

    @Synchronized
    private fun recModel(lang: OcrLanguage): RecModel = recModels.getOrPut(lang) {
        val session = loadSession(context, env, opts, lang.modelFile)
        val dict = session.metadata.customMetadata["character"]?.lines()?.dropLastWhile { it.isEmpty() }
            ?: error("${lang.modelFile} has no 'character' metadata")
        val inShape = (session.inputInfo.values.first().info as ai.onnxruntime.TensorInfo).shape
        val h = inShape.getOrNull(2)?.toInt()?.takeIf { it > 0 } ?: 48
        Log.i(TAG, "rec model ${lang.modelFile}: dict=${dict.size} h=$h")
        // Same as RapidOCR: blank at index 0, space appended at the end.
        RecModel(session, listOf("") + dict + listOf(" "), h)
    }

    /** Loads a language's model ahead of time so the first shot isn't slower. */
    fun preload(lang: OcrLanguage) { recModel(lang) }

    private val post = DbPostProcess()

    @Synchronized
    fun recognize(src: Bitmap, lang: OcrLanguage = OcrLanguage.KOREAN): OcrResult {
        val rm = recModel(lang)
        val t0 = SystemClock.elapsedRealtime()

        // 1) Detection
        val boxes = detect(src)
        val t1 = SystemClock.elapsedRealtime()

        // 2) Crop each box upright, 3) fix upside-down lines
        val crops = boxes.map { cropBox(src, it) }
        val upright = classifyAndRotate(crops)
        val t2 = SystemClock.elapsedRealtime()

        // 4) Recognition
        val texts = recognizeCrops(upright, rm)
        val t3 = SystemClock.elapsedRealtime()
        crops.forEach { it.recycle() }

        val pieces = boxes.zip(texts).filter { it.second.isNotBlank() }
        return OcrResult(
            text = joinLines(pieces, mergeParagraphs = true).trim(),
            pieces = pieces.map { OcrPiece(it.first, it.second) },
            boxCount = boxes.size,
            imageWidth = src.width,
            imageHeight = src.height,
            timings = OcrTimings(t1 - t0, t2 - t1, t3 - t2, t3 - t0),
        )
    }

    private fun detect(src: Bitmap): List<TextBox> {
        // Longest side capped at DET_MAX_SIDE, both sides multiples of 32.
        val ratio = min(1f, DET_MAX_SIDE.toFloat() / max(src.width, src.height))
        val dw = max(32, ((src.width * ratio) / 32f).roundToInt() * 32)
        val dh = max(32, ((src.height * ratio) / 32f).roundToInt() * 32)
        val scaled = Bitmap.createScaledBitmap(src, dw, dh, true)
        val input = toTensorData(scaled, DET_MEAN, DET_STD, dw, dh, dw)
        if (scaled !== src) scaled.recycle()

        val prob: FloatArray
        OnnxTensor.createTensor(env, FloatBuffer.wrap(input), longArrayOf(1, 3, dh.toLong(), dw.toLong())).use { t ->
            det.run(mapOf(det.inputNames.first() to t)).use { out ->
                val o = out[0] as OnnxTensor
                val fb = o.floatBuffer
                prob = FloatArray(fb.remaining()).also { fb.get(it) }
            }
        }
        val boxes = post.boxes(prob, dw, dh)
        val sx = src.width.toFloat() / dw
        val sy = src.height.toFloat() / dh
        return sortBoxes(boxes.map { it.scaled(sx, sy) })
    }

    private fun cropBox(src: Bitmap, box: TextBox): Bitmap {
        val w = max(1, box.width.roundToInt())
        val h = max(1, box.height.roundToInt())
        val c = box.corners
        val m = Matrix()
        m.setPolyToPoly(
            floatArrayOf(c[0].x, c[0].y, c[1].x, c[1].y, c[2].x, c[2].y, c[3].x, c[3].y), 0,
            floatArrayOf(0f, 0f, w.toFloat(), 0f, w.toFloat(), h.toFloat(), 0f, h.toFloat()), 0,
            4,
        )
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(src, m, Paint(Paint.FILTER_BITMAP_FLAG))
        // Tall, narrow crops are vertical text lines: rotate 90° counter-clockwise like PaddleOCR.
        if (h >= w * 1.5f) {
            val r = Matrix().apply { postRotate(-90f) }
            return Bitmap.createBitmap(out, 0, 0, w, h, r, true).also { out.recycle() }
        }
        return out
    }

    private fun classifyAndRotate(crops: List<Bitmap>): List<Bitmap> {
        if (crops.isEmpty()) return crops
        val result = crops.toMutableList()
        for (batch in crops.indices.chunked(BATCH)) {
            val data = FloatBuffer.allocate(batch.size * 3 * CLS_H * CLS_W)
            for (i in batch) putResized(crops[i], CLS_H, CLS_W, data)
            data.rewind()
            OnnxTensor.createTensor(env, data, longArrayOf(batch.size.toLong(), 3, CLS_H.toLong(), CLS_W.toLong())).use { t ->
                cls.run(mapOf(cls.inputNames.first() to t)).use { out ->
                    val fb = (out[0] as OnnxTensor).floatBuffer
                    val probs = FloatArray(fb.remaining()).also { fb.get(it) }
                    batch.forEachIndexed { k, i ->
                        val p0 = probs[k * 2]; val p1 = probs[k * 2 + 1]
                        if (p1 > p0 && p1 > CLS_THRESH) {
                            val bm = crops[i]
                            result[i] = Bitmap.createBitmap(bm, 0, 0, bm.width, bm.height, Matrix().apply { postRotate(180f) }, true)
                        }
                    }
                }
            }
        }
        return result
    }

    private fun recognizeCrops(crops: List<Bitmap>, rm: RecModel): List<String> {
        val rec = rm.session
        val recHeight = rm.height
        val chars = rm.chars
        val texts = Array(crops.size) { "" }
        // Batch crops of similar aspect ratio together to limit padding.
        val order = crops.indices.sortedBy { crops[it].width.toFloat() / crops[it].height }
        for (batch in order.chunked(BATCH)) {
            var maxRatio = REC_BASE_W.toFloat() / recHeight
            for (i in batch) maxRatio = max(maxRatio, crops[i].width.toFloat() / crops[i].height)
            val imgW = min(REC_MAX_W, ceil(recHeight * maxRatio).toInt())
            val data = FloatBuffer.allocate(batch.size * 3 * recHeight * imgW)
            for (i in batch) putResized(crops[i], recHeight, imgW, data)
            data.rewind()
            OnnxTensor.createTensor(env, data, longArrayOf(batch.size.toLong(), 3, recHeight.toLong(), imgW.toLong())).use { t ->
                rec.run(mapOf(rec.inputNames.first() to t)).use { out ->
                    val o = out[0] as OnnxTensor
                    val shape = o.info.shape // [N, T, C]
                    val steps = shape[1].toInt()
                    val classes = shape[2].toInt()
                    val fb = o.floatBuffer
                    val logits = FloatArray(fb.remaining()).also { fb.get(it) }
                    batch.forEachIndexed { k, i ->
                        val (s, conf) = ctcDecode(logits, k * steps * classes, steps, classes, chars)
                        // Drop low-confidence reads: these are usually icons, noise or blurred text
                        // that would otherwise come out as nonsense syllables.
                        val keep = conf >= REC_MIN_CONF && (s.trim().length > 2 || conf >= 0.8f)
                        texts[i] = if (keep) s else ""
                    }
                }
            }
        }
        return texts.toList()
    }

    /** Resize to height [h] keeping aspect (width capped at [w]), normalise to [-1,1], right-pad with 0. */
    private fun putResized(bm: Bitmap, h: Int, w: Int, out: FloatBuffer) {
        val rw = min(w, max(1, ceil(h * bm.width.toFloat() / bm.height).toInt()))
        val scaled = Bitmap.createScaledBitmap(bm, rw, h, true)
        val data = toTensorData(scaled, HALF, HALF, rw, h, w)
        if (scaled !== bm) scaled.recycle()
        out.put(data)
    }

    companion object {
        private const val TAG = "OcrEngine"
        const val DET_MAX_SIDE = 1280
        private const val CLS_H = 48
        private const val CLS_W = 192
        private const val CLS_THRESH = 0.9f
        private const val REC_BASE_W = 320
        private const val REC_MAX_W = 1600
        private const val REC_MIN_CONF = 0.6f
        private const val BATCH = 6
        private val DET_MEAN = floatArrayOf(0.485f, 0.456f, 0.406f)
        private val DET_STD = floatArrayOf(0.229f, 0.224f, 0.225f)
        private val HALF = floatArrayOf(0.5f, 0.5f, 0.5f)

        fun create(context: Context): OcrEngine {
            val env = OrtEnvironment.getEnvironment()
            val threads = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)
            val opts = OrtSession.SessionOptions().apply {
                setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
                // XNNPACK runs the conv-heavy PP-OCR models noticeably faster on ARM phones.
                // Per ONNX Runtime's guidance, XNNPACK gets the threads and the default CPU pool gets 1.
                val xnn = runCatching { addXnnpack(mapOf("intra_op_num_threads" to threads.toString())) }.isSuccess
                setIntraOpNumThreads(if (xnn) 1 else threads)
                Log.i(TAG, "XNNPACK=${xnn} threads=$threads")
            }
            val det = loadSession(context, env, opts, "det.onnx")
            val cls = loadSession(context, env, opts, "cls.onnx")
            return OcrEngine(context.applicationContext, env, opts, det, cls)
        }

        private fun loadSession(context: Context, env: OrtEnvironment, opts: OrtSession.SessionOptions, name: String) =
            env.createSession(context.assets.open("models/$name").use { it.readBytes() }, opts)

        /**
         * Bitmap -> CHW floats in BGR order (PaddleOCR models are trained on OpenCV BGR images),
         * normalised as (v/255 - mean) / std. Columns past [srcW] up to [padW] are left as 0.
         */
        fun toTensorData(bm: Bitmap, mean: FloatArray, std: FloatArray, srcW: Int, h: Int, padW: Int): FloatArray {
            val px = IntArray(srcW * h)
            bm.getPixels(px, 0, srcW, 0, 0, srcW, h)
            val plane = h * padW
            val out = FloatArray(3 * plane)
            for (y in 0 until h) {
                for (x in 0 until srcW) {
                    val c = px[y * srcW + x]
                    val r = ((c shr 16) and 0xFF) / 255f
                    val g = ((c shr 8) and 0xFF) / 255f
                    val b = (c and 0xFF) / 255f
                    val o = y * padW + x
                    out[o] = (b - mean[0]) / std[0]
                    out[plane + o] = (g - mean[1]) / std[1]
                    out[2 * plane + o] = (r - mean[2]) / std[2]
                }
            }
            return out
        }
    }

    override fun close() {
        det.close(); cls.close(); recModels.values.forEach { it.session.close() }
    }
}
