package dev.margbug.mydouyin.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.margbug.mydouyin.ui.cupertino.SoftLightSurface
import kotlin.math.abs

@Composable
fun SlimProgressBar(
    posMs: Long,
    durMs: Long,
    accentColor: Color,
    onSeek: (Long) -> Unit,
    trackColor: Color = Color.White.copy(alpha = 0.28f),
    showTimeBubbleWhileDragging: Boolean = true,
    idleBarHeight: Dp = 3.dp,
    draggingBarHeight: Dp = 6.dp,
    modifier: Modifier = Modifier
) {
    val safeDur = durMs.coerceAtLeast(1L)
    val liveFrac = (posMs.toFloat() / safeDur.toFloat()).coerceIn(0f, 1f)

    var isDragging by remember { mutableStateOf(false) }
    var dragFrac by remember { mutableFloatStateOf(liveFrac) }

    val shownFrac = if (isDragging) dragFrac else liveFrac
    val barHeight by animateDpAsState(
        targetValue = if (isDragging) draggingBarHeight else idleBarHeight,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
        label = "slimBarHeight"
    )
    val dotRadius by animateDpAsState(
        targetValue = if (isDragging) 5.5.dp else 0.dp,
        animationSpec = spring(dampingRatio = 0.70f, stiffness = Spring.StiffnessMedium),
        label = "slimBarDot"
    )

    Column(modifier = modifier.fillMaxWidth()) {
        if (showTimeBubbleWhileDragging) {
            AnimatedVisibility(
                visible = isDragging,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(bottom = 6.dp)
            ) {
                SoftLightSurface(
                    shape = RoundedCornerShape(14.dp),
                    onDarkMedia = true,
                    blurRadius = 22.dp,
                    elevation = 6.dp
                ) {
                    val targetMs = (dragFrac * safeDur).toLong()
                    Text(
                        text = "${formatDuration(targetMs)} / ${formatDuration(safeDur)}",
                        color = Color.White,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                    )
                }
            }
        }

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .height(26.dp)
                .pointerInput(durMs) {
                    if (durMs <= 0L) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        val startX = down.position.x
                        val startY = down.position.y
                        var horizontalLocked = false
                        var moved = false
                        val slop = viewConfiguration.touchSlop

                        dragFrac = (startX / w).coerceIn(0f, 1f)
                        isDragging = true
                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id }
                                    ?: event.changes.firstOrNull()
                                    ?: break
                                if (!change.pressed) {
                                    change.consume()
                                    onSeek((dragFrac * durMs).toLong().coerceIn(0L, durMs))
                                    break
                                }
                                val dx = change.position.x - startX
                                val dy = change.position.y - startY
                                if (!moved && (abs(dx) > slop || abs(dy) > slop)) {
                                    moved = true
                                    horizontalLocked = abs(dx) >= abs(dy) * 0.75f
                                    if (!horizontalLocked) {
                                        break
                                    }
                                }
                                if (horizontalLocked || !moved) {
                                    change.consume()
                                    dragFrac = (change.position.x / w).coerceIn(0f, 1f)
                                }
                            }
                        } finally {
                            isDragging = false
                        }
                    }
                }
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(14.dp)
            ) {
                val trackH = barHeight.toPx()
                val cy = size.height / 2f
                val top = cy - trackH / 2f
                val radius = CornerRadius(trackH / 2f, trackH / 2f)

                drawRoundRect(
                    color = trackColor,
                    topLeft = Offset(0f, top),
                    size = Size(size.width, trackH),
                    cornerRadius = radius
                )

                val fillW = (size.width * shownFrac).coerceIn(0f, size.width)
                if (fillW > 0f) {
                    drawRoundRect(
                        color = accentColor,
                        topLeft = Offset(0f, top),
                        size = Size(fillW, trackH),
                        cornerRadius = radius
                    )
                }

                val r = dotRadius.toPx()
                if (r > 0.5f) {
                    drawCircle(
                        color = Color.White,
                        radius = r,
                        center = Offset(fillW.coerceIn(r, (size.width - r).coerceAtLeast(r)), cy)
                    )
                }
            }
        }
    }
}
