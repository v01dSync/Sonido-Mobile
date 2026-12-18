package com.sonido.mobile.ui.screens

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shadow as UiShadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sonido.mobile.data.UiStyle
import com.sonido.mobile.ui.components.CoverArt
import com.sonido.mobile.ui.components.formatDurationMs
import com.sonido.mobile.ui.theme.LocalSonidoUiStyle
import com.sonido.mobile.ui.theme.SonidoColors
import com.sonido.mobile.ui.theme.rememberSonidoLayerBackdrop
import com.sonido.mobile.ui.theme.sonidoBubbleHighlight
import com.sonido.mobile.ui.theme.sonidoGlassSource
import com.sonido.mobile.ui.theme.sonidoLiquidGlass
import com.sonido.mobile.ui.theme.toComposeColor
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import uniffi.sonido_core.ColorPalette
import uniffi.sonido_core.LyricLine
import uniffi.sonido_core.LyricsTrack
import uniffi.sonido_core.TrackInfo
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

private data class DisplayLyricWord(
    val text: String,
    val startMs: Long,
    val endMs: Long
)

private fun appendSplitDisplayWords(
    out: MutableList<DisplayLyricWord>,
    rawText: String,
    startMs: Long,
    endMs: Long
) {
    val parts = rawText.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (parts.isEmpty()) return
    val safeEnd = max(startMs + 60L, endMs)
    if (parts.size == 1) {
        out.add(DisplayLyricWord(parts[0], startMs, safeEnd))
        return
    }
    val totalDur = safeEnd - startMs
    val totalChars = max(1, parts.sumOf { it.length })
    var cur = startMs
    parts.forEachIndexed { idx, part ->
        val dur = if (idx == parts.lastIndex) {
            max(40L, safeEnd - cur)
        } else {
            max(40L, (totalDur * part.length) / totalChars)
        }
        val segEnd = minOf(safeEnd, cur + dur)
        out.add(DisplayLyricWord(part, cur, max(cur + 40L, segEnd)))
        cur = segEnd
    }
}

private fun buildDisplayWords(line: LyricLine, useRomanized: Boolean): List<DisplayLyricWord> {
    val out = mutableListOf<DisplayLyricWord>()
    if (!useRomanized) {
        for (w in line.words) {
            appendSplitDisplayWords(out, w.text, w.startMs.toLong(), w.endMs.toLong())
        }
        return out
    }
    val hasWordRomanized = line.words.any { !it.romanized.isNullOrBlank() }
    if (line.words.isNotEmpty() && hasWordRomanized) {
        for (w in line.words) {
            val txt = w.romanized?.takeIf { it.isNotBlank() } ?: w.text
            appendSplitDisplayWords(out, txt, w.startMs.toLong(), w.endMs.toLong())
        }
        return out
    }
    val romLine = line.romanized?.trim().orEmpty()
    if (romLine.isEmpty()) return emptyList()
    val tokens = romLine.split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (tokens.isEmpty()) return emptyList()
    if (line.words.size == tokens.size && line.words.isNotEmpty()) {
        return tokens.mapIndexed { idx, tok ->
            DisplayLyricWord(tok, line.words[idx].startMs.toLong(), line.words[idx].endMs.toLong())
        }
    }
    val lineStart = line.startMs.toLong()
    val lineEnd = max(lineStart + 240L, line.endMs.toLong())
    appendSplitDisplayWords(out, romLine, lineStart, lineEnd)
    return out
}

private val LYRICS_PROVIDERS = listOf(
    "auto" to "Auto (Best Sync)",
    "betterlyrics" to "Apple TTML",
    "lastwave" to "LastWave",
    "lyricsplus" to "LyricsPlus",
    "netease" to "NetEase",
    "lrclib" to "LRCLIB",
    "ytm" to "YouTube Music"
)

fun findActiveLyricLineIndex(lines: List<LyricLine>, posMs: Long): Int {
    if (lines.isEmpty()) return -1
    var lo = 0
    var hi = lines.size - 1
    var ans = -1
    while (lo <= hi) {
        val mid = (lo + hi) ushr 1
        if (lines[mid].startMs.toLong() <= posMs) {
            ans = mid
            lo = mid + 1
        } else {
            hi = mid - 1
        }
    }
    return ans
}

@Composable
fun LyricsSheet(
    track: TrackInfo,
    lyrics: LyricsTrack?,
    palette: ColorPalette,
    positionMsFlow: StateFlow<Long>,
    durationMs: Long,
    isPlaying: Boolean,
    selectedProvider: String,
    offsetMs: Long,
    romanizeEnabled: Boolean,
    onClose: () -> Unit,
    onOpenCinema: () -> Unit,
    onSelectProvider: (String) -> Unit,
    onRefresh: () -> Unit,
    onToggleRomanize: () -> Unit,
    onAdjustOffset: (Long) -> Unit,
    onResetOffset: () -> Unit,
    onSeek: (Long) -> Unit,
    onTogglePlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit
) {
    val uiStyle = LocalSonidoUiStyle.current
    val isSolid = uiStyle == UiStyle.SOLID_EXPRESSIVE

    val primary = palette.primary.toComposeColor()
    val accent = palette.accent.toComposeColor()
    val safeDuration = durationMs.coerceAtLeast(1L)
    val lines = lyrics?.lines ?: emptyList()

    var providerMenuOpen by remember { mutableStateOf(false) }
    var showOffsetStrip by remember { mutableStateOf(false) }
    var lyricScaleStep by remember { mutableStateOf(1) } // 0 = compact, 1 = normal, 2 = large
    val activeFontSp = when (lyricScaleStep) { 0 -> 24.sp; 2 -> 32.sp; else -> 28.sp }
    val inactiveFontSp = when (lyricScaleStep) { 0 -> 20.sp; 2 -> 26.sp; else -> 23.sp }

    val lyricsBackdrop = rememberSonidoLayerBackdrop()
    // Solid opaque root ensures NowPlayingScreen never bleeds through or triggers dual-screen overdraw
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF07070A))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {}
    ) {
        val backdropColors = if (isSolid) {
            listOf(
                lerp(Color(0xFF1A1E24), primary, 0.70f),
                lerp(Color(0xFF0E1216), primary, 0.48f),
                Color(0xFF090B0E)
            )
        } else {
            listOf(
                lerp(Color(0xB80A080C), primary, 0.44f),
                lerp(Color(0xD4060508), primary, 0.28f),
                Color(0xF0050507)
            )
        }

        // Static captured sibling atmosphere backdrop for GPU Liquid Glass refraction
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF07070A))
                .then(if (!isSolid) Modifier.sonidoGlassSource(lyricsBackdrop, null) else Modifier)
        ) {
            if (!isSolid) {
                CoverArt(
                    coverUrl = track.coverUrl,
                    coverDataUrl = track.coverDataUrl,
                    size = 128.dp,
                    cornerRadius = 0.dp,
                    modifier = Modifier
                        .fillMaxSize()
                        .blur(14.dp)
                        .alpha(0.62f)
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Brush.verticalGradient(backdropColors))
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // Clean Video-style Header: [v]   LYRICS / Title   [↻]
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .then(
                            if (!isSolid) {
                                Modifier
                                    .sonidoLiquidGlass(backdrop = lyricsBackdrop, shape = CircleShape, blurDp = 12f, scrimAlpha = 0.28f, forceDark = true)
                                    .sonidoBubbleHighlight(isDark = true, cornerFraction = 0.5f)
                            } else {
                                Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.14f))
                            }
                        )
                        .clickable { onClose() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.KeyboardArrowDown, "Close lyrics", tint = Color.White, modifier = Modifier.size(20.dp))
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.weight(1f).padding(horizontal = 12.dp)
                ) {
                    Text(
                        text = "LYRICS",
                        color = Color.White.copy(alpha = 0.72f),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.6.sp
                    )
                    Text(
                        text = track.title,
                        color = Color.White,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val modeTag = when (lyrics?.syncMode) {
                        "word" -> "WORD SYNC · ${lyrics.source}"
                        "line" -> "LINE SYNC · ${lyrics.source}"
                        else -> lyrics?.source ?: "Searching..."
                    }
                    Text(
                        text = modeTag,
                        color = Color.White.copy(alpha = 0.65f),
                        fontSize = 10.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .then(
                            if (!isSolid) {
                                Modifier
                                    .sonidoLiquidGlass(backdrop = lyricsBackdrop, shape = CircleShape, blurDp = 12f, scrimAlpha = 0.28f, forceDark = true)
                                    .sonidoBubbleHighlight(isDark = true, cornerFraction = 0.5f)
                            } else {
                                Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.14f))
                            }
                        )
                        .clickable { onRefresh() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Refresh, "Refresh", tint = Color.White, modifier = Modifier.size(18.dp))
                }
            }

            // Scrolling 60fps Live Karaoke Lyrics Canvas (isolated in its own RenderNode from Liquid Glass chrome)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .graphicsLayer()
            ) {
                if (lines.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = lyrics?.source ?: "No lyrics found",
                                color = Color.White,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Tap the globe button below to try another provider.",
                                color = Color.White.copy(alpha = 0.65f),
                                fontSize = 13.sp
                            )
                        }
                    }
                } else {
                    LyricsScrollingCanvas(
                        trackId = track.id,
                        lines = lines,
                        syncMode = lyrics?.syncMode,
                        positionMsFlow = positionMsFlow,
                        isPlaying = isPlaying,
                        offsetMs = offsetMs,
                        romanizeEnabled = romanizeEnabled,
                        activeFontSp = activeFontSp,
                        inactiveFontSp = inactiveFontSp,
                        accent = accent,
                        onSeek = onSeek
                    )
                }
            }

            // Optional expandable timing offset strip
            if (showOffsetStrip) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = 0.14f))
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "-0.25s",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickable { onAdjustOffset(-250L) }.padding(horizontal = 8.dp)
                    )
                    Text(
                        "Offset: ${if (offsetMs >= 0) "+" else ""}${offsetMs}ms (tap reset)",
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable { onResetOffset() }
                    )
                    Text(
                        "+0.25s",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickable { onAdjustOffset(250L) }.padding(horizontal = 8.dp)
                    )
                }
            }

            // Video-style Pinned Bottom Circular Utility Row + Scrubber + Transport
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.56f))
                        )
                    )
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Sleek Frosted Glass Quick Action Pill Tray (single glass pass; chips inside stay lightweight)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (!isSolid) {
                                Modifier
                                    .sonidoLiquidGlass(backdrop = lyricsBackdrop, shape = CircleShape, interactive = false, blurDp = 10f, scrimAlpha = 0.24f, forceDark = true)
                                    .sonidoBubbleHighlight(isDark = true, cornerFraction = 0.5f)
                            } else {
                                Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.08f))
                            }
                        )
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box {
                        LyricsCircleChip(
                            active = selectedProvider != "auto",
                            isSolid = isSolid,
                            onClick = { providerMenuOpen = true }
                        ) {
                            Icon(Icons.Rounded.Public, "Lyrics provider", tint = Color.White, modifier = Modifier.size(18.dp))
                        }
                        DropdownMenu(
                            expanded = providerMenuOpen,
                            onDismissRequest = { providerMenuOpen = false }
                        ) {
                            LYRICS_PROVIDERS.forEach { (key, label) ->
                                DropdownMenuItem(
                                    text = { Text(label) },
                                    onClick = {
                                        providerMenuOpen = false
                                        onSelectProvider(key)
                                    }
                                )
                            }
                        }
                    }

                    LyricsCircleChip(
                        active = romanizeEnabled,
                        isSolid = isSolid,
                        onClick = onToggleRomanize
                    ) {
                        Icon(Icons.Rounded.Translate, "Romanize", tint = Color.White, modifier = Modifier.size(18.dp))
                    }

                    LyricsCircleChip(
                        active = lyricScaleStep != 1,
                        isSolid = isSolid,
                        onClick = { lyricScaleStep = (lyricScaleStep + 1) % 3 }
                    ) {
                        Icon(Icons.Rounded.FormatSize, "Text size", tint = Color.White, modifier = Modifier.size(18.dp))
                    }

                    LyricsCircleChip(
                        active = showOffsetStrip || offsetMs != 0L,
                        isSolid = isSolid,
                        onClick = { showOffsetStrip = !showOffsetStrip }
                    ) {
                        Icon(Icons.Rounded.Schedule, "Sync offset", tint = Color.White, modifier = Modifier.size(18.dp))
                    }

                    LyricsCircleChip(
                        active = true,
                        isSolid = isSolid,
                        highlightColor = if (isSolid) SonidoColors.SolidWarmPeach else accent,
                        onClick = onOpenCinema
                    ) {
                        Icon(
                            Icons.Rounded.AutoAwesome,
                            "Cinema Stage",
                            tint = if (isSolid) SonidoColors.InkDark else Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                LyricsScrubberSection(
                    trackId = track.id,
                    positionMsFlow = positionMsFlow,
                    durationMs = safeDuration,
                    isPlaying = isPlaying,
                    accentColor = if (isSolid) SonidoColors.SolidWarmPeach else accent,
                    onSeek = onSeek
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .then(
                                if (!isSolid) {
                                    Modifier
                                        .sonidoLiquidGlass(backdrop = lyricsBackdrop, shape = CircleShape, blurDp = 12f, scrimAlpha = 0.28f, forceDark = true)
                                        .sonidoBubbleHighlight(isDark = true, cornerFraction = 0.5f)
                                } else {
                                    Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.14f))
                                }
                            )
                            .clickable { onPrevious() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.SkipPrevious, "Previous", tint = Color.White, modifier = Modifier.size(22.dp))
                    }

                    Spacer(modifier = Modifier.width(18.dp))

                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .then(
                                if (!isSolid) {
                                    Modifier
                                        .sonidoLiquidGlass(
                                            backdrop = lyricsBackdrop,
                                            shape = CircleShape,
                                            blurDp = 16f,
                                            scrimAlpha = 0.34f,
                                            tintColor = accent.copy(alpha = 0.24f),
                                            forceDark = true
                                        )
                                        .sonidoBubbleHighlight(isDark = true, cornerFraction = 0.5f)
                                } else {
                                    Modifier.clip(RoundedCornerShape(18.dp)).background(SonidoColors.SolidWarmPeach)
                                }
                            )
                            .clickable { onTogglePlayPause() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = "Play/Pause",
                            tint = if (isSolid) SonidoColors.InkDark else Color.White,
                            modifier = Modifier.size(28.dp)
                        )
                    }

                    Spacer(modifier = Modifier.width(18.dp))

                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .then(
                                if (!isSolid) {
                                    Modifier
                                        .sonidoLiquidGlass(backdrop = lyricsBackdrop, shape = CircleShape, blurDp = 12f, scrimAlpha = 0.28f, forceDark = true)
                                        .sonidoBubbleHighlight(isDark = true, cornerFraction = 0.5f)
                                } else {
                                    Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.14f))
                                }
                            )
                            .clickable { onNext() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.SkipNext, "Next", tint = Color.White, modifier = Modifier.size(22.dp))
                    }
                }
            }
        }
    }
}

@Composable
internal fun rememberSmoothPositionState(
    positionMsFlow: StateFlow<Long>,
    isPlaying: Boolean,
    trackId: String
): MutableLongState {
    val smoothPosState = remember(trackId) { mutableLongStateOf(positionMsFlow.value) }

    LaunchedEffect(isPlaying, trackId) {
        if (!isPlaying) {
            positionMsFlow.collect { raw ->
                smoothPosState.longValue = raw
            }
            return@LaunchedEffect
        }
        var lastNs = withFrameNanos { it }
        var cur = positionMsFlow.value
        smoothPosState.longValue = cur
        while (isActive) {
            withFrameNanos { nowNs ->
                val dtMs = ((nowNs - lastNs) / 1_000_000L).coerceIn(0L, 80L)
                lastNs = nowNs
                val backendPos = positionMsFlow.value
                val drift = backendPos - cur
                val stepMs = when {
                    abs(drift) > 550L -> {
                        cur = backendPos
                        0L
                    }
                    drift > 80L -> dtMs + (drift / 8L).coerceAtLeast(1L)
                    drift < -80L -> (dtMs * 3L) / 4L
                    else -> dtMs
                }
                cur += stepMs
                smoothPosState.longValue = cur
            }
        }
    }
    return smoothPosState
}

@Composable
private fun LyricsScrubberSection(
    trackId: String,
    positionMsFlow: StateFlow<Long>,
    durationMs: Long,
    isPlaying: Boolean,
    accentColor: Color,
    onSeek: (Long) -> Unit
) {
    // Isolate 60Hz progress ticks inside Canvas so parent Liquid Glass buttons never invalidate 60x/sec
    val smoothPosState = rememberSmoothPositionState(
        positionMsFlow = positionMsFlow,
        isPlaying = isPlaying,
        trackId = trackId
    )
    val shownSec by remember(durationMs, trackId) {
        derivedStateOf { (smoothPosState.longValue.coerceIn(0L, durationMs)) / 1000L }
    }
    val shownPos = (shownSec * 1000L).coerceIn(0L, durationMs)
    val remaining = (durationMs - shownPos).coerceAtLeast(0L)

    LyricsMiniScrubber(
        progressProvider = { (smoothPosState.longValue.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) },
        accentColor = accentColor,
        onSeekFraction = { frac -> onSeek((frac * durationMs.toFloat()).toLong()) }
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(formatDurationMs(shownPos), color = Color.White.copy(alpha = 0.72f), fontSize = 11.sp)
        Text("-${formatDurationMs(remaining)}", color = Color.White.copy(alpha = 0.72f), fontSize = 11.sp)
    }
}

private data class LineWordLayoutData(
    val fullText: String,
    val spans: List<TimedWordSpan>
)

private data class TimedWordSpan(
    val charStart: Int,
    val charEnd: Int,
    val startMs: Long,
    val endMs: Long
)

private fun buildLineWordLayoutData(
    words: List<DisplayLyricWord>
): LineWordLayoutData {
    if (words.isEmpty()) return LineWordLayoutData("", emptyList())
    val sb = StringBuilder()
    val spans = ArrayList<TimedWordSpan>(words.size)
    for (w in words) {
        val tok = w.text.trim()
        if (tok.isEmpty()) continue
        if (sb.isNotEmpty()) sb.append(' ')
        val start = sb.length
        sb.append(tok)
        val end = sb.length
        spans.add(
            TimedWordSpan(
                charStart = start,
                charEnd = end,
                startMs = w.startMs,
                endMs = max(w.startMs + 60L, w.endMs)
            )
        )
    }
    return LineWordLayoutData(sb.toString(), spans)
}

private sealed interface LyricRenderItem {
    val key: String
    val startMs: Long

    data class LineItem(
        override val key: String,
        val lineIndex: Int,
        val line: LyricLine,
        override val startMs: Long,
        val endMs: Long
    ) : LyricRenderItem

    data class InterludeItem(
        override val key: String,
        override val startMs: Long,
        val endMs: Long
    ) : LyricRenderItem
}

private fun buildLyricRenderItems(lines: List<LyricLine>): List<LyricRenderItem> {
    if (lines.isEmpty()) return emptyList()
    val out = ArrayList<LyricRenderItem>(lines.size + 4)
    val firstStart = lines.first().startMs.toLong()
    if (firstStart >= 2200L) {
        out.add(
            LyricRenderItem.InterludeItem(
                key = "interlude_intro",
                startMs = 0L,
                endMs = firstStart
            )
        )
    }
    for (i in lines.indices) {
        val line = lines[i]
        val lStart = line.startMs.toLong()
        val lastWordEnd = line.words.lastOrNull()?.endMs?.toLong() ?: 0L
        val lEnd = maxOf(lStart + 120L, line.endMs.toLong(), lastWordEnd)
        out.add(
            LyricRenderItem.LineItem(
                key = "line_${i}_$lStart",
                lineIndex = i,
                line = line,
                startMs = lStart,
                endMs = lEnd
            )
        )
        val next = lines.getOrNull(i + 1)
        if (next != null) {
            val nextStart = next.startMs.toLong()
            if (nextStart - lEnd >= 2500L) {
                out.add(
                    LyricRenderItem.InterludeItem(
                        key = "interlude_${i}_$lEnd",
                        startMs = lEnd + 180L,
                        endMs = nextStart
                    )
                )
            }
        }
    }
    return out
}

private fun findActiveRenderItemIndex(items: List<LyricRenderItem>, posMs: Long): Int {
    if (items.isEmpty()) return -1
    var lo = 0
    var hi = items.size - 1
    var ans = -1
    while (lo <= hi) {
        val mid = (lo + hi) ushr 1
        if (items[mid].startMs <= posMs) {
            ans = mid
            lo = mid + 1
        } else {
            hi = mid - 1
        }
    }
    return ans
}

@Composable
internal fun LyricsScrollingCanvas(
    trackId: String,
    lines: List<LyricLine>,
    syncMode: String?,
    positionMsFlow: StateFlow<Long>,
    isPlaying: Boolean,
    offsetMs: Long,
    romanizeEnabled: Boolean,
    activeFontSp: TextUnit,
    @Suppress("UNUSED_PARAMETER") inactiveFontSp: TextUnit,
    @Suppress("UNUSED_PARAMETER") accent: Color,
    contentPadding: PaddingValues = PaddingValues(start = 24.dp, end = 24.dp, top = 56.dp, bottom = 160.dp),
    targetTopFraction: Float = 0.25f,
    canSeekOverride: Boolean? = null,
    onLineTapFallback: (() -> Unit)? = null,
    onSeek: (Long) -> Unit
) {
    val smoothPosState = rememberSmoothPositionState(
        positionMsFlow = positionMsFlow,
        isPlaying = isPlaying,
        trackId = trackId
    )
    val renderItems = remember(lines) { buildLyricRenderItems(lines) }

    val effPosProvider = remember(offsetMs, trackId) {
        { max(0L, smoothPosState.longValue + 80L - offsetMs) }
    }
    val activeIdx by remember(renderItems, offsetMs, trackId) {
        derivedStateOf {
            findActiveRenderItemIndex(renderItems, max(0L, smoothPosState.longValue + 80L - offsetMs))
        }
    }

    val listState = rememberLazyListState()
    var pauseAutoScrollUntilMs by remember(trackId) { mutableLongStateOf(0L) }
    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress) {
            pauseAutoScrollUntilMs = System.currentTimeMillis() + 2600L
        }
    }

    LaunchedEffect(activeIdx) {
        if (activeIdx in renderItems.indices && System.currentTimeMillis() >= pauseAutoScrollUntilMs) {
            val layoutInfo = listState.layoutInfo
            val viewportH = layoutInfo.viewportSize.height
            val targetTop = if (viewportH > 0) (viewportH * targetTopFraction).toInt() else 220
            val visibleItem = layoutInfo.visibleItemsInfo.firstOrNull { it.index == activeIdx }
            if (visibleItem != null) {
                val delta = (visibleItem.offset - targetTop).toFloat()
                if (abs(delta) > 4f) {
                    runCatching {
                        listState.animateScrollBy(
                            value = delta,
                            animationSpec = spring(dampingRatio = 0.94f, stiffness = 165f)
                        )
                    }
                }
            } else {
                runCatching {
                    listState.animateScrollToItem(
                        index = activeIdx,
                        scrollOffset = -targetTop
                    )
                }
            }
        }
    }

    val canSeek = canSeekOverride ?: (syncMode == "word" || syncMode == "line")
    val lineGap = (activeFontSp.value * 0.56f).dp
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val smoothEase = remember { CubicBezierEasing(0.25f, 0.1f, 0.25f, 1.0f) }
    val activeWordStyle = remember(activeFontSp) {
        TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontSize = activeFontSp,
            lineHeight = activeFontSp * 1.18f,
            fontWeight = FontWeight.ExtraBold
        )
    }
    val activeGlowStyle = remember(activeFontSp) {
        TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontSize = activeFontSp,
            lineHeight = activeFontSp * 1.18f,
            fontWeight = FontWeight.ExtraBold,
            shadow = UiShadow(
                color = Color.White.copy(alpha = 0.32f),
                blurRadius = 11f
            )
        )
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val maxWordWidthPx = with(density) {
            (maxWidth - 56.dp).roundToPx().coerceAtLeast(120)
        }

        // Seamless edge transparency mask (zero dark overlay bars, melts into blurred cover art)
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                .drawWithContent {
                    drawContent()
                    drawRect(
                        brush = Brush.verticalGradient(
                            0.0f to Color.Transparent,
                            0.12f to Color.Black,
                            0.80f to Color.Black,
                            1.0f to Color.Transparent
                        ),
                        blendMode = BlendMode.DstIn
                    )
                },
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(lineGap)
        ) {
            itemsIndexed(renderItems, key = { _, item -> item.key }) { idx, item ->
                val isActive = idx == activeIdx
                val isPast = activeIdx >= 0 && idx < activeIdx
                val dist = if (activeIdx >= 0) abs(idx - activeIdx) else 1

                val targetBlur = when {
                    isActive -> 0f
                    dist == 1 -> 1.3f
                    else -> 2.3f
                }
                val blurDp by animateFloatAsState(
                    targetValue = targetBlur,
                    animationSpec = tween(durationMillis = 360, easing = smoothEase),
                    label = "lyricDepthBlur"
                )
                val quantizedBlurDp = (blurDp * 4f).roundToInt() / 4f
                val lineScale by animateFloatAsState(
                    targetValue = if (isActive) 1.0f else 0.97f,
                    animationSpec = spring(dampingRatio = 0.94f, stiffness = 165f),
                    label = "lyricLineScale"
                )
                val lineAlpha by animateFloatAsState(
                    targetValue = when {
                        isActive -> 1f
                        isPast && dist == 1 -> 0.48f
                        isPast -> 0.30f
                        dist == 1 -> 1f
                        else -> 0.74f
                    },
                    animationSpec = tween(durationMillis = 360, easing = smoothEase),
                    label = "lyricLineAlpha"
                )

                when (item) {
                    is LyricRenderItem.InterludeItem -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer {
                                    alpha = if (isActive) 1f else 0.35f
                                    scaleX = if (isActive) 1f else 0.88f
                                    scaleY = if (isActive) 1f else 0.88f
                                    transformOrigin = TransformOrigin(0f, 0.5f)
                                }
                                .padding(vertical = 6.dp, horizontal = 4.dp)
                        ) {
                            InterludeDotsCanvas(
                                startMs = item.startMs,
                                endMs = item.endMs,
                                effPosProvider = effPosProvider
                            )
                        }
                    }

                    is LyricRenderItem.LineItem -> {
                        val line = item.line
                        val showRomanizedPrimary = romanizeEnabled && !line.romanized.isNullOrBlank()
                        val primaryText = if (showRomanizedPrimary) line.romanized!! else line.text
                        val secondaryOriginal = if (showRomanizedPrimary) line.text else null
                        val lineData = remember(line, showRomanizedPrimary) {
                            buildLineWordLayoutData(buildDisplayWords(line, showRomanizedPrimary))
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer {
                                    scaleX = lineScale
                                    scaleY = lineScale
                                    alpha = lineAlpha
                                    transformOrigin = TransformOrigin(0f, 0.5f)
                                }
                                .then(
                                    if (quantizedBlurDp > 0.2f) {
                                        Modifier.blur(
                                            radius = quantizedBlurDp.dp,
                                            edgeTreatment = BlurredEdgeTreatment.Unbounded
                                        )
                                    } else Modifier
                                )
                                .clickable(
                                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                                    indication = null,
                                    enabled = canSeek || onLineTapFallback != null
                                ) {
                                    if (canSeek) {
                                        onSeek((item.startMs + offsetMs).coerceAtLeast(0L))
                                    } else {
                                        onLineTapFallback?.invoke()
                                    }
                                }
                                .padding(vertical = 4.dp, horizontal = 4.dp)
                        ) {
                            if (lineData.spans.isNotEmpty()) {
                                KaraokeLineCanvas(
                                    data = lineData,
                                    isActiveLine = isActive,
                                    isPastLine = isPast,
                                    effPosProvider = effPosProvider,
                                    textMeasurer = textMeasurer,
                                    textStyle = activeWordStyle,
                                    glowStyle = activeGlowStyle,
                                    maxWidthPx = maxWordWidthPx
                                )
                            } else {
                                Text(
                                    text = primaryText,
                                    style = (if (isActive) activeGlowStyle else activeWordStyle).copy(
                                        color = if (isActive || isPast) Color.White else Color.White.copy(alpha = 0.45f)
                                    )
                                )
                            }

                            if (!secondaryOriginal.isNullOrBlank()) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = secondaryOriginal,
                                    color = Color.White.copy(alpha = if (isActive || isPast) 0.72f else 0.34f),
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InterludeDotsCanvas(
    startMs: Long,
    endMs: Long,
    effPosProvider: () -> Long
) {
    val span = max(400L, endMs - startMs).toFloat()
    Canvas(modifier = Modifier.width(64.dp).height(22.dp)) {
        val eff = effPosProvider()
        val progress = ((eff - startMs).toFloat() / span).coerceIn(0f, 1f)
        val baseR = 4.6.dp.toPx()
        val spacing = 17.dp.toPx()
        val cy = size.height / 2f
        for (i in 0 until 3) {
            val slotStart = i * 0.30f
            val local = ((progress - slotStart) / 0.38f).coerceIn(0f, 1f)
            val alpha = if (eff <= startMs) 0.28f else (0.28f + 0.68f * local)
            val r = baseR * (0.86f + 0.22f * local)
            drawCircle(
                color = Color.White.copy(alpha = alpha),
                radius = r,
                center = Offset(baseR + 2.dp.toPx() + i * spacing, cy)
            )
        }
    }
}

private data class WordDrawEntry(
    val span: TimedWordSpan,
    val wordLayout: TextLayoutResult,
    val glowLayout: TextLayoutResult,
    val leftX: Float,
    val rightX: Float,
    val topY: Float,
    val glowTopY: Float,
    val centerX: Float,
    val centerY: Float
)

@Composable
private fun KaraokeLineCanvas(
    data: LineWordLayoutData,
    isActiveLine: Boolean,
    isPastLine: Boolean,
    effPosProvider: () -> Long,
    textMeasurer: TextMeasurer,
    textStyle: TextStyle,
    glowStyle: TextStyle,
    maxWidthPx: Int
) {
    if (data.fullText.isEmpty()) return
    val layout = remember(data.fullText, textStyle, maxWidthPx) {
        textMeasurer.measure(
            text = data.fullText,
            style = textStyle,
            constraints = Constraints(maxWidth = maxWidthPx)
        )
    }
    val wordDraws = remember(layout, glowStyle) {
        val textLen = data.fullText.length
        val out = ArrayList<WordDrawEntry>(data.spans.size)
        for (sp in data.spans) {
            if (sp.charStart >= sp.charEnd || sp.charStart < 0 || sp.charEnd > textLen) continue
            val startRow = layout.getLineForOffset(sp.charStart.coerceIn(0, max(0, textLen - 1)))
            val endRow = layout.getLineForOffset((sp.charEnd - 1).coerceIn(0, max(0, textLen - 1)))
            val totalSpanChars = max(1, sp.charEnd - sp.charStart)
            val totalSpanMs = max(60L, sp.endMs - sp.startMs)
            var curMs = sp.startMs
            for (row in startRow..endRow) {
                val rowStart = layout.getLineStart(row)
                val rowVisibleEnd = layout.getLineEnd(row, visibleEnd = true)
                val segStart = maxOf(sp.charStart, rowStart)
                val segEnd = minOf(sp.charEnd, rowVisibleEnd)
                if (segStart >= segEnd) continue
                val segText = data.fullText.substring(segStart, segEnd)
                val wLayout = textMeasurer.measure(
                    text = segText,
                    style = textStyle,
                    softWrap = false,
                    maxLines = 1,
                    overflow = TextOverflow.Visible,
                    constraints = Constraints()
                )
                val gLayout = textMeasurer.measure(
                    text = segText,
                    style = glowStyle,
                    softWrap = false,
                    maxLines = 1,
                    overflow = TextOverflow.Visible,
                    constraints = Constraints()
                )
                val isRtl = layout.getParagraphDirection(row) == ResolvedTextDirection.Rtl
                val x0 = if (segStart <= rowStart) {
                    if (isRtl) layout.getLineRight(row) else layout.getLineLeft(row)
                } else {
                    layout.getHorizontalPosition(segStart, usePrimaryDirection = true)
                }
                val x1 = if (segEnd >= rowVisibleEnd) {
                    if (isRtl) layout.getLineLeft(row) else layout.getLineRight(row)
                } else {
                    layout.getHorizontalPosition(segEnd, usePrimaryDirection = true)
                }
                val leftX = minOf(x0, x1)
                val rightX = maxOf(x0, x1)
                val baseline = layout.getLineBaseline(row)
                val topY = baseline - wLayout.getLineBaseline(0)
                val glowTopY = baseline - gLayout.getLineBaseline(0)
                val segSpan = if (startRow == endRow) {
                    sp
                } else {
                    val segMs = if (row == endRow) {
                        max(40L, sp.endMs - curMs)
                    } else {
                        max(40L, (totalSpanMs * (segEnd - segStart)) / totalSpanChars)
                    }
                    val segEndMs = minOf(sp.endMs, curMs + segMs).coerceAtLeast(curMs + 40L)
                    TimedWordSpan(segStart, segEnd, curMs, segEndMs).also { curMs = segEndMs }
                }
                out.add(
                    WordDrawEntry(
                        span = segSpan,
                        wordLayout = wLayout,
                        glowLayout = gLayout,
                        leftX = leftX,
                        rightX = rightX,
                        topY = topY,
                        glowTopY = glowTopY,
                        centerX = (leftX + rightX) * 0.5f,
                        centerY = (layout.getLineTop(row) + layout.getLineBottom(row)) * 0.5f
                    )
                )
            }
        }
        out
    }
    val density = LocalDensity.current
    val widthDp = with(density) { layout.size.width.toDp() }
    val heightDp = with(density) { layout.size.height.toDp() }
    val sungColor = Color.White
    val unsungColor = Color.White.copy(alpha = 0.45f)
    val sweepStep1 = remember { Color.White.copy(alpha = 0.88f) }
    val sweepStep2 = remember { Color.White.copy(alpha = 0.64f) }

    Canvas(modifier = Modifier.size(width = widthDp, height = heightDp)) {
        if (!isActiveLine) {
            drawText(layout, color = if (isPastLine) sungColor else unsungColor)
            return@Canvas
        }

        val eff = effPosProvider()
        val spans = data.spans
        if (eff <= spans.first().startMs) {
            drawText(layout, color = unsungColor)
            return@Canvas
        }

        val featherHalf = 14.dp.toPx()
        for (w in wordDraws) {
            val sp = w.span
            when {
                eff >= sp.endMs -> {
                    drawText(w.glowLayout, color = sungColor, topLeft = Offset(w.leftX, w.glowTopY))
                    drawText(w.wordLayout, color = sungColor, topLeft = Offset(w.leftX, w.topY))
                }
                eff <= sp.startMs -> {
                    drawText(w.wordLayout, color = unsungColor, topLeft = Offset(w.leftX, w.topY))
                }
                else -> {
                    val spanMs = max(60L, sp.endMs - sp.startMs)
                    val frac = ((eff - sp.startMs).toFloat() / spanMs.toFloat()).coerceIn(0f, 1f)
                    val durFactor = ((spanMs - 60L).coerceIn(30L, 240L)) / 240f
                    val wave = kotlin.math.sin(frac * kotlin.math.PI).toFloat()
                    val floatY = -2.6.dp.toPx() * wave * durFactor
                    val wScale = 1.0f + 0.040f * wave * durFactor
                    val wTilt = (kotlin.math.sin(frac * 2.0 * kotlin.math.PI) * 1.45 * wave * durFactor).toFloat()
                    val pivot = Offset(w.centerX, w.centerY)

                    val sweepX = w.leftX + (w.rightX - w.leftX) * frac
                    val wordBrush = Brush.horizontalGradient(
                        colorStops = arrayOf(
                            0.0f to sungColor,
                            0.35f to sweepStep1,
                            0.68f to sweepStep2,
                            1.0f to unsungColor
                        ),
                        startX = sweepX - featherHalf,
                        endX = sweepX + featherHalf * 0.65f
                    )
                    val glowAlpha = (frac * 1.3f).coerceIn(0f, 1f)

                    withTransform({
                        translate(left = 0f, top = floatY)
                        rotate(degrees = wTilt, pivot = pivot)
                        scale(scaleX = wScale, scaleY = wScale, pivot = pivot)
                    }) {
                        if (sweepX > w.leftX + 1f) {
                            clipRect(
                                left = w.leftX - 48f,
                                top = -120f,
                                right = sweepX + 6f,
                                bottom = size.height + 120f
                            ) {
                                drawText(
                                    textLayoutResult = w.glowLayout,
                                    color = sungColor,
                                    alpha = glowAlpha,
                                    topLeft = Offset(w.leftX, w.glowTopY)
                                )
                            }
                        }
                        drawText(
                            textLayoutResult = w.wordLayout,
                            brush = wordBrush,
                            topLeft = Offset(w.leftX, w.topY)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LyricsCircleChip(
    active: Boolean,
    isSolid: Boolean,
    highlightColor: Color? = null,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    val bg = when {
        highlightColor != null && isSolid -> highlightColor
        highlightColor != null -> highlightColor.copy(alpha = 0.42f)
        active -> Color.White.copy(alpha = 0.26f)
        else -> Color.White.copy(alpha = 0.10f)
    }
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(bg)
            .then(
                if (!isSolid && (active || highlightColor != null)) {
                    Modifier.border(0.75.dp, Color.White.copy(alpha = 0.36f), CircleShape)
                } else Modifier
            )
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

@Composable
private fun LyricsMiniScrubber(
    progressProvider: () -> Float,
    accentColor: Color,
    onSeekFraction: (Float) -> Unit
) {
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(24.dp)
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
        val displayFrac = if (dragging) dragFraction else progressProvider()
        val midY = size.height / 2f
        val thumbX = (size.width * displayFrac).coerceIn(0f, size.width)
        drawLine(
            color = Color.White.copy(alpha = 0.24f),
            start = Offset(0f, midY),
            end = Offset(size.width, midY),
            strokeWidth = 3.5.dp.toPx(),
            cap = StrokeCap.Round
        )
        drawLine(
            brush = Brush.horizontalGradient(listOf(accentColor, Color.White)),
            start = Offset(0f, midY),
            end = Offset(thumbX, midY),
            strokeWidth = 4.2.dp.toPx(),
            cap = StrokeCap.Round
        )
        drawCircle(color = accentColor.copy(alpha = 0.42f), radius = 11.dp.toPx(), center = Offset(thumbX, midY))
        drawCircle(color = Color.White, radius = 6.2.dp.toPx(), center = Offset(thumbX, midY))
    }
}
