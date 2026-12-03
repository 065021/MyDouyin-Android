package dev.margbug.mydouyin.ui.components

import android.graphics.Paint
import dev.margbug.mydouyin.data.model.DanmakuItem
import kotlin.math.max

data class ScheduledDanmaku(
    val item: DanmakuItem,
    val lane: Int,
    val startMs: Long,
    val endMs: Long,
    val textWidth: Float
)

/**
 * Pre-schedules danmaku items onto collision-free horizontal/top/bottom tracks
 * so fast scrolling comments never overlap or overtake one another.
 */
object DanmakuScheduler {
    fun schedule(
        items: List<DanmakuItem>,
        paint: Paint,
        canvasWidth: Float,
        laneCount: Int,
        baseScrollMs: Long = 6500L,
        fixedDurationMs: Long = 4000L,
        gapPx: Float = 36f
    ): List<ScheduledDanmaku> {
        if (items.isEmpty() || canvasWidth <= 0f || laneCount <= 0) return emptyList()

        val sorted = items
            .asSequence()
            .filter { it.text.isNotBlank() }
            .sortedBy { it.atMs }
            .toList()

        val scrollLaneEndEnterMs = LongArray(laneCount) { Long.MIN_VALUE }
        val scrollLaneTailExitMs = LongArray(laneCount) { Long.MIN_VALUE }
        val topLaneFreeAtMs = LongArray(laneCount) { Long.MIN_VALUE }
        val bottomLaneFreeAtMs = LongArray(laneCount) { Long.MIN_VALUE }

        val out = ArrayList<ScheduledDanmaku>(sorted.size)
        val w = canvasWidth

        for (item in sorted) {
            val tw = paint.measureText(item.text).coerceAtLeast(12f)
            val start = item.atMs.coerceAtLeast(0L)

            when (item.mode) {
                5 -> { // Top fixed
                    val lane = (0 until laneCount).firstOrNull { topLaneFreeAtMs[it] <= start } ?: continue
                    val end = start + fixedDurationMs
                    topLaneFreeAtMs[lane] = end
                    out.add(ScheduledDanmaku(item, lane, start, end, tw))
                }
                4 -> { // Bottom fixed
                    val lane = (0 until laneCount).firstOrNull { bottomLaneFreeAtMs[it] <= start } ?: continue
                    val end = start + fixedDurationMs
                    bottomLaneFreeAtMs[lane] = end
                    out.add(ScheduledDanmaku(item, lane, start, end, tw))
                }
                else -> { // Scrolling right-to-left
                    val dur = baseScrollMs.coerceAtLeast(2500L)
                    val speedPxPerMs = (w + tw) / dur.toFloat()
                    // Time needed for this comment's head to cross the screen (until head hits x=0)
                    val headCrossMs = (w / speedPxPerMs).toLong()
                    // Time needed for this comment's tail to clear right edge + gap
                    val tailClearMs = ((tw + gapPx) / speedPxPerMs).toLong()

                    var chosenLane = -1
                    for (lane in 0 until laneCount) {
                        val canEnterAfterPrevTail = start >= scrollLaneEndEnterMs[lane]
                        val willNotOvertakePrev = (start + headCrossMs) >= scrollLaneTailExitMs[lane]
                        if (canEnterAfterPrevTail && willNotOvertakePrev) {
                            chosenLane = lane
                            break
                        }
                    }
                    if (chosenLane < 0) {
                        // Drop crowded danmaku rather than causing ugly overlap
                        continue
                    }

                    val end = start + dur
                    scrollLaneEndEnterMs[chosenLane] = start + tailClearMs
                    scrollLaneTailExitMs[chosenLane] = end
                    out.add(ScheduledDanmaku(item, chosenLane, start, end, tw))
                }
            }
        }
        return out
    }

    /**
     * Binary search lower bound for items whose startMs >= (nowMs - maxWindowMs).
     */
    fun lowerBoundIndex(scheduled: List<ScheduledDanmaku>, minStartMs: Long): Int {
        var lo = 0
        var hi = scheduled.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (scheduled[mid].startMs < minStartMs) {
                lo = mid + 1
            } else {
                hi = mid
            }
        }
        return max(0, lo)
    }
}
