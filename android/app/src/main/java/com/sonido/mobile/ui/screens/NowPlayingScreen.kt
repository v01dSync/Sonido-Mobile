package com.sonido.mobile.ui.screens

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode as AnimRepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.ColorUtils
import com.sonido.mobile.data.RepeatMode
import com.sonido.mobile.data.UiStyle
import com.sonido.mobile.ui.components.CoverArt
import com.sonido.mobile.ui.components.formatDurationMs
import com.sonido.mobile.ui.theme.LocalSonidoUiStyle
import com.sonido.mobile.ui.theme.SonidoColors
import com.sonido.mobile.ui.theme.toComposeColor
import uniffi.sonido_core.AudioFrame
import uniffi.sonido_core.ColorPalette
import uniffi.sonido_core.LyricsTrack
import uniffi.sonido_core.PlaybackSnapshot
import uniffi.sonido_core.TrackInfo
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.sin

private fun formatCompactQuality(playback: PlaybackSnapshot): String {
    val raw = playback.audioQuality?.trim().orEmpty()
    if (raw.isNotEmpty()) {
        // Strip verbose parenthetical stream notes so the pill stays crisp like the mockups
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
    palette: ColorPalette,
    audioFrame: AudioFrame?,
    lyrics: LyricsTrack?,
    isLiked: Boolean,
    shuffleEnabled: Boolean,
    repeatMode: RepeatMode,
    autoAddEnabled: Boolean,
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
    if (uiStyle == UiStyle.SOLID_EXPRESSIVE) {
        SolidNowPlayingContent(
            playback = playback,
            palette = palette,
            lyrics = lyrics,
            isLiked = isLiked,
            shuffleEnabled = shuffleEnabled,
            repeatMode = repeatMode,
            autoAddEnabled = autoAddEnabled,
            onCollapse = onCollapse,
            onOpenMenu = onOpenMenu,
            onToggleLike = onToggleLike,
            onOpenLyrics = onOpenLyrics,
            onOpenQueue = onOpenQueue,
            onOpenCinema = onOpenCinema,
            onOpenAutoEq = onOpenAutoEq,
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
            palette = palette,
            audioFrame = audioFrame,
            lyrics = lyrics,
            isLiked = isLiked,
            shuffleEnabled = shuffleEnabled,
            repeatMode = repeatMode,
            autoAddEnabled = autoAddEnabled,
            queueLabel = queueLabel,
            onCollapse = onCollapse,
            onOpenMenu = onOpenMenu,
            onToggleLike = onToggleLike,
            onOpenLyrics = onOpenLyrics,
            onOpenQueue = onOpenQueue,
            onOpenCinema = onOpenCinema,
            onOpenAutoEq = onOpenAutoEq,
            onSeek = onSeek,
            onTogglePlayPause = onTogglePlayPause,
            onPrevious = onPrevious,
            onNext = onNext,
            onToggleShuffle = onToggleShuffle,
            onToggleAutoAdd = onToggleAutoAdd,
            onCycleRepeat = onCycleRepeat
        )
    }
}

@Composable
private fun GlassNowPlayingContent(
    playback: PlaybackSnapshot,
    palette: ColorPalette,
    audioFrame: AudioFrame?,
    lyrics: LyricsTrack?,
    isLiked: Boolean,
    shuffleEnabled: Boolean,
    repeatMode: RepeatMode,
    autoAddEnabled: Boolean,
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
    val track = playback.currentTrack ?: return
    val coverAccent = enrichCoverColor(palette.accent.toComposeColor(), targetSat = 0.72f, targetLightness = 0.56f)
    val glowTint = enrichCoverColor(palette.primary.toComposeColor(), targetSat = 0.58f, targetLightness = 0.16f)

    val durationMs = playback.durationMs.toLong().coerceAtLeast(1L)
    val posMs = playback.positionMs.toLong().coerceIn(0L, durationMs)
    val progress = (posMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    val remainingMs = (durationMs - posMs).coerceAtLeast(0L)

    val hasSyncedLyrics = lyrics != null && lyrics.lines.isNotEmpty() &&
        (lyrics.syncMode == "word" || lyrics.syncMode == "line")

    val infiniteTransition = rememberInfiniteTransition(label = "wavePhase")
    val wavePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3200, easing = LinearEasing),
            repeatMode = AnimRepeatMode.Restart
        ),
        label = "wavePhaseFloat"
    )

    var swipeAccum by remember { mutableFloatStateOf(0f) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF000000))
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
        // Full-bleed edge-to-edge hero cover art (Video 00:07 - 00:12 / 00:42 - 00:46)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.72f)
                .align(Alignment.TopCenter)
        ) {
            CoverArt(
                coverUrl = track.coverUrl,
                coverDataUrl = track.coverDataUrl,
                size = 860.dp,
                cornerRadius = 0.dp,
                modifier = Modifier.fillMaxSize()
            )
            // Top vignette
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(120.dp)
                    .align(Alignment.TopCenter)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Black.copy(alpha = 0.58f), Color.Transparent)
                        )
                    )
            )
        }

        // Seamless vertical glass fade into pure AMOLED black + subtle accent aura
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Transparent,
                        0.38f to glowTint.copy(alpha = 0.12f),
                        0.56f to lerp(Color(0xD8040507), glowTint, 0.35f),
                        0.72f to Color(0xF5020305),
                        1.0f to Color(0xFF000000)
                    )
                )
        )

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
                    onClick = onCollapse
                )
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "NOW PLAYING",
                        color = Color.White.copy(alpha = 0.80f),
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.6.sp
                    )
                    if (queueLabel.isNotBlank()) {
                        Text(
                            text = queueLabel,
                            color = Color.White.copy(alpha = 0.60f),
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
                        tint = if (autoAddEnabled) coverAccent else Color.White.copy(alpha = 0.72f),
                        highlighted = autoAddEnabled,
                        onClick = onToggleAutoAdd
                    )
                    CircleGlassButton(
                        icon = Icons.Rounded.MoreHoriz,
                        contentDescription = "Options",
                        onClick = { onOpenMenu(track) }
                    )
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(13.dp)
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
                            fontSize = 27.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            lineHeight = 31.sp
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = track.artist,
                            color = Color.White.copy(alpha = 0.76f),
                            fontSize = 15.5.sp,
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
                            onClick = { onToggleLike(track) }
                        )
                        CircleGlassButton(
                            icon = Icons.Rounded.FormatQuote,
                            tint = Color.White,
                            highlighted = hasSyncedLyrics,
                            contentDescription = "Lyrics",
                            onClick = onOpenLyrics
                        )
                    }
                }

                // Multi-wave Harmonic Scrubber (Video 00:10 / 00:24)
                Column(modifier = Modifier.fillMaxWidth()) {
                    HarmonicWaveScrubber(
                        progress = progress,
                        isPlaying = playback.isPlaying,
                        wavePhase = wavePhase,
                        energy = audioFrame?.energy ?: 0.3f,
                        bass = audioFrame?.bass ?: 0.25f,
                        accentColor = coverAccent,
                        onSeekFraction = { frac ->
                            onSeek((frac * durationMs.toFloat()).toLong())
                        }
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(formatDurationMs(posMs), color = Color.White.copy(alpha = 0.70f), fontSize = 11.5.sp)
                        Text("-${formatDurationMs(remainingMs)}", color = Color.White.copy(alpha = 0.70f), fontSize = 11.5.sp)
                    }
                }

                // Liquid Glass Transport Row (Video 00:07 / 00:24)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GlassTransportCircle(
                        icon = Icons.Rounded.SkipPrevious,
                        contentDescription = "Previous",
                        onClick = onPrevious
                    )

                    Spacer(modifier = Modifier.width(16.dp))

                    // Signature Frosted Glass Play/Pause Capsule ("|| Pause")
                    Row(
                        modifier = Modifier
                            .width(148.dp)
                            .height(54.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color(0x42FFFFFF), Color(0x1EFFFFFF))
                                )
                            )
                            .border(
                                width = 1.dp,
                                brush = Brush.verticalGradient(
                                    listOf(Color(0x78FFFFFF), Color(0x22FFFFFF))
                                ),
                                shape = RoundedCornerShape(22.dp)
                            )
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
                        onClick = onNext
                    )
                }

                // Compact Glass Codec Pill (Video 00:08 / 00:24: "24/48kHz")
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color(0x28FFFFFF))
                            .border(0.9.dp, Color(0x44FFFFFF), RoundedCornerShape(50))
                            .clickable { onOpenAutoEq() }
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(Icons.Rounded.GraphicEq, null, tint = Color.White, modifier = Modifier.size(14.dp))
                        Text(
                            text = formatCompactQuality(playback),
                            color = Color.White,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Icon(
                            Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            null,
                            tint = Color.White.copy(alpha = 0.7f),
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }

                // Bottom 3 separated Frosted Glass Pills — single centered icon each!
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GlassBottomPill(
                        modifier = Modifier.weight(1f),
                        active = shuffleEnabled,
                        accentTint = coverAccent,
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

                // Subtle Up-Next swipe handle pill
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenQueue() }
                        .padding(top = 2.dp, bottom = 2.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .width(38.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.28f))
                    )
                }
            }
        }
    }
}

@Composable
private fun SolidNowPlayingContent(
    playback: PlaybackSnapshot,
    palette: ColorPalette,
    lyrics: LyricsTrack?,
    isLiked: Boolean,
    shuffleEnabled: Boolean,
    repeatMode: RepeatMode,
    autoAddEnabled: Boolean,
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
    val track = playback.currentTrack ?: return
    val rawPrimary = palette.primary.toComposeColor()
    val rawAccent = palette.accent.toComposeColor()

    // Vivid saturated cover-hue backdrop matching Screenshots 4 & 6 (Cobalt / Emerald / Gold)
    val bgTop = enrichCoverColor(rawPrimary, targetSat = 0.65f, targetLightness = 0.28f)
    val bgMid = enrichCoverColor(rawPrimary, targetSat = 0.60f, targetLightness = 0.21f)
    val bgBot = enrichCoverColor(rawPrimary, targetSat = 0.56f, targetLightness = 0.11f)
    val secondaryCircleBg = enrichCoverColor(rawPrimary, targetSat = 0.48f, targetLightness = 0.26f)
    val primarySquircleBg = enrichCoverColor(rawAccent, targetSat = 0.58f, targetLightness = 0.78f)
    val deckTileBg = enrichCoverColor(rawPrimary, targetSat = 0.52f, targetLightness = 0.19f)

    val durationMs = playback.durationMs.toLong().coerceAtLeast(1L)
    val posMs = playback.positionMs.toLong().coerceIn(0L, durationMs)
    val progress = (posMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    val remainingMs = (durationMs - posMs).coerceAtLeast(0L)

    var swipeAccum by remember { mutableFloatStateOf(0f) }

    Column(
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
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Minimal clean top controls (keeps cover art high & large like Screenshot 6!)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(secondaryCircleBg.copy(alpha = 0.75f))
                    .clickable { onCollapse() },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.KeyboardArrowDown, "Collapse", tint = Color.White, modifier = Modifier.size(20.dp))
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(if (autoAddEnabled) primarySquircleBg else secondaryCircleBg.copy(alpha = 0.75f))
                        .clickable { onToggleAutoAdd() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Rounded.AllInclusive,
                        "Auto-Add",
                        tint = if (autoAddEnabled) Color(0xFF14171D) else Color.White,
                        modifier = Modifier.size(17.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(secondaryCircleBg.copy(alpha = 0.75f))
                        .clickable { onOpenMenu(track) },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.MoreHoriz, "Options", tint = Color.White, modifier = Modifier.size(19.dp))
                }
            }
        }

        // Large centered rounded-square Cover Art (Screenshot 6 proportions)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            CoverArt(
                coverUrl = track.coverUrl,
                coverDataUrl = track.coverDataUrl,
                size = 360.dp,
                cornerRadius = 22.dp,
                modifier = Modifier
                    .widthIn(max = 350.dp)
                    .fillMaxWidth(0.95f)
                    .aspectRatio(1f)
                    .shadow(26.dp, RoundedCornerShape(22.dp), ambientColor = Color(0x70000000))
            )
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

            // Solid pill scrubber with tall vertical pill thumb (Screenshots 4 & 6)
            Column(modifier = Modifier.fillMaxWidth()) {
                SolidVerticalThumbScrubber(
                    progress = progress,
                    trackUnfilledColor = Color.White.copy(alpha = 0.24f),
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

            // Compact Codec pill (e.g. "AAC · 44.1 kHz >")
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color.Black.copy(alpha = 0.28f))
                        .clickable { onOpenAutoEq() }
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

            // Solid Transport Row (Screenshots 1, 4, 6)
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
                        .width(102.dp)
                        .height(68.dp)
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

            // Clean 3-part Framed Segmented Deck — ONE single crisp icon per button!
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 4.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color.Black.copy(alpha = 0.14f))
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

            // Subtle Up-Next swipe handle pill
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenQueue() }
                    .padding(top = 2.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .width(38.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.28f))
                )
            }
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
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    tint: Color = Color.White,
    highlighted: Boolean = false,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = if (highlighted) 0.26f else 0.18f),
                        Color.White.copy(alpha = if (highlighted) 0.12f else 0.08f)
                    )
                )
            )
            .border(
                width = 0.9.dp,
                brush = Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.50f), Color.White.copy(alpha = 0.14f))
                ),
                shape = CircleShape
            )
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription, tint = tint, modifier = Modifier.size(19.dp))
    }
}

@Composable
private fun GlassTransportCircle(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(50.dp)
            .clip(CircleShape)
            .background(
                Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.20f), Color.White.copy(alpha = 0.09f))
                )
            )
            .border(
                width = 0.9.dp,
                brush = Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.46f), Color.White.copy(alpha = 0.14f))
                ),
                shape = CircleShape
            )
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription, tint = Color.White, modifier = Modifier.size(25.dp))
    }
}

@Composable
private fun GlassBottomPill(
    modifier: Modifier = Modifier,
    active: Boolean,
    accentTint: Color,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    Box(
        modifier = modifier
            .height(42.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(
                Brush.verticalGradient(
                    listOf(
                        if (active) accentTint.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.14f),
                        Color.White.copy(alpha = 0.06f)
                    )
                )
            )
            .border(
                width = 0.9.dp,
                brush = Brush.verticalGradient(
                    listOf(
                        if (active) Color.White.copy(alpha = 0.48f) else Color.White.copy(alpha = 0.34f),
                        Color.White.copy(alpha = 0.12f)
                    )
                ),
                shape = RoundedCornerShape(18.dp)
            )
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

@Composable
private fun HarmonicWaveScrubber(
    progress: Float,
    isPlaying: Boolean,
    wavePhase: Float,
    energy: Float,
    bass: Float,
    accentColor: Color,
    onSeekFraction: (Float) -> Unit
) {
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(progress) }
    val displayFrac = if (dragging) dragFraction else progress

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(32.dp)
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
        val liveAmp = if (isPlaying) (4.5f + (energy * 7f + bass * 6f).coerceIn(0f, 11f)) else 2.5f

        drawLine(
            color = Color.White.copy(alpha = 0.20f),
            start = Offset(0f, midY),
            end = Offset(size.width, midY),
            strokeWidth = 2.5.dp.toPx(),
            cap = StrokeCap.Round
        )

        if (thumbX > 4f) {
            val waveConfigs = listOf(
                Triple(2.4f, 0.36f, Color(0xFFB39DFF)),
                Triple(3.6f, 0.56f, accentColor.copy(alpha = 0.85f)),
                Triple(1.8f, 0.94f, Color.White)
            )
            waveConfigs.forEachIndexed { idx, (cycles, alpha, strokeColor) ->
                val path = Path()
                val steps = 44
                for (i in 0..steps) {
                    val t = i.toFloat() / steps.toFloat()
                    val x = thumbX * t
                    val envelope = sin(t * PI).toFloat()
                    val y = midY + sin(t * cycles * (2f * PI.toFloat()) + wavePhase + idx * 1.1f) *
                        liveAmp * envelope * (if (idx == 2) 0.55f else 0.95f)
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(
                    path = path,
                    color = strokeColor.copy(alpha = alpha),
                    style = Stroke(width = if (idx == 2) 2.2.dp.toPx() else 1.5.dp.toPx(), cap = StrokeCap.Round)
                )
            }
        }

        drawCircle(color = accentColor.copy(alpha = 0.36f), radius = 10.dp.toPx(), center = Offset(thumbX, midY))
        drawCircle(color = Color.White, radius = 5.dp.toPx(), center = Offset(thumbX, midY))
    }
}
