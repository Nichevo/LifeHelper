package app.lifehelper.ai

import android.util.Log
import app.lifehelper.ai.TextModel
import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerativeModel
import com.google.mlkit.genai.prompt.TextPart
import com.google.mlkit.genai.prompt.generateContentRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Gemini Nano through ML Kit's Prompt API. Runs entirely on the phone (inside Android's
 * AICore). Every call can fail or be unavailable; callers always have a rule-based result
 * ready and only use what comes back here if it passes the checks in ModelText.
 */
object OnDeviceModel : TextModel {
    enum class State(val label: String) {
        CHECKING("Checking…"),
        UNAVAILABLE("Not available on this phone right now"),
        DOWNLOADABLE("Ready to download"),
        DOWNLOADING("Downloading…"),
        READY("Ready"),
        ERROR("Couldn't start. Using the built-in rules for now."),
    }

    private const val TAG = "LifeHelperAI"
    private val _state = MutableStateFlow(State.CHECKING)
    val state: StateFlow<State> = _state.asStateFlow()
    private val _detail = MutableStateFlow<String?>(null)
    val detail: StateFlow<String?> = _detail.asStateFlow()

    private var model: GenerativeModel? = null
    private val lock = Mutex()

    private fun client(): GenerativeModel? =
        model ?: runCatching { Generation.getClient() }.onFailure { Log.w(TAG, "No client", it) }.getOrNull()?.also { model = it }

    override suspend fun refresh() {
        val m = client() ?: run { _state.value = State.UNAVAILABLE; return }
        _state.value = try {
            when (m.checkStatus()) {
                FeatureStatus.AVAILABLE -> State.READY
                FeatureStatus.DOWNLOADABLE -> State.DOWNLOADABLE
                FeatureStatus.DOWNLOADING -> State.DOWNLOADING
                else -> State.UNAVAILABLE
            }
        } catch (e: Exception) {
            Log.w(TAG, "checkStatus failed", e)
            _detail.value = e.message
            State.ERROR
        }
    }

    fun download(scope: CoroutineScope) {
        val m = client() ?: return
        if (_state.value == State.DOWNLOADING) return
        _state.value = State.DOWNLOADING
        scope.launch {
            try {
                m.download().collect { s ->
                    when (s) {
                        is DownloadStatus.DownloadProgress -> _detail.value = "${s.totalBytesDownloaded / 1_000_000} MB so far"
                        is DownloadStatus.DownloadFailed -> {
                            _detail.value = s.e.message
                            _state.value = State.ERROR
                        }
                        DownloadStatus.DownloadCompleted -> {
                            _detail.value = null
                            _state.value = State.READY
                        }
                        else -> {}
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "download failed", e)
                _detail.value = e.message
                _state.value = State.ERROR
            }
        }
    }

    override fun ready() = _state.value == State.READY

    override suspend fun generate(prompt: String, maxTokens: Int, temperature: Float): String? =
        generateWithin(prompt, maxTokens, temperature, 25_000)

    /** One prompt in, text out. Null on any problem or after [timeoutMs]. One call at a time. */
    suspend fun generateWithin(prompt: String, maxTokens: Int, temperature: Float, timeoutMs: Long): String? {
        if (_state.value != State.READY) return null
        val m = client() ?: return null
        return lock.withLock {
            withTimeoutOrNull(timeoutMs) {
                try {
                    val response = m.generateContent(
                        generateContentRequest(TextPart(prompt)) {
                            this.temperature = temperature
                            this.topK = 10
                            this.maxOutputTokens = maxTokens
                        },
                    )
                    response.candidates.firstOrNull()?.text
                } catch (e: Exception) {
                    Log.w(TAG, "generate failed", e)
                    null
                }
            }
        }
    }
}
