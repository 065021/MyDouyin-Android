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
private data class NativeStartResult(
    val port: Int = 0,
    val token: String = "",
    val error: String? = null
)

sealed interface CoreState {
    data object Initializing : CoreState
    data class Ready(val baseUrl: String, val port: Int, val token: String) : CoreState
    data class Error(val message: String) : CoreState
}

object CoreManager {
    private val json = Json { ignoreUnknownKeys = true }
    private val _state = MutableStateFlow<CoreState>(CoreState.Initializing)
    val state: StateFlow<CoreState> = _state.asStateFlow()

    @Volatile
    private var started = false

    suspend fun ensureStarted(context: Context): CoreState {
        val current = _state.value
        if (current is CoreState.Ready) return current

        return withContext(Dispatchers.IO) {
            synchronized(this@CoreManager) {
                val existing = _state.value
                if (existing is CoreState.Ready) return@synchronized existing

                try {
                    val raw = CoreBridge.nativeStart(
                        context.filesDir.absolutePath,
                        context.cacheDir.absolutePath
                    )
                    val parsed = json.decodeFromString<NativeStartResult>(raw)
                    if (!parsed.error.isNullOrBlank() || parsed.port <= 0 || parsed.token.isBlank()) {
                        val errState = CoreState.Error(parsed.error ?: "Go core returned invalid port/token")
                        _state.value = errState
                        return@synchronized errState
                    }
                    started = true
                    val ready = CoreState.Ready(
                        baseUrl = "http://127.0.0.1:${parsed.port}",
                        port = parsed.port,
                        token = parsed.token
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
        if (started) {
            runCatching { CoreBridge.nativeStop() }
            started = false
            _state.value = CoreState.Initializing
        }
    }
}
