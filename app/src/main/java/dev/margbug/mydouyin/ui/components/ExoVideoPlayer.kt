package dev.margbug.mydouyin.ui.components

import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay

@OptIn(UnstableApi::class)
@Composable
fun ExoVideoPlayer(
    url: String?,
    isActive: Boolean = true,
    isPlayingRequested: Boolean = true,
    speed: Float = 1.0f,
    repeatMode: Int = Player.REPEAT_MODE_ONE,
    resizeMode: Int = AspectRatioFrameLayout.RESIZE_MODE_FIT,
    seekToMs: Long? = null,
    playbackClock: PlaybackClock? = null,
    onPositionUpdate: (posMs: Long, durMs: Long) -> Unit = { _, _ -> },
    onEnded: () -> Unit = {},
    onError: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var isBuffering by remember { mutableStateOf(false) }

    val player = remember(context) {
        ExoPlayer.Builder(context).build().apply {
            this.repeatMode = repeatMode
            playWhenReady = true
        }
    }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                isBuffering = state == Player.STATE_BUFFERING
                playbackClock?.sync(player.currentPosition, player.isPlaying, speed)
                if (state == Player.STATE_ENDED) {
                    onEnded()
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                playbackClock?.sync(player.currentPosition, isPlaying, speed)
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int
            ) {
                playbackClock?.sync(newPosition.positionMs, player.isPlaying, speed)
            }

            override fun onPlayerError(error: PlaybackException) {
                isBuffering = false
                playbackClock?.sync(player.currentPosition, false, speed)
                onError(error.localizedMessage ?: "Playback error (${error.errorCodeName})")
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }

    LaunchedEffect(repeatMode) {
        player.repeatMode = repeatMode
    }

    LaunchedEffect(speed) {
        player.setPlaybackSpeed(speed)
        playbackClock?.sync(player.currentPosition, player.isPlaying, speed)
    }

    LaunchedEffect(url) {
        if (url.isNullOrBlank()) {
            player.stop()
            player.clearMediaItems()
            playbackClock?.sync(0L, false, speed)
        } else {
            isBuffering = true
            player.setMediaItem(MediaItem.fromUri(url))
            player.prepare()
            player.playWhenReady = isActive && isPlayingRequested
        }
    }

    LaunchedEffect(isActive, isPlayingRequested) {
        if (isActive && isPlayingRequested) {
            player.playWhenReady = true
            player.play()
        } else {
            player.pause()
        }
        playbackClock?.sync(player.currentPosition, isActive && isPlayingRequested && player.isPlaying, speed)
    }

    LaunchedEffect(seekToMs) {
        if (seekToMs != null && seekToMs >= 0L) {
            player.seekTo(seekToMs)
            playbackClock?.sync(seekToMs, player.isPlaying, speed)
        }
    }

    LaunchedEffect(player, isActive, url) {
        while (isActive && !url.isNullOrBlank()) {
            val pos = player.currentPosition.coerceAtLeast(0L)
            val dur = player.duration.coerceAtLeast(0L)
            playbackClock?.sync(pos, player.isPlaying, speed)
            onPositionUpdate(pos, dur)
            delay(250L)
        }
    }

    Box(modifier = modifier.background(Color.Black)) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    this.player = player
                    this.resizeMode = resizeMode
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                }
            },
            update = { view ->
                view.resizeMode = resizeMode
            },
            modifier = Modifier.fillMaxSize()
        )
        if (isBuffering && !url.isNullOrBlank()) {
            CircularProgressIndicator(
                color = Color.White.copy(alpha = 0.85f),
                modifier = Modifier.align(Alignment.Center)
            )
        }
    }
}
