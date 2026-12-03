package dev.margbug.mydouyin.ui.cupertino

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import dev.margbug.mydouyin.ui.theme.LocalCupertinoColors

val LocalHazeState = staticCompositionLocalOf<HazeState?> { null }
val LocalLiquidGlassEnabled = staticCompositionLocalOf { true }
val LocalOnDarkMedia = staticCompositionLocalOf { false }

private const val LIQUID_GLASS_OPTICAL_AGSL = """
uniform float2 uSize;
uniform float uDarkMode;

half4 main(float2 fragCoord) {
    float2 uv = fragCoord / max(uSize, float2(1.0, 1.0));
    float2 centered = uv - float2(0.5, 0.5);

    // Top convex lens highlight crescent
    float topBand = exp(-uv.y * 8.5) * (1.0 - abs(centered.x) * 0.55);

    // Diagonal internal glass caustic sheen
    float diagDist = abs((uv.x * 0.65 + uv.y) - 0.52);
    float caustic = exp(-diagDist * diagDist * 26.0) * 0.22;

    // Chromatic Fresnel dispersion along vertical/horizontal rim
    float edgeY = smoothstep(0.18, 0.50, abs(centered.y));
    float edgeX = smoothstep(0.32, 0.50, abs(centered.x));
    float fresnel = max(edgeY, edgeX * 0.85);

    // Subtle bottom bounce light
    float bottomBounce = exp(-(1.0 - uv.y) * 14.0) * 0.35;

    float baseGlow = (topBand * 0.26 + caustic + bottomBounce * 0.14);
    float rimGlow = fresnel * 0.18;

    half3 tint = half3(1.0, 1.0, 1.0);
    // Slight cool cyan -> pearl chromatic edge glint characteristic of iOS 27 Liquid Glass
    tint.r += half(fresnel * (uv.x - 0.5) * 0.12);
    tint.b += half(fresnel * (0.5 - uv.x) * 0.16);

    float intensity = uDarkMode > 0.5 ? (baseGlow * 0.62 + rimGlow * 0.90) : (baseGlow * 0.95 + rimGlow * 0.72);
    return half4(tint * half(intensity), half(clamp(intensity, 0.0, 0.42)));
}
"""

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun rememberLiquidGlassShaderBrush(isDarkGlass: Boolean): ShaderBrush? {
    val shader = remember {
        runCatching { RuntimeShader(LIQUID_GLASS_OPTICAL_AGSL) }.getOrNull()
    } ?: return null
    return remember(shader, isDarkGlass) {
        object : ShaderBrush() {
            override fun createShader(size: androidx.compose.ui.geometry.Size): android.graphics.Shader {
                shader.setFloatUniform("uSize", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
                shader.setFloatUniform("uDarkMode", if (isDarkGlass) 1f else 0f)
                return shader
            }
        }
    }
}

@Composable
fun LiquidGlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(26.dp),
    onDarkMedia: Boolean = LocalOnDarkMedia.current,
    tintOverride: Color? = null,
    blurRadius: Dp = 26.dp,
    elevation: Dp = 10.dp,
    content: @Composable BoxScope.() -> Unit
) {
    val c = LocalCupertinoColors.current
    val hazeState = LocalHazeState.current
    val liquidEnabled = LocalLiquidGlassEnabled.current
    val darkGlass = c.isDark || onDarkMedia

    val baseTint = tintOverride ?: if (darkGlass) {
        Color(0x6B14141A)
    } else {
        Color(0x9CF9FAFD)
    }

    val fallbackBg = tintOverride?.copy(alpha = 0.88f) ?: if (darkGlass) {
        Color(0xCC18181E)
    } else {
        Color(0xE8F7F7FA)
    }

    val specularBrush = remember(darkGlass) {
        if (darkGlass) {
            Brush.linearGradient(
                colorStops = arrayOf(
                    0.00f to Color.White.copy(alpha = 0.52f),
                    0.28f to Color(0xFFBFE7FF).copy(alpha = 0.24f),
                    0.62f to Color.White.copy(alpha = 0.08f),
                    1.00f to Color.White.copy(alpha = 0.26f)
                ),
                start = Offset.Zero,
                end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY)
            )
        } else {
            Brush.linearGradient(
                colorStops = arrayOf(
                    0.00f to Color.White.copy(alpha = 0.94f),
                    0.34f to Color.White.copy(alpha = 0.42f),
                    0.70f to Color.Black.copy(alpha = 0.06f),
                    1.00f to Color.White.copy(alpha = 0.72f)
                ),
                start = Offset.Zero,
                end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY)
            )
        }
    }

    val fallbackInnerHighlight = remember(darkGlass) {
        Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = if (darkGlass) 0.16f else 0.45f),
                Color.Transparent,
                Color.White.copy(alpha = if (darkGlass) 0.05f else 0.14f)
            )
        )
    }

    val agslBrush = if (liquidEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        rememberLiquidGlassShaderBrush(darkGlass)
    } else {
        null
    }

    val hazeModifier = if (liquidEnabled && hazeState != null) {
        Modifier.hazeEffect(
            state = hazeState,
            style = HazeStyle(
                backgroundColor = if (darkGlass) Color(0xFF0E0E12) else Color(0xFFF2F2F7),
                tint = HazeTint(color = baseTint),
                blurRadius = blurRadius,
                noiseFactor = 0.06f,
                fallbackTint = HazeTint(color = fallbackBg)
            )
        )
    } else {
        Modifier.background(fallbackBg)
    }

    Box(
        modifier = modifier
            .shadow(
                elevation = elevation,
                shape = shape,
                ambientColor = Color.Black.copy(alpha = if (darkGlass) 0.45f else 0.16f),
                spotColor = Color.Black.copy(alpha = if (darkGlass) 0.45f else 0.16f)
            )
            .clip(shape)
            .then(hazeModifier)
            .drawBehind {
                if (agslBrush != null) {
                    drawRect(brush = agslBrush)
                } else {
                    drawRect(brush = fallbackInnerHighlight)
                }
            }
            .border(width = 1.dp, brush = specularBrush, shape = shape),
        content = content
    )
}

@Composable
fun <T> LiquidGlassSegmentedControl(
    items: List<T>,
    selectedIndex: Int,
    labelOf: (T) -> String,
    accentOf: ((T) -> Color)? = null,
    onSelect: (Int) -> Unit,
    onDarkMedia: Boolean = LocalOnDarkMedia.current,
    height: Dp = 40.dp,
    modifier: Modifier = Modifier
) {
    val c = LocalCupertinoColors.current
    val haptic = LocalHapticFeedback.current
    if (items.isEmpty()) return

    val darkGlass = c.isDark || onDarkMedia
    val safeIndex = selectedIndex.coerceIn(0, items.lastIndex)

    LiquidGlassSurface(
        shape = CircleShape,
        onDarkMedia = onDarkMedia,
        blurRadius = 26.dp,
        elevation = 10.dp,
        modifier = modifier.height(height)
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(3.5.dp)
        ) {
            val segWidth = maxWidth / items.size
            val thumbOffset by animateDpAsState(
                targetValue = segWidth * safeIndex,
                animationSpec = spring(dampingRatio = 0.66f, stiffness = Spring.StiffnessMediumLow),
                label = "liquidSegOffset"
            )
            val selectedItem = items[safeIndex]
            val thumbColor by animateColorAsState(
                targetValue = accentOf?.invoke(selectedItem)?.copy(alpha = 0.90f)
                    ?: if (darkGlass) Color.White.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.92f),
                label = "liquidSegColor"
            )
            val thumbBorderColor = if (accentOf != null) {
                Color.White.copy(alpha = 0.45f)
            } else if (darkGlass) {
                Color.White.copy(alpha = 0.34f)
            } else {
                Color.White
            }

            // Elastic floating glass lens indicator
            Box(
                modifier = Modifier
                    .offset(x = thumbOffset)
                    .width(segWidth)
                    .fillMaxHeight()
                    .shadow(if (darkGlass && accentOf == null) 0.dp else 4.dp, CircleShape)
                    .clip(CircleShape)
                    .background(thumbColor)
                    .border(0.75.dp, thumbBorderColor, CircleShape)
            )

            Row(modifier = Modifier.fillMaxSize()) {
                items.forEachIndexed { idx, item ->
                    val isSel = idx == safeIndex
                    val txtColor = when {
                        isSel && accentOf != null -> Color.White
                        isSel && darkGlass -> Color.White
                        isSel -> Color(0xFF111114)
                        darkGlass -> Color.White.copy(alpha = 0.78f)
                        else -> Color(0xFF3A3A3F)
                    }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .width(segWidth)
                            .fillMaxHeight()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                if (idx != selectedIndex) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelect(idx)
                                }
                            }
                    ) {
                        Text(
                            text = labelOf(item),
                            color = txtColor,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun FloatingLiquidGlassBottomBar(
    tabs: List<CupertinoTabItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onDarkMedia: Boolean = LocalOnDarkMedia.current,
    modifier: Modifier = Modifier
) {
    val c = LocalCupertinoColors.current
    val haptic = LocalHapticFeedback.current
    if (tabs.isEmpty()) return

    val darkGlass = c.isDark || onDarkMedia
    val safeIndex = selectedIndex.coerceIn(0, tabs.lastIndex)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 18.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        LiquidGlassSurface(
            shape = RoundedCornerShape(31.dp),
            onDarkMedia = onDarkMedia,
            blurRadius = 28.dp,
            elevation = 14.dp,
            modifier = Modifier
                .fillMaxWidth()
                .height(62.dp)
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(4.dp)
            ) {
                val tabWidth = maxWidth / tabs.size
                val lensOffset by animateDpAsState(
                    targetValue = tabWidth * safeIndex,
                    animationSpec = spring(dampingRatio = 0.64f, stiffness = Spring.StiffnessMediumLow),
                    label = "floatingTabLens"
                )

                val lensFill = if (darkGlass) {
                    Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = 0.22f),
                            Color.White.copy(alpha = 0.11f)
                        )
                    )
                } else {
                    Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = 0.92f),
                            Color.White.copy(alpha = 0.68f)
                        )
                    )
                }

                // Active sliding liquid lens capsule
                Box(
                    modifier = Modifier
                        .offset(x = lensOffset)
                        .width(tabWidth)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(27.dp))
                        .background(lensFill)
                        .border(
                            0.75.dp,
                            Color.White.copy(alpha = if (darkGlass) 0.32f else 0.95f),
                            RoundedCornerShape(27.dp)
                        )
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxSize()
                ) {
                    tabs.forEachIndexed { idx, tab ->
                        val selected = idx == safeIndex
                        val scale by animateFloatAsState(
                            targetValue = if (selected) 1.08f else 1.0f,
                            animationSpec = spring(dampingRatio = 0.60f, stiffness = Spring.StiffnessMedium),
                            label = "floatingTabScale"
                        )
                        val tint = when {
                            selected -> c.accent
                            darkGlass -> Color.White.copy(alpha = 0.78f)
                            else -> Color(0xFF3C3C43)
                        }
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) {
                                    if (idx != selectedIndex) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onSelect(idx)
                                    }
                                }
                        ) {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = tab.title,
                                tint = tint,
                                modifier = Modifier
                                    .size(22.dp)
                                    .graphicsLayer {
                                        scaleX = scale
                                        scaleY = scale
                                    }
                            )
                            Spacer(Modifier.height(1.dp))
                            Text(
                                text = tab.title,
                                color = tint,
                                fontSize = 10.5.sp,
                                lineHeight = 12.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}
