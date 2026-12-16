package com.snaptext.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.snaptext.HistoryItem
import com.snaptext.HistoryStore
import com.snaptext.OcrEngineType
import com.snaptext.OutputMode
import com.snaptext.ocr.MlKitOcr
import com.snaptext.ocr.OcrLanguage
import com.snaptext.Settings
import com.snaptext.SettingsRepository
import com.snaptext.ShareHelper
import com.snaptext.ocr.OcrEngine
import com.snaptext.ocr.OcrResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max

sealed interface OcrUiState {
    data object Idle : OcrUiState
    data object Processing : OcrUiState
    data class Done(val result: OcrResult, val photo: Bitmap, val captureMs: Long, val historyId: Long?) : OcrUiState
    data class Error(val message: String) : OcrUiState
}

class OcrViewModel(app: Application) : AndroidViewModel(app) {

    // Load the models right away so the first shot doesn't pay for it.
    private val engine: Deferred<OcrEngine> = viewModelScope.async(Dispatchers.Default) {
        val t = System.currentTimeMillis()
        OcrEngine.create(app).also {
            modelLoadMs = System.currentTimeMillis() - t
            Log.i(TAG, "OCR engine ready in ${modelLoadMs}ms")
        }
    }
    var modelLoadMs: Long = -1
        private set

    private val settingsRepo = SettingsRepository.get(app)
    val settings: StateFlow<Settings> = settingsRepo.settings
    fun updateSettings(change: (Settings) -> Settings) {
        val before = settings.value.language
        settingsRepo.update(change)
        val lang = settings.value.language
        if (lang != before) viewModelScope.launch(Dispatchers.Default) { runCatching { engine.await().preload(lang) } }
    }

    private val history = HistoryStore(app)
    private val _historyItems = MutableStateFlow<List<HistoryItem>>(emptyList())
    val historyItems: StateFlow<List<HistoryItem>> = _historyItems

    private val _state = MutableStateFlow<OcrUiState>(OcrUiState.Idle)
    val state: StateFlow<OcrUiState> = _state

    init {
        refreshHistory()
        val lang = settings.value.language
        viewModelScope.launch(Dispatchers.Default) { runCatching { engine.await().preload(lang) } }
    }

    /** Shots still being read in the background ("바로 복사" / "앱으로 보내기" modes). */
    private val _pending = MutableStateFlow(0)
    val pending: StateFlow<Int> = _pending

    private var foreground: Job? = null

    /** In the quick modes OCR runs in the background, so the camera stays free for the next shot. */
    private val runsInBackground get() = settings.value.output != OutputMode.RESULT

    fun onCaptureStarted() {
        if (!runsInBackground) _state.value = OcrUiState.Processing
    }

    fun process(bitmap: Bitmap, captureMs: Long) {
        if (runsInBackground) {
            _pending.update { it + 1 }
            viewModelScope.launch {
                try {
                    val done = recognize(bitmap, captureMs)
                    runCatching { deliverQuick(done) }.onFailure {
                        Log.e(TAG, "deliver failed", it)
                        toast("복사/보내기 실패: ${it.javaClass.simpleName} ${it.message.orEmpty()}")
                    }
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
        _state.value = OcrUiState.Processing
        foreground?.cancel()
        foreground = viewModelScope.launch {
            _state.value = try {
                recognize(bitmap, captureMs)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Log.e(TAG, "OCR failed", e)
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

    private suspend fun recognize(bitmap: Bitmap, captureMs: Long): OcrUiState.Done {
        val s = settings.value
        // ML Kit's Korean model also reads Latin text; the "영문+숫자 전용" mode keeps using the
        // dedicated English RapidOCR model, which is stricter for codes and numbers.
        val useMlKit = s.engine == OcrEngineType.MLKIT && s.language == OcrLanguage.KOREAN
        val result = if (useMlKit) {
            MlKitOcr.recognize(bitmap)
        } else {
            withContext(Dispatchers.Default) { engine.await().recognize(bitmap, s.language) }
        }
        Log.i(TAG, "OCR ${result.timings} boxes=${result.boxCount} size=${result.imageWidth}x${result.imageHeight}\n${result.text}")
        val id = if (result.text.isNotBlank()) {
            withContext(Dispatchers.IO) { runCatching { history.save(bitmap, result.text) }.getOrNull() }
        } else null
        refreshHistory()
        return OcrUiState.Done(result, bitmap, captureMs, id)
    }

    private fun deliverQuick(done: OcrUiState.Done) {
        val s = settings.value
        val app = getApplication<Application>()
        val text = done.result.text
        if (text.isBlank()) {
            toast("인식된 텍스트가 없습니다.")
            return
        }
        when (s.output) {
            OutputMode.APP -> ShareHelper.shareOrCopy(app, text, s.targetPackage)
            else -> ShareHelper.copyToClipboard(app, text, "복사됨 · ${text.length}자")
        }
    }

    private fun toast(msg: String) =
        android.widget.Toast.makeText(getApplication(), msg, android.widget.Toast.LENGTH_SHORT).show()

    /** Runs OCR on an image picked from the gallery (e.g. a screenshot). */
    fun processUri(uri: Uri) {
        onCaptureStarted()
        viewModelScope.launch {
            val bitmap = withContext(Dispatchers.IO) { runCatching { decode(uri) }.getOrNull() }
            if (bitmap == null) _state.value = OcrUiState.Error("이미지를 열 수 없어요.") else process(bitmap, 0)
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
            resolver.openInputStream(uri).use { BitmapFactory.decodeStream(it) } ?: error("decode failed")
        }
    }

    fun updateHistoryText(id: Long?, text: String) {
        if (id == null) return
        viewModelScope.launch(Dispatchers.IO) { history.updateText(id, text); refreshHistory() }
    }

    fun deleteHistory(id: Long) {
        viewModelScope.launch(Dispatchers.IO) { history.delete(id); refreshHistory() }
    }

    private fun refreshHistory() {
        viewModelScope.launch(Dispatchers.IO) { _historyItems.value = history.list() }
    }

    fun onError(message: String) {
        _state.value = OcrUiState.Error(message)
    }

    fun reset() {
        _state.value = OcrUiState.Idle
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    override fun onCleared() {
        if (engine.isCompleted && !engine.isCancelled) runCatching { engine.getCompleted().close() }
    }

    private companion object {
        const val TAG = "SnapText"
        const val MAX_IMPORT_SIDE = 3000
    }
}
