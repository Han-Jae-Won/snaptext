package com.snaptext.ui

import android.app.Application
import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.snaptext.ocr.OcrEngine
import com.snaptext.ocr.OcrResult
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface OcrUiState {
    data object Idle : OcrUiState
    data object Processing : OcrUiState
    data class Done(val result: OcrResult, val captureMs: Long) : OcrUiState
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

    private val _state = MutableStateFlow<OcrUiState>(OcrUiState.Idle)
    val state: StateFlow<OcrUiState> = _state

    fun onCaptureStarted() {
        _state.value = OcrUiState.Processing
    }

    fun process(bitmap: Bitmap, captureMs: Long) {
        _state.value = OcrUiState.Processing
        viewModelScope.launch {
            _state.value = try {
                val result = withContext(Dispatchers.Default) { engine.await().recognize(bitmap) }
                Log.i(TAG, "OCR ${result.timings} boxes=${result.boxCount} size=${result.imageWidth}x${result.imageHeight}\n${result.text}")
                OcrUiState.Done(result, captureMs)
            } catch (e: Throwable) {
                Log.e(TAG, "OCR failed", e)
                OcrUiState.Error(e.message ?: e.toString())
            }
        }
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
    }
}
