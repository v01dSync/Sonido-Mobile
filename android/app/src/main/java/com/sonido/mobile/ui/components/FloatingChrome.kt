package com.sonido.mobile.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sonido.mobile.data.UiStyle
import com.sonido.mobile.ui.theme.LocalSonidoBackdrop
import com.sonido.mobile.ui.theme.LocalSonidoLiquidState
import com.sonido.mobile.ui.theme.LocalSonidoSurfaces
import com.sonido.mobile.ui.theme.LocalSonidoUiStyle
import com.sonido.mobile.ui.theme.SonidoColors
import com.sonido.mobile.ui.theme.SquircleShape
import com.sonido.mobile.ui.theme.isSonidoGpuGlassActive
import com.sonido.mobile.ui.theme.sonidoBubbleHighlight
import com.sonido.mobile.ui.theme.sonidoLiquidGlass
import com.sonido.mobile.ui.theme.toComposeColor
import io.github.fletchmckee.liquid.liquefiable
import io.github.fletchmckee.liquid.liquid
import io.github.fletchmckee.liquid.rememberLiquidState
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.runtime.collectAsState
import uniffi.sonido_core.ColorPalette
import uniffi.sonido_core.PlaybackSnapshot
import kotlin.math.abs
import kotlin.math.roundToInt

enum class MainTab(val label: String, val icon: ImageVector) {
    FEED("Feed", Icons.Rounded.Home),
    LIBRARY("Library", Icons.Rounded.LibraryMusic),
    AUTOEQ("AutoEQ", Icons.Rounded.Equalizer),
    SETTINGS("Settings", Icons.Rounded.Settings)
}

@Composable
fun FloatingBottomChrome(
    currentTab: MainTab,
    playback: PlaybackSnapshot,
    positionMsFlow: StateFlow<Long>,
    palette: ColorPalette,
    isDarkSurface: Boolean,
    onSelectTab: (MainTab) -> Unit,
    onOpenNowPlaying: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val uiStyle = LocalSonidoUiStyle.current
    if (uiStyle == UiStyle.SOLID_EXPRESSIVE) {
        SolidExpressiveBottomChrome(
            currentTab = currentTab,
            playback = playback,
            positionMsFlow = positionMsFlow,
            palette = palette,
            isDarkSurface = isDarkSurface,
            onSelectTab = onSelectTab,
            onOpenNowPlaying = onOpenNowPlaying,
            onTogglePlayPause = onTogglePlayPause,
            onNext = onNext,
            modifier = modifier
        )
    } else {
        LiquidGlassBottomChrome(
            currentTab = currentTab,
            playback = playback,
            positionMsFlow = positionMsFlow,
            palette = palette,
            isDarkSurface = isDarkSurface,
            onSelectTab = onSelectTab,
            onOpenNowPlaying = onOpenNowPlaying,
            onTogglePlayPause = onTogglePlayPause,
            onNext = onNext,
            onPrevious = onPrevious,
            modifier = modifier
        )
    }
}

@Composable
private fun LiquidGlassBottomChrome(
    currentTab: MainTab,
    playback: PlaybackSnapshot,
    positionMsFlow: StateFlow<Long>,
    palette: ColorPalette,
    isDarkSurface: Boolean,
    onSelectTab: (MainTab) -> Unit,
    onOpenNowPlaying: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val track = playback.currentTrack
    val backdrop = LocalSonidoBackdrop.current
    val pageLiquidState = LocalSonidoLiquidState.current
    val gpuActive = isSonidoGpuGlassActive()
    val paletteAccent = palette.accent.toComposeColor()
    val palettePrimary = palette.primary.toComposeColor()

    val primaryInk = if (isDarkSurface) Color.White else SonidoColors.InkDark
    val mutedInk = if (isDarkSurface) Color(0xFFB0BACB) else SonidoColors.InkMuted
    val edgeFadeColor = if (isDarkSurface) Color(0xFF04060A) else SonidoColors.LightCanvas

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    0.0f to Color.Transparent,
                    0.78f to Color.Transparent,
                    1.0f to edgeFadeColor.copy(alpha = 0.28f)
                )
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            if (track != null) {
                var swipeX by remember { mutableFloatStateOf(0f) }
                val miniShape = CircleShape

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .shadow(18.dp, miniShape, clip = false, ambientColor = Color(0x40000000))
                        .sonidoLiquidGlass(
                            backdrop = backdrop,
                            shape = miniShape,
                            interactive = true,
                            pressedScale = 1.015f,
                            blurDp = 16f,
                            scrimAlpha = if (isDarkSurface) 0.24f else 0.22f,
                            tintColor = if (isDarkSurface) lerp(Color(0xFF101622), palettePrimary, 0.34f) else Color.White,
                            forceDark = isDarkSurface
                        )
                        .sonidoBubbleHighlight(isDark = isDarkSurface, cornerFraction = 0.5f)
                        .clip(miniShape)
                        .pointerInput(track.id) {
                            detectHorizontalDragGestures(
                                onDragStart = { swipeX = 0f },
                                onHorizontalDrag = { _, dragAmount -> swipeX += dragAmount },
                                onDragEnd = {
                                    if (swipeX < -68f) onNext()
                                    else if (swipeX > 68f) onPrevious?.invoke()
                                    swipeX = 0f
                                },
                                onDragCancel = { swipeX = 0f }
                            )
                        }
                        .clickable { onOpenNowPlaying() }
                ) {
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 8.dp, end = 10.dp, top = 7.dp, bottom = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CoverArt(
                                coverUrl = track.coverUrl,
                                coverDataUrl = track.coverDataUrl,
                                size = 44.dp,
                                cornerRadius = 22.dp
                            )
                            Spacer(modifier = Modifier.width(11.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = track.title,
                                        color = primaryInk,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (playback.isPlaying) {
                                        EqualizerBarsIndicator(
                                            isPlaying = true,
                                            color = if (isDarkSurface) SonidoColors.AcidLime else SonidoColors.HomeTeal
                                        )
                                    }
                                }
                                Text(
                                    text = track.artist,
                                    color = mutedInk,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Box(
                                modifier = Modifier
                                    .size(37.dp)
                                    .clip(CircleShape)
                                    .background(if (isDarkSurface) Color(0x30FFFFFF) else SonidoColors.HomeTeal)
                                    .border(
                                        width = 0.85.dp,
                                        color = if (isDarkSurface) Color(0x66FFFFFF) else Color.Transparent,
                                        shape = CircleShape
                                    )
                                    .clickable { onTogglePlayPause() },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = "Play/Pause",
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            IconButton(
                                onClick = onNext,
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.SkipNext,
                                    contentDescription = "Next",
                                    tint = primaryInk,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }

                        // Inset luminous progress hairline (collects positionMsFlow locally without invalidating nav/backdrop)
                        MiniPlayerGlassProgressLine(
                            positionMsFlow = positionMsFlow,
                            durationMs = playback.durationMs.toLong().coerceAtLeast(1L),
                            isDarkSurface = isDarkSurface,
                            paletteAccent = paletteAccent
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                    }
                }
            }

            // Fluid Sliding-Lens Navigation Capsule (LastWave LiquidNavigationBar pattern)
            LiquidSlidingNavigationBar(
                tabs = MainTab.entries,
                selectedTab = currentTab,
                isDarkSurface = isDarkSurface,
                gpuActive = gpuActive,
                pageLiquidState = pageLiquidState,
                onSelectTab = onSelectTab
            )
        }
    }
}

@Composable
private fun LiquidSlidingNavigationBar(
    tabs: List<MainTab>,
    selectedTab: MainTab,
    isDarkSurface: Boolean,
    gpuActive: Boolean,
    pageLiquidState: io.github.fletchmckee.liquid.LiquidState?,
    onSelectTab: (MainTab) -> Unit
) {
    val count = tabs.size
    val selectedIndex = tabs.indexOf(selectedTab).coerceAtLeast(0)
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val density = LocalDensity.current
    val railState = rememberLiquidState()

    val selectedState by rememberUpdatedState(selectedIndex)
    val onSelectState by rememberUpdatedState(onSelectTab)
    val visualStart = if (isRtl) (count - 1 - selectedIndex).toFloat() else selectedIndex.toFloat()

    val settledPosition = remember(count, isRtl) { Animatable(visualStart) }
    val trailingPosition = remember(count, isRtl) { Animatable(visualStart) }
    var captionIndex by remember { mutableIntStateOf(selectedIndex) }
    var pressed by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    var touchPosition by remember { mutableFloatStateOf(visualStart) }
    var touchY by remember { mutableFloatStateOf(0f) }

    val lensScaleFactor by animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.52f, stiffness = 360f),
        label = "lensLift"
    )

    LaunchedEffect(selectedIndex, isRtl) {
        captionIndex = selectedIndex
        val target = if (isRtl) (count - 1 - selectedIndex).toFloat() else selectedIndex.toFloat()
        settledPosition.animateTo(target, spring(dampingRatio = 0.72f, stiffness = 380f))
        trailingPosition.animateTo(target, spring(dampingRatio = 0.85f, stiffness = 240f))
    }

    LaunchedEffect(Unit) {
        snapshotFlow { pressed }
            .collectLatest { isPressed ->
                if (!isPressed && dragging) {
                    val targetIdx = if (isRtl) {
                        (count - 1 - touchPosition.roundToInt()).coerceIn(0, count - 1)
                    } else {
                        touchPosition.roundToInt().coerceIn(0, count - 1)
                    }
                    onSelectState(tabs[targetIdx])
                    dragging = false
                }
            }
    }

    fun currentPosition(): Float = if (pressed && dragging) touchPosition else settledPosition.value

    val neutralInk = if (isDarkSurface) Color(0xFFD6DDE9) else Color(0xFF334155)
    val activeInk = if (isDarkSurface) Color.White else SonidoColors.InkDark
    val railTint = if (isDarkSurface) Color(0xFF10131B).copy(alpha = 0.42f) else Color.White.copy(alpha = 0.56f)
    val backdrop = LocalSonidoBackdrop.current

    BoxWithConstraints(
        modifier = Modifier
            .widthIn(max = 380.dp)
            .fillMaxWidth()
            .height(62.dp)
            .shadow(16.dp, CircleShape, clip = false, ambientColor = Color(0x38000000))
            .then(
                if (gpuActive && pageLiquidState != null) {
                    Modifier.liquid(pageLiquidState) {
                        shape = CircleShape
                        frost = 12.dp
                        refraction = 0.08f
                        curve = 0.14f
                        edge = 0.015f
                        saturation = 1.15f
                        dispersion = 0.014f
                        tint = railTint
                    }
                } else {
                    Modifier.sonidoLiquidGlass(
                        backdrop = backdrop,
                        shape = CircleShape,
                        interactive = false,
                        blurDp = 14f,
                        scrimAlpha = if (isDarkSurface) 0.28f else 0.46f,
                        tintColor = if (isDarkSurface) Color(0xFF101522) else Color.White,
                        forceDark = isDarkSurface
                    )
                }
            )
            .sonidoBubbleHighlight(isDark = isDarkSurface, cornerFraction = 0.5f) { 0.85f }
            .clip(CircleShape)
            .padding(4.dp)
    ) {
        val tabPx = with(density) { (maxWidth / count).toPx() }
        val lensWidth = (maxWidth / count) - 2.dp
        val lensPx = with(density) { lensWidth.toPx() }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .selectableGroup()
                .pointerInput(count, isRtl, tabPx) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        pressed = true
                        var hasDragged = false
                        touchPosition = (down.position.x / tabPx).coerceIn(0f, (count - 1).toFloat())
                        touchY = ((down.position.y / size.height.toFloat()) - 0.5f).coerceIn(-0.5f, 0.5f)
                        try {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) break
                                val dx = abs(change.position.x - down.position.x)
                                if (dx > viewConfiguration.touchSlop) {
                                    hasDragged = true
                                    dragging = true
                                }
                                if (hasDragged) {
                                    change.consume()
                                    val pos = (change.position.x / tabPx).coerceIn(0f, (count - 1).toFloat())
                                    touchPosition = pos
                                    touchY = ((change.position.y / size.height.toFloat()) - 0.5f).coerceIn(-0.5f, 0.5f)
                                    val hoverIdx = if (isRtl) {
                                        (count - 1 - pos.roundToInt()).coerceIn(0, count - 1)
                                    } else {
                                        pos.roundToInt().coerceIn(0, count - 1)
                                    }
                                    captionIndex = hoverIdx
                                    if (hoverIdx != selectedState) onSelectState(tabs[hoverIdx])
                                }
                            }
                        } finally {
                            pressed = false
                            touchY = 0f
                        }
                    }
                }
        ) {
            val flow = abs(currentPosition() - trailingPosition.value).coerceIn(0f, 1f)

            @Composable
            fun SlidingLensPill() {
                Box(
                    modifier = Modifier
                        .align(AbsoluteAlignment.TopLeft)
                        .absoluteOffset {
                            IntOffset((currentPosition() * tabPx + (tabPx - lensPx) / 2f).roundToInt(), 0)
                        }
                        .width(lensWidth)
                        .fillMaxHeight()
                        .graphicsLayer {
                            val s = 1f + lensScaleFactor * (0.06f + 0.018f * flow)
                            scaleX = s
                            scaleY = s
                            translationY = (-1.dp.toPx() + touchY * 3.dp.toPx()) * lensScaleFactor
                            shape = CircleShape
                            clip = false
                            shadowElevation = 2.dp.toPx() + 3.dp.toPx() * lensScaleFactor
                        }
                        .then(
                            if (gpuActive) {
                                Modifier.liquid(railState) {
                                    shape = CircleShape
                                    frost = 0.dp
                                    refraction = 0.08f + 0.36f * lensScaleFactor
                                    curve = 0.04f + 0.16f * lensScaleFactor
                                    edge = 0.012f + 0.023f * lensScaleFactor
                                    dispersion = 0.14f * lensScaleFactor
                                    saturation = 1.12f
                                    tint = Color.White.copy(alpha = if (isDarkSurface) 0.14f else 0.22f)
                                }
                            } else {
                                Modifier
                                    .clip(CircleShape)
                                    .background(
                                        Brush.verticalGradient(
                                            if (isDarkSurface) {
                                                listOf(Color(0x3CFFFFFF), Color(0x1CFFFFFF))
                                            } else {
                                                listOf(Color(0xD8FFFFFF), Color(0x98E2E8F0))
                                            }
                                        )
                                    )
                            }
                        )
                        .sonidoBubbleHighlight(isDark = isDarkSurface) { if (gpuActive) (0.35f + 0.65f * lensScaleFactor) else 0.90f }
                )
            }

            if (!gpuActive) {
                SlidingLensPill()
            }

            // Stationary icon/label layer sampled by the fluid sliding lens
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (gpuActive) Modifier.liquefiable(railState) else Modifier),
                verticalAlignment = Alignment.CenterVertically
            ) {
                tabs.forEachIndexed { idx, tab ->
                    val isSel = idx == selectedIndex
                    val tint = if (isSel) activeInk else neutralInk
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .selectable(
                                selected = isSel,
                                onClick = { onSelectTab(tab) },
                                role = Role.Tab,
                                interactionSource = remember(idx) { MutableInteractionSource() },
                                indication = null
                            ),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = tab.label,
                            tint = tint,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.height(1.dp))
                        Text(
                            text = tab.label,
                            color = tint,
                            fontSize = 10.sp,
                            fontWeight = if (idx == captionIndex || isSel) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (gpuActive) {
                SlidingLensPill()
            }
        }
    }
}

@Composable
private fun MiniPlayerGlassProgressLine(
    positionMsFlow: StateFlow<Long>,
    durationMs: Long,
    isDarkSurface: Boolean,
    paletteAccent: Color
) {
    val posMs by positionMsFlow.collectAsState()
    val progress = (posMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 22.dp)
            .height(2.5.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = if (isDarkSurface) 0.12f else 0.18f))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(progress)
                .height(2.5.dp)
                .clip(CircleShape)
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            if (isDarkSurface) Color.White else SonidoColors.HomeTeal,
                            lerp(paletteAccent, Color.White, 0.45f)
                        )
                    )
                )
        )
    }
}

@Composable
private fun SolidExpressiveBottomChrome(
    currentTab: MainTab,
    playback: PlaybackSnapshot,
    positionMsFlow: StateFlow<Long>,
    palette: ColorPalette,
    isDarkSurface: Boolean,
    onSelectTab: (MainTab) -> Unit,
    onOpenNowPlaying: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier
) {
    val surfaces = LocalSonidoSurfaces.current
    val track = playback.currentTrack
    val coverPrimary = palette.primary.toComposeColor()

    val barBg = if (isDarkSurface) Color(0xFF141511) else Color(0xFFEEEAE0)
    val miniBg = if (isDarkSurface) {
        lerp(Color(0xFF282B20), coverPrimary, 0.28f)
    } else {
        Color(0xFFE5DFD2)
    }
    val playBtnBg = if (isDarkSurface) SonidoColors.SolidOliveLime else Color(0xFF2E3323)
    val playBtnInk = if (isDarkSurface) Color(0xFF15180E) else Color.White
    val activePillBg = if (isDarkSurface) Color(0xFF333A22) else Color(0xFFD6DEC2)

    Column(modifier = modifier.fillMaxWidth()) {
        if (track != null) {
            val miniShape = CircleShape
            val durationMs = playback.durationMs.toLong().coerceAtLeast(1L)
            Box(
                modifier = Modifier
                    .padding(horizontal = 12.dp, vertical = 7.dp)
                    .fillMaxWidth()
                    .shadow(14.dp, miniShape, ambientColor = Color(0x55000000))
                    .clip(miniShape)
                    .background(miniBg)
                    .clickable { onOpenNowPlaying() }
            ) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 8.dp, end = 10.dp, top = 7.dp, bottom = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CoverArt(
                            coverUrl = track.coverUrl,
                            coverDataUrl = track.coverDataUrl,
                            size = 44.dp,
                            cornerRadius = 22.dp
                        )
                        Spacer(modifier = Modifier.width(11.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = track.title,
                                color = if (isDarkSurface) Color.White else SonidoColors.InkDark,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = track.artist,
                                color = if (isDarkSurface) Color(0xFFCED2C4) else Color(0xFF56594E),
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(13.dp))
                                .background(playBtnBg)
                                .clickable { onTogglePlayPause() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = "Play/Pause",
                                tint = playBtnInk,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        IconButton(
                            onClick = onNext,
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SkipNext,
                                contentDescription = "Next",
                                tint = if (isDarkSurface) Color.White else SonidoColors.InkDark,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    MiniPlayerSolidProgressLine(
                        positionMsFlow = positionMsFlow,
                        durationMs = durationMs,
                        barColor = playBtnBg,
                        trackColor = Color.White.copy(alpha = 0.14f)
                    )
                }
            }
        }

        // Solid matte Material 3 Expressive bottom bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(barBg)
                .navigationBarsPadding()
                .padding(horizontal = 10.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            MainTab.entries.forEach { tab ->
                val selected = tab == currentTab
                val itemColor = when {
                    selected && isDarkSurface -> Color.White
                    selected -> SonidoColors.InkDark
                    else -> surfaces.inkMuted
                }
                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onSelectTab(tab) }
                        .padding(horizontal = 12.dp, vertical = 3.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (selected) activePillBg else Color.Transparent)
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = tab.label,
                            tint = itemColor,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Text(
                        text = tab.label,
                        color = itemColor,
                        fontSize = 11.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun MiniPlayerSolidProgressLine(
    positionMsFlow: StateFlow<Long>,
    durationMs: Long,
    barColor: Color,
    trackColor: Color
) {
    val posMs by positionMsFlow.collectAsState()
    val progress = (posMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    LinearProgressIndicator(
        progress = { progress },
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .height(2.5.dp)
            .clip(CircleShape),
        color = barColor,
        trackColor = trackColor
    )
    Spacer(modifier = Modifier.height(4.dp))
}
