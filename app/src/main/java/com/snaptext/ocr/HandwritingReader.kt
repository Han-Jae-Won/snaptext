package com.snaptext.ocr

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.io.File
import java.nio.FloatBuffer
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round

/**
 * Reads neat Korean handwriting with two small ONNX models: one finds the lines, one reads them.
 * No Android classes, so it runs the same in a JVM test. Not thread-safe.
 */
class HandwritingReader(detector: File, recognizer: File, dictionary: File) : AutoCloseable {
    private val env = OrtEnvironment.getEnvironment()
    private val options = OrtSession.SessionOptions().apply {
        setIntraOpNumThreads(Runtime.getRuntime().availableProcessors().coerceIn(2, 4))
        // Idle threads would otherwise keep a core busy waiting, which only heats the phone.
        addConfigEntry("session.intra_op.allow_spinning", "0")
    }
    private val det = env.createSession(detector.path, options)
    private val rec = try {
        env.createSession(recognizer.path, options)
    } catch (e: Throwable) {
        det.close()
        throw e
    }
    /** Index 0 is CTC's blank; the class after the last character is a space. */
    private val chars = listOf("") + dictionary.readLines().let { if (it.lastOrNull() == "") it.dropLast(1) else it } + " "
    private val post = DbPostProcess()

    /**
     * Text lines of [image] with their boxes in its pixels; a box's score is how sure the model is (0..1).
     * [checkpoint] runs between steps and may throw to stop early.
     */
    fun read(image: RgbImage, checkpoint: () -> Unit = {}): List<OcrPiece> {
        val found = detect(image)
        if (found.isEmpty()) return emptyList()
        checkpoint()
        val boxes = turnUpright(image, found, checkpoint)
        val lines = boxes.map { image.cut(it) }
        val marks = lines.map { checkboxEnd(it.gray()) }
        // One box-like shape may be a letter; a list has several.
        val isList = marks.count { it != null } >= 2
        return boxes.indices.mapNotNull { i ->
            checkpoint()
            readLine(boxes[i], lines[i], if (isList) marks[i] ?: 0 else 0)
        }
    }

    private fun readLine(box: TextBox, line: RgbImage, from: Int): OcrPiece? {
        if (line.w - from < 5) return null
        val body = if (from > 0) line.columns(from, line.w) else line
        val words = ArrayList<OcrWord>()
        for (span in wordSpans(body.gray())) {
            val (text, confidence) = recognize(body.columns(span.first, span.last + 1))
            if (text.isBlank()) continue
            words += OcrWord(part(box, (from + span.first) / line.w.toFloat(), (from + span.last + 1) / line.w.toFloat(), confidence), text.trim())
        }
        if (words.isEmpty()) return null
        val letters = words.sumOf { it.text.length }
        val confidence = words.sumOf { it.box.score.toDouble() * it.text.length }.toFloat() / letters
        return OcrPiece(box.copy(score = confidence), words.joinToString(" ") { it.text }, words)
    }

    /**
     * ML Kit turns a sideways or upside-down photo by itself; this model doesn't. Most lines standing
     * upright on their short side means a sideways photo. Of the two directions left, the one the model
     * is surer about on the biggest lines wins.
     */
    private fun turnUpright(image: RgbImage, boxes: List<TextBox>, checkpoint: () -> Unit): List<TextBox> {
        val sideways = boxes.count { it.height > 1.3f * it.width } * 2 > boxes.size
        val turns = if (sideways) listOf(1, 3) else listOf(0, 2)
        val sample = boxes.sortedByDescending { it.width * it.height }.take(DIRECTION_SAMPLE)
        val best = turns.maxByOrNull { turn ->
            sample.map { checkpoint(); recognize(image.cut(it.turned(turn))).second }.average()
        } ?: 0
        return boxes.map { it.turned(best) }
    }

    private fun detect(image: RgbImage): List<TextBox> {
        val ratio = min(1f, DET_SIDE.toFloat() / max(image.w, image.h))
        // round() takes ties to even: a 3:4 photo is exactly between two sizes, and big writing reads better at the smaller.
        val w = max(32, round(image.w * ratio / 32f).toInt() * 32)
        val h = max(32, round(image.h * ratio / 32f).toInt() * 32)
        val prob = run(det, image.resized(w, h).toTensor(DET_MEAN, DET_STD), h, w) { _, values -> values }
        val sx = image.w.toFloat() / w
        val sy = image.h.toFloat() / h
        return post.boxes(prob, w, h).map { b -> TextBox(b.corners.map { Pt(it.x * sx, it.y * sy) }, b.score) }
    }

    private fun recognize(word: RgbImage): Pair<String, Float> {
        val w = ceil(REC_HEIGHT * word.w.toFloat() / word.h).toInt().coerceIn(16, REC_MAX_W)
        val padded = max(w, REC_MIN_W)
        return run(rec, word.resized(w, REC_HEIGHT).toTensor(HALF, HALF, padded), REC_HEIGHT, padded) { shape, values ->
            ctcDecode(values, shape[1].toInt(), shape[2].toInt(), chars)
        }
    }

    private fun <T> run(session: OrtSession, input: FloatArray, h: Int, w: Int, use: (LongArray, FloatArray) -> T): T =
        OnnxTensor.createTensor(env, FloatBuffer.wrap(input), longArrayOf(1, 3, h.toLong(), w.toLong())).use { tensor ->
            session.run(mapOf(session.inputNames.first() to tensor)).use { out ->
                val result = out[0] as OnnxTensor
                val buffer = result.floatBuffer
                use(result.info.shape, FloatArray(buffer.remaining()).also { buffer.get(it) })
            }
        }

    override fun close() {
        det.close()
        rec.close()
        options.close()
    }

    companion object {
        /** Photos are brought down to this before reading: the size the accuracy was measured at. */
        const val PHOTO_SIDE = 2000
        /** Larger breaks big writing into pieces. */
        private const val DET_SIDE = 960
        private const val REC_HEIGHT = 48
        private const val REC_MIN_W = 320
        private const val REC_MAX_W = 3200
        private const val DIRECTION_SAMPLE = 8
        // Blue, green, red: the order the models take.
        private val DET_MEAN = floatArrayOf(0.485f, 0.456f, 0.406f)
        private val DET_STD = floatArrayOf(0.229f, 0.224f, 0.225f)
        private val HALF = floatArrayOf(0.5f, 0.5f, 0.5f)
    }
}

/** The same box with reading starting [turns] corners further on (each a quarter turn clockwise). */
internal fun TextBox.turned(turns: Int) = if (turns == 0) this else copy(corners = List(4) { corners[(it + turns) % 4] })

/** The part of [box] between two fractions of its width. */
private fun part(box: TextBox, from: Float, to: Float, score: Float): TextBox {
    val (a, b, c, d) = box.corners
    fun between(p: Pt, q: Pt, t: Float) = Pt(p.x + (q.x - p.x) * t, p.y + (q.y - p.y) * t)
    return TextBox(listOf(between(a, b, from), between(a, b, to), between(d, c, to), between(d, c, from)), score)
}

/**
 * Turns the model's per-step class scores ([steps] x [classes]) into text: the best class of each step,
 * repeats and blanks (class 0) dropped. The confidence is the mean score of the kept letters.
 */
internal fun ctcDecode(scores: FloatArray, steps: Int, classes: Int, chars: List<String>): Pair<String, Float> {
    val text = StringBuilder()
    var sum = 0f
    var n = 0
    var last = 0
    for (t in 0 until steps) {
        val base = t * classes
        var best = 0
        for (c in 1 until classes) if (scores[base + c] > scores[base + best]) best = c
        if (best != 0 && best != last && best < chars.size) {
            text.append(chars[best])
            sum += scores[base + best]
            n++
        }
        last = best
    }
    return text.toString() to if (n > 0) sum / n else 0f
}
