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
import com.snaptext.Backup
import com.snaptext.CollectionStore
import com.snaptext.HandwritingModel
import com.snaptext.HashTags
import com.snaptext.HistoryItem
import com.snaptext.HistoryStore
import com.snaptext.OutputMode
import com.snaptext.PcCode
import com.snaptext.PcMethod
import com.snaptext.PcSend
import com.snaptext.PcServer
import com.snaptext.PdfPages
import com.snaptext.PdfScanText
import com.snaptext.PdfSourcePage
import com.snaptext.SampleDocument
import com.snaptext.TempFileRules
import com.snaptext.ocr.BatchPageOrder
import com.snaptext.ocr.BoardMemo
import com.snaptext.ocr.ExactText
import com.snaptext.ocr.HandwritingChoice
import com.snaptext.ocr.HandwritingOcr
import com.snaptext.ocr.ImageQuality
import com.snaptext.ocr.InkMap
import com.snaptext.ocr.MlKitOcr
import com.snaptext.Settings
import com.snaptext.SettingsRepository
import com.snaptext.ShareHelper
import com.snaptext.WordFixes
import com.snaptext.ShotClock
import com.snaptext.ShotStage
import com.snaptext.SpeedLog
import com.snaptext.ocr.OcrLanguage
import com.snaptext.ocr.OcrPiece
import com.snaptext.ocr.OcrResult
import com.snaptext.ocr.ReadMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.withContext
import kotlin.math.max

sealed interface OcrUiState {
    data object Idle : OcrUiState
    /**
     * Reading text. [photo] is the frozen shot shown under the scan effect ([fill]: crop like the camera preview).
     * [handwriting]: the first reading was poor and the photo is being read again as handwriting.
     * [page] of [pages]: how far a PDF has been read.
     */
    data class Processing(
        val photo: Bitmap? = null,
        val fill: Boolean = true,
        val handwriting: Boolean = false,
        val page: Int = 0,
        val pages: Int = 0,
    ) : OcrUiState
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
        /** Taken with "기록 안 남기기" on: never put into history, and hidden before it is shared. */
        val private: Boolean = false,
        /** Times this photo from the shutter on; null when it was not just taken. */
        val clock: ShotClock? = null,
    ) : OcrUiState
    /** Several pages together: photos, or a PDF that has [pdfPages] pages (not all of them may be read). */
    data class BatchDone(
        val pages: List<PdfSourcePage>,
        val combinedText: String,
        val pdfPages: Int? = null,
        /** The one record that holds all pages. */
        val historyId: Long? = null,
        /** [combinedText] holds only the tags, the record the whole text. */
        val tagsOnly: Boolean = false,
        /** At least one page was taken with "기록 안 남기기" on. */
        val private: Boolean = false,
    ) : OcrUiState {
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

private const val CHECK_SPACE = "폰의 저장 공간을 확인해 주세요."

/** Photos that can be picked or shared at once. */
const val MAX_PHOTOS = 20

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
        // Left over when the app was closed right after deleting.
        viewModelScope.launch(historyIo) { history.emptyTrash() }
        deletePrivate()
        refreshHistory()
        // After the camera has started, so opening the app is not held up.
        viewModelScope.launch {
            delay(WARM_UP_AFTER_MS)
            MlKitOcr.warmUp()
        }
        PcCode.load(app)
        // The server stops itself after a while without use; the setting follows so the screen agrees.
        PcServer.onIdleStop = {
            updateSettings { it.copy(pcServer = false) }
            dismissPcGuide()
        }
        // Keep the PC page server in step with the setting.
        viewModelScope.launch {
            settings.collect {
                if (it.pcServer) {
                    if (!PcServer.start()) {
                        updateSettings { cur -> cur.copy(pcServer = false) }
                        toast("컴퓨터 연결 서버를 시작하지 못했어요.")
                    }
                } else {
                    PcServer.stop()
                }
            }
        }
    }

    /** How to open the PC page (address + code), shown until the user closes it. */
    private val _pcGuide = MutableStateFlow(false)
    val pcGuide: StateFlow<Boolean> = _pcGuide
    fun showPcGuide() {
        _pcSent.value = null
        _pcGuide.value = true
    }
    fun dismissPcGuide() { _pcGuide.value = false }

    /** Text just went to PCs that already have the page open. A new [id] for each send restarts the notice. */
    data class PcSent(val id: Long, val pcs: Int)
    private val _pcSent = MutableStateFlow<PcSent?>(null)
    val pcSent: StateFlow<PcSent?> = _pcSent
    fun dismissPcSent() { _pcSent.value = null }

    /** The result screen's "컴퓨터로 보내기": sends by the method picked in settings. */
    fun sendToPc(text: String) {
        if (text.isBlank()) return
        val app = getApplication<Application>()
        val s = settings.value
        when (s.pcMethod) {
            PcMethod.BROWSER -> {
                if (!PcServer.start()) {
                    updateSettings { it.copy(pcServer = false) }
                    toast("컴퓨터 연결 서버를 시작하지 못했어요.")
                    return
                }
                if (!s.pcServer) updateSettings { it.copy(pcServer = true) }
                PcServer.send(text)
                val pcs = PcServer.connectedPcs
                if (pcs > 0) _pcSent.value = PcSent((_pcSent.value?.id ?: 0L) + 1, pcs)
                else showPcGuide()
            }
            PcMethod.EMAIL -> {
                if (s.myEmail.isBlank()) toast("설정에서 내 메일 주소를 넣어 두면 받는 사람이 자동으로 채워져요.")
                PcSend.email(app, text, s.myEmail)
            }
            PcMethod.FILE -> runCatching { PcSend.textFile(app, text) }
                .onFailure { toast("파일을 만들지 못했어요: ${it.message ?: it.javaClass.simpleName}") }
        }
    }

    /** Shots still being read in the background ("바로 복사", "바로 보내기" or "여러 장"). */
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
    private val runsInBackground get() = _batchMode.value || settings.value.outputNow != OutputMode.RESULT

    fun toggleBatchMode() {
        _batchMode.update { !it }
    }

    fun finishBatch() {
        val pages = _batchPages.value
        if (pages.isEmpty()) return
        // What was taken out stays out; its files go with the other private ones.
        forgetRemoved?.cancel()
        _removedPages.value?.let { deletePhotos(it.before - pages.toSet()) }
        _removedPages.value = null
        _batchPages.value = emptyList()
        _batchMode.value = false
        _state.value = OcrUiState.Processing()
        foreground?.cancel()
        foreground = viewModelScope.launch { _state.value = joined(pages) }
    }

    /** Puts [pages] into one result and, in history, into one record. */
    private suspend fun joined(pages: List<PdfSourcePage>): OcrUiState.BatchDone {
        val combined = pages.joinToString("\n\n") { it.text }
        // Not to be stopped halfway: the pages' own records go away in the same step.
        // A private page has no record, and its text must not get into the record of the others.
        val private = pages.any { it.historyId == null }
        val record = if (pages.size < 2 || private) null else withContext(NonCancellable + historyIo) {
            runCatching { history.merge(pages.map { it.historyId }, pages.map { it.text }, combined) }
                .onFailure { Log.e(TAG, "Joining the pages failed", it) }.getOrNull()
        }
        refreshHistory()
        val tagsOnly = settings.value.tagsOnly
        return OcrUiState.BatchDone(
            if (record == null) pages else pages.mapIndexed { i, p -> p.copy(photoFile = record.second[i], historyId = record.first) },
            // Tags from all pages go on one line, each once.
            if (tagsOnly) HashTags.join(combined) else combined,
            historyId = if (record != null) record.first else pages.singleOrNull()?.historyId,
            tagsOnly = tagsOnly,
            private = private,
        )
    }

    /** Pages just taken out, and how it was before; null once they can't be put back any more. */
    class RemovedPages(val before: List<PdfSourcePage>, val batchMode: Boolean, val count: Int)
    private val _removedPages = MutableStateFlow<RemovedPages?>(null)
    val removedPages: StateFlow<RemovedPages?> = _removedPages
    private var forgetRemoved: Job? = null

    /** Takes a page out of the collected ones; its own record stays in history. */
    fun removeBatchPage(page: PdfSourcePage) = removePages(listOf(page), stayInBatch = true)

    /** Lets go of all collected pages. Their records stay in history. */
    fun clearBatch() = removePages(_batchPages.value, stayInBatch = false)

    private fun removePages(pages: List<PdfSourcePage>, stayInBatch: Boolean) {
        if (pages.isEmpty()) return
        forgetRemoved?.cancel()
        // Those of the time before can't be put back any more.
        _removedPages.value?.let { deletePhotos(it.before - _batchPages.value.toSet()) }
        _removedPages.value = RemovedPages(_batchPages.value, _batchMode.value, pages.size)
        _batchPages.update { it - pages.toSet() }
        if (!stayInBatch) _batchMode.value = false
        forgetRemoved = viewModelScope.launch {
            delay(UNDO_MS)
            val removed = _removedPages.value ?: return@launch
            _removedPages.value = null
            deletePhotos(removed.before - _batchPages.value.toSet())
            forgetPrivate()
        }
    }

    fun undoRemovePages() {
        val removed = _removedPages.value ?: return
        forgetRemoved?.cancel()
        _removedPages.value = null
        // Pages added meanwhile come after them.
        _batchPages.update { now -> removed.before + (now - removed.before.toSet()) }
        _batchMode.value = removed.batchMode
    }

    /** The copies of private pages; the other photos belong to history. */
    private fun deletePhotos(pages: List<PdfSourcePage>) {
        TempFileRules.deleteFiles(pages.filter { it.historyId == null }.map { it.photoFile })
    }

    /** Non-null when the next captured or picked photo replaces only this batch page index. */
    private val _replacingBatchIndex = MutableStateFlow<Int?>(null)
    val replacingBatchIndex: StateFlow<Int?> = _replacingBatchIndex

    fun startReplaceBatchPage(index: Int) {
        if (index !in _batchPages.value.indices) return
        _replacingBatchIndex.value = index
        _batchMode.value = true
    }

    fun cancelReplaceBatchPage() {
        _replacingBatchIndex.value = null
    }

    fun moveBatchPage(page: PdfSourcePage, by: Int) = _batchPages.update { list ->
        val from = list.indexOf(page)
        BatchPageOrder.move(list, from, by)
    }

    /** Reorders pages directly inside the batch result thumbnail strip and refreshes combined text. */
    fun moveBatchResultPage(page: PdfSourcePage, by: Int) {
        val current = _state.value as? OcrUiState.BatchDone ?: return
        val from = current.pages.indexOf(page)
        val reordered = BatchPageOrder.move(current.pages, from, by)
        if (reordered === current.pages) return
        val combined = reordered.joinToString("\n\n") { it.text }
        _state.value = current.copy(
            pages = reordered,
            combinedText = if (current.tagsOnly) HashTags.join(combined) else combined,
        )
    }

    /** Returns from batch result to camera batch mode with the current pages intact so more can be added. */
    fun reopenBatchForAddMore(s: OcrUiState.BatchDone) {
        _batchPages.value = s.pages
        _batchMode.value = true
        _replacingBatchIndex.value = null
        _state.value = OcrUiState.Idle
    }

    fun onCaptureStarted() {
        if (!runsInBackground) _state.value = OcrUiState.Processing()
    }

    fun process(bitmap: Bitmap, fromCamera: Boolean = true, auto: Boolean = false, clock: ShotClock? = null) {
        // Background modes don't block the shutter, so cap the queue: full-size photos can run the phone out of memory.
        if (runsInBackground && _pending.value >= MAX_PENDING) {
            if (!bitmap.isRecycled) bitmap.recycle()
            toast("앞의 사진을 읽는 중이에요. 잠시 뒤에 찍어 주세요.")
            return
        }
        // As set when the photo was taken, even if it is changed while the photo is being read.
        val tagsOnly = settings.value.tagsOnly
        if (_batchMode.value) {
            val replaceIndex = _replacingBatchIndex.value
            _replacingBatchIndex.value = null
            _pending.update { it + 1 }
            viewModelScope.launch {
                try {
                    val done = recognize(bitmap, tagsOnly, waitForSave = true, trim = false, auto = auto)
                    val text = outputText(done.result, tagsOnly)
                    if (text.isBlank()) {
                        toast(nothingFound(done))
                    } else {
                        val photoFile = pagePhoto(done)
                        val page = PdfSourcePage(text = text, photoFile = photoFile, scan = PdfScanText.of(done.result), historyId = done.historyId)
                        if (replaceIndex != null && replaceIndex in _batchPages.value.indices) {
                            val previous = _batchPages.value[replaceIndex]
                            _batchPages.update { list -> BatchPageOrder.replaceAt(list, replaceIndex, page) }
                            if (previous.historyId == null) TempFileRules.deleteFiles(listOf(previous.photoFile))
                            toast("${replaceIndex + 1}번째 장을 바꿨어요" + warnings(done))
                        } else {
                            var count = 0
                            _batchPages.update { list -> (list + page).also { count = it.size } }
                            toast("${count}번째 페이지 추가됨" + warnings(done))
                        }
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
        if (settings.value.outputNow == OutputMode.PHOTO_SHARE) {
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
                    val done = recognize(bitmap, tagsOnly, auto = auto, clock = clock)
                    runCatching { deliverQuick(done, tagsOnly) }.onSuccess {
                        // Nothing is shown first: handing the text over is the end.
                        shotShown(clock)
                        shotUsed(clock)
                    }.onFailure {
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
                recognize(bitmap, tagsOnly, auto = auto, clock = clock)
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
            historyId = if (current.private) null else remember(current.historyId, current.photo, reading.result),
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
            val id = if (current.private || reading.result.text.isBlank()) current.historyId else current.historyId ?: history.newId()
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

    /** The better of [print] and a handwriting reading, with the words of "내 단어장" corrected. */
    private suspend fun withHandwriting(photo: Bitmap, print: OcrResult, lang: OcrLanguage, mode: ReadMode): Reading {
        val reading = bestReading(photo, print, lang, mode)
        val fixes = CollectionStore.get(getApplication()).wordFixes()
        return Reading(WordFixes.apply(reading.result, fixes), reading.wantsHandwriting, reading.failed)
    }

    private suspend fun bestReading(photo: Bitmap, print: OcrResult, lang: OcrLanguage, mode: ReadMode): Reading {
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
        forgetPrivate()
    }

    /**
     * Runs OCR and saves the shot to history, except a private one. The result is returned as soon as the text is read;
     * the photo is written in the background unless [waitForSave] (batch pages need the file for the PDF).
     */
    private suspend fun recognize(
        bitmap: Bitmap,
        tagsOnly: Boolean,
        waitForSave: Boolean = false,
        trim: Boolean = true,
        auto: Boolean = false,
        straighten: Boolean = settings.value.straightenPage,
        exactText: String = "",
        clock: ShotClock? = null,
    ): OcrUiState.Done {
        val s = settings.value
        var page: Bitmap? = null
        val print = ocrSlots.withPermit {
            clock?.lap(ShotStage.WAIT)
            page = if (straighten) straightened(bitmap, s.language) else null
            clock?.lap(ShotStage.PAGE)
            MlKitOcr.recognize(page ?: bitmap, s.language, s.mergeParagraphs, findTags = tagsOnly, clock = clock)
        }
        val photo = page ?: bitmap
        val original = bitmap.takeIf { page != null }
        // Auto capture: a shaken shot is quietly thrown away and taken again (once).
        if (auto && print.blurry && autoRetried.compareAndSet(false, true)) throw RetakeSignal()
        autoRetried.set(false)
        val reading = withHandwriting(photo, print, s.language, s.readMode)
        clock?.lap(ShotStage.HANDWRITING)
        val result = ExactText.correct(reading.result, exactText, s.mergeParagraphs)
        // Only numbers in the log: the text itself can hold account or ID numbers.
        Log.i(TAG, "OCR ${result.elapsedMs}ms boxes=${result.boxCount} size=${result.imageWidth}x${result.imageHeight} chars=${result.text.length}")
        val done = OcrUiState.Done(
            result, photo, null, s.language, tagsOnly = tagsOnly, original = original, wantsHandwriting = reading.wantsHandwriting,
            private = s.privateMode, clock = clock,
        )
        if (result.text.isBlank() || done.private) return done
        val id = history.newId()
        val save = saveToHistory(id, photo, result.text, result.handwriting, trim = trim)
        if (waitForSave) save.join()
        return done.copy(historyId = id)
    }

    private val speed = SpeedLog.get(app)
    fun shotShown(clock: ShotClock?) { if (clock != null) speed.shown(clock) }
    fun shotUsed(clock: ShotClock?) { if (clock != null) speed.used(clock) }

    /** The page in [bitmap], flattened; null (read the photo as it is) when there is none or it can't be done. */
    private suspend fun straightened(bitmap: Bitmap, lang: OcrLanguage): Bitmap? = try {
        MlKitOcr.straightenPage(bitmap, lang)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        Log.e(TAG, "Straightening failed", e)
        null
    }

    /** The photo of a collected page: the one in history, or for a private page a copy that lasts until the result is closed. */
    private suspend fun pagePhoto(done: OcrUiState.Done): File? {
        done.historyId?.let { return HistoryStore.photoFile(getApplication(), it) }
        if (!done.private) return null
        return withContext(Dispatchers.IO) {
            runCatching {
                val scaled = HistoryStore.scaledForStorage(done.photo)
                try {
                    File.createTempFile("page", ".jpg", privateDir.apply { mkdirs() })
                        .also { file -> file.outputStream().use { scaled.compress(Bitmap.CompressFormat.JPEG, 85, it) } }
                } finally {
                    if (scaled !== done.photo) scaled.recycle()
                }
            }.onFailure { Log.e(TAG, "Keeping a private page failed", it) }.getOrNull()
        }
    }

    private val privateDir get() = File(getApplication<Application>().cacheDir, "private_pages")

    /** Deletes the copies of private pages, unless some are still being collected. */
    private fun forgetPrivate() {
        if (_batchPages.value.isEmpty() && _removedPages.value == null && _pending.value == 0) deletePrivate()
    }

    private fun deletePrivate() {
        // Listed right now, so nothing written from here on is lost.
        val old = privateDir.listFiles().orEmpty()
        if (old.isNotEmpty()) viewModelScope.launch(Dispatchers.IO) { old.forEach { it.deleteRecursively() } }
    }

    /** Writes a shot to history in the background; [awaitHistorySave] waits for it. */
    private fun saveToHistory(id: Long, photo: Bitmap, result: OcrResult): Job =
        saveToHistory(id, photo, result.text, result.handwriting)

    private fun saveToHistory(id: Long, photo: Bitmap, text: String, handwriting: Boolean, pages: Int = 1, trim: Boolean = true): Job {
        val save = viewModelScope.launch(historyIo, start = CoroutineStart.LAZY) {
            runCatching { history.save(id, photo, text, handwriting, pages, trim) }.onFailure { Log.e(TAG, "History save failed", it) }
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
        if (done.result.text.isBlank()) "인식된 텍스트가 없습니다." + warnings(done) else noTags(done.private)

    private fun noTags(private: Boolean) =
        if (private) "# 태그를 찾지 못했어요." else "# 태그를 찾지 못했어요. 전체 글은 최근 기록에 있어요."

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

    /** Reads an image from the gallery (e.g. a screenshot), or an image or a PDF from another app or a file. */
    fun processUri(uri: Uri) {
        onCaptureStarted()
        viewModelScope.launch {
            if (withContext(Dispatchers.IO) { PdfPages.isPdf(getApplication(), uri) }) {
                processPdf(uri)
                return@launch
            }
            val bitmap = withContext(Dispatchers.IO) { runCatching { decode(uri) }.getOrNull() }
            if (bitmap == null) _state.value = OcrUiState.Error("이미지를 열 수 없어요.") else process(bitmap, fromCamera = false)
        }
    }

    /**
     * Reads several photos one after the other. While 여러 장 is on they join the pages collected so far; otherwise
     * they end on one result screen, whatever is chosen for single photos.
     */
    fun processUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        if (uris.size == 1) return processUri(uris[0])
        if (uris.size > MAX_PHOTOS) toast("한 번에 ${MAX_PHOTOS}장까지 읽어요. 앞의 ${MAX_PHOTOS}장만 읽을게요.")
        val chosen = uris.take(MAX_PHOTOS)
        _state.value = OcrUiState.Processing()
        foreground?.cancel()
        foreground = viewModelScope.launch {
            val tagsOnly = settings.value.tagsOnly
            val pages = mutableListOf<PdfSourcePage>()
            var broken = 0
            var empty = 0
            chosen.forEachIndexed { i, uri ->
                try {
                    val bitmap = withContext(Dispatchers.IO) { decode(uri) }
                    // The screen shows a smaller copy, so the large one can be freed as soon as it is read.
                    val shown = withContext(Dispatchers.Default) { HistoryStore.scaledForStorage(bitmap) }
                    _state.value = OcrUiState.Processing(shown, fill = false, page = i + 1, pages = chosen.size)
                    val done = recognize(bitmap, tagsOnly, waitForSave = true, trim = false)
                    if (done.result.text.isBlank()) {
                        empty++
                    } else {
                        val file = pagePhoto(done)
                        pages += PdfSourcePage(done.result.text, file, PdfScanText.of(done.result), done.historyId)
                    }
                    setOf(bitmap, done.photo).forEach { if (it !== shown) it.recycle() }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    Log.e(TAG, "Photo ${i + 1} failed", e)
                    broken++
                }
            }
            val left = listOfNotNull(
                "${empty}장에서는 글자를 찾지 못했어요.".takeIf { empty > 0 },
                "${broken}장은 읽지 못했어요.".takeIf { broken > 0 },
            ).joinToString(" ")
            _state.value = when {
                pages.isEmpty() -> OcrUiState.Error(if (broken == chosen.size) "이미지를 열 수 없어요." else "사진에서 글자를 찾지 못했어요.")
                _batchMode.value -> {
                    _batchPages.update { it + pages }
                    toast("${pages.size}장을 모았어요. $left".trim())
                    OcrUiState.Idle
                }
                else -> {
                    if (left.isNotEmpty()) toast(left)
                    joined(pages)
                }
            }
        }
    }

    /** A PDF always ends on a result screen, whatever is chosen for photos: it can take a while and hold many pages. */
    private fun processPdf(uri: Uri) {
        _state.value = OcrUiState.Processing()
        foreground?.cancel()
        foreground = viewModelScope.launch {
            _state.value = try {
                readPdf(uri)
            } catch (e: CancellationException) {
                throw e
            } catch (e: SecurityException) {
                OcrUiState.Error("비밀번호가 걸렸거나 열 수 없게 막힌 PDF예요.")
            } catch (e: Throwable) {
                Log.e(TAG, "PDF failed", e)
                OcrUiState.Error("PDF를 열 수 없어요.")
            }
        }
    }

    private suspend fun readPdf(uri: Uri): OcrUiState {
        val app = getApplication<Application>()
        val s = settings.value
        val pdf = withContext(Dispatchers.IO) { PdfPages.open(app, uri) }
        try {
            if (pdf.count == 1) {
                val bitmap = withContext(Dispatchers.IO) { pdf.render(0) }
                _state.value = OcrUiState.Processing(bitmap, fill = false)
                // The page is flat already.
                return recognize(bitmap, s.tagsOnly, straighten = false, exactText = withContext(Dispatchers.IO) { pdf.text(0) })
            }
            val count = minOf(pdf.count, PdfPages.MAX_PAGES)
            val dir = if (s.privateMode) File(privateDir, "pdf${System.currentTimeMillis()}") else withContext(Dispatchers.IO) { newPdfPageDir() }
            withContext(Dispatchers.IO) { dir.mkdirs() }
            val pages = mutableListOf<PdfSourcePage>()
            var handwriting = false
            var modelMissing = false
            repeat(count) { i ->
                val bitmap = withContext(Dispatchers.IO) { pdf.render(i) }
                // The screen shows a smaller copy, so the large one can be freed as soon as it is read.
                val shown = withContext(Dispatchers.Default) { HistoryStore.scaledForStorage(bitmap) }
                _state.value = OcrUiState.Processing(shown, fill = false, page = i + 1, pages = count)
                val reading = ocrSlots.withPermit { read(bitmap, s.language, s.readMode, s.tagsOnly) }
                if (shown !== bitmap) bitmap.recycle()
                val exact = withContext(Dispatchers.IO) { pdf.text(i) }
                val result = withContext(Dispatchers.Default) { ExactText.correct(reading.result, exact, s.mergeParagraphs) }
                if (result.handwriting) handwriting = true
                if (reading.wantsHandwriting == ReadMode.HANDWRITING) modelMissing = true
                val file = File(dir, "$i.jpg")
                withContext(Dispatchers.IO) { file.outputStream().use { shown.compress(Bitmap.CompressFormat.JPEG, 85, it) } }
                pages += PdfSourcePage(result.text, file, PdfScanText.of(result))
            }
            val combined = pages.map { it.text }.filter { it.isNotBlank() }.joinToString("\n\n")
            if (combined.isBlank()) return OcrUiState.Error("PDF에서 글자를 찾지 못했어요.")
            val id = if (s.privateMode) null else history.newId()
            // One record for the whole PDF, so a long one doesn't push the photos out of the history.
            if (id != null) withContext(Dispatchers.IO) { pages.first().photoFile?.let { HistoryStore.thumbnail(it, HistoryStore.MAX_PHOTO_SIDE) } }
                ?.let { saveToHistory(id, it, combined, handwriting, pages = count) }
            val text = if (s.tagsOnly) HashTags.join(combined) else combined
            if (text.isBlank()) toast(noTags(s.privateMode))
            if (modelMissing) toast("손글씨로 읽으려면 설정에서 손글씨 인식 파일을 받아 주세요.")
            return OcrUiState.BatchDone(pages, text, pdfPages = pdf.count, historyId = id, tagsOnly = s.tagsOnly, private = s.privateMode)
        } finally {
            withContext(NonCancellable + Dispatchers.IO) { pdf.close() }
        }
    }

    /** Pictures of the pages of the PDF on screen, for saving the result as a PDF. Only the latest set is kept. */
    private fun newPdfPageDir(): File {
        val root = File(getApplication<Application>().cacheDir, "pdf_pages")
        root.deleteRecursively()
        return File(root, System.currentTimeMillis().toString()).apply { mkdirs() }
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

    /** Replaces the record in history with the redacted image and masked text, removing the original. */
    fun replaceHistoryWithRedacted(id: Long?, redactedPhoto: Bitmap, maskedText: String) {
        if (id == null) return
        viewModelScope.launch(historyIo) {
            runCatching { history.replaceWithRedacted(id, redactedPhoto, maskedText) }
                .onFailure { Log.e(TAG, "Replacing history with redacted photo failed", it) }
            refreshHistory()
        }
    }

    /** Opens the personal-info-free example document so users can test reading, editing, redacting, and PDF export. */
    fun openSampleDocument() {
        foreground?.cancel()
        foreground = null
        val (bitmap, result) = SampleDocument.createBitmapAndResult()
        _state.value = OcrUiState.Done(
            result = result,
            photo = bitmap,
            historyId = null,
            language = settings.value.language,
            private = true,
        )
    }

    /** How many records were just deleted and can still be brought back; 0 for none. */
    private val _deleted = MutableStateFlow(0)
    val deleted: StateFlow<Int> = _deleted
    private var forgetDeleted: Job? = null

    fun deleteHistory(ids: Set<Long>) {
        if (ids.isEmpty()) return
        forgetDeleted?.cancel()
        forgetDeleted = viewModelScope.launch {
            withContext(historyIo) { history.delete(ids) }
            refreshHistory()
            _deleted.value = ids.size
            delay(UNDO_MS)
            _deleted.value = 0
            withContext(historyIo) { history.emptyTrash() }
        }
    }

    fun undoDelete() {
        if (_deleted.value == 0) return
        forgetDeleted?.cancel()
        _deleted.value = 0
        viewModelScope.launch(historyIo) { history.undoDelete(); refreshHistory() }
    }

    fun labelHistory(ids: Set<Long>, label: String, on: Boolean) {
        viewModelScope.launch(historyIo) { history.setLabel(ids, label, on); refreshHistory() }
    }

    /** The pages of a record, for saving it as a file. */
    suspend fun historyPages(item: HistoryItem): List<PdfSourcePage> = withContext(historyIo) {
        val texts = history.pageTexts(item.id)
        if (item.photos.isEmpty() || texts.size != item.photos.size) listOf(PdfSourcePage(item.text, item.photo.takeIf { item.pages == 1 }))
        else item.photos.zip(texts) { photo, text -> PdfSourcePage(text, photo) }
    }

    /** Where the lines are on a saved photo: only the text is kept with it, so it is read again. */
    suspend fun readPieces(photo: Bitmap, handwriting: Boolean): List<OcrPiece> =
        read(photo, settings.value.language, if (handwriting) ReadMode.HANDWRITING else ReadMode.PRINT, tagsOnly = false).result.pieces

    fun togglePinHistory(id: Long) {
        viewModelScope.launch(historyIo) { history.togglePin(id); refreshHistory() }
    }

    /** Keeps the newest [limit] records from now on (0: all of them). */
    fun setHistoryLimit(limit: Int) {
        updateSettings { it.copy(historyLimit = limit, historyLimitChosen = true) }
        viewModelScope.launch(historyIo) { history.trim(); refreshHistory() }
    }

    /** What the backup is doing, or null. It goes on when the settings are closed. */
    private val _backupWork = MutableStateFlow<String?>(null)
    val backupWork: StateFlow<String?> = _backupWork

    private fun backupWork(what: String, failed: String, block: suspend () -> String) {
        if (_backupWork.value != null) return
        _backupWork.value = what
        viewModelScope.launch {
            val message = try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Backup.NotABackup) {
                "스냅텍스트 백업 파일이 아니거나 망가진 파일이에요."
            } catch (e: Throwable) {
                Log.e(TAG, "Backup failed", e)
                failed
            } finally {
                _backupWork.value = null
            }
            android.widget.Toast.makeText(getApplication(), message, android.widget.Toast.LENGTH_LONG).show()
        }
    }

    fun saveBackup(to: Uri) = backupWork("백업 파일을 만드는 중…", "백업하지 못했어요. $CHECK_SPACE") {
        if (Backup.save(getApplication(), to)) "백업 파일을 저장했어요." else "백업하지 못했어요. $CHECK_SPACE"
    }

    fun restoreBackup(from: Uri) = backupWork("백업을 불러오는 중…", "다 불러오지 못했어요. $CHECK_SPACE") {
        val back = try {
            Backup.restore(getApplication(), from)
        } finally {
            refreshHistory()
        }
        if (back.records + back.collected == 0) "새로 불러올 것이 없어요. 이미 모두 있어요."
        else "불러왔어요 · 기록 ${back.records}개, 모아 둔 것 ${back.collected}개"
    }

    private fun refreshHistory() {
        viewModelScope.launch(historyIo) { _historyItems.value = history.list() }
    }

    fun onError(message: String) {
        _state.value = OcrUiState.Error(message)
    }

    fun reset() {
        _state.value = OcrUiState.Idle
        forgetPrivate()
    }

    private companion object {
        const val TAG = "SnapText"
        const val MAX_PARALLEL_OCR = 2
        /** Shots waiting or being read in the background before the shutter says to wait. */
        const val MAX_PENDING = 3
        const val MAX_IMPORT_SIDE = 4096
        const val BOARD_SIDE = 2560
        const val WARM_UP_AFTER_MS = 700L
    }
}
