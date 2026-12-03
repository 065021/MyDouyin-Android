package dev.margbug.mydouyin.player

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class MediaTrackMeta(
    val id: String,
    val title: String,
    val artist: String,
    val sourceLabel: String,
    val artworkUrl: String = ""
)

object PlaybackManager {
    @Volatile
    var backgroundPlayEnabled: Boolean = true

    @Volatile
    var isServiceRunning: Boolean = false

    @Volatile
    var activeOwnerId: String? = null
        private set

    @Volatile
    var currentUrl: String? = null
        private set

    private val mainHandler = Handler(Looper.getMainLooper())
    private val connectMutex = Mutex()
    private var controllerFuture: ListenableFuture<MediaController>? = null

    private val _controller = MutableStateFlow<MediaController?>(null)
    val controllerFlow: StateFlow<MediaController?> = _controller.asStateFlow()

    @Volatile
    private var skipNextHandler: (() -> Unit)? = null

    @Volatile
    private var skipPrevHandler: (() -> Unit)? = null

    @Volatile
    var commandListener: (() -> Unit)? = null

    suspend fun getController(context: Context): MediaController? {
        _controller.value?.let { existing ->
            if (existing.isConnected) return existing
        }
        return connectMutex.withLock {
            _controller.value?.let { existing ->
                if (existing.isConnected) return@withLock existing
            }
            val appCtx = context.applicationContext
            val token = SessionToken(appCtx, ComponentName(appCtx, PlaybackService::class.java))
            val deferred = CompletableDeferred<MediaController?>()
            val future = MediaController.Builder(appCtx, token).buildAsync()
            controllerFuture = future
            future.addListener(
                {
                    runCatching { future.get() }
                        .onSuccess { mc ->
                            _controller.value = mc
                            deferred.complete(mc)
                        }
                        .onFailure {
                            deferred.complete(null)
                        }
                },
                MoreExecutors.directExecutor()
            )
            deferred.await()
        }
    }

    fun isSameTrack(ownerId: String, url: String, player: Player): Boolean {
        return activeOwnerId == ownerId && currentUrl == url && player.mediaItemCount > 0
    }

    fun playTrack(
        controller: MediaController,
        ownerId: String,
        url: String,
        meta: MediaTrackMeta,
        repeatMode: Int,
        speed: Float,
        playWhenReady: Boolean,
        initialPositionMs: Long = 0L
    ) {
        val sameTrack = isSameTrack(ownerId, url, controller)
        controller.repeatMode = repeatMode
        controller.setPlaybackSpeed(speed)

        if (sameTrack) {
            controller.playWhenReady = playWhenReady
            if (playWhenReady && !controller.isPlaying) {
                controller.play()
            }
            return
        }

        activeOwnerId = ownerId
        currentUrl = url

        val mdBuilder = MediaMetadata.Builder()
            .setTitle(meta.title.ifBlank { "正在播放" })
            .setArtist(meta.artist.ifBlank { meta.sourceLabel })
            .setAlbumTitle(meta.sourceLabel)
            .setDisplayTitle(meta.title.ifBlank { "正在播放" })
            .setSubtitle(meta.artist.ifBlank { meta.sourceLabel })
            .setIsBrowsable(false)
            .setIsPlayable(true)

        if (meta.artworkUrl.isNotBlank()) {
            runCatching { Uri.parse(meta.artworkUrl) }.onSuccess { mdBuilder.setArtworkUri(it) }
        }

        val itemBuilder = MediaItem.Builder()
            .setMediaId(meta.id.ifBlank { url })
            .setUri(url)
            .setMediaMetadata(mdBuilder.build())
        if (url.substringBefore('?').endsWith(".m3u8", ignoreCase = true)) {
            itemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
        }
        val item = itemBuilder.build()

        if (initialPositionMs > 0L) {
            controller.setMediaItem(item, initialPositionMs)
        } else {
            controller.setMediaItem(item)
        }
        controller.playWhenReady = playWhenReady
        controller.prepare()
        if (playWhenReady) {
            controller.play()
        }
    }

    fun setSkipHandlers(
        ownerId: String,
        onNext: (() -> Unit)?,
        onPrev: (() -> Unit)?
    ) {
        if (activeOwnerId == null || activeOwnerId == ownerId) {
            skipNextHandler = onNext
            skipPrevHandler = onPrev
            mainHandler.post { commandListener?.invoke() }
        }
    }

    fun hasSkipNext(): Boolean = skipNextHandler != null

    fun hasSkipPrevious(): Boolean = skipPrevHandler != null

    fun dispatchSkipNext() {
        val handler = skipNextHandler ?: return
        mainHandler.post { handler() }
    }

    fun dispatchSkipPrevious() {
        val handler = skipPrevHandler ?: return
        mainHandler.post { handler() }
    }

    fun onOwnerDisposed(ownerId: String, isForeground: Boolean) {
        if (isForeground && activeOwnerId == ownerId) {
            _controller.value?.pause()
            skipNextHandler = null
            skipPrevHandler = null
            mainHandler.post { commandListener?.invoke() }
        }
    }

    fun onAppBackgrounded() {
        if (!backgroundPlayEnabled) {
            _controller.value?.pause()
        }
    }

    fun isActivelyPlayingInBackground(): Boolean {
        val mc = _controller.value ?: return false
        return backgroundPlayEnabled && mc.playWhenReady && mc.mediaItemCount > 0 &&
            mc.playbackState != Player.STATE_ENDED && mc.playbackState != Player.STATE_IDLE
    }

    fun releaseAll() {
        _controller.value?.let { mc ->
            mc.stop()
            mc.clearMediaItems()
        }
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        _controller.value = null
        activeOwnerId = null
        currentUrl = null
        skipNextHandler = null
        skipPrevHandler = null
    }
}
