package com.snaptext

import android.content.Context
import com.google.mlkit.genai.common.DownloadCallback
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.GenAiException
import com.google.mlkit.genai.proofreading.Proofreader
import com.google.mlkit.genai.proofreading.ProofreaderOptions
import com.google.mlkit.genai.proofreading.Proofreading
import com.google.mlkit.genai.proofreading.ProofreadingRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Thrown when this phone can't run Gemini Nano (AICore missing, unsupported model, unlocked bootloader…). */
class OnDeviceUnavailableException(message: String) : IOException(message)

/**
 * On-device typo fixing with ML Kit GenAI Proofreading (Gemini Nano via AICore).
 * No API key, nothing bundled in the APK; the model is managed by the system and only touched when the
 * user taps "다듬기".
 */
object OnDeviceProofreader {
    /** The API takes < 256 tokens per request; Korean is roughly 1 token per 1–2 chars, so stay well under. */
    internal const val MAX_CHUNK_CHARS = 160

    suspend fun proofread(
        context: Context,
        text: String,
        english: Boolean,
        onDownloading: () -> Unit = {},
    ): Result<String> {
        if (text.isBlank()) return Result.failure(IllegalArgumentException("다듬을 텍스트가 비어 있어요."))
        val options = ProofreaderOptions.builder(context.applicationContext)
            .setInputType(ProofreaderOptions.InputType.KEYBOARD)
            .setLanguage(if (english) ProofreaderOptions.Language.ENGLISH else ProofreaderOptions.Language.KOREAN)
            .build()
        val proofreader = Proofreading.getClient(options)
        return try {
            ensureReady(proofreader, onDownloading)
            val out = StringBuilder()
            for (piece in chunk(text.trim())) {
                val fixed = if (piece.text.isBlank()) {
                    piece.text
                } else {
                    val request = ProofreadingRequest.builder(piece.text).build()
                    val best = proofreader.runInference(request).await().results.firstOrNull()?.text
                    if (best.isNullOrBlank()) piece.text else best.trim()
                }
                out.append(fixed).append(piece.sepAfter)
            }
            Result.success(out.toString().trim())
        } catch (e: CancellationException) {
            throw e
        } catch (e: OnDeviceUnavailableException) {
            Result.failure(e)
        } catch (e: GenAiException) {
            Result.failure(IOException("온디바이스 AI 오류: ${e.message ?: e.javaClass.simpleName}", e))
        } catch (e: Throwable) {
            Result.failure(IOException("다듬기 중 오류가 발생했어요: ${e.message ?: e.javaClass.simpleName}", e))
        } finally {
            proofreader.close()
        }
    }

    private suspend fun ensureReady(proofreader: Proofreader, onDownloading: () -> Unit) {
        val status = try {
            proofreader.checkFeatureStatus().await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            throw OnDeviceUnavailableException("이 기기에서는 온디바이스 AI를 쓸 수 없어요.")
        }
        when (status) {
            FeatureStatus.AVAILABLE -> Unit
            FeatureStatus.DOWNLOADABLE, FeatureStatus.DOWNLOADING -> {
                onDownloading()
                download(proofreader)
            }
            else -> throw OnDeviceUnavailableException("이 기기는 온디바이스 AI(Gemini Nano)를 지원하지 않아요.")
        }
    }

    private suspend fun download(proofreader: Proofreader) = suspendCancellableCoroutine { cont ->
        proofreader.downloadFeature(object : DownloadCallback {
            override fun onDownloadStarted(bytesToDownload: Long) = Unit
            override fun onDownloadProgress(totalBytesDownloaded: Long) = Unit
            override fun onDownloadCompleted() {
                if (cont.isActive) cont.resume(Unit)
            }
            override fun onDownloadFailed(e: GenAiException) {
                if (cont.isActive) cont.resumeWithException(IOException("AI 모델을 받지 못했어요. 와이파이 연결 후 다시 시도해 주세요.", e))
            }
        })
    }

    /** A request-sized piece of text and the separator ("\n", " " or "") that followed it in the original. */
    internal data class Piece(val text: String, val sepAfter: String)

    /**
     * Splits text into pieces that each fit one request. Short lines are grouped (joined by "\n" inside
     * the piece); a line longer than [max] is cut at spaces. Joining text + sepAfter restores the input.
     */
    internal fun chunk(text: String, max: Int = MAX_CHUNK_CHARS): List<Piece> {
        val out = mutableListOf<Piece>()
        val group = mutableListOf<String>() // whole lines, joined by "\n"; may hold empty lines
        var groupLen = 0
        fun flush(sep: String) {
            if (group.isNotEmpty()) {
                out += Piece(group.joinToString("\n"), sep)
                group.clear()
                groupLen = 0
            }
        }
        val lines = text.split("\n")
        lines.forEachIndexed { li, line ->
            val lineSep = if (li == lines.lastIndex) "" else "\n"
            if (line.length > max) {
                flush("\n")
                val words = line.split(" ")
                val cur = StringBuilder()
                words.forEach { word ->
                    if (cur.isNotEmpty() && cur.length + 1 + word.length > max) {
                        out += Piece(cur.toString(), " ")
                        cur.setLength(0)
                    }
                    if (cur.isNotEmpty()) cur.append(' ')
                    cur.append(word)
                }
                out += Piece(cur.toString(), lineSep)
                return@forEachIndexed
            }
            val added = if (group.isEmpty()) line.length else line.length + 1
            if (group.isNotEmpty() && groupLen + added > max) flush("\n")
            groupLen += if (group.isEmpty()) line.length else line.length + 1
            group += line
        }
        flush("")
        return out
    }
}
