package dev.margbug.mydouyin.core

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

@Serializable
private data class HgStartResult(
    val port: Int = 0,
    val token: String = "",
    val error: String? = null
)

@Serializable
private data class RustStartResult(
    val port: Int = 0,
    val token: String = "",
    val engine: String = "rust",
    val hgReady: Boolean = false,
    val error: String? = null
)

sealed interface CoreState {
    data object Initializing : CoreState
    data class Ready(
        val baseUrl: String,
        val port: Int,
        val token: String,
        val engine: String,
        val hgReady: Boolean
    ) : CoreState

    data class Error(val message: String) : CoreState
}

object CoreManager {
    private val json = Json { ignoreUnknownKeys = true }
    private val _state = MutableStateFlow<CoreState>(CoreState.Initializing)
    val state: StateFlow<CoreState> = _state.asStateFlow()

    @Volatile
    private var rustStarted = false

    @Volatile
    private var hgStarted = false

    suspend fun ensureStarted(context: Context): CoreState {
        val current = _state.value
        if (current is CoreState.Ready) return current

        return withContext(Dispatchers.IO) {
            synchronized(this@CoreManager) {
                val existing = _state.value
                if (existing is CoreState.Ready) return@synchronized existing

                try {
                    val files = context.filesDir.absolutePath
                    val cache = context.cacheDir.absolutePath

                    // Boot slim Hongguo Go bridge first (non-fatal if it fails so Douyin/Bili still run).
                    var hgPort = 0
                    var hgToken = ""
                    runCatching {
                        val hgRaw = HgBridge.nativeStart(files, cache)
                        val hgParsed = json.decodeFromString<HgStartResult>(hgRaw)
                        if (hgParsed.error.isNullOrBlank() && hgParsed.port > 0 && hgParsed.token.isNotBlank()) {
                            hgPort = hgParsed.port
                            hgToken = hgParsed.token
                            hgStarted = true
                        }
                    }

                    val rustRaw = RustCoreBridge.nativeStart(files, cache, hgPort, hgToken)
                    val parsed = json.decodeFromString<RustStartResult>(rustRaw)
                    if (!parsed.error.isNullOrBlank() || parsed.port <= 0 || parsed.token.isBlank()) {
                        val errState = CoreState.Error(parsed.error ?: "Rust core returned invalid port/token")
                        _state.value = errState
                        return@synchronized errState
                    }
                    rustStarted = true
                    val ready = CoreState.Ready(
                        baseUrl = "http://127.0.0.1:${parsed.port}",
                        port = parsed.port,
                        token = parsed.token,
                        engine = "Rust + Hongguo Bridge",
                        hgReady = parsed.hgReady
                    )
                    _state.value = ready
                    ready
                } catch (t: Throwable) {
                    val errState = CoreState.Error(t.message ?: t.javaClass.simpleName)
                    _state.value = errState
                    errState
                }
            }
        }
    }

    fun imageUrl(src: String, rawUrl: String?): String? {
        if (rawUrl.isNullOrBlank()) return null
        val ready = _state.value as? CoreState.Ready ?: return rawUrl
        val encodedUrl = URLEncoder.encode(rawUrl, StandardCharsets.UTF_8.name())
        val encodedTok = URLEncoder.encode(ready.token, StandardCharsets.UTF_8.name())
        return "${ready.baseUrl}/api/image?src=$src&url=$encodedUrl&token=$encodedTok"
    }

    fun shutdown() {
        if (rustStarted) {
            runCatching { RustCoreBridge.nativeStop() }
            rustStarted = false
        }
        if (hgStarted) {
            runCatching { HgBridge.nativeStop() }
            hgStarted = false
        }
        _state.value = CoreState.Initializing
    }
}
