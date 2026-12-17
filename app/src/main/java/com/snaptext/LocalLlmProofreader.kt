package com.snaptext

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import com.google.mediapipe.tasks.genai.llminference.LlmInferenceSession
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import kotlin.math.abs

/**
 * Typo fixing with a small open model (Qwen2.5 1.5B Instruct, Apache-2.0) that runs on the phone through
 * MediaPipe LLM Inference. Used on phones without Gemini Nano. The model is NOT in the APK: it is downloaded
 * once, only after the user agrees, into the app's own storage, and can be deleted from settings.
 */
object LocalLlmProofreader {
    private const val MODEL_FILE = "qwen2.5-1.5b-instruct-q8-ekv1280.task"
    private const val MODEL_URL =
        "https://huggingface.co/litert-community/Qwen2.5-1.5B-Instruct/resolve/main/" +
            "Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv1280.task"
    const val APPROX_SIZE_LABEL = "약 1.6GB"
    private const val MIN_VALID_BYTES = 1_000_000_000L
    private const val MAX_TOKENS = 1280 // must match the model's KV cache size (ekv1280)
    private const val CHUNK_CHARS = 220
    private const val PREFS = "local_llm"
    private const val KEY_DOWNLOAD_ID = "downloadId"

    private const val SYSTEM_PROMPT =
        "너는 OCR 교정기다. 사용자가 준 텍스트에서 잘못 인식된 글자(오타)와 띄어쓰기만 고친다. " +
            "단어, 어순, 문체, 내용은 바꾸지 않는다. 요약, 설명, 번역, 인사말을 하지 않는다. " +
            "줄바꿈은 그대로 둔다. 숫자, 날짜, 금액, 전화번호, 이메일, URL은 그대로 둔다. " +
            "확실하지 않으면 원문 그대로 둔다. 고친 텍스트만 출력한다."

    private val engineLock = Mutex()
    private var engine: LlmInference? = null

    private fun modelDir(context: Context): File =
        File(context.getExternalFilesDir(null) ?: context.filesDir, "models").apply { mkdirs() }

    fun modelFile(context: Context): File = File(modelDir(context), MODEL_FILE)
    private fun partFile(context: Context): File = File(modelDir(context), "$MODEL_FILE.part")

    fun isDownloaded(context: Context): Boolean = modelFile(context).let { it.exists() && it.length() > MIN_VALID_BYTES }

    fun downloadedSizeLabel(context: Context): String =
        String.format("%.1fGB", modelFile(context).length() / 1_000_000_000.0)

    /** Is a download already running (e.g. started earlier and the user left the screen)? */
    fun isDownloading(context: Context): Boolean = currentDownloadId(context)?.let { queryStatus(context, it) } is DownloadState.Running

    sealed interface DownloadState {
        data class Running(val percent: Int?) : DownloadState
        data object Done : DownloadState
        data class Failed(val reason: Int) : DownloadState
        data object Missing : DownloadState
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun currentDownloadId(context: Context): Long? =
        prefs(context).getLong(KEY_DOWNLOAD_ID, -1L).takeIf { it >= 0 }

    private fun queryStatus(context: Context, id: Long): DownloadState {
        val dm = context.getSystemService(DownloadManager::class.java)
        dm.query(DownloadManager.Query().setFilterById(id)).use { c ->
            if (c == null || !c.moveToFirst()) return DownloadState.Missing
            val status = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
            return when (status) {
                DownloadManager.STATUS_SUCCESSFUL -> DownloadState.Done
                DownloadManager.STATUS_FAILED ->
                    DownloadState.Failed(c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON)))
                else -> {
                    val done = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
                    val total = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
                    DownloadState.Running(if (total > 0) ((done * 100) / total).toInt() else null)
                }
            }
        }
    }

    /**
     * Downloads the model with the system DownloadManager (keeps going if the app is closed, shows a
     * notification) and suspends until it finishes. Re-attaches to a download that is already running.
     */
    suspend fun download(context: Context, onProgress: (Int?) -> Unit): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            if (isDownloaded(context)) return@withContext Result.success(Unit)
            val dm = context.getSystemService(DownloadManager::class.java)
            var id = currentDownloadId(context)?.takeIf { queryStatus(context, it) is DownloadState.Running }
            if (id == null) {
                partFile(context).delete()
                val request = DownloadManager.Request(Uri.parse(MODEL_URL))
                    .setTitle("스냅텍스트 다듬기 AI 모델")
                    .setDescription("오타 교정용 AI 모델 ($APPROX_SIZE_LABEL)")
                    .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                    .setDestinationUri(Uri.fromFile(partFile(context)))
                id = dm.enqueue(request)
                prefs(context).edit().putLong(KEY_DOWNLOAD_ID, id).apply()
            }
            while (true) {
                when (val state = queryStatus(context, id)) {
                    is DownloadState.Running -> {
                        withContext(Dispatchers.Main) { onProgress(state.percent) }
                        delay(1000)
                    }
                    DownloadState.Done -> {
                        val part = partFile(context)
                        val target = modelFile(context)
                        if (!part.exists() || part.length() < MIN_VALID_BYTES) {
                            part.delete()
                            throw IOException("받은 모델 파일이 올바르지 않아요. 다시 시도해 주세요.")
                        }
                        target.delete()
                        if (!part.renameTo(target)) throw IOException("모델 파일을 저장하지 못했어요.")
                        prefs(context).edit().remove(KEY_DOWNLOAD_ID).apply()
                        return@withContext Result.success(Unit)
                    }
                    is DownloadState.Failed -> {
                        prefs(context).edit().remove(KEY_DOWNLOAD_ID).apply()
                        dm.remove(id)
                        val msg = if (state.reason == DownloadManager.ERROR_INSUFFICIENT_SPACE) {
                            "저장 공간이 부족해요. $APPROX_SIZE_LABEL 이상 비워 주세요."
                        } else {
                            "모델을 받지 못했어요. 와이파이 연결을 확인하고 다시 시도해 주세요."
                        }
                        throw IOException(msg)
                    }
                    DownloadState.Missing -> {
                        prefs(context).edit().remove(KEY_DOWNLOAD_ID).apply()
                        throw IOException("다운로드가 취소됐어요.")
                    }
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Result.failure(if (e is IOException) e else IOException(e.message ?: "다운로드 중 오류가 발생했어요.", e))
        }
    }

    /** Frees the space: closes the engine and deletes the model (and any partial download). */
    suspend fun delete(context: Context) = withContext(Dispatchers.IO) {
        engineLock.withLock {
            runCatching { engine?.close() }
            engine = null
        }
        currentDownloadId(context)?.let { runCatching { context.getSystemService(DownloadManager::class.java).remove(it) } }
        prefs(context).edit().remove(KEY_DOWNLOAD_ID).apply()
        modelFile(context).delete()
        partFile(context).delete()
    }

    private fun obtainEngine(context: Context): LlmInference {
        engine?.let { return it }
        val options = LlmInference.LlmInferenceOptions.builder()
            .setModelPath(modelFile(context).absolutePath)
            .setMaxTokens(MAX_TOKENS)
            .build()
        return LlmInference.createFromOptions(context.applicationContext, options).also { engine = it }
    }

    internal fun buildPrompt(text: String): String =
        "<|im_start|>system\n$SYSTEM_PROMPT<|im_end|>\n" +
            "<|im_start|>user\n$text<|im_end|>\n" +
            "<|im_start|>assistant\n"

    /** Strips chat tokens and fences, and rejects output that drifted too far from the input (a rewrite). */
    internal fun acceptOrKeep(input: String, raw: String): String {
        val out = raw.replace("<|im_end|>", "").replace("<|im_start|>", "").trim().let {
            if (it.startsWith("```")) it.substringAfter('\n', "").substringBeforeLast("```").trim() else it
        }
        if (out.isBlank()) return input
        val inLen = input.replace(Regex("\\s"), "").length
        val outLen = out.replace(Regex("\\s"), "").length
        if (inLen == 0) return input
        // Typo fixes barely change the amount of non-space text; a big change means the model rewrote it.
        if (abs(outLen - inLen) > maxOf(3, inLen / 5)) return input
        return out
    }

    suspend fun proofread(context: Context, text: String): Result<String> = withContext(Dispatchers.Default) {
        if (text.isBlank()) return@withContext Result.failure(IllegalArgumentException("다듬을 텍스트가 비어 있어요."))
        if (!isDownloaded(context)) return@withContext Result.failure(IOException("AI 모델이 아직 없어요."))
        try {
            engineLock.withLock {
                val llm = obtainEngine(context)
                val out = StringBuilder()
                for (piece in OnDeviceProofreader.chunk(text.trim(), CHUNK_CHARS)) {
                    val fixed = if (piece.text.isBlank()) {
                        piece.text
                    } else {
                        val sessionOptions = LlmInferenceSession.LlmInferenceSessionOptions.builder()
                            .setTopK(1)
                            .setTemperature(0.1f)
                            .build()
                        val session = LlmInferenceSession.createFromOptions(llm, sessionOptions)
                        val raw = try {
                            session.addQueryChunk(buildPrompt(piece.text))
                            session.generateResponse()
                        } finally {
                            session.close()
                        }
                        acceptOrKeep(piece.text, raw)
                    }
                    out.append(fixed).append(piece.sepAfter)
                }
                Result.success(out.toString().trim())
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Result.failure(IOException("다듬기 중 오류가 발생했어요: ${e.message ?: e.javaClass.simpleName}", e))
        }
    }
}
