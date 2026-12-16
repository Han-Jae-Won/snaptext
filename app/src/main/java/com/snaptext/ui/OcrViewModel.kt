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
import com.snaptext.OutputMode
import com.snaptext.Settings
import com.snaptext.SettingsRepository
import com.snaptext.ShareHelper
import com.snaptext.ocr.OcrEngine
import com.snaptext.ocr.OcrResult
import kotlinx.coroutines.Deferred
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

    fun onCaptureStarted() {
        _state.value = OcrUiState.Processing
    }

    fun process(bitmap: Bitmap, captureMs: Long) {
        _state.value = OcrUiState.Processing
        viewModelScope.launch {
            _state.value = try {
                val lang = settings.value.language
                val result = withContext(Dispatchers.Default) { engine.await().recognize(bitmap, lang) }
                Log.i(TAG, "OCR ${result.timings} boxes=${result.boxCount} size=${result.imageWidth}x${result.imageHeight}\n${result.text}")
                val id = if (result.text.isNotBlank()) {
                    withContext(Dispatchers.IO) { runCatching { history.save(bitmap, result.text) }.getOrNull() }
                } else null
                refreshHistory()
                deliver(OcrUiState.Done(result, bitmap, captureMs, id))
            } catch (e: Throwable) {
                Log.e(TAG, "OCR failed", e)
                OcrUiState.Error(e.message ?: e.toString())
            }
        }
    }

    /** Applies the chosen output mode. Returns the state to show next. */
    private fun deliver(done: OcrUiState.Done): OcrUiState {
        val s = settings.value
        if (s.output == OutputMode.RESULT) return done
        val app = getApplication<Application>()
        val text = done.result.text
        if (text.isBlank()) {
            android.widget.Toast.makeText(app, "인식된 텍스트가 없습니다.", android.widget.Toast.LENGTH_SHORT).show()
            return OcrUiState.Idle
        }
        when (s.output) {
            OutputMode.AUTO_COPY -> ShareHelper.copyToClipboard(app, text, "복사됨 · ${text.length}자")
            OutputMode.APP -> ShareHelper.shareOrCopy(app, text, s.targetPackage)
            OutputMode.RESULT -> Unit
        }
        return OcrUiState.Idle
    }

    /** Runs OCR on an image picked from the gallery (e.g. a screenshot). */
    fun processUri(uri: Uri) {
        _state.value = OcrUiState.Processing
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
