package com.snaptext

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import java.io.File

/** The checked model files, ready to open. */
class HandwritingFiles(val detector: File, val recognizer: File, val dictionary: File)

/**
 * The handwriting model on this phone. It is not part of the app: the user downloads it once, on first use,
 * and can delete it in settings. Without it everything else works as before.
 */
class HandwritingModel private constructor(context: Context) {
    sealed interface State {
        data object Missing : State
        /** [progress] runs from 0 to 1. */
        data class Downloading(val progress: Float) : State
        data object Ready : State
        data class Failed(val reason: Failure) : State
    }

    enum class Failure(val message: String) {
        NETWORK("받지 못했어요. 인터넷 연결을 확인하고 다시 시도해 주세요."),
        STORAGE("저장 공간이 부족해요. 공간을 비운 뒤 다시 시도해 주세요. 인쇄된 글자는 그대로 읽을 수 있어요."),
        CORRUPT("파일이 손상됐어요. 다시 받아 주세요."),
    }

    private val download = ModelDownload(File(context.filesDir, "handwriting"), FILES)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    /** Checksums are checked once per app start; after that the files are only opened. */
    private var checked = false

    private val _state = MutableStateFlow(if (download.isComplete()) State.Ready else State.Missing)
    val state: StateFlow<State> = _state

    /** Starts the download, or carries on with the files still missing. */
    @Synchronized
    fun download() {
        if (_state.value is State.Downloading || _state.value == State.Ready) return
        _state.value = State.Downloading(0f)
        val previous = job
        job = scope.launch {
            // A cancelled download may still be closing its file.
            previous?.join()
            val end = try {
                runInterruptible {
                    download.run { done -> if (_state.value is State.Downloading) _state.value = State.Downloading(done.toFloat() / TOTAL_BYTES) }
                }
                State.Ready
            } catch (e: CancellationException) {
                throw e
            } catch (e: ModelDownload.LowStorage) {
                State.Failed(Failure.STORAGE)
            } catch (e: ModelDownload.Corrupt) {
                Log.e(TAG, "Handwriting model failed its check", e)
                State.Failed(Failure.CORRUPT)
            } catch (e: Exception) {
                ensureActive()
                Log.e(TAG, "Handwriting model download failed", e)
                State.Failed(Failure.NETWORK)
            }
            finish(end)
        }
    }

    @Synchronized
    private fun finish(end: State) {
        if (_state.value !is State.Downloading) return
        checked = end == State.Ready
        _state.value = end
    }

    @Synchronized
    fun cancel() {
        if (_state.value !is State.Downloading) return
        job?.cancel()
        _state.value = State.Missing
    }

    /** Removes the files; the app goes back to offering the download. */
    @Synchronized
    fun delete() {
        job?.cancel()
        download.delete()
        checked = false
        _state.value = State.Missing
    }

    /** The files if they are here and intact, otherwise null. Damaged files are removed so they can be downloaded again. */
    suspend fun usableFiles(): HandwritingFiles? = withContext(Dispatchers.IO) { verified() }

    @Synchronized
    private fun verified(): HandwritingFiles? {
        if (_state.value != State.Ready) return null
        if (!checked) {
            if (!download.isIntact()) {
                download.delete()
                _state.value = State.Failed(Failure.CORRUPT)
                return null
            }
            checked = true
        }
        return HandwritingFiles(download.file(DETECTOR), download.file(RECOGNIZER), download.file(DICTIONARY))
    }

    companion object {
        private const val TAG = "SnapText"

        // Fixed revisions or a name per version, so the files can't change under the checksums.
        private const val HF = "https://huggingface.co"
        /** Finds the lines: PP-OCRv5 mobile detector (Apache-2.0). */
        private val DETECTOR = ModelFile(
            "det.onnx", "$HF/PaddlePaddle/PP-OCRv5_mobile_det_onnx/resolve/e6f4fa85f00e168c862bc462aebca69eef9b3d3d/inference.onnx",
            4_826_518, "a431985659dc921974177a95adcfbb90fd9e51989a5e04d70d0b75f597b6e61d",
        )
        /** Reads a line: PP-OCRv5 Korean, trained on AI Hub handwriting and then on handwriting fonts (Apache-2.0, see models/README.md). */
        private val RECOGNIZER = ModelFile(
            // A new name per version: the first one was exactly as big, so size alone would not tell them apart.
            "rec-2.onnx", "https://raw.githubusercontent.com/Han-Jae-Won/snaptext/main/models/handwriting-rec-2.onnx",
            14_791_084, "ba2fb742a580ff7698b5dfd214baed41c2d5c96b7871d966082dcabba4861182",
        )
        private val DICTIONARY = ModelFile(
            "dict.txt", "$HF/Rebeccaaaaaaaa/korean-handwriting-rec/resolve/5daa70e3889a5bc4a6294ca47c584d387d00b654/model/ppocrv5_korean_dict.txt",
            47_459, "94fc752de57272187764adaee70f02370ab6567feb9ea8ca0a03270835c707b1",
        )
        private val FILES = listOf(DETECTOR, RECOGNIZER, DICTIONARY)
        private val TOTAL_BYTES = FILES.sumOf { it.bytes }
        /** Shown before and after the download. */
        val sizeLabel = "약 ${(TOTAL_BYTES + 999_999) / 1_000_000}MB"

        @Volatile private var instance: HandwritingModel? = null
        fun get(context: Context) = instance ?: synchronized(this) {
            instance ?: HandwritingModel(context.applicationContext).also { instance = it }
        }
    }
}
