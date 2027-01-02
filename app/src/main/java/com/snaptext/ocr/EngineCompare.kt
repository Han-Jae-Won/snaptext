package com.snaptext.ocr

import java.util.Locale

/** Offline Korean OCR engines compared inside SnapText. */
enum class OfflineOcrEngine(val displayName: String) {
    ML_KIT("구글 ML Kit"),
    PPOCR("PP-OCR 계열 (손글씨)"),
    TESSERACT("Tesseract4Android"),
}

/** Everyday document types to help pick the right offline OCR engine. */
enum class DocumentKind(val label: String) {
    PRINT("인쇄 문서"),
    RECEIPT("영수증 · 표"),
    HANDWRITING("손글씨 메모"),
    MIXED_ENGLISH("영어 · 숫자"),
}

/** Plain-Korean summary of one offline Korean OCR engine. */
data class EngineProfile(
    val engine: OfflineOcrEngine,
    val shortSummary: String,
    val bestFor: String,
    val offlineNote: String,
    val sizeNote: String,
    val strengths: List<String>,
    val cautions: List<String>,
)

/** Recommendation shown when the user picks a document type. */
data class EngineRecommendation(
    val engine: OfflineOcrEngine,
    val title: String,
    val reason: String,
    val applyMode: ReadMode?,
    val applyLabel: String?,
)

/** Measured reading result from one engine on one photo. */
data class EngineRunResult(
    val engine: OfflineOcrEngine,
    val text: String,
    val charCount: Int,
    val lineCount: Int,
    val confidence: Float,
    val elapsedMs: Long,
    val score: Float,
    val note: String? = null,
)

/** Side-by-side summary after comparing available engines on the same photo. */
data class EngineCompareSummary(
    val results: List<EngineRunResult>,
    val clearer: OfflineOcrEngine?,
    val verdict: String,
)

/**
 * Own structured comparison flow for offline Korean OCR engines (ML Kit, PP-OCR, Tesseract4Android).
 * No third-party engine code is copied; this summarizes trade-offs and compares SnapText's built-in
 * engines directly on the user's phone.
 */
object EngineComparison {
    val profiles: List<EngineProfile> = listOf(
        EngineProfile(
            engine = OfflineOcrEngine.ML_KIT,
            shortSummary = "인쇄된 한글과 영어를 빠르게 읽는 기본 엔진이에요.",
            bestFor = "책, 안내문, 영수증, 계약서 같은 인쇄 문서",
            offlineNote = "사진과 글은 폰 밖으로 나가지 않아요. 다만 앱 진단 정보는 구글로 갈 수 있어요.",
            sizeNote = "앱에 기본으로 들어 있어요. 따로 받을 파일이 없어요.",
            strengths = listOf(
                "글자를 아주 빠르게 찾고 읽어요.",
                "비스듬한 사진이나 작은 글씨도 잘 버텨요.",
                "따로 파일을 받지 않고 바로 쓸 수 있어요.",
            ),
            cautions = listOf(
                "흘려 쓰거나 연한 손글씨는 자주 틀려요.",
                "구글에 진단·사용 정보가 보내져요(사진·글 제외).",
            ),
        ),
        EngineProfile(
            engine = OfflineOcrEngine.PPOCR,
            shortSummary = "또박또박 쓴 한글 손글씨를 읽으려고 넣은 엔진이에요.",
            bestFor = "노트 필기, 메모지, 칠판 글씨 같은 손글씨",
            offlineNote = "파일을 한 번 받은 뒤에는 사진·글·진단 정보 모두 폰 밖으로 나가지 않아요.",
            sizeNote = "손글씨 파일(약 20MB)을 한 번만 받아요.",
            strengths = listOf(
                "손글씨에서 기본 엔진보다 더 잘 읽는 경우가 많아요.",
                "구글 진단 정보 없이 폰 안에서만 돌아가요.",
                "글자가 헷갈릴 때 자동으로 한 번 더 견줘요.",
            ),
            cautions = listOf(
                "인쇄 문서보다는 속도가 조금 느려요.",
                "흘려 쓴 글씨는 여전히 틀릴 수 있어요.",
            ),
        ),
        EngineProfile(
            engine = OfflineOcrEngine.TESSERACT,
            shortSummary = "오래된 공개 엔진으로, 직접 넣어 쓰면 완전 오프라인으로 동작해요.",
            bestFor = "반듯하게 스캔한 깔끔한 인쇄 문서, 진단을 전혀 원치 않을 때",
            offlineNote = "사진과 글은 물론 진단 정보도 전혀 밖으로 나가지 않아요.",
            sizeNote = "한글 학습 파일과 실행 파일이 커서 앱에 넣지 않았어요.",
            strengths = listOf(
                "진단 정보까지 전혀 보내지 않는 완전 오프라인이에요.",
                "반듯한 인쇄 문서에서 꾸준히 잘 동작해요.",
                "필요하면 한글 학습 데이터를 직접 바꿀 수 있어요.",
            ),
            cautions = listOf(
                "스마트폰으로 찍은 기울거나 어두운 사진에는 약해요.",
                "속도가 느리고 앱 용량이 크게 늘어나 이 앱에는 넣지 않았어요.",
            ),
        ),
    )

    fun statusLabel(engine: OfflineOcrEngine, handwritingReady: Boolean): String = when (engine) {
        OfflineOcrEngine.ML_KIT -> "지금 바로 사용 가능"
        OfflineOcrEngine.PPOCR -> if (handwritingReady) "파일 준비됨 · 사용 가능" else "파일 받으면 사용 가능"
        OfflineOcrEngine.TESSERACT -> "비교 안내만 (앱에 미포함)"
    }

    fun recommend(kind: DocumentKind, handwritingReady: Boolean): EngineRecommendation = when (kind) {
        DocumentKind.PRINT -> EngineRecommendation(
            engine = OfflineOcrEngine.ML_KIT,
            title = "인쇄 문서에는 구글 ML Kit이 잘 맞아요",
            reason = "책이나 안내문 같은 인쇄 글자는 속도가 빠르고 작은 글씨도 잘 읽는 ML Kit이 가장 편해요.",
            applyMode = ReadMode.PRINT,
            applyLabel = "인쇄 중심으로 설정하기",
        )
        DocumentKind.RECEIPT -> EngineRecommendation(
            engine = OfflineOcrEngine.ML_KIT,
            title = "영수증 · 표에는 구글 ML Kit이 잘 맞아요",
            reason = "작은 숫자와 칸이 많은 영수증은 ML Kit이 줄을 깔끔하게 잡고 숫자 헷갈림도 잘 고쳐요.",
            applyMode = ReadMode.AUTO,
            applyLabel = "자동 모드로 설정하기",
        )
        DocumentKind.HANDWRITING -> EngineRecommendation(
            engine = OfflineOcrEngine.PPOCR,
            title = "손글씨 메모에는 PP-OCR 계열이 잘 맞아요",
            reason = if (handwritingReady) {
                "손글씨 파일이 이미 준비돼 있어요. 또박또박 쓴 한글 메모는 PP-OCR 계열이 더 잘 읽어요."
            } else {
                "설정에서 손글씨 파일(약 20MB)을 한 번 받아 두면 인터넷 없이 손글씨를 더 잘 읽을 수 있어요."
            },
            applyMode = ReadMode.HANDWRITING,
            applyLabel = "손글씨 중심으로 설정하기",
        )
        DocumentKind.MIXED_ENGLISH -> EngineRecommendation(
            engine = OfflineOcrEngine.ML_KIT,
            title = "영어 · 숫자가 섞인 글은 구글 ML Kit이 잘 맞아요",
            reason = "스냅텍스트의 ML Kit은 영어와 숫자가 많은 줄을 영문 엔진으로 한 번 더 확인해서 정확해요.",
            applyMode = ReadMode.AUTO,
            applyLabel = "자동 모드로 설정하기",
        )
    }

    fun toRunResult(engine: OfflineOcrEngine, result: OcrResult, note: String? = null): EngineRunResult {
        val text = result.text.trim()
        val chars = text.count { !it.isWhitespace() }
        val lines = if (text.isBlank()) 0 else text.lines().count { it.isNotBlank() }
        return EngineRunResult(
            engine = engine,
            text = text,
            charCount = chars,
            lineCount = lines,
            confidence = HandwritingChoice.confidence(result),
            elapsedMs = result.elapsedMs,
            score = HandwritingChoice.score(result),
            note = note,
        )
    }

    fun summarize(results: List<EngineRunResult>, handwritingReady: Boolean): EngineCompareSummary {
        val readable = results.filter { it.text.isNotBlank() }
        val clearer = readable.maxByOrNull { it.score }?.engine
        val verdict = when {
            readable.isEmpty() -> "읽힌 글자가 없어요. 밝고 또렷한 사진으로 다시 견줘 보세요."
            readable.size == 1 && !handwritingReady -> {
                "지금은 구글 ML Kit 결과만 보여 드려요. 손글씨 파일을 받으면 PP-OCR 계열과 나란히 견줄 수 있어요."
            }
            readable.size == 1 -> {
                "${readable.first().engine.displayName}에서만 글자가 읽혔어요."
            }
            else -> {
                val best = readable.maxByOrNull { it.score }!!
                "${best.engine.displayName} 쪽이 글자 수와 믿음 점수에서 조금 더 또렷했어요."
            }
        }
        return EngineCompareSummary(results = results, clearer = clearer, verdict = verdict)
    }

    fun formatSeconds(ms: Long): String = String.format(Locale.US, "%.2f초", ms / 1000.0)

    fun formatPercent(confidence: Float): String = "${(confidence.coerceIn(0f, 1f) * 100f).toInt()}%"

    fun buildReport(summary: EngineCompareSummary): String = buildString {
        appendLine("스냅텍스트 오프라인 한글 OCR 엔진 비교")
        appendLine(summary.verdict)
        summary.results.forEach { r ->
            appendLine()
            appendLine("[${r.engine.displayName}]")
            appendLine("- 걸린 시간: ${formatSeconds(r.elapsedMs)}")
            appendLine("- 읽은 글자: ${r.charCount}자 (${r.lineCount}줄)")
            appendLine("- 믿음 점수: ${formatPercent(r.confidence)}")
            if (r.text.isNotBlank()) {
                val preview = if (r.text.length > 160) r.text.take(160) + "…" else r.text
                appendLine("- 읽은 내용: $preview")
            }
        }
        appendLine()
        append("Tesseract4Android: 앱 용량과 속도 때문에 이 앱에는 넣지 않았어요.")
    }.trim()
}
