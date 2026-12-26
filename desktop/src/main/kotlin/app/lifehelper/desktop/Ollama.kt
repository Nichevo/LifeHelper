package app.lifehelper.desktop

import app.lifehelper.ai.TextModel
import app.lifehelper.data.Logs
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.util.Properties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** Small settings that belong to this PC only, such as which Ollama model to use. */
object Prefs {
    private val file get() = File(DataDir.dir, "prefs.properties")
    private val props by lazy { Properties().apply { if (file.exists()) file.inputStream().use(::load) } }

    @Synchronized fun get(key: String): String? = props.getProperty(key)

    @Synchronized fun set(key: String, value: String?) {
        if (value == null) props.remove(key) else props.setProperty(key, value)
        file.outputStream().use { props.store(it, "LifeHelper on this PC") }
    }
}

/**
 * Ollama running on this PC. Only ever talks to localhost, so entries never leave the PC.
 * Everything works without it: the app falls back to its built-in rules.
 */
class Ollama(private val base: String = "http://127.0.0.1:11434", private val http: Http = JvmHttp) : TextModel {
    fun interface Http {
        /** Null [body] means GET. Returns the status code and the body. */
        fun call(url: String, body: String?, timeoutMs: Int): Pair<Int, String>
    }

    enum class State(val label: String) {
        CHECKING("Checking…"),
        READY("Ready"),
        NO_MODEL("Ollama is running but has no models yet"),
        NOT_RUNNING("Ollama isn't running on this PC"),
    }

    private val _state = MutableStateFlow(State.CHECKING)
    val state: StateFlow<State> = _state.asStateFlow()

    private val _models = MutableStateFlow<List<String>>(emptyList())
    val models: StateFlow<List<String>> = _models.asStateFlow()

    private val _model = MutableStateFlow(Prefs.get(MODEL_KEY))
    /** The model in use. */
    val model: StateFlow<String?> = _model.asStateFlow()

    private val lock = Mutex()
    private val json = Json { ignoreUnknownKeys = true }

    fun choose(name: String) {
        _model.value = name
        Prefs.set(MODEL_KEY, name)
    }

    override fun ready() = _state.value == State.READY && _model.value != null

    override suspend fun refresh() = withContext(Dispatchers.IO) {
        try {
            val (code, body) = http.call("$base/api/tags", null, 3_000)
            if (code != 200) { _state.value = State.NOT_RUNNING; return@withContext }
            val names = json.parseToJsonElement(body).jsonObject["models"]?.jsonArray
                ?.mapNotNull { it.jsonObject["name"]?.jsonPrimitive?.content } ?: emptyList()
            _models.value = names
            if (_model.value !in names) _model.value = names.firstOrNull()?.also { Prefs.set(MODEL_KEY, it) }
            _state.value = if (names.isEmpty()) State.NO_MODEL else State.READY
        } catch (e: Exception) {
            _state.value = State.NOT_RUNNING
        }
    }

    override suspend fun generate(prompt: String, maxTokens: Int, temperature: Float): String? {
        val m = _model.value ?: return null
        if (_state.value != State.READY) return null
        return lock.withLock {
            withContext(Dispatchers.IO) {
                try {
                    val request = buildJsonObject {
                        put("model", m)
                        put("prompt", prompt)
                        put("stream", false)
                        put("options", buildJsonObject {
                            put("temperature", JsonPrimitive(temperature))
                            put("num_predict", JsonPrimitive(maxTokens))
                        })
                    }
                    // A big model's first answer can take a while to load.
                    val (code, body) = http.call("$base/api/generate", request.toString(), 120_000)
                    if (code != 200) return@withContext null
                    json.parseToJsonElement(body).jsonObject["response"]?.jsonPrimitive?.content
                } catch (e: Exception) {
                    Logs.w("Ollama generate failed", e)
                    null
                }
            }
        }
    }

    object JvmHttp : Http {
        override fun call(url: String, body: String?, timeoutMs: Int): Pair<Int, String> {
            val c = URI(url).toURL().openConnection() as HttpURLConnection
            try {
                c.connectTimeout = 2_000
                c.readTimeout = timeoutMs
                if (body != null) {
                    c.requestMethod = "POST"
                    c.doOutput = true
                    c.setRequestProperty("Content-Type", "application/json")
                    c.outputStream.use { it.write(body.toByteArray()) }
                }
                val code = c.responseCode
                val stream = if (code in 200..299) c.inputStream else c.errorStream
                return code to (stream?.use { it.readBytes().toString(Charsets.UTF_8) } ?: "")
            } finally {
                c.disconnect()
            }
        }
    }

    private companion object {
        const val MODEL_KEY = "ollama.model"
    }
}
