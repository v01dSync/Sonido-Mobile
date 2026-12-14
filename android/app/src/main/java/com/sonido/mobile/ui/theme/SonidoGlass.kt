package com.sonido.mobile.ui.theme

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastFirstOrNull
import androidx.compose.ui.util.lerp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.Shadow
import com.sonido.mobile.data.UiStyle
import io.github.fletchmckee.liquid.LiquidState
import io.github.fletchmckee.liquid.liquefiable
import io.github.fletchmckee.liquid.rememberLiquidState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Shared hardware-accelerated kyant0 backdrop captured from underlying screens. */
val LocalSonidoBackdrop = compositionLocalOf<Backdrop?> { null }

/** Shared fletchmckee.liquid state captured from underlying scrolling screens. */
val LocalSonidoLiquidState = compositionLocalOf<LiquidState?> { null }

@Composable
fun rememberSonidoLayerBackdrop(): LayerBackdrop = rememberLayerBackdrop()

@Composable
fun rememberSonidoLiquidState(): LiquidState = rememberLiquidState()

/**
 * Hardware RuntimeEffect / AGSL refraction requires Android 12+ (API 31)
 * with hardware acceleration and non-low-RAM hardware.
 */
@Composable
fun isDeviceGlassCapable(): Boolean {
    val view = LocalView.current
    if (view.isInEditMode) return false
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false
    if (!view.isHardwareAccelerated) return false
    val context = LocalContext.current
    val am = remember(context) {
        runCatching { context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager }.getOrNull()
    }
    return am?.isLowRamDevice != true
}

@Composable
fun isSonidoGpuGlassActive(): Boolean =
    LocalSonidoUiStyle.current == UiStyle.LIQUID_GLASS && isDeviceGlassCapable()

/** Marks a sibling source container whose rendered pixels are refracted by floating glass chrome. */
@Composable
fun Modifier.sonidoGlassSource(
    backdrop: LayerBackdrop?,
    liquidState: LiquidState?
): Modifier {
    val gpuActive = isSonidoGpuGlassActive()
    if (!gpuActive) return this
    var mod = this
    if (backdrop != null) mod = mod.layerBackdrop(backdrop)
    if (liquidState != null) mod = mod.liquefiable(liquidState)
    return mod
}

/**
 * Continuous smooth rounded geometry implementing CornerBasedShape cleanly so both
 * kyant0's SDF lens shader and Compose clip/highlight match exact corner curvature.
 */
fun SquircleShape(radius: Dp): CornerBasedShape = RoundedCornerShape(radius)

class SonidoGlassInteraction(private val scope: CoroutineScope) {
    private val pressSpec = spring(dampingRatio = 0.52f, stiffness = 320f, visibilityThreshold = 0.001f)
    private val anim = Animatable(0f, 0.001f)

    val pressProgress: Float get() = anim.value
    var touchPosition by mutableStateOf(Offset.Zero)
        private set

    suspend fun detectPress(pointer: PointerInputScope) = with(pointer) {
        inspectDragGestures(
            onDragStart = { down ->
                touchPosition = down.position
                scope.launch { anim.animateTo(1f, pressSpec) }
            },
            onDragEnd = { scope.launch { anim.animateTo(0f, pressSpec) } },
            onDragCancel = { scope.launch { anim.animateTo(0f, pressSpec) } }
        ) { change, _ ->
            touchPosition = change.position
        }
    }
}

@Composable
fun rememberSonidoGlassInteraction(): SonidoGlassInteraction {
    val scope = rememberCoroutineScope()
    return remember(scope) { SonidoGlassInteraction(scope) }
}

private fun lensSafeShape(shape: Shape): Shape =
    if (shape == RectangleShape) RoundedCornerShape(0.dp) else shape

/**
 * Floating GPU Liquid Glass modifier backed by kyant0:backdrop (blur + SDF lens +
 * specular Highlight) on Android 12+, with convex specular rim fallback on API 28-30.
 * Never place this inside the same Backdrop source container it reads from.
 */
@Composable
fun Modifier.sonidoLiquidGlass(
    backdrop: Backdrop?,
    shape: Shape = CircleShape,
    interactive: Boolean = true,
    pressedScale: Float = 1.05f,
    blurDp: Float = 14f,
    scrimAlpha: Float = 0.30f,
    tintColor: Color? = null,
    forceDark: Boolean = false
): Modifier {
    val s = LocalSonidoSurfaces.current
    val dark = forceDark || s.isDark
    val gpuActive = isSonidoGpuGlassActive() && backdrop != null
    val baseTint = tintColor ?: if (dark) Color.Black else Color.White

    if (!gpuActive) {
        val topFill = if (dark) Color(0x6E182030) else Color(0xD6FFFFFF)
        val botFill = if (dark) Color(0x520C1018) else Color(0xB8EEF2F8)
        val topBlended = if (tintColor != null && tintColor != Color.Unspecified) {
            Color(
                red = (topFill.red * 0.72f + tintColor.red * 0.28f),
                green = (topFill.green * 0.72f + tintColor.green * 0.28f),
                blue = (topFill.blue * 0.72f + tintColor.blue * 0.28f),
                alpha = topFill.alpha
            )
        } else topFill
        val botBlended = if (tintColor != null && tintColor != Color.Unspecified) {
            Color(
                red = (botFill.red * 0.76f + tintColor.red * 0.24f),
                green = (botFill.green * 0.76f + tintColor.green * 0.24f),
                blue = (botFill.blue * 0.76f + tintColor.blue * 0.24f),
                alpha = botFill.alpha
            )
        } else botFill
        val fallbackRim = Brush.linearGradient(
            0f to Color.White.copy(alpha = if (dark) 0.58f else 0.94f),
            0.35f to Color.White.copy(alpha = if (dark) 0.18f else 0.32f),
            1f to Color.White.copy(alpha = if (dark) 0.30f else 0.16f)
        )
        return this
            .clip(shape)
            .background(Brush.verticalGradient(listOf(topBlended, botBlended)))
            .border(0.9.dp, fallbackRim, shape)
    }

    val interaction = if (interactive) rememberSonidoGlassInteraction() else null

    return this
        .drawBackdrop(
            backdrop = backdrop,
            shape = { lensSafeShape(shape) },
            highlight = { Highlight.Default },
            shadow = { Shadow.Default },
            effects = {
                val press = interaction?.pressProgress ?: 0f
                colorControls(brightness = 0.03f, contrast = 1f, saturation = 1.12f)
                blur(((blurDp * 0.68f).coerceIn(5f, 11f) + 1.5f * press).dp.toPx())
                lens(
                    refractionHeight = size.minDimension / 6f + 1.5.dp.toPx() * press,
                    refractionAmount = size.minDimension / 2.2f,
                    depthEffect = false,
                    chromaticAberration = false
                )
            },
            onDrawSurface = {
                drawRect(baseTint.copy(alpha = scrimAlpha))
                val press = interaction?.pressProgress ?: 0f
                if (press > 0f) {
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(Color.White.copy(alpha = 0.18f * press), Color.Transparent),
                            center = interaction?.touchPosition ?: Offset(size.width / 2f, size.height / 2f),
                            radius = size.minDimension * 1.2f
                        ),
                        blendMode = BlendMode.Plus
                    )
                }
            },
            layerBlock = if (interaction != null) {
                {
                    val scale = lerp(1f, pressedScale, interaction.pressProgress)
                    scaleX = scale
                    scaleY = scale
                }
            } else null
        )
        .then(
            if (interaction != null) {
                Modifier.pointerInput(interaction) { interaction.detectPress(this) }
            } else Modifier
        )
}

/**
 * Optical upper-left specular convex lens highlight shared across floating capsules
 * and sliding navigation pills (inspired by LiquidBubbleHighlight).
 */
fun Modifier.sonidoBubbleHighlight(
    isDark: Boolean,
    cornerFraction: Float = 0.5f,
    cornerRadius: Dp? = null,
    intensity: () -> Float = { 1f }
): Modifier = drawWithCache {
    if (size.width <= 0f || size.height <= 0f) {
        onDrawWithContent { drawContent() }
    } else {
        val radius = (cornerRadius?.toPx() ?: (size.minDimension * cornerFraction.coerceIn(0f, 0.5f)))
            .coerceIn(0f, size.minDimension / 2f)
        val silhouette = Path().apply {
            addRoundRect(RoundRect(0f, 0f, size.width, size.height, CornerRadius(radius)))
        }
        val rimWidth = 0.75.dp.toPx().coerceAtMost(radius)
        val rimInset = rimWidth / 2f
        val rim = Path().apply {
            addRoundRect(
                RoundRect(
                    rimInset, rimInset,
                    size.width - rimInset, size.height - rimInset,
                    CornerRadius((radius - rimInset).coerceAtLeast(0f))
                )
            )
        }
        val rimStroke = Stroke(rimWidth)
        val oppositeStroke = Stroke(0.45.dp.toPx().coerceAtMost(radius))
        val broadShade = Stroke(5.dp.toPx().coerceAtMost(radius))
        val narrowShade = Stroke(1.5.dp.toPx().coerceAtMost(radius))

        val upperReflection = Brush.linearGradient(
            0f to Color.White.copy(alpha = if (isDark) 0.66f else 0.82f),
            0.26f to Color.White.copy(alpha = 0.28f),
            0.54f to Color.Transparent,
            1f to Color.Transparent,
            start = Offset.Zero,
            end = Offset(size.width * 0.78f, size.height)
        )
        val oppositeReflection = Brush.linearGradient(
            0f to Color.Transparent,
            0.65f to Color.Transparent,
            1f to Color.White.copy(alpha = if (isDark) 0.28f else 0.34f),
            start = Offset.Zero,
            end = Offset(size.width, size.height)
        )
        val lowerShade = Brush.verticalGradient(
            0f to Color.Transparent,
            0.55f to Color.Transparent,
            1f to Color.Black.copy(alpha = if (isDark) 0.14f else 0.08f),
            endY = size.height
        )
        val surfaceSheen = Brush.verticalGradient(
            0f to Color.White.copy(alpha = if (isDark) 0.06f else 0.05f),
            0.40f to Color.Transparent,
            1f to Color.White.copy(alpha = 0.014f),
            endY = size.height
        )

        onDrawWithContent {
            drawContent()
            val strength = intensity().coerceIn(0f, 1f)
            if (strength > 0f) {
                clipPath(silhouette) {
                    drawRect(surfaceSheen, alpha = strength)
                    drawPath(silhouette, lowerShade, alpha = strength * 0.45f, style = broadShade)
                    drawPath(silhouette, lowerShade, alpha = strength * 0.65f, style = narrowShade)
                    drawPath(rim, upperReflection, alpha = strength, style = rimStroke)
                    drawPath(rim, oppositeReflection, alpha = strength, style = oppositeStroke)
                }
            }
        }
    }
}

private suspend fun PointerInputScope.inspectDragGestures(
    onDragStart: (down: PointerInputChange) -> Unit = {},
    onDragEnd: (change: PointerInputChange) -> Unit = {},
    onDragCancel: () -> Unit = {},
    onDrag: (change: PointerInputChange, dragAmount: Offset) -> Unit
) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val down = awaitFirstDown(requireUnconsumed = false)
        onDragStart(down)
        onDrag(down, Offset.Zero)
        val upEvent = drag(pointerId = down.id) { onDrag(it, it.positionChange()) }
        if (upEvent == null) onDragCancel() else onDragEnd(upEvent)
    }
}

private suspend inline fun AwaitPointerEventScope.drag(
    pointerId: PointerId,
    onDrag: (PointerInputChange) -> Unit
): PointerInputChange? {
    val isUp = currentEvent.changes.fastFirstOrNull { it.id == pointerId }?.pressed != true
    if (isUp) return null
    var pointer = pointerId
    while (true) {
        val change = awaitDragOrUp(pointer) ?: return null
        if (change.isConsumed) return null
        if (change.changedToUpIgnoreConsumed()) return change
        onDrag(change)
        pointer = change.id
    }
}

private suspend inline fun AwaitPointerEventScope.awaitDragOrUp(pointerId: PointerId): PointerInputChange? {
    var pointer = pointerId
    while (true) {
        val event = awaitPointerEvent()
        val dragEvent = event.changes.fastFirstOrNull { it.id == pointer } ?: return null
        if (dragEvent.changedToUpIgnoreConsumed()) {
            val otherDown = event.changes.fastFirstOrNull { it.pressed }
            if (otherDown == null) return dragEvent else pointer = otherDown.id
        } else if (dragEvent.previousPosition != dragEvent.position) {
            return dragEvent
        }
    }
}
