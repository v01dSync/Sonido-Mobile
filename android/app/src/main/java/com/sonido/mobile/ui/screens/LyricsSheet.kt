package com.sonido.mobile.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.Backdrop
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

private data class DisplayLyricWord(
    val text: String,
    val startMs: Long,
    val endMs: Long
)

private fun buildDisplayWords(line: LyricLine, useRomanized: Boolean): List<DisplayLyricWord> {
    if (!useRomanized) {
        return line.words.map { DisplayLyricWord(it.text, it.startMs.toLong(), it.endMs.toLong()) }
    }
    val hasWordRomanized = line.words.any { !it.romanized.isNullOrBlank() }
    if (line.words.isNotEmpty() && hasWordRomanized) {
        return line.words.map { w ->
            DisplayLyricWord(
                text = w.romanized?.takeIf { it.isNotBlank() } ?: w.text,
                startMs = w.startMs.toLong(),
                endMs = w.endMs.toLong()
            )
        }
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
    val totalDur = max(240L, lineEnd - lineStart)
    val totalChars = max(1, tokens.sumOf { it.length })
    var cur = lineStart
    return tokens.mapIndexed { idx, tok ->
        val dur = if (idx == tokens.lastIndex) {
            max(40L, lineEnd - cur)
        } else {
            max(40L, (totalDur * tok.length) / totalChars)
        }
        val end = minOf(lineEnd, cur + dur)
        val item = DisplayLyricWord(tok, cur, max(cur + 40L, end))
        cur = end
        item
    }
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
    Box(modifier = Modifier.fillMaxSize()) {
        val backdropColors = if (isSolid) {
            listOf(
                lerp(Color(0xFF1A1E24), primary, 0.70f),
                lerp(Color(0xFF0E1216), primary, 0.48f),
                Color(0xFF090B0E)
            )
        } else {
            listOf(
                lerp(Color(0xBA0A080C), primary, 0.46f),
                lerp(Color(0xCC060508), primary, 0.30f),
                Color(0xEC040406)
            )
        }

        // Static captured sibling atmosphere backdrop for GPU Liquid Glass refraction
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (!isSolid) Modifier.sonidoGlassSource(lyricsBackdrop, null) else Modifier)
        ) {
            if (!isSolid) {
                CoverArt(
                    coverUrl = track.coverUrl,
                    coverDataUrl = track.coverDataUrl,
                    size = 720.dp,
                    cornerRadius = 0.dp,
                    modifier = Modifier
                        .fillMaxSize()
                        .blur(22.dp)
                        .alpha(0.72f)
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

            // Scrolling 60fps Live Karaoke Lyrics Canvas (edge-faded, manual scroll aware)
            Box(modifier = Modifier.weight(1f)) {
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
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.56f))
                        )
                    )
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Sleek Frosted Glass Quick Action Pill Tray
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (!isSolid) {
                                Modifier
                                    .sonidoLiquidGlass(backdrop = lyricsBackdrop, shape = CircleShape, interactive = false, blurDp = 14f, scrimAlpha = 0.24f, forceDark = true)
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
                            backdrop = lyricsBackdrop,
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
                        backdrop = lyricsBackdrop,
                        onClick = onToggleRomanize
                    ) {
                        Icon(Icons.Rounded.Translate, "Romanize", tint = Color.White, modifier = Modifier.size(18.dp))
                    }

                    LyricsCircleChip(
                        active = lyricScaleStep != 1,
                        isSolid = isSolid,
                        backdrop = lyricsBackdrop,
                        onClick = { lyricScaleStep = (lyricScaleStep + 1) % 3 }
                    ) {
                        Icon(Icons.Rounded.FormatSize, "Text size", tint = Color.White, modifier = Modifier.size(18.dp))
                    }

                    LyricsCircleChip(
                        active = showOffsetStrip || offsetMs != 0L,
                        isSolid = isSolid,
                        backdrop = lyricsBackdrop,
                        onClick = { showOffsetStrip = !showOffsetStrip }
                    ) {
                        Icon(Icons.Rounded.Schedule, "Sync offset", tint = Color.White, modifier = Modifier.size(18.dp))
                    }

                    LyricsCircleChip(
                        active = true,
                        isSolid = isSolid,
                        highlightColor = if (isSolid) SonidoColors.SolidWarmPeach else accent,
                        backdrop = lyricsBackdrop,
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
                    positionMsFlow = positionMsFlow,
                    durationMs = safeDuration,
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
private fun LyricsScrubberSection(
    positionMsFlow: StateFlow<Long>,
    durationMs: Long,
    accentColor: Color,
    onSeek: (Long) -> Unit
) {
    val rawPos by positionMsFlow.collectAsState()
    val safePos = rawPos.coerceIn(0L, durationMs)
    val remaining = (durationMs - safePos).coerceAtLeast(0L)
    val progress = (safePos.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)

    LyricsMiniScrubber(
        progress = progress,
        accentColor = accentColor,
        onSeekFraction = { frac -> onSeek((frac * durationMs.toFloat()).toLong()) }
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(formatDurationMs(safePos), color = Color.White.copy(alpha = 0.72f), fontSize = 11.sp)
        Text("-${formatDurationMs(remaining)}", color = Color.White.copy(alpha = 0.72f), fontSize = 11.sp)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LyricsScrollingCanvas(
    trackId: String,
    lines: List<LyricLine>,
    syncMode: String?,
    positionMsFlow: StateFlow<Long>,
    isPlaying: Boolean,
    offsetMs: Long,
    romanizeEnabled: Boolean,
    activeFontSp: TextUnit,
    inactiveFontSp: TextUnit,
    accent: Color,
    onSeek: (Long) -> Unit
) {
    val rawPosMs by positionMsFlow.collectAsState()
    var smoothPosMs by remember(trackId) { mutableLongStateOf(rawPosMs) }

    LaunchedEffect(rawPosMs, isPlaying, trackId) {
        if (abs(rawPosMs - smoothPosMs) > 360L || !isPlaying) {
            smoothPosMs = rawPosMs
        }
        if (!isPlaying) return@LaunchedEffect
        val basePos = rawPosMs
        val startNs = withFrameNanos { it }
        while (isActive) {
            withFrameNanos { nowNs ->
                smoothPosMs = basePos + (nowNs - startNs) / 1_000_000L
            }
        }
    }

    val effPos = max(0L, smoothPosMs + 80L - offsetMs)
    val activeIdx = remember(lines, effPos) {
        findActiveLyricLineIndex(lines, effPos)
    }

    val listState = rememberLazyListState()
    var pauseAutoScrollUntilMs by remember(trackId) { mutableLongStateOf(0L) }
    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress) {
            pauseAutoScrollUntilMs = System.currentTimeMillis() + 2600L
        }
    }

    LaunchedEffect(activeIdx) {
        if (activeIdx >= 0 && activeIdx < lines.size && System.currentTimeMillis() >= pauseAutoScrollUntilMs) {
            runCatching {
                listState.animateScrollToItem(
                    index = activeIdx,
                    scrollOffset = -220
                )
            }
        }
    }

    val canSeek = syncMode == "word" || syncMode == "line"
    val lineGap = (activeFontSp.value * 0.78f).dp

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
                        0.11f to Color.Black,
                        0.87f to Color.Black,
                        1.0f to Color.Transparent
                    ),
                    blendMode = BlendMode.DstIn
                )
            },
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 44.dp),
        verticalArrangement = Arrangement.spacedBy(lineGap)
    ) {
        itemsIndexed(lines, key = { idx, line -> "${idx}_${line.startMs}" }) { idx, line ->
            val isActive = idx == activeIdx
            val isPast = activeIdx >= 0 && idx < activeIdx
            val showRomanizedPrimary = romanizeEnabled && !line.romanized.isNullOrBlank()
            val primaryText = if (showRomanizedPrimary) line.romanized!! else line.text
            val secondaryOriginal = if (showRomanizedPrimary) line.text else null
            val displayWords = remember(line, showRomanizedPrimary) {
                buildDisplayWords(line, showRomanizedPrimary)
            }

            val lineScale by animateFloatAsState(
                targetValue = if (isActive) 1.05f else 0.94f,
                animationSpec = spring(dampingRatio = 0.76f, stiffness = 400f),
                label = "lyricLineScale"
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        scaleX = lineScale
                        scaleY = lineScale
                        transformOrigin = TransformOrigin(0f, 0.5f)
                    }
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(enabled = canSeek) {
                        onSeek((line.startMs.toLong() + offsetMs).coerceAtLeast(0L))
                    }
                    .padding(vertical = 4.dp, horizontal = 4.dp)
            ) {
                if (isActive && displayWords.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        displayWords.forEach { w ->
                            val wStart = w.startMs
                            val wEnd = max(wStart + 50L, w.endMs)
                            val frac = ((effPos - wStart).toFloat() / (wEnd - wStart).toFloat()).coerceIn(0f, 1f)
                            val activeWord = effPos >= wStart && effPos < wEnd
                            val wordColor = when {
                                effPos >= wEnd -> Color.White
                                effPos > wStart -> lerp(Color.White.copy(alpha = 0.40f), Color.White, 0.35f + 0.65f * frac)
                                else -> Color.White.copy(alpha = 0.30f)
                            }
                            val liftPx = if (activeWord) -(2.5f * kotlin.math.sin(frac * Math.PI).toFloat()) else 0f
                            val wScale = if (activeWord) 1.0f + 0.045f * kotlin.math.sin(frac * Math.PI).toFloat() else 1f
                            Text(
                                text = w.text.trimEnd(),
                                color = wordColor,
                                fontSize = activeFontSp,
                                lineHeight = activeFontSp * 1.24f,
                                fontWeight = FontWeight.Black,
                                style = if (effPos >= wStart) {
                                    TextStyle(shadow = UiShadow(color = accent.copy(alpha = 0.65f), blurRadius = 18f))
                                } else {
                                    TextStyle.Default
                                },
                                modifier = Modifier.graphicsLayer {
                                    translationY = liftPx.dp.toPx()
                                    scaleX = wScale
                                    scaleY = wScale
                                }
                            )
                        }
                    }
                } else {
                    Text(
                        text = primaryText,
                        color = when {
                            isActive -> Color.White
                            isPast -> Color.White.copy(alpha = 0.44f)
                            else -> Color.White.copy(alpha = 0.28f)
                        },
                        fontSize = if (isActive) activeFontSp else inactiveFontSp,
                        lineHeight = (if (isActive) activeFontSp else inactiveFontSp) * 1.25f,
                        fontWeight = if (isActive) FontWeight.Black else FontWeight.ExtraBold,
                        style = if (isActive) {
                            TextStyle(shadow = UiShadow(color = accent.copy(alpha = 0.65f), blurRadius = 18f))
                        } else {
                            TextStyle.Default
                        }
                    )
                }

                if (!secondaryOriginal.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = secondaryOriginal,
                        color = Color.White.copy(alpha = if (isActive) 0.72f else 0.36f),
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Medium
                    )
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
    backdrop: Backdrop? = null,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    val bg = when {
        highlightColor != null && isSolid -> highlightColor
        highlightColor != null -> highlightColor.copy(alpha = 0.38f)
        active -> Color.White.copy(alpha = 0.26f)
        else -> Color.White.copy(alpha = 0.12f)
    }
    Box(
        modifier = Modifier
            .size(38.dp)
            .then(
                if (!isSolid) {
                    Modifier
                        .sonidoLiquidGlass(
                            backdrop = backdrop,
                            shape = CircleShape,
                            blurDp = 10f,
                            scrimAlpha = if (active) 0.34f else 0.24f,
                            tintColor = highlightColor?.copy(alpha = 0.24f),
                            forceDark = true
                        )
                        .sonidoBubbleHighlight(isDark = true, cornerFraction = 0.5f)
                } else {
                    Modifier.clip(CircleShape).background(bg)
                }
            )
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

@Composable
private fun LyricsMiniScrubber(
    progress: Float,
    accentColor: Color,
    onSeekFraction: (Float) -> Unit
) {
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(progress) }
    val displayFrac = if (dragging) dragFraction else progress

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
