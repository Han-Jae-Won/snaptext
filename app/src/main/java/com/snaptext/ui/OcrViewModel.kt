package com.snaptext.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.compose.ui.geometry.Rect
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.snaptext.HandwritingModel
import com.snaptext.HashTags
import com.snaptext.HistoryItem
import com.snaptext.HistoryStore
import com.snaptext.OutputMode
import com.snaptext.PcCode
import com.snaptext.PcMethod
import com.snaptext.PcSend
import com.snaptext.PcServer
import com.snaptext.PdfScanText
import com.snaptext.PdfSourcePage
import com.snaptext.ocr.BoardMemo
import com.snaptext.ocr.HandwritingChoice
import com.snaptext.ocr.HandwritingOcr
import com.snaptext.ocr.ImageQuality
import com.snaptext.ocr.InkMap
import com.snaptext.ocr.MlKitOcr
import com.snaptext.Settings
import com.snaptext.SettingsRepository
import com.snaptext.ShareHelper
import com.snaptext.ocr.OcrLanguage
import com.snaptext.ocr.OcrResult
import com.snaptext.ocr.ReadMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.withContext
import kotlin.math.max

sealed interface OcrUiState {
    data object Idle : OcrUiState
    /**
     * Reading text. [photo] is the frozen shot shown under the scan effect ([fill]: crop like the camera preview).
     * [handwriting]: the first reading was poor and the photo is being read again as handwriting.
     */
    data class Processing(val photo: Bitmap? = null, val fill: Boolean = true, val handwriting: Boolean = false) : OcrUiState
    data class Done(
        val result: OcrResult,
        val photo: Bitmap,
        val historyId: Long?,
        val language: OcrLanguage,
        val reRecognizing: Boolean = false,
        /** Read with "# 태그만" on: the result opens showing only the tags. */
        val tagsOnly: Boolean = false,
        /** The photo as taken, when [photo] is the page cut out of it. */
        val original: Bitmap? = null,
        /** Should be read as handwriting, but the model isn't on the phone: the mode to go on with once it is. */
        val wantsHandwriting: ReadMode? = null,
        /** With [reRecognizing]: the handwriting model is reading. */
        val readingHandwriting: Boolean = false,
    ) : OcrUiState
    data class BatchDone(val pages: List<PdfSourcePage>, val combinedText: String) : OcrUiState {
        val pageCount: Int get() = pages.size
    }
    data class Error(val message: String) : OcrUiState
}

/** A board turned into a memo; blank when nothing was read. */
data class BoardReading(
    val memo: String,
    /** Looks handwritten, but the handwriting model isn't on the phone. */
    val needsHandwriting: Boolean = false,
    val unsure: Boolean = false,
)

/** [frame] (in pixels) cut out of [src] and made at most [maxSide] long; [src] itself when nothing changes. */
internal fun cropped(src: Bitmap, frame: Rect?, maxSide: Int): Bitmap {
    val part = if (frame == null) src else {
        val x = frame.left.toInt().coerceIn(0, src.width - 1)
        val y = frame.top.toInt().coerceIn(0, src.height - 1)
        Bitmap.createBitmap(
            src, x, y,
            (frame.right.toInt() - x).coerceIn(1, src.width - x), (frame.bottom.toInt() - y).coerceIn(1, src.height - y),
        )
    }
    val longest = max(part.width, part.height)
    if (longest <= maxSide) return part
    return ImageQuality.scaledSmooth(part, maxSide.toFloat() / longest).also { if (part !== src) part.recycle() }
}

class OcrViewModel(app: Application) : AndroidViewModel(app) {

    private val settingsRepo = SettingsRepository.get(app)
    val settings: StateFlow<Settings> = settingsRepo.settings
    fun updateSettings(change: (Settings) -> Settings) {
        settingsRepo.update(change)
    }

    private val handwriting = HandwritingModel.get(app)
    val handwritingModel: StateFlow<HandwritingModel.State> = handwriting.state
    fun downloadHandwriting() = handwriting.download()
    fun cancelHandwritingDownload() = handwriting.cancel()
    fun deleteHandwriting() = handwriting.delete()

    private val history = HistoryStore(app)
    /** History writes run one at a time in order, so an edit never lands before its photo is saved. */
    private val historyIo = Dispatchers.IO.limitedParallelism(1)
    private val _historyItems = MutableStateFlow<List<HistoryItem>>(emptyList())
    val historyItems: StateFlow<List<HistoryItem>> = _historyItems

    private val _state = MutableStateFlow<OcrUiState>(OcrUiState.Idle)
    val state: StateFlow<OcrUiState> = _state

    init {
        refreshHistory()
        PcCode.load(app)
        // The server stops itself after a while without use; the setting follows so the screen agrees.
        PcServer.onIdleStop = { updateSettings { it.copy(pcServer = false) } }
        // Keep the PC page server in step with the setting.
        viewModelScope.launch {
            settings.collect {
                if (it.pcServer) {
                    if (!PcServer.start()) {
                        updateSettings { cur -> cur.copy(pcServer = false) }
                        toast("PC 연결 서버를 시작하지 못했어요.")
                    }
                } else {
                    PcServer.stop()
                }
            }
        }
    }

    /** How to open the PC page (address + code), shown until the user closes it. */
    data class PcGuide(val address: String?, val code: String)
    private val _pcGuide = MutableStateFlow<PcGuide?>(null)
    val pcGuide: StateFlow<PcGuide?> = _pcGuide
    fun dismissPcGuide() { _pcGuide.value = null }

    /** The result screen's "PC로" button: sends by the method picked in settings. */
    fun sendToPc(text: String) {
        if (text.isBlank()) return
        val app = getApplication<Application>()
        val s = settings.value
        when (s.pcMethod) {
            PcMethod.BROWSER -> {
                if (!PcServer.start()) {
                    updateSettings { it.copy(pcServer = false) }
                    toast("PC 연결 서버를 시작하지 못했어요.")
                    return
                }
                if (!s.pcServer) updateSettings { it.copy(pcServer = true) }
                PcServer.send(text)
                val address = PcServer.address(app)
                if (PcServer.pcConnected) toast("PC로 보냈어요.")
                else _pcGuide.value = PcGuide(address, PcCode.current)
            }
            PcMethod.EMAIL -> {
                if (s.myEmail.isBlank()) toast("설정에서 내 메일 주소를 넣어 두면 받는 사람이 자동으로 채워져요.")
                PcSend.email(app, text, s.myEmail)
            }
            PcMethod.FILE -> runCatching { PcSend.textFile(app, text) }
                .onFailure { toast("파일을 만들지 못했어요: ${it.message ?: it.javaClass.simpleName}") }
        }
    }

    /** Shots still being read in the background ("바로 복사" / "앱으로 보내기" / "연속 촬영" modes). */
    private val _pending = MutableStateFlow(0)
    val pending: StateFlow<Int> = _pending

    /** Multi-page batch capture mode. */
    private val _batchMode = MutableStateFlow(false)
    val batchMode: StateFlow<Boolean> = _batchMode

    private val _batchPages = MutableStateFlow<List<PdfSourcePage>>(emptyList())
    val batchPages: StateFlow<List<PdfSourcePage>> = _batchPages

    private var foreground: Job? = null

    /** Asks the camera to take an automatic shot again (the last one was blurry). */
    private val _retake = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val retake: SharedFlow<Unit> = _retake
    private val autoRetried = AtomicBoolean(false)
    private class RetakeSignal : Exception()

    /** At most two photos are read at once; each one holds large copies of the photo while it is read. */
    private val ocrSlots = Semaphore(MAX_PARALLEL_OCR)

    /** In quick or batch modes OCR runs in the background, so the camera stays free for the next shot. */
    private val runsInBackground get() = _batchMode.value || settings.value.output != OutputMode.RESULT

    fun toggleBatchMode() {
        _batchMode.update { !it }
    }

    fun finishBatch() {
        val pages = _batchPages.value
        if (pages.isEmpty()) return
        _batchPages.value = emptyList()
        _batchMode.value = false
        val combined = pages.joinToString("\n\n") { it.text }
        // Tags from all pages go on one line, each once.
        _state.value = OcrUiState.BatchDone(pages, if (settings.value.tagsOnly) HashTags.join(combined) else combined)
    }

    fun clearBatch() {
        _batchPages.value = emptyList()
        _batchMode.value = false
    }

    fun onCaptureStarted() {
        if (!runsInBackground) _state.value = OcrUiState.Processing()
    }

    fun process(bitmap: Bitmap, fromCamera: Boolean = true, auto: Boolean = false) {
        // Background modes don't block the shutter, so cap the queue: full-size photos can run the phone out of memory.
        if (runsInBackground && _pending.value >= MAX_PENDING) {
            if (!bitmap.isRecycled) bitmap.recycle()
            toast("앞의 사진을 읽는 중이에요. 잠시 뒤에 찍어 주세요.")
            return
        }
        // As set when the photo was taken, even if it is changed while the photo is being read.
        val tagsOnly = settings.value.tagsOnly
        if (_batchMode.value) {
            _pending.update { it + 1 }
            viewModelScope.launch {
                try {
                    val done = recognize(bitmap, tagsOnly, waitForSave = true, auto = auto)
                    val text = outputText(done.result, tagsOnly)
                    if (text.isBlank()) {
                        toast(nothingFound(done))
                    } else {
                        val photoFile = done.historyId?.let { HistoryStore.photoFile(getApplication(), it) }
                        val page = PdfSourcePage(text = text, photoFile = photoFile, scan = PdfScanText.of(done.result))
                        var count = 0
                        _batchPages.update { list -> (list + page).also { count = it.size } }
                        toast("${count}번째 페이지 추가됨" + warnings(done))
                    }
                } catch (e: RetakeSignal) {
                    _retake.tryEmit(Unit)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    Log.e(TAG, "Batch OCR failed", e)
                    toast("인식 실패: ${e.javaClass.simpleName} ${e.message.orEmpty()}")
                } finally {
                    _pending.update { it - 1 }
                }
            }
            return
        }
        if (settings.value.output == OutputMode.PHOTO_SHARE) {
            _pending.update { it + 1 }
            viewModelScope.launch {
                try {
                    val app = getApplication<Application>()
                    val file = withContext(Dispatchers.IO) { ShareHelper.writeShareableImage(app, bitmap) }
                    ShareHelper.openImageShareSheet(app, file)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    Log.e(TAG, "Photo share failed", e)
                    toast("사진 공유 실패: ${e.message ?: e.javaClass.simpleName}")
                } finally {
                    if (!bitmap.isRecycled) bitmap.recycle()
                    _pending.update { it - 1 }
                }
            }
            return
        }
        if (runsInBackground) {
            _pending.update { it + 1 }
            viewModelScope.launch {
                try {
                    val done = recognize(bitmap, tagsOnly, auto = auto)
                    runCatching { deliverQuick(done, tagsOnly) }.onFailure {
                        Log.e(TAG, "deliver failed", it)
                        toast("복사/보내기 실패: ${it.javaClass.simpleName} ${it.message.orEmpty()}")
                    }
                } catch (e: RetakeSignal) {
                    _retake.tryEmit(Unit)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    Log.e(TAG, "OCR failed", e)
                    toast("인식 실패: ${e.javaClass.simpleName} ${e.message.orEmpty()}")
                } finally {
                    _pending.update { it - 1 }
                }
            }
            return
        }
        _state.value = OcrUiState.Processing(bitmap, fill = fromCamera)
        foreground?.cancel()
        foreground = viewModelScope.launch {
            _state.value = try {
                recognize(bitmap, tagsOnly, auto = auto)
            } catch (e: RetakeSignal) {
                _retake.tryEmit(Unit)
                OcrUiState.Idle
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Log.e(TAG, "OCR failed", e)
                OcrUiState.Error(e.message ?: e.toString())
            }
        }
    }

    /**
     * Reads the current result photo again: in another language, for # tags, or as print / handwriting.
     * [ReadMode.HANDWRITING] and [ReadMode.AUTO] go on from the reading on screen instead of repeating it.
     */
    fun reRecognize(lang: OcrLanguage, tagsOnly: Boolean, mode: ReadMode) = reread("Re-OCR") { current ->
        val before = current.result
        val reading = if (mode == ReadMode.PRINT || before.handwriting) {
            read(current.photo, lang, mode, tagsOnly)
        } else {
            withHandwriting(current.photo, before, lang, mode)
        }
        if (mode != ReadMode.PRINT && reading.wantsHandwriting == null && !reading.result.handwriting) {
            toast(
                when {
                    reading.failed -> "손글씨 인식에 실패했어요. 잠시 뒤에 다시 해 보세요."
                    mode == ReadMode.AUTO -> "인쇄로 읽은 결과가 더 나아서 그대로 뒀어요."
                    else -> "손글씨를 찾지 못했어요. 밝은 곳에서 정면으로 다시 찍어 보세요."
                },
            )
        }
        current.copy(
            result = reading.result,
            historyId = remember(current.historyId, current.photo, reading.result),
            language = lang,
            tagsOnly = tagsOnly,
            // A print reading for tags or another language doesn't answer the offer.
            wantsHandwriting = if (mode == ReadMode.PRINT && !before.handwriting) current.wantsHandwriting else reading.wantsHandwriting,
        )
    }

    /** The page was cut out wrongly: reads the whole photo instead and keeps that one in history. */
    fun readOriginal() {
        val original = (_state.value as? OcrUiState.Done)?.original ?: return
        reread("Reading the original") { current ->
            val mode = if (current.result.handwriting) ReadMode.HANDWRITING else settings.value.readMode
            val reading = read(original, current.language, mode, current.tagsOnly)
            val id = if (reading.result.text.isBlank()) current.historyId else current.historyId ?: history.newId()
            if (id != null && reading.result.text.isNotBlank()) saveToHistory(id, original, reading.result)
            current.copy(
                result = reading.result, photo = original, original = null, historyId = id,
                wantsHandwriting = reading.wantsHandwriting,
            )
        }
    }

    /**
     * "칠판 정리": evens out glare and shadows (and turns chalk on a dark board into dark on light), reads the
     * board both ways and turns the better reading into a memo. The result on screen stays as it is.
     */
    suspend fun readBoard(photo: Bitmap, frame: Rect?, lang: OcrLanguage): BoardReading {
        var part: Bitmap? = null
        var clean: Bitmap? = null
        try {
            val mode = if (settings.value.readMode == ReadMode.HANDWRITING) ReadMode.HANDWRITING else ReadMode.AUTO
            val source = withContext(Dispatchers.Default) {
                cropped(photo, frame, BOARD_SIDE).also {
                    if (it !== photo) part = it
                    clean = cleanBoard(it)
                }
            }
            val readings = listOf(read(clean!!, lang, mode, tagsOnly = false), read(source, lang, mode, tagsOnly = false))
            val best = readings.maxBy { HandwritingChoice.score(it.result) }
            return BoardReading(
                memo = BoardMemo.of(best.result.pieces, java.time.LocalDate.now()),
                needsHandwriting = best.wantsHandwriting != null,
                unsure = HandwritingChoice.isHardToRead(best.result),
            )
        } finally {
            clean?.recycle()
            part?.recycle()
        }
    }

    private fun cleanBoard(src: Bitmap): Bitmap {
        val px = IntArray(src.width * src.height)
        src.getPixels(px, 0, src.width, 0, 0, src.width, src.height)
        val out = InkMap.onBoard(px, src.width, src.height).blackOnWhite()
        return Bitmap.createBitmap(out, src.width, src.height, Bitmap.Config.ARGB_8888)
    }

    /** Runs [block] on the result on screen and shows what it returns; on failure the result stays as it was. */
    private fun reread(what: String, block: suspend (OcrUiState.Done) -> OcrUiState.Done) {
        val current = _state.value as? OcrUiState.Done ?: return
        if (current.reRecognizing) return
        _state.value = current.copy(reRecognizing = true)
        foreground?.cancel()
        foreground = viewModelScope.launch {
            _state.value = try {
                block(current)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Log.e(TAG, "$what failed", e)
                toast("다시 읽기 실패: ${e.message ?: e.javaClass.simpleName}")
                current
            }
        }
    }

    /** Keeps a new reading of [photo] in history; a photo without text so far gets its record now. */
    private suspend fun remember(id: Long?, photo: Bitmap, result: OcrResult): Long? {
        if (result.text.isBlank()) return id
        if (id == null) return history.newId().also { saveToHistory(it, photo, result) }
        withContext(historyIo) { history.updateReading(id, result.text, result.handwriting) }
        refreshHistory()
        return id
    }

    /** [wantsHandwriting]: the model is missing. [failed]: it broke down, so [result] is the print reading. */
    private class Reading(val result: OcrResult, val wantsHandwriting: ReadMode? = null, val failed: Boolean = false)

    /** ML Kit first; then, when [mode] and the result call for it, the handwriting model. */
    private suspend fun read(photo: Bitmap, lang: OcrLanguage, mode: ReadMode, tagsOnly: Boolean): Reading =
        withHandwriting(photo, MlKitOcr.recognize(photo, lang, settings.value.mergeParagraphs, findTags = tagsOnly), lang, mode)

    private suspend fun withHandwriting(photo: Bitmap, print: OcrResult, lang: OcrLanguage, mode: ReadMode): Reading {
        if (!HandwritingChoice.shouldTry(mode, lang, print)) return Reading(print)
        val files = handwriting.usableFiles() ?: return Reading(print, wantsHandwriting = mode)
        _state.update {
            when (it) {
                is OcrUiState.Processing -> it.copy(handwriting = true)
                is OcrUiState.Done -> if (it.reRecognizing) it.copy(readingHandwriting = true) else it
                else -> it
            }
        }
        return try {
            val hand = HandwritingOcr.recognize(photo, files, settings.value.mergeParagraphs)
            Log.i(TAG, "Handwriting ${hand.elapsedMs}ms boxes=${hand.boxCount} sure=${HandwritingChoice.confidence(hand)} print=${HandwritingChoice.confidence(print)}")
            Reading(HandwritingChoice.better(mode, print, hand))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            // The print reading is still good to show.
            Log.e(TAG, "Handwriting failed", e)
            Reading(print, failed = true)
        }
    }

    /** Opens a saved history photo in ResultScreen with fresh OCR boxes for box selection or re-recognition. */
    fun openHistoryInResult(item: HistoryItem) {
        _state.value = OcrUiState.Processing()
        foreground?.cancel()
        foreground = viewModelScope.launch {
            _state.value = try {
                val bitmap = withContext(Dispatchers.IO) {
                    HistoryStore.thumbnail(item.photo, maxSide = MAX_IMPORT_SIDE)
                }
                if (bitmap == null) {
                    OcrUiState.Error("저장된 사진을 열 수 없어요.")
                } else {
                    val lang = settings.value.language
                    val tagsOnly = settings.value.tagsOnly
                    val mode = if (item.handwriting) ReadMode.HANDWRITING else settings.value.readMode
                    val reading = read(bitmap, lang, mode, tagsOnly)
                    OcrUiState.Done(reading.result, bitmap, item.id, lang, tagsOnly = tagsOnly, wantsHandwriting = reading.wantsHandwriting)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Log.e(TAG, "History re-OCR failed", e)
                OcrUiState.Error(e.message ?: e.toString())
            }
        }
    }

    /** Stops waiting for the current result and goes back to the camera. */
    fun cancel() {
        foreground?.cancel()
        foreground = null
        _state.value = OcrUiState.Idle
    }

    /**
     * Runs OCR and saves the shot to history. The result is returned as soon as the text is read;
     * the photo is written in the background unless [waitForSave] (batch pages need the file for the PDF).
     */
    private suspend fun recognize(
        bitmap: Bitmap,
        tagsOnly: Boolean,
        waitForSave: Boolean = false,
        auto: Boolean = false,
    ): OcrUiState.Done {
        val s = settings.value
        var page: Bitmap? = null
        val print = ocrSlots.withPermit {
            page = if (s.straightenPage) straightened(bitmap, s.language) else null
            MlKitOcr.recognize(page ?: bitmap, s.language, s.mergeParagraphs, findTags = tagsOnly)
        }
        val photo = page ?: bitmap
        val original = bitmap.takeIf { page != null }
        // Auto capture: a shaken shot is quietly thrown away and taken again (once).
        if (auto && print.blurry && autoRetried.compareAndSet(false, true)) throw RetakeSignal()
        autoRetried.set(false)
        val reading = withHandwriting(photo, print, s.language, s.readMode)
        val result = reading.result
        // Only numbers in the log: the text itself can hold account or ID numbers.
        Log.i(TAG, "OCR ${result.elapsedMs}ms boxes=${result.boxCount} size=${result.imageWidth}x${result.imageHeight} chars=${result.text.length}")
        val done = OcrUiState.Done(
            result, photo, null, s.language, tagsOnly = tagsOnly, original = original, wantsHandwriting = reading.wantsHandwriting,
        )
        if (result.text.isBlank()) return done
        val id = history.newId()
        val save = saveToHistory(id, photo, result)
        if (waitForSave) save.join()
        return done.copy(historyId = id)
    }

    /** The page in [bitmap], flattened; null (read the photo as it is) when there is none or it can't be done. */
    private suspend fun straightened(bitmap: Bitmap, lang: OcrLanguage): Bitmap? = try {
        MlKitOcr.straightenPage(bitmap, lang)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        Log.e(TAG, "Straightening failed", e)
        null
    }

    /** Writes a shot to history in the background; [awaitHistorySave] waits for it. */
    private fun saveToHistory(id: Long, photo: Bitmap, result: OcrResult): Job {
        val save = viewModelScope.launch(historyIo, start = CoroutineStart.LAZY) {
            runCatching { history.save(id, photo, result.text, result.handwriting) }.onFailure { Log.e(TAG, "History save failed", it) }
            _historyItems.value = history.list()
        }
        pendingSaves[id] = save
        save.invokeOnCompletion { pendingSaves.remove(id, save) }
        save.start()
        return save
    }

    private val pendingSaves = java.util.concurrent.ConcurrentHashMap<Long, Job>()

    /** Waits until the background history photo write for [id] has finished (e.g. before PDF export). */
    suspend fun awaitHistorySave(id: Long?) {
        if (id != null) pendingSaves[id]?.join()
    }

    private fun outputText(result: OcrResult, tagsOnly: Boolean) =
        if (tagsOnly) HashTags.join(result.text) else result.text

    /** Why there is nothing to hand over: no text at all, or text without any # tag. */
    private fun nothingFound(done: OcrUiState.Done) =
        if (done.result.text.isBlank()) "인식된 텍스트가 없습니다." + warnings(done) else "# 태그를 찾지 못했어요. 전체 글은 최근 기록에 있어요."

    /** What the user should know when no result screen is shown. */
    private fun warnings(done: OcrUiState.Done) = buildString {
        if (done.result.blurry) append(" · 사진이 흐릿해요")
        if (HandwritingChoice.isHardToRead(done.result)) append(" · 읽기 어려운 글씨라 틀릴 수 있어요")
        if (done.wantsHandwriting == ReadMode.HANDWRITING) append(" · 손글씨 인식 파일을 설정에서 받아 주세요")
    }

    private fun deliverQuick(done: OcrUiState.Done, tagsOnly: Boolean) {
        val s = settings.value
        val app = getApplication<Application>()
        val text = outputText(done.result, tagsOnly)
        if (text.isBlank()) {
            toast(nothingFound(done))
            return
        }
        when (s.output) {
            OutputMode.APP -> ShareHelper.shareOrCopy(app, text, s.targetPackage)
            else -> ShareHelper.copyToClipboard(
                app, text, (if (tagsOnly) "복사됨 · $text" else "복사됨 · ${text.length}자") + warnings(done),
            )
        }
    }

    private fun toast(msg: String) =
        android.widget.Toast.makeText(getApplication(), msg, android.widget.Toast.LENGTH_SHORT).show()

    /** Runs OCR on an image picked from the gallery (e.g. a screenshot). */
    fun processUri(uri: Uri) {
        onCaptureStarted()
        viewModelScope.launch {
            val bitmap = withContext(Dispatchers.IO) { runCatching { decode(uri) }.getOrNull() }
            if (bitmap == null) _state.value = OcrUiState.Error("이미지를 열 수 없어요.") else process(bitmap, fromCamera = false)
        }
    }

    private fun decode(uri: Uri): Bitmap {
        val resolver = getApplication<Application>().contentResolver
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val longest = max(info.size.width, info.size.height)
                if (longest > MAX_IMPORT_SIDE) {
                    val s = MAX_IMPORT_SIDE.toFloat() / longest
                    decoder.setTargetSize((info.size.width * s).toInt(), (info.size.height * s).toInt())
                }
            }
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            val longest = max(bounds.outWidth, bounds.outHeight)
            while (longest > 0 && longest / sample > MAX_IMPORT_SIDE) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) } ?: error("decode failed")
        }
    }

    fun updateHistoryText(id: Long?, text: String) {
        if (id == null) return
        viewModelScope.launch(historyIo) { history.updateText(id, text); refreshHistory() }
    }

    fun deleteHistory(id: Long) {
        viewModelScope.launch(historyIo) { history.delete(id); refreshHistory() }
    }

    fun togglePinHistory(id: Long) {
        viewModelScope.launch(historyIo) { history.togglePin(id); refreshHistory() }
    }

    private fun refreshHistory() {
        viewModelScope.launch(historyIo) { _historyItems.value = history.list() }
    }

    fun onError(message: String) {
        _state.value = OcrUiState.Error(message)
    }

    fun reset() {
        _state.value = OcrUiState.Idle
    }

    private companion object {
        const val TAG = "SnapText"
        const val MAX_PARALLEL_OCR = 2
        /** Shots waiting or being read in the background before the shutter says to wait. */
        const val MAX_PENDING = 3
        const val MAX_IMPORT_SIDE = 4096
        const val BOARD_SIDE = 2560
    }
}
