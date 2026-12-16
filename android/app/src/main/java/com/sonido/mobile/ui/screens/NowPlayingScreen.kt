package com.sonido.mobile.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode as AnimRepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AllInclusive
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.ColorUtils
import com.kyant.backdrop.Backdrop
import com.sonido.mobile.data.RepeatMode
import com.sonido.mobile.data.UiStyle
import com.sonido.mobile.ui.components.CoverArt
import com.sonido.mobile.ui.components.EqualizerBarsIndicator
import com.sonido.mobile.ui.components.formatDurationMs
import com.sonido.mobile.ui.theme.LocalSonidoUiStyle
import com.sonido.mobile.ui.theme.SonidoColors
import com.sonido.mobile.ui.theme.SquircleShape
import com.sonido.mobile.ui.theme.rememberSonidoLayerBackdrop
import com.sonido.mobile.ui.theme.sonidoBubbleHighlight
import com.sonido.mobile.ui.theme.sonidoGlassSource
import com.sonido.mobile.ui.theme.sonidoLiquidGlass
import com.sonido.mobile.ui.theme.toComposeColor
import kotlinx.coroutines.flow.StateFlow
import uniffi.sonido_core.AudioFrame
import uniffi.sonido_core.ColorPalette
import uniffi.sonido_core.EqStateResponse
import uniffi.sonido_core.LyricLine
import uniffi.sonido_core.LyricsTrack
import uniffi.sonido_core.PlaybackSnapshot
import uniffi.sonido_core.TrackInfo
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.sin

private fun formatCompactQuality(playback: PlaybackSnapshot): String {
    val raw = playback.audioQuality?.trim().orEmpty()
    if (raw.isNotEmpty()) {
        val cleaned = raw.replace(Regex("\\s*\\([^)]*\\)"), "").trim()
        if (cleaned.isNotEmpty()) return cleaned
    }
    val khz = playback.sampleRate.toInt() / 1000f
    val khzLabel = if (khz % 1f == 0f) "${khz.toInt()} kHz" else "%.1f kHz".format(khz)
    return "Hi-Res · $khzLabel"
}

private fun enrichCoverColor(color: Color, targetSat: Float, targetLightness: Float): Color {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(color.toArgb(), hsl)
    hsl[1] = max(hsl[1], targetSat).coerceIn(0.35f, 0.92f)
    hsl[2] = targetLightness.coerceIn(0.10f, 0.85f)
    return Color(ColorUtils.HSLToColor(hsl))
}

@Composable
fun NowPlayingScreen(
    playback: PlaybackSnapshot,
    positionMsFlow: StateFlow<Long>,
    audioFrameFlow: StateFlow<AudioFrame?>,
    palette: ColorPalette,
    lyrics: LyricsTrack?,
    lyricsOffsetMs: Long = 0L,
    romanizeLyrics: Boolean = false,
    eqState: EqStateResponse,
    isLiked: Boolean,
    shuffleEnabled: Boolean,
    repeatMode: RepeatMode,
    autoAddEnabled: Boolean,
    isForeground: Boolean = true,
    queueLabel: String,
    onCollapse: () -> Unit,
    onOpenMenu: (TrackInfo) -> Unit,
    onToggleLike: (TrackInfo) -> Unit,
    onOpenLyrics: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenCinema: () -> Unit,
    onOpenAutoEq: () -> Unit,
    onSeek: (Long) -> Unit,
    onTogglePlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onToggleShuffle: () -> Unit,
    onToggleAutoAdd: () -> Unit,
    onCycleRepeat: () -> Unit
) {
    val uiStyle = LocalSonidoUiStyle.current
    var showSignalPath by remember { mutableStateOf(false) }

    if (uiStyle == UiStyle.SOLID_EXPRESSIVE) {
        SolidNowPlayingContent(
            playback = playback,
            positionMsFlow = positionMsFlow,
            palette = palette,
            lyrics = lyrics,
            lyricsOffsetMs = lyricsOffsetMs,
            romanizeLyrics = romanizeLyrics,
            isLiked = isLiked,
            shuffleEnabled = shuffleEnabled,
            repeatMode = repeatMode,
            autoAddEnabled = autoAddEnabled,
            isForeground = isForeground,
            queueLabel = queueLabel,
            onCollapse = onCollapse,
            onOpenMenu = onOpenMenu,
            onToggleLike = onToggleLike,
            onOpenLyrics = onOpenLyrics,
            onOpenQueue = onOpenQueue,
            onOpenCinema = onOpenCinema,
            onOpenSignalPath = { showSignalPath = true },
            onSeek = onSeek,
            onTogglePlayPause = onTogglePlayPause,
            onPrevious = onPrevious,
            onNext = onNext,
            onToggleShuffle = onToggleShuffle,
            onToggleAutoAdd = onToggleAutoAdd,
            onCycleRepeat = onCycleRepeat
        )
    } else {
        GlassNowPlayingContent(
            playback = playback,
            positionMsFlow = positionMsFlow,
            audioFrameFlow = audioFrameFlow,
            palette = palette,
            lyrics = lyrics,
            lyricsOffsetMs = lyricsOffsetMs,
            romanizeLyrics = romanizeLyrics,
            isLiked = isLiked,
            shuffleEnabled = shuffleEnabled,
            repeatMode = repeatMode,
            autoAddEnabled = autoAddEnabled,
            isForeground = isForeground,
            queueLabel = queueLabel,
            onCollapse = onCollapse,
            onOpenMenu = onOpenMenu,
            onToggleLike = onToggleLike,
            onOpenLyrics = onOpenLyrics,
            onOpenQueue = onOpenQueue,
            onOpenCinema = onOpenCinema,
            onOpenSignalPath = { showSignalPath = true },
            onSeek = onSeek,
            onTogglePlayPause = onTogglePlayPause,
            onPrevious = onPrevious,
            onNext = onNext,
            onToggleShuffle = onToggleShuffle,
            onToggleAutoAdd = onToggleAutoAdd,
            onCycleRepeat = onCycleRepeat
        )
    }

    if (showSignalPath && playback.currentTrack != null) {
        val currentFrame by audioFrameFlow.collectAsState()
        SignalPathInspectorSheet(
            playback = playback,
            eqState = eqState,
            audioFrame = currentFrame,
            palette = palette,
            onDismiss = { showSignalPath = false },
            onOpenAutoEq = {
                showSignalPath = false
                onOpenAutoEq()
            }
        )
    }
}

@Composable
private fun GlassNowPlayingContent(
    playback: PlaybackSnapshot,
    positionMsFlow: StateFlow<Long>,
    audioFrameFlow: StateFlow<AudioFrame?>,
    palette: ColorPalette,
    lyrics: LyricsTrack?,
    lyricsOffsetMs: Long = 0L,
    romanizeLyrics: Boolean = false,
    isLiked: Boolean,
    shuffleEnabled: Boolean,
    repeatMode: RepeatMode,
    autoAddEnabled: Boolean,
    isForeground: Boolean = true,
    queueLabel: String,
    onCollapse: () -> Unit,
    onOpenMenu: (TrackInfo) -> Unit,
    onToggleLike: (TrackInfo) -> Unit,
    onOpenLyrics: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenCinema: () -> Unit,
    onOpenSignalPath: () -> Unit,
    onSeek: (Long) -> Unit,
    onTogglePlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onToggleShuffle: () -> Unit,
    onToggleAutoAdd: () -> Unit,
    onCycleRepeat: () -> Unit
) {
    val track = playback.currentTrack ?: return
    val coverAccent = enrichCoverColor(palette.accent.toComposeColor(), targetSat = 0.74f, targetLightness = 0.62f)
    val glowTint = enrichCoverColor(palette.primary.toComposeColor(), targetSat = 0.64f, targetLightness = 0.22f)

    val durationMs = playback.durationMs.toLong().coerceAtLeast(1L)
    val lyricsLines = lyrics?.lines ?: emptyList()
    val hasSyncedLyrics = lyricsLines.isNotEmpty() &&
        (lyrics?.syncMode == "word" || lyrics?.syncMode == "line")
    var inlineLyricsPeek by remember(track.id) { mutableStateOf(false) }

    var swipeAccum by remember { mutableFloatStateOf(0f) }
    val npBackdrop = rememberSonidoLayerBackdrop()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF04060A))
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragStart = { swipeAccum = 0f },
                    onVerticalDrag = { _, dragAmount -> swipeAccum += dragAmount },
                    onDragEnd = {
                        if (swipeAccum < -65f) {
                            onOpenQueue()
                        } else if (swipeAccum > 130f) {
                            onCollapse()
                        }
                        swipeAccum = 0f
                    },
                    onDragCancel = { swipeAccum = 0f }
                )
            }
    ) {
        // Static captured backdrop source sibling (never invalidated by 60Hz position ticks)
        val lowerObsidian = lerp(Color(0xFF040508), glowTint, 0.28f)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to lerp(Color(0xFF0D1119), glowTint, 0.45f),
                        0.55f to lowerObsidian,
                        1.0f to Color(0xFF030407)
                    )
                )
                .sonidoGlassSource(npBackdrop, null)
        ) {
            // Full-bleed edge-to-edge top hero artwork melting seamlessly into dark lower canvas
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.57f)
                    .align(Alignment.TopCenter)
            ) {
                CoverArt(
                    coverUrl = track.coverUrl,
                    coverDataUrl = track.coverDataUrl,
                    size = 900.dp,
                    cornerRadius = 0.dp,
                    modifier = Modifier.fillMaxSize()
                )
                // Feathered top + smooth bottom fade so cover art never has a hard border
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0.0f to Color(0x8E040508),
                                0.22f to Color.Transparent,
                                0.56f to Color.Transparent,
                                0.84f to lowerObsidian.copy(alpha = 0.78f),
                                1.0f to lowerObsidian
                            )
                        )
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top floating glass bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircleGlassButton(
                    icon = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = "Collapse",
                    backdrop = npBackdrop,
                    onClick = onCollapse
                )
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (playback.isPlaying) {
                            EqualizerBarsIndicator(isPlaying = true, color = coverAccent)
                        }
                        Text(
                            text = "NOW PLAYING",
                            color = Color.White.copy(alpha = 0.90f),
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.6.sp
                        )
                    }
                    if (queueLabel.isNotBlank()) {
                        Text(
                            text = queueLabel,
                            color = Color.White.copy(alpha = 0.68f),
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CircleGlassButton(
                        icon = Icons.Rounded.AllInclusive,
                        contentDescription = "Auto-Add",
                        tint = if (autoAddEnabled) coverAccent else Color.White.copy(alpha = 0.86f),
                        highlighted = autoAddEnabled,
                        backdrop = npBackdrop,
                        onClick = onToggleAutoAdd
                    )
                    CircleGlassButton(
                        icon = Icons.Rounded.MoreHoriz,
                        contentDescription = "Options",
                        backdrop = npBackdrop,
                        onClick = { onOpenMenu(track) }
                    )
                }
            }

            // Open Hero Stage over full-bleed artwork (tap to toggle Inline Synced Lyrics Peek!)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clickable(
                        indication = null,
                        interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                    ) {
                        if (lyricsLines.isNotEmpty()) inlineLyricsPeek = !inlineLyricsPeek else onOpenLyrics()
                    },
                contentAlignment = Alignment.BottomCenter
            ) {
                AnimatedContent(
                    targetState = inlineLyricsPeek && lyricsLines.isNotEmpty(),
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "heroLyricsToggle"
                ) { showPeek ->
                    if (!showPeek) {
                        ActiveFloatingLyricText(
                            lyricsLines = lyricsLines,
                            hasSyncedLyrics = hasSyncedLyrics,
                            positionMsFlow = positionMsFlow,
                            npBackdrop = npBackdrop
                        )
                    } else {
                        InlineLyricsPeekCard(
                            trackId = track.id,
                            lyrics = lyrics,
                            positionMsFlow = positionMsFlow,
                            isPlaying = playback.isPlaying && isForeground,
                            offsetMs = lyricsOffsetMs,
                            romanizeEnabled = romanizeLyrics,
                            accentColor = coverAccent,
                            npBackdrop = npBackdrop,
                            isSolid = false,
                            onClosePeek = { inlineLyricsPeek = false },
                            onOpenLyrics = onOpenLyrics
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Bold Track Info + Glass Heart & Quote Circles
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = track.title,
                            color = Color.White,
                            fontSize = 25.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = track.artist,
                            color = Color.White.copy(alpha = 0.78f),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircleGlassButton(
                            icon = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            tint = if (isLiked) Color(0xFFFF375F) else Color.White,
                            highlighted = isLiked,
                            contentDescription = "Favorite",
                            backdrop = npBackdrop,
                            onClick = { onToggleLike(track) }
                        )
                        CircleGlassButton(
                            icon = Icons.Rounded.FormatQuote,
                            tint = Color.White,
                            highlighted = hasSyncedLyrics,
                            contentDescription = "Lyrics",
                            backdrop = npBackdrop,
                            onClick = onOpenLyrics
                        )
                    }
                }

                // Scoped wave progress section (only this leaf recomposes at 60Hz during playback)
                GlassWaveProgressSection(
                    positionMsFlow = positionMsFlow,
                    durationMs = durationMs,
                    isPlaying = playback.isPlaying,
                    isForeground = isForeground,
                    audioFrameFlow = audioFrameFlow,
                    accentColor = coverAccent,
                    onSeek = onSeek
                )

                // Compact Glass Signal Path Pill
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    Row(
                        modifier = Modifier
                            .sonidoLiquidGlass(
                                backdrop = npBackdrop,
                                shape = CircleShape,
                                interactive = true,
                                pressedScale = 1.03f,
                                blurDp = 12f,
                                scrimAlpha = 0.30f,
                                forceDark = true
                            )
                            .sonidoBubbleHighlight(isDark = true, cornerFraction = 0.5f)
                            .clickable { onOpenSignalPath() }
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(Icons.Rounded.GraphicEq, null, tint = coverAccent, modifier = Modifier.size(14.dp))
                        Text(
                            text = formatCompactQuality(playback),
                            color = Color.White,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Icon(
                            Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            null,
                            tint = Color.White.copy(alpha = 0.72f),
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }

                // Liquid Glass Transport Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GlassTransportCircle(
                        icon = Icons.Rounded.SkipPrevious,
                        contentDescription = "Previous",
                        backdrop = npBackdrop,
                        onClick = onPrevious
                    )

                    Spacer(modifier = Modifier.width(16.dp))

                    // Signature Frosted Glass Play/Pause Capsule ("|| Pause")
                    val playShape = SquircleShape(24.dp)
                    Row(
                        modifier = Modifier
                            .width(152.dp)
                            .height(56.dp)
                            .sonidoLiquidGlass(
                                backdrop = npBackdrop,
                                shape = playShape,
                                interactive = true,
                                pressedScale = 1.04f,
                                blurDp = 16f,
                                scrimAlpha = 0.36f,
                                tintColor = coverAccent.copy(alpha = 0.14f),
                                forceDark = true
                            )
                            .sonidoBubbleHighlight(isDark = true, cornerRadius = 24.dp)
                            .clickable { onTogglePlayPause() },
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (playback.isPlaying) "Pause" else "Play",
                            tint = Color.White,
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (playback.isPlaying) "Pause" else "Play",
                            color = Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Spacer(modifier = Modifier.width(16.dp))

                    GlassTransportCircle(
                        icon = Icons.Rounded.SkipNext,
                        contentDescription = "Next",
                        backdrop = npBackdrop,
                        onClick = onNext
                    )
                }

                // Bottom 3 separated Frosted Glass Pills — single centered icon each!
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GlassBottomPill(
                        modifier = Modifier.weight(1f),
                        active = shuffleEnabled,
                        accentTint = coverAccent,
                        backdrop = npBackdrop,
                        onClick = onToggleShuffle
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Shuffle,
                            contentDescription = "Shuffle",
                            tint = if (shuffleEnabled) coverAccent else Color.White,
                            modifier = Modifier.size(19.dp)
                        )
                    }

                    GlassBottomPill(
                        modifier = Modifier.weight(1f),
                        active = true,
                        accentTint = coverAccent,
                        backdrop = npBackdrop,
                        onClick = onOpenCinema
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = "Cinema Stage",
                            tint = Color.White,
                            modifier = Modifier.size(19.dp)
                        )
                    }

                    GlassBottomPill(
                        modifier = Modifier.weight(1f),
                        active = repeatMode != RepeatMode.OFF,
                        accentTint = coverAccent,
                        backdrop = npBackdrop,
                        onClick = onCycleRepeat
                    ) {
                        Icon(
                            imageVector = if (repeatMode == RepeatMode.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                            contentDescription = "Repeat",
                            tint = if (repeatMode != RepeatMode.OFF) coverAccent else Color.White,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }

                // Swipe-up handle for Queue
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenQueue() }
                        .padding(vertical = 2.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .width(40.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.30f))
                    )
                }
            }
        }
    }
}

@Composable
private fun SolidNowPlayingContent(
    playback: PlaybackSnapshot,
    positionMsFlow: StateFlow<Long>,
    palette: ColorPalette,
    lyrics: LyricsTrack?,
    lyricsOffsetMs: Long = 0L,
    romanizeLyrics: Boolean = false,
    isLiked: Boolean,
    shuffleEnabled: Boolean,
    repeatMode: RepeatMode,
    autoAddEnabled: Boolean,
    isForeground: Boolean = true,
    queueLabel: String,
    onCollapse: () -> Unit,
    onOpenMenu: (TrackInfo) -> Unit,
    onToggleLike: (TrackInfo) -> Unit,
    onOpenLyrics: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenCinema: () -> Unit,
    onOpenSignalPath: () -> Unit,
    onSeek: (Long) -> Unit,
    onTogglePlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onToggleShuffle: () -> Unit,
    onToggleAutoAdd: () -> Unit,
    onCycleRepeat: () -> Unit
) {
    val track = playback.currentTrack ?: return
    val rawPrimary = palette.primary.toComposeColor()
    val rawAccent = palette.accent.toComposeColor()

    val bgTop = enrichCoverColor(rawPrimary, targetSat = 0.70f, targetLightness = 0.28f)
    val bgMid = enrichCoverColor(rawPrimary, targetSat = 0.68f, targetLightness = 0.22f)
    val bgBot = enrichCoverColor(rawPrimary, targetSat = 0.62f, targetLightness = 0.14f)
    val secondaryCircleBg = enrichCoverColor(rawPrimary, targetSat = 0.56f, targetLightness = 0.30f)
    val primarySquircleBg = enrichCoverColor(rawAccent, targetSat = 0.72f, targetLightness = 0.82f)
    val deckTileBg = enrichCoverColor(rawPrimary, targetSat = 0.58f, targetLightness = 0.24f)

    val durationMs = playback.durationMs.toLong().coerceAtLeast(1L)
    val lyricsLines = lyrics?.lines ?: emptyList()
    var inlineLyricsPeek by remember(track.id) { mutableStateOf(false) }

    var swipeAccum by remember { mutableFloatStateOf(0f) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(bgTop, bgMid, bgBot)))
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragStart = { swipeAccum = 0f },
                    onVerticalDrag = { _, dragAmount -> swipeAccum += dragAmount },
                    onDragEnd = {
                        if (swipeAccum < -65f) {
                            onOpenQueue()
                        } else if (swipeAccum > 130f) {
                            onCollapse()
                        }
                        swipeAccum = 0f
                    },
                    onDragCancel = { swipeAccum = 0f }
                )
            }
    ) {
        // Edge-to-edge full-bleed upper artwork dissolving into tonal surface (Reference Image 4)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.56f)
                .align(Alignment.TopCenter)
        ) {
            CoverArt(
                coverUrl = track.coverUrl,
                coverDataUrl = track.coverDataUrl,
                size = 900.dp,
                cornerRadius = 0.dp,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to bgTop.copy(alpha = 0.45f),
                            0.20f to Color.Transparent,
                            0.55f to Color.Transparent,
                            0.88f to bgMid.copy(alpha = 0.92f),
                            1.0f to bgMid
                        )
                    )
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(secondaryCircleBg.copy(alpha = 0.85f))
                        .clickable { onCollapse() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.KeyboardArrowDown, "Collapse", tint = Color.White, modifier = Modifier.size(20.dp))
                }

                if (queueLabel.isNotBlank()) {
                    Text(
                        text = queueLabel,
                        color = Color.White.copy(alpha = 0.82f),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(horizontal = 12.dp)
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(if (autoAddEnabled) primarySquircleBg else secondaryCircleBg.copy(alpha = 0.85f))
                            .clickable { onToggleAutoAdd() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Rounded.AllInclusive,
                            "Auto-Add",
                            tint = if (autoAddEnabled) Color(0xFF14171D) else Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(secondaryCircleBg.copy(alpha = 0.85f))
                            .clickable { onOpenMenu(track) },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.MoreHoriz, "Options", tint = Color.White, modifier = Modifier.size(19.dp))
                    }
                }
            }

            // Open hero tap zone over full-bleed cover art (tap to toggle Inline Synced Lyrics Peek!)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clickable(
                        indication = null,
                        interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                    ) {
                        if (lyricsLines.isNotEmpty()) inlineLyricsPeek = !inlineLyricsPeek else onOpenLyrics()
                    },
                contentAlignment = Alignment.BottomCenter
            ) {
                AnimatedContent(
                    targetState = inlineLyricsPeek && lyricsLines.isNotEmpty(),
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "solidHeroLyricsToggle"
                ) { showPeek ->
                    if (showPeek) {
                        InlineLyricsPeekCard(
                            trackId = track.id,
                            lyrics = lyrics,
                            positionMsFlow = positionMsFlow,
                            isPlaying = playback.isPlaying && isForeground,
                            offsetMs = lyricsOffsetMs,
                            romanizeEnabled = romanizeLyrics,
                            accentColor = primarySquircleBg,
                            npBackdrop = null,
                            isSolid = true,
                            onClosePeek = { inlineLyricsPeek = false },
                            onOpenLyrics = onOpenLyrics
                        )
                    }
                }
            }

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        color = Color.White,
                        fontSize = 25.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = track.artist,
                        color = Color.White.copy(alpha = 0.82f),
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(if (isLiked) Color.White else secondaryCircleBg)
                            .clickable { onToggleLike(track) },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = "Favorite",
                            tint = if (isLiked) Color(0xFFFF2D78) else Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(secondaryCircleBg)
                            .clickable { onOpenLyrics() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FormatQuote,
                            contentDescription = "Lyrics",
                            tint = if (lyrics?.lines?.isNotEmpty() == true) Color.White else Color.White.copy(alpha = 0.7f),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            // Solid pill scrubber with tall vertical pill thumb (scoped position collection)
            SolidProgressSection(
                positionMsFlow = positionMsFlow,
                durationMs = durationMs,
                isForeground = isForeground,
                trackUnfilledColor = Color.White.copy(alpha = 0.24f),
                onSeek = onSeek
            )

            // Signal Path / Codec pill
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color.Black.copy(alpha = 0.28f))
                        .clickable { onOpenSignalPath() }
                        .padding(horizontal = 13.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(Icons.Rounded.GraphicEq, null, tint = Color.White, modifier = Modifier.size(13.dp))
                    Text(
                        text = formatCompactQuality(playback),
                        color = Color.White,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Color.White.copy(alpha = 0.72f), modifier = Modifier.size(13.dp))
                }
            }

            // Solid Transport Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(secondaryCircleBg)
                        .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                        .clickable { onPrevious() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.SkipPrevious, "Previous", tint = Color.White, modifier = Modifier.size(26.dp))
                }

                Spacer(modifier = Modifier.width(18.dp))

                Box(
                    modifier = Modifier
                        .width(106.dp)
                        .height(66.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(primarySquircleBg)
                        .clickable { onTogglePlayPause() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (playback.isPlaying) "Pause" else "Play",
                        tint = Color(0xFF14161D),
                        modifier = Modifier.size(32.dp)
                    )
                }

                Spacer(modifier = Modifier.width(18.dp))

                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(secondaryCircleBg)
                        .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                        .clickable { onNext() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.SkipNext, "Next", tint = Color.White, modifier = Modifier.size(26.dp))
                }
            }

            // Clean 3-part Framed Segmented Deck
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 2.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color.Black.copy(alpha = 0.16f))
                    .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(20.dp))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SolidDeckButton(
                    modifier = Modifier.weight(1f),
                    tileColor = deckTileBg,
                    active = shuffleEnabled,
                    onClick = onToggleShuffle
                ) {
                    Icon(Icons.Rounded.Shuffle, "Shuffle", tint = Color.White, modifier = Modifier.size(19.dp))
                }

                SolidDeckButton(
                    modifier = Modifier.weight(1f),
                    tileColor = deckTileBg,
                    active = true,
                    onClick = onOpenCinema
                ) {
                    Icon(Icons.Rounded.AutoAwesome, "Cinema Stage", tint = Color.White, modifier = Modifier.size(19.dp))
                }

                SolidDeckButton(
                    modifier = Modifier.weight(1f),
                    tileColor = deckTileBg,
                    active = repeatMode != RepeatMode.OFF,
                    onClick = onCycleRepeat
                ) {
                    Icon(
                        imageVector = if (repeatMode == RepeatMode.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                        contentDescription = "Repeat",
                        tint = Color.White,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenQueue() }
                    .padding(top = 2.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .width(40.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.30f))
                )
            }
        }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SignalPathInspectorSheet(
    playback: PlaybackSnapshot,
    eqState: EqStateResponse,
    audioFrame: AudioFrame?,
    palette: ColorPalette,
    onDismiss: () -> Unit,
    onOpenAutoEq: () -> Unit
) {
    val track = playback.currentTrack ?: return
    val accent = enrichCoverColor(palette.accent.toComposeColor(), targetSat = 0.72f, targetLightness = 0.64f)
    val eqCfg = eqState.config
    val eqLabel = if (eqCfg.enabled) {
        eqCfg.profileName?.takeIf { it.isNotBlank() }
            ?: "${eqCfg.preset.replaceFirstChar { it.uppercase() }} (${eqCfg.bands.count { it.enabled }} bands)"
    } else {
        "Bypassed (Bit-transparent)"
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF0E121A),
        contentColor = Color.White
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Signal Path",
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Black
                    )
                    Text(
                        text = "Live Sonido Audio Pipeline Diagnostics",
                        color = Color(0xFFAAB4C4),
                        fontSize = 12.sp
                    )
                }
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(Color(0x1EFFFFFF))
                        .clickable { onDismiss() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Close, "Close", tint = Color.White, modifier = Modifier.size(18.dp))
                }
            }

            SignalStageCard(
                icon = Icons.Rounded.GraphicEq,
                stage = "SOURCE",
                title = track.source.uppercase() + " · " + formatCompactQuality(playback),
                detail = "${playback.sampleRate} Hz PCM · Vol ${(playback.volume * 100f).toInt()}%",
                accent = accent
            )

            SignalStageCard(
                icon = Icons.Rounded.Equalizer,
                stage = "SONIDO 64-BIT DSP",
                title = eqLabel,
                detail = "Effective preamp: %+.1f dB".format(eqState.effectivePreampDb),
                accent = SonidoColors.AcidLime
            )

            SignalStageCard(
                icon = Icons.Rounded.Speaker,
                stage = "OUTPUT STAGE",
                title = "Media3 ExoPlayer · Android AudioTrack",
                detail = if (audioFrame != null) {
                    "Energy %.0f%% · Bass %.0f%% · Beat %.0f%%".format(
                        (audioFrame.energy * 100f).coerceIn(0f, 100f),
                        (audioFrame.bass * 100f).coerceIn(0f, 100f),
                        (audioFrame.beat * 100f).coerceIn(0f, 100f)
                    )
                } else {
                    "${playback.sampleRate} Hz PCM Stereo"
                },
                accent = Color(0xFF60A5FA)
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(accent.copy(alpha = 0.22f))
                    .border(1.dp, accent.copy(alpha = 0.65f), RoundedCornerShape(16.dp))
                    .clickable { onOpenAutoEq() }
                    .padding(vertical = 13.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Tune, null, tint = Color.White, modifier = Modifier.size(17.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Open AutoEQ & Parametric Controls",
                    color = Color.White,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun SignalStageCard(
    icon: ImageVector,
    stage: String,
    title: String,
    detail: String,
    accent: Color
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF161B25))
            .border(0.9.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(18.dp))
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(accent.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, tint = accent, modifier = Modifier.size(20.dp))
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = stage,
                color = accent,
                fontSize = 10.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 0.8.sp
            )
            Text(
                text = title,
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = detail,
                color = Color(0xFFAAB4C4),
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SolidDeckButton(
    modifier: Modifier = Modifier,
    tileColor: Color,
    active: Boolean,
    onClick: () -> Unit,
    iconContent: @Composable () -> Unit
) {
    Column(
        modifier = modifier
            .height(44.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(tileColor)
            .clickable { onClick() },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        iconContent()
        if (active) {
            Spacer(modifier = Modifier.height(3.dp))
            Box(
                modifier = Modifier
                    .size(4.dp)
                    .clip(CircleShape)
                    .background(Color.White)
            )
        }
    }
}

@Composable
private fun SolidVerticalThumbScrubber(
    progress: Float,
    trackUnfilledColor: Color,
    onSeekFraction: (Float) -> Unit
) {
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(progress) }
    val displayFrac = if (dragging) dragFraction else progress

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(30.dp)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val frac = (offset.x / max(1f, size.width.toFloat())).coerceIn(0f, 1f)
                    onSeekFraction(frac)
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        dragging = true
                        dragFraction = (offset.x / max(1f, size.width.toFloat())).coerceIn(0f, 1f)
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        dragFraction = (change.position.x / max(1f, size.width.toFloat())).coerceIn(0f, 1f)
                    },
                    onDragEnd = {
                        dragging = false
                        onSeekFraction(dragFraction)
                    },
                    onDragCancel = { dragging = false }
                )
            }
    ) {
        val midY = size.height / 2f
        val trackH = 10.dp.toPx()
        val gap = 6.dp.toPx()
        val thumbW = 4.dp.toPx()
        val thumbH = 26.dp.toPx()
        val thumbX = (size.width * displayFrac).coerceIn(thumbW / 2f, size.width - thumbW / 2f)

        val playedEnd = (thumbX - gap).coerceAtLeast(0f)
        if (playedEnd > 2f) {
            drawRoundRect(
                color = Color.White,
                topLeft = Offset(0f, midY - trackH / 2f),
                size = Size(playedEnd, trackH),
                cornerRadius = CornerRadius(trackH / 2f, trackH / 2f)
            )
        }

        val unplayedStart = (thumbX + gap).coerceAtMost(size.width)
        val unplayedW = (size.width - unplayedStart).coerceAtLeast(0f)
        if (unplayedW > 2f) {
            drawRoundRect(
                color = trackUnfilledColor,
                topLeft = Offset(unplayedStart, midY - trackH / 2f),
                size = Size(unplayedW, trackH),
                cornerRadius = CornerRadius(trackH / 2f, trackH / 2f)
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.72f),
                radius = 2.dp.toPx(),
                center = Offset(size.width - trackH / 2f, midY)
            )
        }

        drawRoundRect(
            color = Color.White,
            topLeft = Offset(thumbX - thumbW / 2f, midY - thumbH / 2f),
            size = Size(thumbW, thumbH),
            cornerRadius = CornerRadius(thumbW / 2f, thumbW / 2f)
        )
    }
}

@Composable
private fun CircleGlassButton(
    icon: ImageVector,
    contentDescription: String,
    tint: Color = Color.White,
    highlighted: Boolean = false,
    backdrop: Backdrop? = null,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .sonidoLiquidGlass(
                backdrop = backdrop,
                shape = CircleShape,
                interactive = true,
                pressedScale = 1.06f,
                blurDp = 12f,
                scrimAlpha = if (highlighted) 0.36f else 0.28f,
                tintColor = if (highlighted) tint.copy(alpha = 0.16f) else null,
                forceDark = true
            )
            .sonidoBubbleHighlight(isDark = true, cornerFraction = 0.5f)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription, tint = tint, modifier = Modifier.size(19.dp))
    }
}

@Composable
private fun GlassTransportCircle(
    icon: ImageVector,
    contentDescription: String,
    backdrop: Backdrop? = null,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(52.dp)
            .sonidoLiquidGlass(
                backdrop = backdrop,
                shape = CircleShape,
                interactive = true,
                pressedScale = 1.06f,
                blurDp = 14f,
                scrimAlpha = 0.30f,
                forceDark = true
            )
            .sonidoBubbleHighlight(isDark = true, cornerFraction = 0.5f)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription, tint = Color.White, modifier = Modifier.size(26.dp))
    }
}

@Composable
private fun GlassBottomPill(
    modifier: Modifier = Modifier,
    active: Boolean,
    accentTint: Color,
    backdrop: Backdrop? = null,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    val pillShape = SquircleShape(18.dp)
    Column(
        modifier = modifier
            .height(44.dp)
            .sonidoLiquidGlass(
                backdrop = backdrop,
                shape = pillShape,
                interactive = true,
                pressedScale = 1.03f,
                blurDp = 12f,
                scrimAlpha = if (active) 0.34f else 0.26f,
                tintColor = if (active) accentTint.copy(alpha = 0.16f) else null,
                forceDark = true
            )
            .sonidoBubbleHighlight(isDark = true, cornerRadius = 18.dp)
            .clickable { onClick() },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        content()
        if (active) {
            Spacer(modifier = Modifier.height(2.5.dp))
            Box(
                modifier = Modifier
                    .size(4.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.9f))
            )
        }
    }
}

@Composable
private fun ActiveFloatingLyricText(
    lyricsLines: List<LyricLine>,
    hasSyncedLyrics: Boolean,
    positionMsFlow: StateFlow<Long>,
    npBackdrop: Backdrop
) {
    val posMs by positionMsFlow.collectAsState()
    val activeIdx = remember(lyricsLines, posMs) {
        findActiveLyricLineIndex(lyricsLines, posMs)
    }
    val activeLine = if (hasSyncedLyrics && activeIdx >= 0) {
        lyricsLines.getOrNull(activeIdx)
    } else null
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(bottom = 8.dp),
        contentAlignment = Alignment.BottomCenter
    ) {
        if (activeLine != null) {
            Text(
                text = activeLine.romanized?.takeIf { r -> r.isNotBlank() } ?: activeLine.text,
                color = Color.White,
                fontSize = 17.5.sp,
                lineHeight = 23.sp,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp)
            )
        } else if (hasSyncedLyrics) {
            Row(
                modifier = Modifier
                    .sonidoLiquidGlass(
                        backdrop = npBackdrop,
                        shape = CircleShape,
                        interactive = false,
                        blurDp = 8f,
                        scrimAlpha = 0.34f,
                        forceDark = true
                    )
                    .sonidoBubbleHighlight(isDark = true, cornerFraction = 0.5f)
                    .padding(horizontal = 12.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(Icons.Rounded.FormatQuote, null, tint = Color.White, modifier = Modifier.size(13.dp))
                Text("Tap cover for live lyrics", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun InlineLyricsPeekCard(
    trackId: String,
    lyrics: LyricsTrack?,
    positionMsFlow: StateFlow<Long>,
    isPlaying: Boolean,
    offsetMs: Long,
    romanizeEnabled: Boolean,
    accentColor: Color,
    npBackdrop: Backdrop?,
    isSolid: Boolean,
    onClosePeek: () -> Unit,
    onOpenLyrics: () -> Unit
) {
    val lyricsLines = lyrics?.lines ?: emptyList()
    val peekShape = SquircleShape(28.dp)
    Box(
        modifier = Modifier
            .widthIn(max = 350.dp)
            .fillMaxWidth()
            .aspectRatio(1.12f)
            .padding(bottom = 8.dp)
            .then(
                if (!isSolid && npBackdrop != null) {
                    Modifier
                        .sonidoLiquidGlass(
                            backdrop = npBackdrop,
                            shape = peekShape,
                            interactive = true,
                            pressedScale = 0.99f,
                            blurDp = 12f,
                            scrimAlpha = 0.50f,
                            forceDark = true
                        )
                        .sonidoBubbleHighlight(isDark = true, cornerRadius = 28.dp)
                } else {
                    Modifier
                        .clip(peekShape)
                        .background(Color(0xDC12140F))
                        .border(1.dp, Color.White.copy(alpha = 0.14f), peekShape)
                }
            )
            .clickable { onClosePeek() }
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        LyricsScrollingCanvas(
            trackId = trackId,
            lines = lyricsLines,
            syncMode = lyrics?.syncMode,
            positionMsFlow = positionMsFlow,
            isPlaying = isPlaying,
            offsetMs = offsetMs,
            romanizeEnabled = romanizeEnabled,
            activeFontSp = 19.sp,
            inactiveFontSp = 16.sp,
            accent = accentColor,
            contentPadding = PaddingValues(start = 2.dp, end = 2.dp, top = 16.dp, bottom = 46.dp),
            targetTopFraction = 0.28f,
            canSeekOverride = false,
            onLineTapFallback = onClosePeek,
            onSeek = {}
        )
        Row(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .clip(CircleShape)
                .background(Color(0x2EFFFFFF))
                .border(0.75.dp, Color(0x52FFFFFF), CircleShape)
                .clickable { onOpenLyrics() }
                .padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(Icons.Rounded.OpenInFull, null, tint = Color.White, modifier = Modifier.size(12.dp))
            Text("Full Lyrics", color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun GlassWaveProgressSection(
    positionMsFlow: StateFlow<Long>,
    durationMs: Long,
    isPlaying: Boolean,
    isForeground: Boolean,
    audioFrameFlow: StateFlow<AudioFrame?>,
    accentColor: Color,
    onSeek: (Long) -> Unit
) {
    if (!isForeground) {
        Spacer(modifier = Modifier.height(48.dp))
        return
    }
    val rawPosMs by positionMsFlow.collectAsState()
    val posMs = rawPosMs.coerceIn(0L, durationMs)
    val progress = (posMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    val remainingMs = (durationMs - posMs).coerceAtLeast(0L)
    val frame by audioFrameFlow.collectAsState()

    Column(modifier = Modifier.fillMaxWidth()) {
        HarmonicWaveScrubber(
            progress = progress,
            isPlaying = isPlaying,
            energy = frame?.energy ?: 0.3f,
            bass = frame?.bass ?: 0.25f,
            accentColor = accentColor,
            onSeekFraction = { frac ->
                onSeek((frac * durationMs.toFloat()).toLong())
            }
        )
        Spacer(modifier = Modifier.height(2.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(formatDurationMs(posMs), color = Color.White.copy(alpha = 0.72f), fontSize = 11.5.sp)
            Text("-${formatDurationMs(remainingMs)}", color = Color.White.copy(alpha = 0.72f), fontSize = 11.5.sp)
        }
    }
}

@Composable
private fun SolidProgressSection(
    positionMsFlow: StateFlow<Long>,
    durationMs: Long,
    isForeground: Boolean,
    trackUnfilledColor: Color,
    onSeek: (Long) -> Unit
) {
    if (!isForeground) {
        Spacer(modifier = Modifier.height(46.dp))
        return
    }
    val rawPosMs by positionMsFlow.collectAsState()
    val posMs = rawPosMs.coerceIn(0L, durationMs)
    val progress = (posMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    val remainingMs = (durationMs - posMs).coerceAtLeast(0L)

    Column(modifier = Modifier.fillMaxWidth()) {
        SolidVerticalThumbScrubber(
            progress = progress,
            trackUnfilledColor = trackUnfilledColor,
            onSeekFraction = { frac ->
                onSeek((frac * durationMs.toFloat()).toLong())
            }
        )
        Spacer(modifier = Modifier.height(3.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(formatDurationMs(posMs), color = Color.White.copy(alpha = 0.85f), fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
            Text("-${formatDurationMs(remainingMs)}", color = Color.White.copy(alpha = 0.85f), fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun HarmonicWaveScrubber(
    progress: Float,
    isPlaying: Boolean,
    energy: Float,
    bass: Float,
    accentColor: Color,
    onSeekFraction: (Float) -> Unit
) {
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(progress) }
    val displayFrac = if (dragging) dragFraction else progress
    val infiniteTransition = rememberInfiniteTransition(label = "wavePhase")
    val animPhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3200, easing = LinearEasing),
            repeatMode = AnimRepeatMode.Restart
        ),
        label = "wavePhaseFloat"
    )
    val waveActivity by animateFloatAsState(
        targetValue = when {
            dragging -> 0.16f
            isPlaying -> (0.72f + energy * 0.40f + bass * 0.35f).coerceIn(0.65f, 1.35f)
            else -> 0.22f
        },
        animationSpec = tween(durationMillis = 220),
        label = "harmonicWaveActivity"
    )

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(30.dp)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val frac = (offset.x / max(1f, size.width.toFloat())).coerceIn(0f, 1f)
                    onSeekFraction(frac)
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        dragging = true
                        dragFraction = (offset.x / max(1f, size.width.toFloat())).coerceIn(0f, 1f)
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        dragFraction = (change.position.x / max(1f, size.width.toFloat())).coerceIn(0f, 1f)
                    },
                    onDragEnd = {
                        dragging = false
                        onSeekFraction(dragFraction)
                    },
                    onDragCancel = { dragging = false }
                )
            }
    ) {
        val midY = size.height / 2f
        val thumbX = (size.width * displayFrac).coerceIn(0f, size.width)
        val strokePx = 2.6.dp.toPx()
        val halfStroke = strokePx / 2f
        val wavePhase = if (isPlaying) animPhase else 0f

        // Unplayed crisp glass rail
        if (thumbX < size.width) {
            drawLine(
                color = Color.White.copy(alpha = 0.24f),
                start = Offset(thumbX, midY),
                end = Offset(size.width, midY),
                strokeWidth = strokePx,
                cap = StrokeCap.Round
            )
        }

        // Rolling multi-harmonic luminous contour clipped strictly up to thumbX
        if (thumbX > 4f) {
            clipRect(left = -halfStroke, top = 0f, right = thumbX + halfStroke, bottom = size.height) {
                drawLine(
                    color = accentColor.copy(alpha = 0.34f),
                    start = Offset(0f, midY),
                    end = Offset(thumbX, midY),
                    strokeWidth = 2.0.dp.toPx(),
                    cap = StrokeCap.Round
                )

                val envelopeDist = minOf(38.dp.toPx(), thumbX * 0.44f).coerceAtLeast(1f)
                val stepPx = 4f
                val stepCount = max(24, (thumbX / stepPx).toInt())

                fun buildHarmonicPath(
                    wavelengthPx: Float,
                    phaseOffset: Float,
                    speedMult: Float,
                    ampDp: Float
                ): Path {
                    val path = Path()
                    val ampPx = ampDp.dp.toPx() * waveActivity
                    for (i in 0..stepCount) {
                        val x = (thumbX * i.toFloat() / stepCount.toFloat())
                        val edge = minOf(x, thumbX - x).coerceAtLeast(0f)
                        val t = (edge / envelopeDist).coerceIn(0f, 1f)
                        val env = t * t * t * (t * (t * 6f - 15f) + 10f)
                        val rad = (x / wavelengthPx) * (2f * PI.toFloat()) - wavePhase * speedMult + phaseOffset
                        val y = midY + sin(rad) * ampPx * env
                        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    return path
                }

                drawPath(
                    path = buildHarmonicPath(wavelengthPx = 112f, phaseOffset = 1.9f, speedMult = 1.25f, ampDp = 3.0f),
                    color = accentColor.copy(alpha = 0.62f),
                    style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
                drawPath(
                    path = buildHarmonicPath(wavelengthPx = 148f, phaseOffset = 0f, speedMult = 1.0f, ampDp = 3.8f),
                    brush = Brush.horizontalGradient(
                        0.0f to lerp(accentColor, Color(0xFF38BDF8), 0.35f),
                        0.68f to Color.White.copy(alpha = 0.96f),
                        1.0f to Color.White
                    ),
                    style = Stroke(width = 3.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
                drawPath(
                    path = buildHarmonicPath(wavelengthPx = 86f, phaseOffset = 3.3f, speedMult = 1.5f, ampDp = 2.0f),
                    color = Color.White.copy(alpha = 0.70f),
                    style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }
        }

        val outerHalo = if (dragging) 14.dp.toPx() else 11.dp.toPx()
        val thumbRadius = if (dragging) 7.5.dp.toPx() else 6.0.dp.toPx()
        drawCircle(color = accentColor.copy(alpha = 0.44f), radius = outerHalo, center = Offset(thumbX, midY))
        drawCircle(color = Color.White, radius = thumbRadius, center = Offset(thumbX, midY))
    }
}
