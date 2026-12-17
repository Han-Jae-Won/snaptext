package com.snaptext

import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

enum class SummaryStyle(val label: String, val instruction: String) {
    BULLET(
        label = "핵심 정리",
        instruction = "다음 OCR 텍스트의 핵심 내용을 한국어 불릿(-) 목록 3~7개로 간결하게 요약해 주세요. 원문에 없는 내용은 추측하지 마세요.",
    ),
    BRIEF(
        label = "3줄 요약",
        instruction = "다음 OCR 텍스트의 핵심을 한국어 3문장 이내로 짧고 명확하게 요약해 주세요. 원문에 없는 내용은 추측하지 마세요.",
    ),
    ACTION(
        label = "주요 정보",
        instruction = "다음 OCR 텍스트에서 날짜, 시간, 장소, 금액, 계좌번호, 연락처, 해야 할 일 같은 주요 정보만 한국어로 항목별 정리해 주세요. 해당 항목이 없으면 핵심 내용만 간단히 정리해 주세요.",
    ),
}

/** Calls the official Google Gemini API (or falls back to sharing the prompt to the Gemini app). */
object GeminiSummarizer {
    const val DEFAULT_MODEL = "gemini-2.5-flash"

    /** Small, cheap models for typo fixing, tried in order (alias first, then pinned fallbacks). */
    val PROOFREAD_MODELS = listOf("gemini-flash-lite-latest", "gemini-2.5-flash-lite", DEFAULT_MODEL)

    private const val PROOFREAD_INSTRUCTION =
        "다음은 OCR로 읽은 텍스트입니다. 오인식된 글자(오타), 잘못된 띄어쓰기, 깨진 문장부호만 바로잡아 주세요.\n" +
            "규칙:\n" +
            "- 단어 선택, 어순, 문체, 내용은 절대 바꾸지 마세요. 요약하거나 덧붙이거나 설명하지 마세요.\n" +
            "- 줄바꿈과 문단 구성은 원문 그대로 유지하세요.\n" +
            "- 숫자, 날짜, 금액, 전화번호, 이메일, URL, 고유명사는 확실한 오인식이 아니면 그대로 두세요.\n" +
            "- 확신이 없는 부분은 원문 그대로 두세요.\n" +
            "- 고친 텍스트만 출력하세요. 따옴표나 코드 블록, 안내 문구 없이."
    const val AI_STUDIO_KEY_URL = "https://aistudio.google.com/apikey"
    private const val GEMINI_APP_PACKAGE = "com.google.android.apps.bard"
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 30_000
    private const val MAX_INPUT_CHARS = 30_000

    fun buildPrompt(text: String, style: SummaryStyle): String {
        val trimmed = text.trim().take(MAX_INPUT_CHARS)
        return "${style.instruction}\n\n---\n$trimmed"
    }

    fun buildProofreadPrompt(text: String): String =
        "$PROOFREAD_INSTRUCTION\n\n---\n${text.trim().take(MAX_INPUT_CHARS)}"

    /** Strips wrappers a model sometimes adds despite instructions (code fences). */
    internal fun cleanProofreadOutput(raw: String): String {
        var t = raw.trim()
        if (t.startsWith("```")) {
            t = t.substringAfter('\n', "").substringBeforeLast("```").trim()
        }
        return t
    }

    /** Fixes OCR typos/spacing only. Tries small models first, moving on when a model isn't available (404). */
    suspend fun proofread(apiKey: String, text: String): Result<String> {
        if (text.isBlank()) return Result.failure(IllegalArgumentException("다듬을 텍스트가 비어 있어요."))
        val prompt = buildProofreadPrompt(text)
        var last: Result<String> = Result.failure(IOException("다듬기에 실패했어요."))
        for (model in PROOFREAD_MODELS) {
            last = generate(apiKey, prompt, model, temperature = 0.0)
            val notFound = (last.exceptionOrNull() as? HttpStatusException)?.code == 404
            if (!notFound) break
        }
        return last.map { cleanProofreadOutput(it) }.mapCatching {
            if (it.isBlank()) throw IOException("다듬은 결과를 받지 못했어요. 다시 시도해 주세요.") else it
        }
    }

    private class HttpStatusException(val code: Int, message: String) : IOException(message)

    internal fun friendlyHttpError(code: Int, serverMessage: String?): String = when (code) {
        400 -> if (serverMessage?.contains("API key", ignoreCase = true) == true) {
            "API 키가 올바르지 않아요. 설정에서 다시 확인해 주세요."
        } else {
            "요청 형식 오류 (400): ${serverMessage ?: "다시 시도해 주세요."}"
        }
        401, 403 -> "API 키 인증에 실패했어요. 설정에서 Gemini API 키를 확인해 주세요."
        429 -> "무료 요청 한도를 잠시 초과했어요. 잠시 후 다시 시도해 주세요."
        in 500..599 -> "Google AI 서버가 일시적으로 혼잡해요 ($code). 잠시 후 다시 시도해 주세요."
        else -> "AI 요청 실패 ($code)${serverMessage?.let { ": $it" }.orEmpty()}"
    }

    suspend fun summarize(
        apiKey: String,
        text: String,
        style: SummaryStyle = SummaryStyle.BULLET,
        model: String = DEFAULT_MODEL,
    ): Result<String> {
        if (text.isBlank()) return Result.failure(IllegalArgumentException("요약할 텍스트가 비어 있어요."))
        return generate(apiKey, buildPrompt(text, style), model, temperature = 0.3)
    }

    private suspend fun generate(
        apiKey: String,
        prompt: String,
        model: String,
        temperature: Double,
    ): Result<String> = withContext(Dispatchers.IO) {
        val key = apiKey.trim()
        if (key.isEmpty()) return@withContext Result.failure(IllegalStateException("Gemini API 키가 설정되지 않았어요."))

        var conn: HttpURLConnection? = null
        try {
            val endpoint = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent")
            conn = (endpoint.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("x-goog-api-key", key)
            }

            val payload = JSONObject().apply {
                put(
                    "contents",
                    JSONArray().put(
                        JSONObject().put(
                            "parts",
                            JSONArray().put(JSONObject().put("text", prompt)),
                        ),
                    ),
                )
                put("generationConfig", JSONObject().put("temperature", temperature))
            }.toString()

            conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }

            val code = conn.responseCode
            val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader(Charsets.UTF_8)
                ?.use { it.readText() }
                .orEmpty()

            if (code !in 200..299) {
                val serverMsg = runCatching {
                    JSONObject(body).optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() }
                }.getOrNull()
                return@withContext Result.failure(HttpStatusException(code, friendlyHttpError(code, serverMsg)))
            }

            val summary = extractSummaryText(body)
            if (summary.isBlank()) {
                Result.failure(IOException("AI 응답을 받지 못했어요. 다시 시도해 주세요."))
            } else {
                Result.success(summary)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            Result.failure(IOException(e.message ?: "네트워크 연결을 확인해 주세요.", e))
        } catch (e: Throwable) {
            Result.failure(IOException("AI 요청 중 오류가 발생했어요: ${e.message ?: e.javaClass.simpleName}", e))
        } finally {
            conn?.disconnect()
        }
    }

    private fun extractSummaryText(responseBody: String): String {
        val root = JSONObject(responseBody)
        val candidates = root.optJSONArray("candidates") ?: return ""
        if (candidates.length() == 0) return ""
        val parts = candidates.optJSONObject(0)
            ?.optJSONObject("content")
            ?.optJSONArray("parts")
            ?: return ""
        val chunks = mutableListOf<String>()
        for (i in 0 until parts.length()) {
            val partText = parts.optJSONObject(i)?.optString("text")?.takeIf { it.isNotBlank() }
            if (partText != null) chunks += partText
        }
        return chunks.joinToString("\n").trim()
    }

    /** Fallback when no API key is configured: sends the formatted summary prompt to the Gemini app or share sheet. */
    fun shareToGeminiApp(context: Context, text: String, style: SummaryStyle = SummaryStyle.BULLET) {
        if (text.isBlank()) return
        val prompt = buildPrompt(text, style) + "\n\n분석/요약 해줘"
        val baseIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, prompt)
        }
        val directIntent = Intent(baseIntent)
            .setPackage(GEMINI_APP_PACKAGE)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (directIntent.resolveActivity(context.packageManager) != null) {
            runCatching { context.startActivity(directIntent) }.onSuccess { return }
        }
        context.startActivity(
            Intent.createChooser(baseIntent, "AI 앱으로 요약 요청").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}
