package dev.margbug.mydouyin.ui.components

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import dev.margbug.mydouyin.data.model.DanmakuItem
import kotlin.math.abs

@Composable
fun DanmakuOverlay(
    items: List<DanmakuItem>,
    positionMs: Long,
    enabled: Boolean,
    opacity: Float,
    modifier: Modifier = Modifier,
    scrollWindowMs: Long = 6500L,
    maxLanes: Int = 7
) {
    if (!enabled || items.isEmpty()) return

    val fillPaint = remember(opacity) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 40f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            alpha = (opacity.coerceIn(0.15f, 1f) * 255).toInt()
        }
    }
    val strokePaint = remember(opacity) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 40f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            style = Paint.Style.STROKE
            strokeWidth = 4f
            color = android.graphics.Color.argb((opacity.coerceIn(0.15f, 1f) * 210).toInt(), 0, 0, 0)
        }
    }

    val active = remember(items, positionMs / 60L) {
        items.filter { d ->
            val elapsed = positionMs - d.atMs
            elapsed in 0L..scrollWindowMs && d.text.isNotBlank()
        }.take(40)
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas
        val laneHeight = 52f
        val topPadding = 24f

        drawIntoCanvas { canvas ->
            val nc = canvas.nativeCanvas
            for (d in active) {
                val elapsed = (positionMs - d.atMs).toFloat()
                val textWidth = fillPaint.measureText(d.text)
                val progress = elapsed / scrollWindowMs.toFloat()
                val x = when (d.mode) {
                    4, 5 -> (w - textWidth) / 2f
                    else -> w - (w + textWidth + 60f) * progress
                }
                val laneIdx = abs((d.id.hashCode() xor d.text.hashCode())) % maxLanes
                val y = when (d.mode) {
                    4 -> (h - 60f - laneIdx * laneHeight).coerceAtLeast(topPadding + laneHeight)
                    else -> topPadding + (laneIdx + 1) * laneHeight
                }
                if (y > h * 0.72f && d.mode != 4) continue

                val rgb = (d.color and 0xFFFFFFL).toInt()
                val argb = (0xFF shl 24) or (if (rgb == 0) 0xFFFFFF else rgb)
                fillPaint.color = argb
                fillPaint.alpha = (opacity.coerceIn(0.15f, 1f) * 255).toInt()

                nc.drawText(d.text, x, y, strokePaint)
                nc.drawText(d.text, x, y, fillPaint)
            }
        }
    }
}
