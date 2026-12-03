package dev.margbug.mydouyin.ui.components

import android.os.SystemClock

/**
 * Lock-free monotonic playback clock interpolated between ExoPlayer position ticks
 * so 60/90/120Hz VSYNC animations move smoothly without polling player.currentPosition every frame.
 */
class PlaybackClock {
    @Volatile
    private var anchorMediaMs: Long = 0L

    @Volatile
    private var anchorMonoNs: Long = SystemClock.elapsedRealtimeNanos()

    @Volatile
    private var playing: Boolean = false

    @Volatile
    private var playbackSpeed: Float = 1.0f

    fun sync(mediaPosMs: Long, isPlaying: Boolean, speed: Float) {
        anchorMediaMs = mediaPosMs.coerceAtLeast(0L)
        anchorMonoNs = SystemClock.elapsedRealtimeNanos()
        playing = isPlaying
        playbackSpeed = speed.coerceIn(0.25f, 4.0f)
    }

    fun nowMs(): Long {
        if (!playing) return anchorMediaMs
        val deltaNs = (SystemClock.elapsedRealtimeNanos() - anchorMonoNs).coerceAtLeast(0L)
        val deltaMs = ((deltaNs.toDouble() * playbackSpeed) / 1_000_000.0).toLong()
        return anchorMediaMs + deltaMs
    }

    fun isPlaying(): Boolean = playing
}
