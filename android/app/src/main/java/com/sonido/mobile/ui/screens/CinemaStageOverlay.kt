package com.sonido.mobile.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.text.TextLayoutResult
import com.sonido.mobile.data.CodeIdeMode
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow as UiShadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.Backdrop
import com.sonido.mobile.data.CodeLang
import com.sonido.mobile.data.CodeLine
import com.sonido.mobile.data.CodeLyricsBuilder
import com.sonido.mobile.data.CodeTokenKind
import com.sonido.mobile.data.UiStyle
import com.sonido.mobile.ui.components.CoverArt
import com.sonido.mobile.ui.theme.LocalSonidoUiStyle
import com.sonido.mobile.ui.theme.SonidoColors
import com.sonido.mobile.ui.theme.rememberSonidoLayerBackdrop
import com.sonido.mobile.ui.theme.sonidoBubbleHighlight
import com.sonido.mobile.ui.theme.sonidoGlassSource
import com.sonido.mobile.ui.theme.sonidoLiquidGlass
import com.sonido.mobile.ui.theme.toComposeColor
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import uniffi.sonido_core.AudioFrame
import uniffi.sonido_core.ColorPalette
import uniffi.sonido_core.LyricLine
import uniffi.sonido_core.LyricsTrack
import uniffi.sonido_core.PlaybackSnapshot
import uniffi.sonido_core.TrackInfo
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

enum class CinemaTheme(val label: String) {
    CONSTELLATION("Constellation"),
    EDITORIAL("Editorial"),
    MESSAGES("Messages"),
    CODE("Code IDE")
}

@Composable
fun CinemaStageOverlay(
    track: TrackInfo?,
    playback: PlaybackSnapshot,
    positionMsFlow: StateFlow<Long>,
    audioFrameFlow: StateFlow<AudioFrame?>,
    lyrics: LyricsTrack?,
    palette: ColorPalette,
    offsetMs: Long,
    romanizeEnabled: Boolean,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit,
    onOpenNowPlaying: () -> Unit = onClose,
    onAdjustOffset: (Long) -> Unit = {},
    onResetOffset: () -> Unit = {}
) {
    val uiStyle = LocalSonidoUiStyle.current
    val isSolid = uiStyle == UiStyle.SOLID_EXPRESSIVE
    var selectedTheme by remember { mutableStateOf(CinemaTheme.CONSTELLATION) }
    var codeLang by remember { mutableStateOf(CodeLang.PYTHON) }
    var ideMode by remember { mutableStateOf(CodeIdeMode.AUTO_FLIP) }
    var albumBlurEnabled by remember { mutableStateOf(true) }
    var showClock by remember { mutableStateOf(true) }
    var showStageSettings by remember { mutableStateOf(false) }
    var codeIsDarkPhase by remember { mutableStateOf(false) }
    val lines = lyrics?.lines ?: emptyList()
    val cinemaBackdrop = rememberSonidoLayerBackdrop()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(if (isSolid) Color(0xFF0E100C) else Color(0xFF04060B))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                if (showStageSettings) showStageSettings = false
            }
    ) {
        // Captured stage canvas behind floating clock & bottom Cinema dock
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (!isSolid) Modifier.sonidoGlassSource(cinemaBackdrop, null) else Modifier)
        ) {
            when (selectedTheme) {
                CinemaTheme.CONSTELLATION -> ConstellationStage(
                    trackId = track?.id.orEmpty(),
                    lines = lines,
                    positionMsFlow = positionMsFlow,
                    audioFrameFlow = audioFrameFlow,
                    isPlaying = playback.isPlaying,
                    offsetMs = offsetMs,
                    romanizeEnabled = romanizeEnabled,
                    palette = palette,
                    isSolid = isSolid
                )
                CinemaTheme.EDITORIAL -> EditorialStage(
                    track = track,
                    lines = lines,
                    positionMsFlow = positionMsFlow,
                    audioFrameFlow = audioFrameFlow,
                    isPlaying = playback.isPlaying,
                    offsetMs = offsetMs,
                    romanizeEnabled = romanizeEnabled,
                    palette = palette,
                    isSolid = isSolid
                )
                CinemaTheme.MESSAGES -> MessagesStage(
                    track = track,
                    lines = lines,
                    positionMsFlow = positionMsFlow,
                    audioFrameFlow = audioFrameFlow,
                    isPlaying = playback.isPlaying,
                    offsetMs = offsetMs,
                    lyricsSource = lyrics?.source,
                    palette = palette,
                    romanizeEnabled = romanizeEnabled,
                    isSolid = isSolid
                )
                CinemaTheme.CODE -> {
                    val rawPos by positionMsFlow.collectAsState()
                    val effPos = max(0L, rawPos + 80L - offsetMs)
                    CodeIdeStage(
                        track = track,
                        lines = lines,
                        effPos = effPos,
                        isPlaying = playback.isPlaying,
                        palette = palette,
                        romanizeEnabled = romanizeEnabled,
                        codeLang = codeLang,
                        ideMode = ideMode,
                        albumBlurEnabled = albumBlurEnabled,
                        onDarkPhaseChanged = { codeIsDarkPhase = it },
                        onSelectLang = { codeLang = it }
                    )
                }
            }
        }

        // Video-style Minimal Ambient Top Clock (all stages, controlled by Settings toggle)
        if (showClock) {
            val useDarkClockText = selectedTheme == CinemaTheme.CODE && !codeIsDarkPhase
            CinemaTopClock(
                darkText = useDarkClockText,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 14.dp)
            )
        }

        // Two Detached Floating Bottom Capsules (+ Settings Popover above Dock)
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AnimatedVisibility(
                visible = showStageSettings,
                enter = fadeIn(tween(180)),
                exit = fadeOut(tween(140))
            ) {
                CinemaStageSettingsCard(
                    albumBlurEnabled = albumBlurEnabled,
                    showClock = showClock,
                    ideMode = ideMode,
                    codeLang = codeLang,
                    offsetMs = offsetMs,
                    onToggleAlbumBlur = { albumBlurEnabled = !albumBlurEnabled },
                    onToggleClock = { showClock = !showClock },
                    onCycleIdeMode = { ideMode = ideMode.next() },
                    onCycleCodeLang = { codeLang = codeLang.next() },
                    onAdjustOffset = onAdjustOffset,
                    onResetOffset = onResetOffset,
                    onExit = onClose
                )
            }

            // Capsule 1: Expanding-active icon+label mode selector + Settings gear (1-tap, zero clipping)
            Row(
                modifier = Modifier
                    .cinemaDockCapsule(isSolid = isSolid, backdrop = cinemaBackdrop)
                    .padding(horizontal = 6.dp, vertical = 5.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CinemaTheme.entries.forEach { theme ->
                    val active = theme == selectedTheme
                    val activePillBg = if (isSolid) SonidoColors.SolidOliveLime else Color.White
                    val activePillInk = if (isSolid) Color(0xFF13170A) else SonidoColors.InkDark
                    val iconVec = when (theme) {
                        CinemaTheme.CONSTELLATION -> Icons.Rounded.AutoAwesome
                        CinemaTheme.EDITORIAL -> Icons.Rounded.FormatQuote
                        CinemaTheme.MESSAGES -> Icons.Rounded.ChatBubble
                        CinemaTheme.CODE -> Icons.Rounded.Code
                    }
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (active) activePillBg else Color.White.copy(alpha = 0.08f))
                            .clickable { selectedTheme = theme }
                            .animateContentSize(animationSpec = spring(dampingRatio = 0.84f, stiffness = 360f))
                            .padding(horizontal = if (active) 12.dp else 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = iconVec,
                            contentDescription = theme.label,
                            tint = if (active) activePillInk else Color.White.copy(alpha = 0.84f),
                            modifier = Modifier.size(16.dp)
                        )
                        AnimatedVisibility(
                            visible = active,
                            enter = expandHorizontally(expandFrom = Alignment.Start) + fadeIn(),
                            exit = shrinkHorizontally(shrinkTowards = Alignment.Start) + fadeOut()
                        ) {
                            Text(
                                text = theme.label,
                                color = activePillInk,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(
                            if (showStageSettings) Color.White.copy(alpha = 0.24f)
                            else Color.White.copy(alpha = 0.08f)
                        )
                        .clickable { showStageSettings = !showStageSettings },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = "Cinema Settings",
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            // Capsule 2: Track metadata (tap to open Now Playing) + Play/Pause, Next, Close controls
            Row(
                modifier = Modifier
                    .widthIn(max = 420.dp)
                    .fillMaxWidth()
                    .cinemaDockCapsule(isSolid = isSolid, backdrop = cinemaBackdrop)
                    .clickable(enabled = track != null) { onOpenNowPlaying() }
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (track != null) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        CoverArt(
                            coverUrl = track.coverUrl,
                            coverDataUrl = track.coverDataUrl,
                            size = 34.dp,
                            cornerRadius = 17.dp
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = track.title,
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = track.artist,
                                color = Color.White.copy(alpha = 0.68f),
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                } else {
                    Spacer(modifier = Modifier.weight(1f))
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(
                                if (isSolid) SonidoColors.SolidOliveLime.copy(alpha = 0.22f)
                                else Color.White.copy(alpha = 0.14f)
                            )
                            .clickable { onTogglePlayPause() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = "Play/Pause",
                            tint = if (isSolid) SonidoColors.SolidOliveLime else Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.10f))
                            .clickable { onNext() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.SkipNext, "Next", tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.10f))
                            .clickable { onClose() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Close, "Exit", tint = Color.White, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun Modifier.cinemaDockCapsule(isSolid: Boolean, backdrop: Backdrop): Modifier =
    if (!isSolid) {
        this
            .sonidoLiquidGlass(
                backdrop = backdrop,
                shape = CircleShape,
                interactive = false,
                blurDp = 10f,
                scrimAlpha = 0.36f,
                forceDark = true
            )
            .sonidoBubbleHighlight(isDark = true, cornerFraction = 0.5f)
    } else {
        this
            .clip(CircleShape)
            .background(Color(0xF0191C15))
    }

@Composable
private fun CinemaTopClock(
    modifier: Modifier = Modifier,
    darkText: Boolean = false
) {
    var dateTimePair by remember {
        mutableStateOf(
            Pair(
                SimpleDateFormat("EEE, d MMM", Locale.getDefault()).format(Date()),
                SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
            )
        )
    }
    LaunchedEffect(Unit) {
        while (isActive) {
            dateTimePair = Pair(
                SimpleDateFormat("EEE, d MMM", Locale.getDefault()).format(Date()),
                SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
            )
            delay(5000L)
        }
    }
    val dateColor by animateColorAsState(
        targetValue = if (darkText) Color(0xFF475569) else Color.White.copy(alpha = 0.72f),
        animationSpec = tween(600),
        label = "clockDateColor"
    )
    val timeColor by animateColorAsState(
        targetValue = if (darkText) Color(0xFF2B3645) else Color.White,
        animationSpec = tween(600),
        label = "clockTimeColor"
    )
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = dateTimePair.first,
            color = dateColor,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium
        )
        Text(
            text = dateTimePair.second,
            color = timeColor,
            fontSize = 36.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = (-1.0).sp
        )
    }
}

@Composable
private fun CinemaStageSettingsCard(
    albumBlurEnabled: Boolean,
    showClock: Boolean,
    ideMode: CodeIdeMode,
    codeLang: CodeLang,
    offsetMs: Long,
    onToggleAlbumBlur: () -> Unit,
    onToggleClock: () -> Unit,
    onCycleIdeMode: () -> Unit,
    onCycleCodeLang: () -> Unit,
    onAdjustOffset: (Long) -> Unit,
    onResetOffset: () -> Unit,
    onExit: () -> Unit
) {
    Column(
        modifier = Modifier
            .widthIn(min = 264.dp, max = 320.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(Color(0xE81C1E22))
            .border(0.9.dp, Color(0x30FFFFFF), RoundedCornerShape(22.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {}
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Cinema Stage",
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Exit to Sonido",
                color = Color.White.copy(alpha = 0.88f),
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color(0x28FFFFFF))
                    .clickable { onExit() }
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }
        CinemaSettingsToggleRow("Album Blur", albumBlurEnabled, onToggleAlbumBlur)
        CinemaSettingsToggleRow("Lockscreen Clock", showClock, onToggleClock)
        CinemaSettingsValueRow("IDE Mode", ideMode.label, onCycleIdeMode)
        CinemaSettingsValueRow("Code Language", codeLang.displayLabel, onCycleCodeLang)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val sign = if (offsetMs > 0) "+" else ""
            Text(
                text = "Sync Offset ($sign${offsetMs}ms)",
                color = Color(0xFFB8C2CE),
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium
            )
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                listOf("-0.25s" to { onAdjustOffset(-250L) }, "0" to onResetOffset, "+0.25s" to { onAdjustOffset(250L) }).forEach { (label, action) ->
                    Text(
                        text = label,
                        color = Color.White,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color(0x26FFFFFF))
                            .clickable { action() }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun CinemaSettingsToggleRow(
    label: String,
    enabled: Boolean,
    onToggle: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = Color(0xFFB8C2CE),
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium
        )
        Text(
            text = if (enabled) "ON" else "OFF",
            color = if (enabled) Color(0xFF101419) else Color.White.copy(alpha = 0.78f),
            fontSize = 10.5.sp,
            fontWeight = FontWeight.ExtraBold,
            modifier = Modifier
                .clip(CircleShape)
                .background(if (enabled) Color.White else Color(0x26FFFFFF))
                .clickable { onToggle() }
                .padding(horizontal = 12.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun CinemaSettingsValueRow(
    label: String,
    value: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = Color(0xFFB8C2CE),
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium
        )
        Text(
            text = value,
            color = Color.White,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .clip(CircleShape)
                .background(Color(0x26FFFFFF))
                .clickable { onClick() }
                .padding(horizontal = 11.dp, vertical = 4.dp)
        )
    }
}

private data class ConstellationWordNode(
    val text: String,
    val startMs: Long,
    val endMs: Long,
    val pos: Offset
)

private fun buildConstellationWordNodes(
    trackId: String,
    lines: List<LyricLine>,
    romanizeEnabled: Boolean
): List<ConstellationWordNode> {
    if (lines.isEmpty()) return emptyList()
    val rawWords = ArrayList<Triple<String, Long, Long>>(lines.size * 6)
    for (line in lines) {
        val useRom = romanizeEnabled && !line.romanized.isNullOrBlank()
        val hasWordRom = line.words.any { !it.romanized.isNullOrBlank() }
        if (line.words.isNotEmpty() && (!useRom || hasWordRom)) {
            for (w in line.words) {
                val txt = (if (useRom) w.romanized?.takeIf { it.isNotBlank() } ?: w.text else w.text).trim()
                if (txt.isNotEmpty()) {
                    rawWords.add(Triple(txt, w.startMs.toLong(), max(w.startMs.toLong() + 60L, w.endMs.toLong())))
                }
            }
        } else {
            val lineStr = (if (useRom) line.romanized else line.text).orEmpty().trim()
            val tokens = lineStr.split(Regex("\\s+")).filter { it.isNotEmpty() }
            if (tokens.isNotEmpty()) {
                val lStart = line.startMs.toLong()
                val lEnd = max(lStart + 300L, line.endMs.toLong())
                val dur = lEnd - lStart
                val chars = max(1, tokens.sumOf { it.length })
                var cur = lStart
                tokens.forEachIndexed { idx, tok ->
                    val seg = if (idx == tokens.lastIndex) max(50L, lEnd - cur) else max(50L, (dur * tok.length) / chars)
                    val end = min(lEnd, cur + seg)
                    rawWords.add(Triple(tok, cur, max(cur + 50L, end)))
                    cur = end
                }
            }
        }
    }

    // True 2D seeded random-walk star constellation in DP units with collision avoidance
    val rng = Random(trackId.hashCode().toLong() * 31L + rawWords.size)
    val nodes = ArrayList<ConstellationWordNode>(rawWords.size)
    var wx = 0f
    var wy = 0f
    var heading = rng.nextFloat() * (2f * PI.toFloat())

    rawWords.forEachIndexed { idx, (txt, st, en) ->
        if (idx > 0) {
            var bestPos = Offset(wx + 125f, wy)
            var bestScore = -1f
            var chosenHeading = heading

            for (attempt in 0 until 16) {
                // Wide randomized angular turns so stars zig-zag across all 2D quadrants (not 1D horizontal)
                val turnSpread = if (attempt < 8) 2.35f else 3.14f
                val candHeading = heading + (rng.nextFloat() * 2f - 1f) * turnSpread
                val distDp = 112f + rng.nextFloat() * 68f + (txt.length * 2.8f).coerceAtMost(28f)
                val cx = wx + cos(candHeading) * distDp
                val cy = wy + sin(candHeading) * distDp
                val cand = Offset(cx, cy)

                // Check clearance against recent 18 constellation vertices so words never crowd
                var minNeighbor = Float.MAX_VALUE
                val lookbackStart = max(0, nodes.size - 18)
                for (j in lookbackStart until nodes.size) {
                    val d = hypot(cand.x - nodes[j].pos.x, cand.y - nodes[j].pos.y)
                    if (d < minNeighbor) minNeighbor = d
                }
                if (minNeighbor >= 94f) {
                    bestPos = cand
                    chosenHeading = candHeading
                    break
                }
                if (minNeighbor > bestScore) {
                    bestScore = minNeighbor
                    bestPos = cand
                    chosenHeading = candHeading
                }
            }
            wx = bestPos.x
            wy = bestPos.y
            heading = chosenHeading
        }
        nodes.add(ConstellationWordNode(txt, st, en, Offset(wx, wy)))
    }
    return nodes
}

private fun findActiveWordNodeIndex(nodes: List<ConstellationWordNode>, effPos: Long): Int {
    if (nodes.isEmpty()) return 0
    var lo = 0
    var hi = nodes.size - 1
    var ans = 0
    while (lo <= hi) {
        val mid = (lo + hi) ushr 1
        if (nodes[mid].startMs <= effPos) {
            ans = mid
            lo = mid + 1
        } else {
            hi = mid - 1
        }
    }
    return ans
}

@Composable
private fun ConstellationStage(
    trackId: String,
    lines: List<LyricLine>,
    positionMsFlow: StateFlow<Long>,
    audioFrameFlow: StateFlow<AudioFrame?>,
    isPlaying: Boolean,
    offsetMs: Long,
    romanizeEnabled: Boolean,
    palette: ColorPalette,
    isSolid: Boolean
) {
    val rawAccent = palette.accent.toComposeColor()
    val rawPrimary = palette.primary.toComposeColor()
    val filamentColor = if (isSolid) SonidoColors.SolidOliveLime else lerp(Color(0xFF38BDF8), rawAccent, 0.35f)
    val textMeasurer = rememberTextMeasurer()

    val nodes = remember(trackId, lines, romanizeEnabled) {
        buildConstellationWordNodes(trackId, lines, romanizeEnabled)
    }

    val smoothPosState = rememberSmoothPositionState(
        positionMsFlow = positionMsFlow,
        isPlaying = isPlaying,
        trackId = trackId
    )
    val focusIdx by remember(nodes, offsetMs, trackId) {
        derivedStateOf {
            findActiveWordNodeIndex(nodes, max(0L, smoothPosState.longValue + 80L - offsetMs))
        }
    }
    val densityPx = LocalDensity.current.density
    val targetCoordPx = (nodes.getOrNull(focusIdx)?.pos ?: Offset.Zero) * densityPx
    val camCenterPx by animateOffsetAsState(
        targetValue = targetCoordPx,
        animationSpec = spring(dampingRatio = 0.86f, stiffness = 130f),
        label = "constellationCam"
    )
    val smoothFocusFloat by animateFloatAsState(
        targetValue = focusIdx.toFloat(),
        animationSpec = spring(dampingRatio = 0.80f, stiffness = 210f),
        label = "constellationFocus"
    )
    val effPos = max(0L, smoothPosState.longValue + 80L - offsetMs)
    val audioFrame by audioFrameFlow.collectAsState()
    val beatPulse = (audioFrame?.beat ?: 0f).coerceIn(0f, 1f)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(if (isSolid) Color(0xFF0E100C) else Color(0xFF04060A))
    ) {
        // Dual-tone cosmic nebula glow matching album palette (or subtle tonal wash in Solid)
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        rawPrimary.copy(alpha = if (isSolid) 0.20f else 0.32f),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.25f, h * 0.42f),
                    radius = w * 0.85f
                ),
                radius = w * 0.85f,
                center = Offset(w * 0.25f, h * 0.42f)
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        filamentColor.copy(alpha = if (isSolid) 0.14f else 0.24f),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.82f, h * 0.30f),
                    radius = w * 0.78f
                ),
                radius = w * 0.78f,
                center = Offset(w * 0.82f, h * 0.30f)
            )
        }

        if (nodes.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "Waiting for synced lyrics...",
                    color = Color.White.copy(alpha = 0.6f),
                    fontSize = 18.sp
                )
            }
            return
        }

        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width / 2f
            val cy = size.height * 0.44f
            fun toScreen(worldDp: Offset): Offset = Offset(
                cx + (worldDp.x * densityPx - camCenterPx.x),
                cy + (worldDp.y * densityPx - camCenterPx.y)
            )

            // 2-layer parallax drifting starfield dust & tiny twinkle crosses
            for (s in 0 until 54) {
                val speed = if (s % 3 == 0) 0.24f else 0.12f
                val rawX = (((s * 173 + 41) % 997) / 997f) * size.width - (camCenterPx.x * speed)
                val rawY = (((s * 293 + 97) % 991) / 991f) * size.height - (camCenterPx.y * speed)
                val sx = ((rawX % size.width) + size.width) % size.width
                val sy = ((rawY % size.height) + size.height) % size.height
                drawCircle(
                    color = Color.White.copy(alpha = 0.08f + (s % 5) * 0.04f),
                    radius = 1.0f + (s % 3) * 0.55f,
                    center = Offset(sx, sy)
                )
            }

            val windowStart = max(0, focusIdx - 9)
            val windowEnd = min(nodes.lastIndex, focusIdx + 10)

            // Secondary faint cross-mesh lines between nearby 2D constellation stars
            for (i in windowStart..windowEnd) {
                val p1 = toScreen(nodes[i].pos)
                for (j in i + 2..min(windowEnd, i + 5)) {
                    val distDp = hypot(nodes[i].pos.x - nodes[j].pos.x, nodes[i].pos.y - nodes[j].pos.y)
                    if (distDp < 190f) {
                        val p2 = toScreen(nodes[j].pos)
                        drawLine(
                            color = Color.White.copy(alpha = 0.055f),
                            start = p1,
                            end = p2,
                            strokeWidth = 0.65.dp.toPx()
                        )
                    }
                }
            }

            // Primary constellation polygon beams (smooth alpha falloff + bright active rays)
            for (i in windowStart until windowEnd) {
                val p1 = toScreen(nodes[i].pos)
                val p2 = toScreen(nodes[i + 1].pos)
                val distFromFocus = min(abs(i - smoothFocusFloat), abs(i + 1 - smoothFocusFloat))
                val touchesFocus = (i == focusIdx - 1 || i == focusIdx)
                if (touchesFocus) {
                    val isIncoming = (i == focusIdx - 1)
                    val node = nodes[focusIdx]
                    val beamAlpha = if (isIncoming) 0.96f else 0.72f
                    drawLine(
                        color = filamentColor.copy(alpha = 0.22f),
                        start = p1,
                        end = p2,
                        strokeWidth = 5.5.dp.toPx()
                    )
                    drawLine(
                        color = filamentColor.copy(alpha = beamAlpha),
                        start = p1,
                        end = p2,
                        strokeWidth = 1.55.dp.toPx()
                    )
                    if (isIncoming) {
                        val segDur = max(120L, min(320L, node.endMs - node.startMs))
                        val travelFrac = ((effPos - node.startMs).toFloat() / segDur.toFloat()).coerceIn(0f, 1f)
                        if (travelFrac < 1f) {
                            val pulsePt = Offset(
                                androidx.compose.ui.util.lerp(p1.x, p2.x, travelFrac),
                                androidx.compose.ui.util.lerp(p1.y, p2.y, travelFrac)
                            )
                            drawCircle(
                                color = Color.White.copy(alpha = 1f - travelFrac * 0.5f),
                                radius = 3.2.dp.toPx(),
                                center = pulsePt
                            )
                        }
                    }
                } else {
                    val lineAlpha = (0.20f - distFromFocus * 0.022f).coerceIn(0.04f, 0.20f)
                    drawLine(
                        color = Color.White.copy(alpha = lineAlpha),
                        start = p1,
                        end = p2,
                        strokeWidth = 0.85.dp.toPx()
                    )
                }
            }

            // Morphing star vertices & typography
            for (i in windowStart..windowEnd) {
                val node = nodes[i]
                val vertex = toScreen(node.pos)
                val emphasis = (1f - abs(i - smoothFocusFloat)).coerceIn(0f, 1f)
                val distSteps = abs(i - focusIdx)
                val isPast = i < focusIdx
                val baseWordAlpha = when {
                    isPast -> (0.42f - distSteps * 0.04f).coerceIn(0.10f, 0.42f)
                    else -> (0.55f - distSteps * 0.045f).coerceIn(0.12f, 0.55f)
                }
                val finalAlpha = androidx.compose.ui.util.lerp(baseWordAlpha, 1f, emphasis)

                if (emphasis > 0.10f) {
                    val sparkSize = ((3.5f + 6.8f * emphasis) + beatPulse * 3.0f * emphasis).dp.toPx()
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(filamentColor.copy(alpha = 0.52f * emphasis), Color.Transparent),
                            center = vertex,
                            radius = sparkSize * 2.5f
                        ),
                        radius = sparkSize * 2.5f,
                        center = vertex
                    )
                    val starPath = Path().apply {
                        moveTo(vertex.x, vertex.y - sparkSize)
                        lineTo(vertex.x + sparkSize * 0.20f, vertex.y - sparkSize * 0.20f)
                        lineTo(vertex.x + sparkSize, vertex.y)
                        lineTo(vertex.x + sparkSize * 0.20f, vertex.y + sparkSize * 0.20f)
                        lineTo(vertex.x, vertex.y + sparkSize)
                        lineTo(vertex.x - sparkSize * 0.20f, vertex.y + sparkSize * 0.20f)
                        lineTo(vertex.x - sparkSize, vertex.y)
                        lineTo(vertex.x - sparkSize * 0.20f, vertex.y - sparkSize * 0.20f)
                        close()
                    }
                    drawPath(starPath, color = Color.White.copy(alpha = 0.70f + 0.30f * emphasis))
                } else {
                    drawCircle(
                        color = Color.White.copy(alpha = finalAlpha * 0.70f),
                        radius = 2.0.dp.toPx(),
                        center = vertex
                    )
                }

                val fontSize = androidx.compose.ui.util.lerp(14.5f, 36.0f, emphasis).sp
                val wordStyle = TextStyle(
                    color = Color.White.copy(alpha = finalAlpha),
                    fontSize = fontSize,
                    fontWeight = if (emphasis > 0.45f) FontWeight.Black else FontWeight.SemiBold,
                    letterSpacing = if (emphasis > 0.45f) (-0.6).sp else 0.sp,
                    shadow = if (emphasis > 0.15f) {
                        UiShadow(color = filamentColor.copy(alpha = 0.85f * emphasis), blurRadius = 22f * emphasis)
                    } else null
                )
                val layout = textMeasurer.measure(text = node.text, style = wordStyle)
                val topOffset = androidx.compose.ui.util.lerp(7f, 13f, emphasis).dp.toPx()
                val textX = vertex.x - layout.size.width / 2f
                val textY = vertex.y + topOffset
                if (textX + layout.size.width > -40f && textX < size.width + 40f &&
                    textY + layout.size.height > 65f && textY < size.height - 65f
                ) {
                    drawText(layout, topLeft = Offset(textX, textY))
                }
            }
        }
    }
}

private enum class EditorialWordStyle {
    PILL_CARD,
    SERIF_ITALIC,
    GLOW_BOLD
}

private data class EditorialWord(
    val index: Int,
    val text: String,
    val startMs: Long,
    val endMs: Long,
    val style: EditorialWordStyle,
    val prefixEmoji: String?
)

private val EDITORIAL_SERIF_WORDS = setOf(
    "i", "you", "me", "my", "we", "us", "just", "all", "be", "go", "know",
    "follow", "dream", "night", "love", "and", "ooh", "oh", "ah", "say",
    "every", "like", "next", "hold", "mean", "feel", "want", "need", "see"
)

private fun pickEditorialEmoji(wordHash: Int, vararg options: String): String =
    options[wordHash % options.size]

private fun editorialKeywordEmoji(rawWord: String, wordHash: Int): String? {
    val clean = rawWord.lowercase().trim { !it.isLetter() }
    return when (clean) {
        "dream", "dreams", "dreaming", "night", "tonight", "midnight", "moon",
        "sleep", "dark", "darkness", "raat", "chaand", "khwab", "yume", "yoru",
        "noche", "luna" -> pickEditorialEmoji(wordHash, "🌙", "🌃", "🌌", "🌠", "💤")

        "love", "loved", "loves", "loving", "heart", "hearts", "kiss", "kisses",
        "adore", "soul", "baby", "darling", "pyaar", "dil", "ishq", "mohabbat",
        "amor", "corazon", "ai", "kokoro" -> pickEditorialEmoji(wordHash, "❤️", "💘", "🫶", "💞", "❤️‍🔥", "💋")

        "broken", "heartbreak", "hurt", "hurts", "lonely", "alone", "pain", "ache",
        "sad", "sorry", "goodbye", "bye", "miss", "missing" -> pickEditorialEmoji(wordHash, "💔", "🥹", "🥀", "🫂")

        "rain", "raining", "tears", "tear", "cry", "crying", "ocean", "sea",
        "waves", "wave", "water", "cold", "ice", "snow", "baarish", "aansu" ->
            pickEditorialEmoji(wordHash, "🌧️", "🌊", "💧", "❄️", "☔")

        "fire", "burn", "burning", "flame", "flames", "hot", "heat", "blaze",
        "smoke", "ashes", "aag", "fuego" -> pickEditorialEmoji(wordHash, "🔥", "❤️‍🔥", "🌋", "💨")

        "tomorrow", "fight", "fighting", "thunder", "storm", "spark", "lightning",
        "power", "wild", "scream", "crash", "rush", "strike", "energy", "alive",
        "electric", "shock" -> pickEditorialEmoji(wordHash, "⚡", "🌩️", "💥", "🌪️")

        "time", "wait", "waiting", "hours", "hour", "minute", "minutes", "years",
        "year", "second", "seconds", "late", "past", "soon", "waqt", "moment",
        "clock" -> pickEditorialEmoji(wordHash, "⏳", "🕰️", "⌚", "🌅")

        "earth", "world", "sky", "skies", "universe", "galaxy", "space", "planet",
        "moonlight", "heaven", "orbit", "fly", "flying", "high", "cloud", "clouds",
        "duniya", "aasman", "mundo", "cielo" -> pickEditorialEmoji(wordHash, "🌍", "🪐", "☁️", "🚀", "🪽")

        "star", "stars", "angel", "angels", "magic", "wish", "hope", "dreamer",
        "special", "taare", "hoshi" -> pickEditorialEmoji(wordHash, "✨", "🌟", "💫", "🪄", "🪽")

        "sun", "shine", "shining", "bright", "light", "lights", "morning",
        "sunrise", "dawn", "glow", "glowing", "warm", "aura" ->
            pickEditorialEmoji(wordHash, "☀️", "✨", "🌅", "🔆", "🌻")

        "gold", "golden", "crown", "king", "queen", "diamond", "diamonds",
        "crystal", "glass", "jewel", "treasure", "rich" -> pickEditorialEmoji(wordHash, "💎", "👑", "🏆", "✨")

        "party", "music", "song", "songs", "sing", "singing", "melody", "rhythm",
        "dance", "dancing", "beat", "beats", "sound", "radio", "chorus" ->
            pickEditorialEmoji(wordHash, "🎶", "🎧", "🪩", "💃", "🎵")

        "coffee", "espresso", "caffeine", "sweet", "sugar", "honey", "chocolate",
        "taste", "sip", "drink", "wine", "champagne", "cherry" ->
            pickEditorialEmoji(wordHash, "☕", "🍯", "🍒", "🍫", "🥂")

        "smile", "smiling", "happy", "laugh", "joy", "pretty", "beautiful", "cool",
        "cute" -> pickEditorialEmoji(wordHash, "😊", "✨", "🌸", "🥂")

        "eyes", "eye", "look", "watch", "mind", "secret", "secrets", "ghost",
        "shadow", "shadows", "mirror" -> pickEditorialEmoji(wordHash, "👀", "🔮", "🧠", "🤫", "👻")

        "rose", "roses", "flower", "flowers", "bloom", "butterfly", "butterflies",
        "garden", "spring" -> pickEditorialEmoji(wordHash, "🌹", "🌸", "🦋", "🌿")

        "drive", "car", "road", "street", "city", "run", "running", "home",
        "far", "away" -> pickEditorialEmoji(wordHash, "🚗", "🛣️", "🏙️", "🏃")

        "forever", "always", "eternal", "endless", "infinite", "promise" ->
            pickEditorialEmoji(wordHash, "💫", "🤞", "♾️", "💍")

        else -> null
    }
}

private data class TimedLyricToken(
    val text: String,
    val startMs: Long,
    val endMs: Long
)

private fun appendSplitTimedTokens(
    out: MutableList<TimedLyricToken>,
    rawText: String,
    startMs: Long,
    endMs: Long
) {
    val parts = rawText.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (parts.isEmpty()) return
    val safeEnd = max(startMs + 60L, endMs)
    if (parts.size == 1) {
        out.add(TimedLyricToken(parts[0], startMs, safeEnd))
        return
    }
    val totalSpan = safeEnd - startMs
    val totalChars = parts.sumOf { max(1, it.length) }.toFloat()
    var cur = startMs
    parts.forEachIndexed { idx, part ->
        val seg = if (idx == parts.lastIndex) {
            max(45L, safeEnd - cur)
        } else {
            max(45L, (totalSpan * (max(1, part.length) / totalChars)).toLong())
        }
        val segEnd = min(safeEnd, cur + seg)
        out.add(TimedLyricToken(part, cur, max(cur + 45L, segEnd)))
        cur = segEnd
    }
}

private fun extractTimedLineWords(
    line: LyricLine,
    nextLineStartMs: Long?,
    romanizeEnabled: Boolean
): List<TimedLyricToken> {
    val showRom = romanizeEnabled && !line.romanized.isNullOrBlank()
    val timedRaw = mutableListOf<TimedLyricToken>()
    val hasWordRom = line.words.any { !it.romanized.isNullOrBlank() }

    if (line.words.isNotEmpty() && (!showRom || hasWordRom)) {
        for (w in line.words) {
            val txt = if (showRom) (w.romanized?.takeIf { it.isNotBlank() } ?: w.text) else w.text
            appendSplitTimedTokens(timedRaw, txt, w.startMs.toLong(), w.endMs.toLong())
        }
        if (timedRaw.isNotEmpty()) return timedRaw
    }

    val phrase = if (showRom) line.romanized!! else line.text
    val tokens = phrase.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
    if (tokens.isEmpty()) return emptyList()

    val lStart = line.startMs.toLong()
    val rawEnd = line.endMs.toLong()
    val lEnd = when {
        rawEnd > lStart + 180L -> rawEnd
        nextLineStartMs != null && nextLineStartMs > lStart + 220L ->
            min(lStart + 4200L, nextLineStartMs - 60L)
        else -> lStart + max(900L, tokens.size * 340L)
    }
    appendSplitTimedTokens(timedRaw, phrase, lStart, lEnd)
    return timedRaw
}

private fun buildEditorialWords(
    trackId: String,
    lineIndex: Int,
    line: LyricLine,
    nextLineStartMs: Long?,
    romanizeEnabled: Boolean
): List<EditorialWord> {
    val timedRaw = extractTimedLineWords(line, nextLineStartMs, romanizeEnabled)
    if (timedRaw.isEmpty()) return emptyList()

    var prevStyle: EditorialWordStyle? = null
    var lastEmojiIdx = -99
    var emojiCount = 0
    val lineSeed = trackId.hashCode() * 31 + lineIndex * 17

    return timedRaw.mapIndexed { idx, tokItem ->
        val tok = tokItem.text
        val st = tokItem.startMs
        val en = tokItem.endMs
        val clean = tok.lowercase().trim { !it.isLetter() }
        val hasPunct = tok.endsWith(",") || tok.endsWith("!") || tok.endsWith("?")
        val isLast = idx == timedRaw.lastIndex
        val wordHash = abs(lineSeed + idx * 97 + clean.hashCode())

        val chosen = when {
            timedRaw.size <= 2 && idx == 0 -> EditorialWordStyle.PILL_CARD
            hasPunct && prevStyle != EditorialWordStyle.PILL_CARD -> EditorialWordStyle.PILL_CARD
            isLast && timedRaw.size >= 3 && prevStyle != EditorialWordStyle.PILL_CARD && wordHash % 3 != 0 ->
                EditorialWordStyle.PILL_CARD
            clean in EDITORIAL_SERIF_WORDS && prevStyle != EditorialWordStyle.SERIF_ITALIC && wordHash % 2 == 0 ->
                EditorialWordStyle.SERIF_ITALIC
            tok.length >= 6 && prevStyle != EditorialWordStyle.PILL_CARD && wordHash % 3 == 1 ->
                EditorialWordStyle.PILL_CARD
            wordHash % 5 == 0 && prevStyle != EditorialWordStyle.PILL_CARD ->
                EditorialWordStyle.PILL_CARD
            wordHash % 2 == 1 ->
                EditorialWordStyle.SERIF_ITALIC
            else ->
                EditorialWordStyle.GLOW_BOLD
        }
        prevStyle = chosen

        val matchedEmoji = if (emojiCount < 2 && idx - lastEmojiIdx >= 2) {
            editorialKeywordEmoji(tok, wordHash)
        } else null
        if (matchedEmoji != null) {
            lastEmojiIdx = idx
            emojiCount++
        }

        EditorialWord(
            index = idx,
            text = tok,
            startMs = st,
            endMs = en,
            style = chosen,
            prefixEmoji = matchedEmoji
        )
    }
}

private fun findActiveWordTimeIndex(words: List<EditorialWord>, effPos: Long): Int {
    if (words.isEmpty()) return -1
    var active = 0
    for (i in words.indices) {
        if (words[i].startMs <= effPos) {
            active = i
        } else {
            break
        }
    }
    return active
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditorialStage(
    track: TrackInfo?,
    lines: List<LyricLine>,
    positionMsFlow: StateFlow<Long>,
    audioFrameFlow: StateFlow<AudioFrame?>,
    isPlaying: Boolean,
    offsetMs: Long,
    romanizeEnabled: Boolean,
    palette: ColorPalette,
    isSolid: Boolean
) {
    val trackId = track?.id.orEmpty()
    val rawPrimary = palette.primary.toComposeColor()
    val rawAccent = palette.accent.toComposeColor()
    val secondaryWash = if (isSolid) SonidoColors.SolidOliveLime else lerp(Color(0xFF0E2A3A), rawAccent, 0.45f)
    val primaryWash = if (isSolid) lerp(Color(0xFF1F2716), rawPrimary, 0.30f) else lerp(Color(0xFF281214), rawPrimary, 0.55f)

    val smoothPosState = rememberSmoothPositionState(
        positionMsFlow = positionMsFlow,
        isPlaying = isPlaying,
        trackId = trackId
    )
    val activeIdx by remember(lines, offsetMs, trackId) {
        derivedStateOf {
            findActiveLyricLineIndex(lines, max(0L, smoothPosState.longValue + 80L - offsetMs))
        }
    }
    val current = lines.getOrNull(activeIdx)
    val next = lines.getOrNull(activeIdx + 1)

    val editorialWords = remember(trackId, activeIdx, current, next?.startMs, romanizeEnabled) {
        if (current == null) emptyList()
        else buildEditorialWords(
            trackId = trackId,
            lineIndex = activeIdx,
            line = current,
            nextLineStartMs = next?.startMs?.toLong(),
            romanizeEnabled = romanizeEnabled
        )
    }

    val activeWordIdx by remember(editorialWords, offsetMs, trackId) {
        derivedStateOf {
            findActiveWordTimeIndex(editorialWords, max(0L, smoothPosState.longValue + 80L - offsetMs))
        }
    }
    val visibleWords = remember(editorialWords, activeWordIdx) {
        if (activeWordIdx < 0) emptyList() else editorialWords.take(activeWordIdx + 1)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(if (isSolid) Color(0xFF0E100C) else Color(0xFF06090F))
    ) {
        // Atmospheric album-palette ambient radial wash isolated from FlowRow word recomposition
        EditorialAmbientWash(
            audioFrameFlow = audioFrameFlow,
            primaryWash = primaryWash,
            secondaryWash = secondaryWash,
            isSolid = isSolid
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 24.dp, end = 24.dp, top = 110.dp, bottom = 148.dp),
            contentAlignment = Alignment.Center
        ) {
            if (current == null || editorialWords.isEmpty()) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = track?.title ?: "Sonido Cinema",
                        color = if (isSolid) SonidoColors.SolidOliveLime else Color.White,
                        fontSize = 32.sp,
                        fontWeight = FontWeight.Black,
                        textAlign = TextAlign.Center
                    )
                    val artistName = track?.artist
                    if (!artistName.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = artistName,
                            color = Color.White.copy(alpha = 0.62f),
                            fontSize = 16.sp,
                            fontFamily = FontFamily.Serif,
                            fontStyle = FontStyle.Italic,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateContentSize(
                                animationSpec = spring(dampingRatio = 0.84f, stiffness = 340f)
                            ),
                        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically)
                    ) {
                        visibleWords.forEach { word ->
                            key("${activeIdx}_${word.index}") {
                                EditorialWordChip(
                                    word = word,
                                    isActive = word.index == activeWordIdx,
                                    accentColor = rawAccent,
                                    isSolid = isSolid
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
private fun EditorialAmbientWash(
    audioFrameFlow: StateFlow<AudioFrame?>,
    primaryWash: Color,
    secondaryWash: Color,
    isSolid: Boolean
) {
    val audioFrame by audioFrameFlow.collectAsState()
    val beat = (audioFrame?.beat ?: 0f).coerceIn(0f, 1f)
    Canvas(modifier = Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    primaryWash.copy(alpha = (if (isSolid) 0.24f else 0.44f) + beat * 0.08f),
                    Color.Transparent
                ),
                center = Offset(w * 0.22f, h * 0.34f),
                radius = w * 0.92f
            ),
            radius = w * 0.92f,
            center = Offset(w * 0.22f, h * 0.34f)
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    secondaryWash.copy(alpha = (if (isSolid) 0.14f else 0.34f) + beat * 0.06f),
                    Color.Transparent
                ),
                center = Offset(w * 0.80f, h * 0.56f),
                radius = w * 0.88f
            ),
            radius = w * 0.88f,
            center = Offset(w * 0.80f, h * 0.56f)
        )
    }
}

@Composable
private fun EditorialWordChip(
    word: EditorialWord,
    isActive: Boolean,
    accentColor: Color,
    isSolid: Boolean
) {
    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }

    val entryScale by animateFloatAsState(
        targetValue = when {
            !entered -> 0.82f
            isActive -> 1.03f
            else -> 1.0f
        },
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 380f),
        label = "edScale"
    )
    val entryAlpha by animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = tween(durationMillis = 150),
        label = "edAlpha"
    )

    val mod = Modifier.graphicsLayer {
        scaleX = entryScale
        scaleY = entryScale
        alpha = entryAlpha
    }

    when (word.style) {
        EditorialWordStyle.PILL_CARD -> {
            val bgColor by animateColorAsState(
                targetValue = when {
                    isSolid && isActive -> SonidoColors.SolidOliveLime
                    isSolid && !isActive -> Color(0xFF1D2218)
                    !isSolid && isActive -> Color(0xFFF6F8FC)
                    else -> Color.White.copy(alpha = 0.11f)
                },
                animationSpec = tween(220),
                label = "edPillBg"
            )
            val inkColor by animateColorAsState(
                targetValue = when {
                    isSolid && isActive -> Color(0xFF0E100C)
                    isSolid && !isActive -> Color(0xFFD6DEC6).copy(alpha = 0.86f)
                    !isSolid && isActive -> Color(0xFF090C12)
                    else -> Color.White.copy(alpha = 0.78f)
                },
                animationSpec = tween(220),
                label = "edPillInk"
            )
            val borderColor by animateColorAsState(
                targetValue = when {
                    isSolid -> Color.Transparent
                    isActive -> Color.White.copy(alpha = 0.90f)
                    else -> Color.White.copy(alpha = 0.22f)
                },
                animationSpec = tween(220),
                label = "edPillBorder"
            )
            val corner = if (isSolid) 14.dp else 13.dp

            Row(
                modifier = mod
                    .clip(RoundedCornerShape(corner))
                    .background(bgColor)
                    .then(
                        if (!isSolid) Modifier.border(1.dp, borderColor, RoundedCornerShape(corner))
                        else Modifier
                    )
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (word.prefixEmoji != null) {
                    Text(text = word.prefixEmoji, fontSize = 22.sp)
                }
                Text(
                    text = word.text,
                    color = inkColor,
                    fontSize = 29.sp,
                    lineHeight = 34.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = (-0.5).sp
                )
            }
        }

        EditorialWordStyle.SERIF_ITALIC -> {
            val inkColor by animateColorAsState(
                targetValue = when {
                    isSolid && isActive -> Color(0xFFF6F8EE)
                    isSolid && !isActive -> Color(0xFFC8D1B8).copy(alpha = 0.72f)
                    !isSolid && isActive -> Color.White
                    else -> Color.White.copy(alpha = 0.68f)
                },
                animationSpec = tween(220),
                label = "edSerifInk"
            )
            Row(
                modifier = mod.padding(horizontal = 3.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                if (word.prefixEmoji != null) {
                    Text(text = word.prefixEmoji, fontSize = 24.sp)
                }
                Text(
                    text = word.text,
                    style = TextStyle(
                        color = inkColor,
                        fontFamily = FontFamily.Serif,
                        fontStyle = FontStyle.Italic,
                        fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 31.sp,
                        lineHeight = 36.sp,
                        shadow = if (isActive && !isSolid) {
                            UiShadow(
                                color = lerp(Color.White, accentColor, 0.30f).copy(alpha = 0.55f),
                                blurRadius = 20f
                            )
                        } else null
                    )
                )
            }
        }

        EditorialWordStyle.GLOW_BOLD -> {
            val inkColor by animateColorAsState(
                targetValue = when {
                    isSolid && isActive -> SonidoColors.SolidOliveLime
                    isSolid && !isActive -> Color(0xFFDCE3CE).copy(alpha = 0.78f)
                    !isSolid && isActive -> Color.White
                    else -> Color.White.copy(alpha = 0.66f)
                },
                animationSpec = tween(220),
                label = "edGlowInk"
            )
            Row(
                modifier = mod.padding(horizontal = 3.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                if (word.prefixEmoji != null) {
                    Text(text = word.prefixEmoji, fontSize = 24.sp)
                }
                Text(
                    text = word.text,
                    style = TextStyle(
                        color = inkColor,
                        fontWeight = FontWeight.Black,
                        fontSize = 31.sp,
                        lineHeight = 36.sp,
                        letterSpacing = (-0.6).sp,
                        shadow = when {
                            isActive && !isSolid -> UiShadow(
                                color = lerp(Color.White, accentColor, 0.35f).copy(alpha = 0.72f),
                                blurRadius = 26f
                            )
                            isActive && isSolid -> UiShadow(
                                color = SonidoColors.SolidOliveLime.copy(alpha = 0.25f),
                                blurRadius = 12f
                            )
                            else -> null
                        }
                    )
                )
            }
        }
    }
}

private enum class MessageCardKind {
    NONE,
    ROUTE_MAP,
    RADAR_MAP
}

private data class MessageBubbleEntry(
    val lineIndex: Int,
    val words: List<TimedLyricToken>,
    val startMs: Long,
    val endMs: Long,
    val isRight: Boolean,
    val cardKind: MessageCardKind,
    val showTail: Boolean,
    val extraTopGap: Boolean
)

private fun buildMessageEntries(
    trackId: String,
    lines: List<LyricLine>,
    romanizeEnabled: Boolean
): List<MessageBubbleEntry> {
    if (lines.isEmpty()) return emptyList()
    val seedBase = trackId.hashCode()
    val sides = BooleanArray(lines.size)
    val cards = Array(lines.size) { MessageCardKind.NONE }

    var curSideRight = false
    var burstRemaining = 1 // Line 0 starts on Left as a Route Maps Card
    for (i in lines.indices) {
        val prev = lines.getOrNull(i - 1)
        val cur = lines[i]
        val gap = if (prev != null) cur.startMs.toLong() - max(prev.startMs.toLong(), prev.endMs.toLong()) else 0L

        val card = when {
            i == 0 -> MessageCardKind.ROUTE_MAP
            i >= 6 && i % 14 == 6 -> MessageCardKind.RADAR_MAP
            i >= 14 && i % 14 == 0 -> MessageCardKind.ROUTE_MAP
            else -> MessageCardKind.NONE
        }
        cards[i] = card

        if (card != MessageCardKind.NONE) {
            curSideRight = false
            burstRemaining = 1
        } else if (i > 0 && (burstRemaining <= 0 || gap >= 900L)) {
            curSideRight = !curSideRight
            val burstHash = abs(seedBase * 31 + i * 17)
            burstRemaining = 1 + (burstHash % 3)
        }
        sides[i] = curSideRight
        burstRemaining--
    }

    return lines.mapIndexed { idx, line ->
        val next = lines.getOrNull(idx + 1)
        val words = extractTimedLineWords(line, next?.startMs?.toLong(), romanizeEnabled)
        val lStart = line.startMs.toLong()
        val lEnd = max(lStart + 160L, words.lastOrNull()?.endMs ?: line.endMs.toLong())
        val isRight = sides[idx]
        val card = cards[idx]
        val nextIsSameSideBubble = next != null && sides[idx + 1] == isRight && cards[idx + 1] == MessageCardKind.NONE
        val showTail = card == MessageCardKind.NONE && !nextIsSameSideBubble
        val prevCard = if (idx > 0) cards[idx - 1] else MessageCardKind.NONE
        val extraTopGap = idx > 0 && (sides[idx - 1] != isRight || card != MessageCardKind.NONE || prevCard != MessageCardKind.NONE)

        MessageBubbleEntry(
            lineIndex = idx,
            words = words,
            startMs = lStart,
            endMs = lEnd,
            isRight = isRight,
            cardKind = card,
            showTail = showTail,
            extraTopGap = extraTopGap
        )
    }
}

private fun countRevealedMessageWords(words: List<TimedLyricToken>, effPos: Long): Int {
    if (words.isEmpty()) return 0
    var count = 0
    for (w in words) {
        if (w.startMs <= effPos) count++ else break
    }
    return count.coerceAtLeast(1)
}

@Composable
private fun MessagesStage(
    track: TrackInfo?,
    lines: List<LyricLine>,
    positionMsFlow: StateFlow<Long>,
    audioFrameFlow: StateFlow<AudioFrame?>,
    isPlaying: Boolean,
    offsetMs: Long,
    lyricsSource: String?,
    palette: ColorPalette,
    romanizeEnabled: Boolean,
    isSolid: Boolean
) {
    val trackId = track?.id.orEmpty()
    val rawPrimary = palette.primary.toComposeColor()
    val rawAccent = palette.accent.toComposeColor()
    val primaryWash = if (isSolid) lerp(Color(0xFF1F2716), rawPrimary, 0.28f) else lerp(Color(0xFF281A0E), rawPrimary, 0.45f)
    val secondaryWash = if (isSolid) SonidoColors.SolidOliveLime else lerp(Color(0xFF102438), rawAccent, 0.35f)

    val smoothPosState = rememberSmoothPositionState(
        positionMsFlow = positionMsFlow,
        isPlaying = isPlaying,
        trackId = trackId
    )
    val entries = remember(trackId, lines, romanizeEnabled) {
        buildMessageEntries(trackId, lines, romanizeEnabled)
    }
    val activeIdx by remember(lines, offsetMs, trackId) {
        derivedStateOf {
            findActiveLyricLineIndex(lines, max(0L, smoothPosState.longValue + 80L - offsetMs))
        }
    }
    val visibleCount = if (activeIdx >= 0) (activeIdx + 1).coerceAtMost(entries.size) else 0
    val visibleEntries = remember(entries, visibleCount) { entries.take(visibleCount) }
    val activeEntry = entries.getOrNull(activeIdx)

    val activeRevealedWords by remember(activeEntry, offsetMs, trackId) {
        derivedStateOf {
            if (activeEntry == null) 0
            else countRevealedMessageWords(
                activeEntry.words,
                max(0L, smoothPosState.longValue + 80L - offsetMs)
            )
        }
    }

    val showTypingBubble by remember(entries, activeIdx, offsetMs, trackId) {
        derivedStateOf {
            val eff = max(0L, smoothPosState.longValue + 80L - offsetMs)
            val nextEntry = entries.getOrNull(activeIdx + 1)
            val curEnd = activeEntry?.endMs ?: 0L
            when {
                nextEntry == null -> false
                activeIdx < 0 -> nextEntry.startMs - eff in 1L..1600L
                !nextEntry.isRight && nextEntry.cardKind == MessageCardKind.NONE ->
                    (nextEntry.startMs - curEnd >= 1100L) && (nextEntry.startMs - eff in 1L..1350L)
                else -> false
            }
        }
    }

    val timestampLabel = remember(trackId) {
        "Today ${SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date())}"
    }
    val listState = rememberLazyListState()

    LaunchedEffect(visibleCount, activeRevealedWords, showTypingBubble) {
        val totalItems = 1 + visibleEntries.size + (if (visibleCount == 0) 1 else 0) + (if (showTypingBubble) 1 else 0)
        if (totalItems > 1) {
            val lastIdx = totalItems - 1
            val layoutInfo = listState.layoutInfo
            val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull { it.index == lastIdx }
            if (lastVisible != null) {
                val bottomLimit = layoutInfo.viewportEndOffset - layoutInfo.afterContentPadding
                val overflow = (lastVisible.offset + lastVisible.size) - bottomLimit
                if (overflow > 4) {
                    runCatching {
                        listState.animateScrollBy(
                            value = overflow.toFloat(),
                            animationSpec = spring(dampingRatio = 0.88f, stiffness = 260f)
                        )
                    }
                }
            } else {
                runCatching { listState.animateScrollToItem(lastIdx) }
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(if (isSolid) Color(0xFF0E100C) else Color(0xFF05070B))
    ) {
        EditorialAmbientWash(
            audioFrameFlow = audioFrameFlow,
            primaryWash = primaryWash,
            secondaryWash = secondaryWash,
            isSolid = isSolid
        )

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
                            0.15f to Color.Transparent,
                            0.27f to Color.Black,
                            0.78f to Color.Black,
                            0.94f to Color.Transparent,
                            1.0f to Color.Transparent
                        ),
                        blendMode = BlendMode.DstIn
                    )
                },
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 128.dp, bottom = 148.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            item(key = "msg_timestamp") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = timestampLabel,
                        color = Color.White.copy(alpha = 0.48f),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            if (visibleCount == 0) {
                item(key = "msg_listening_intro") {
                    MessageTextBubbleRow(
                        isRight = false,
                        showTail = !showTypingBubble,
                        extraTopGap = false,
                        isSolid = isSolid
                    ) {
                        Text(
                            text = "Listening to ${track?.title ?: "Sonido"}...",
                            color = Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            itemsIndexed(
                items = visibleEntries,
                key = { _, entry -> "msg_${entry.lineIndex}_${entry.startMs}" }
            ) { idx, entry ->
                val isCurrent = idx == visibleEntries.lastIndex
                val wordCount = if (isCurrent) activeRevealedWords else entry.words.size
                val shownWords = remember(entry, wordCount) { entry.words.take(wordCount) }

                when (entry.cardKind) {
                    MessageCardKind.NONE -> {
                        MessageTextBubbleRow(
                            isRight = entry.isRight,
                            showTail = entry.showTail,
                            extraTopGap = entry.extraTopGap,
                            isSolid = isSolid
                        ) {
                            MessageWordFlowContent(
                                entryKey = entry.lineIndex,
                                words = shownWords
                            )
                        }
                    }

                    MessageCardKind.ROUTE_MAP, MessageCardKind.RADAR_MAP -> {
                        MessageMapRichCardRow(
                            entry = entry,
                            words = shownWords,
                            sourceLabel = lyricsSource ?: "Sonido",
                            artistName = track?.artist ?: "Unknown Artist",
                            isActive = isCurrent
                        )
                    }
                }
            }

            if (showTypingBubble) {
                item(key = "msg_typing_indicator") {
                    MessageTypingIndicatorRow(isSolid = isSolid)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MessageWordFlowContent(
    entryKey: Int,
    words: List<TimedLyricToken>
) {
    Column(
        modifier = Modifier.animateContentSize(
            animationSpec = spring(dampingRatio = 0.86f, stiffness = 360f)
        )
    ) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            words.forEachIndexed { wIdx, w ->
                key("mw_${entryKey}_$wIdx") {
                    MessageAnimatedWord(text = w.text)
                }
            }
        }
    }
}

@Composable
private fun MessageAnimatedWord(text: String) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }

    val alpha by animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = tween(durationMillis = 150),
        label = "msgWordAlpha"
    )
    val scale by animateFloatAsState(
        targetValue = if (shown) 1f else 0.88f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f),
        label = "msgWordScale"
    )

    Text(
        text = text,
        color = Color.White,
        fontSize = 16.5.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier.graphicsLayer {
            this.alpha = alpha
            scaleX = scale
            scaleY = scale
        }
    )
}

@Composable
private fun MessageTextBubbleRow(
    isRight: Boolean,
    showTail: Boolean,
    extraTopGap: Boolean,
    isSolid: Boolean,
    content: @Composable () -> Unit
) {
    val bubbleColor = when {
        isRight -> Color(0xFF0A84FF)
        isSolid -> Color(0xFF22251D)
        else -> Color(0xFF23252B)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = if (extraTopGap) 8.dp else 0.dp),
        horizontalArrangement = if (isRight) Arrangement.End else Arrangement.Start
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = 286.dp)
                .drawBehind {
                    if (showTail) {
                        val tailPath = Path().apply {
                            val w = size.width
                            val h = size.height
                            if (isRight) {
                                moveTo(w - 14.dp.toPx(), h - 2.dp.toPx())
                                quadraticTo(w - 2.dp.toPx(), h, w + 5.dp.toPx(), h + 1.dp.toPx())
                                quadraticTo(w - 1.dp.toPx(), h - 6.dp.toPx(), w - 2.dp.toPx(), h - 14.dp.toPx())
                                lineTo(w - 14.dp.toPx(), h - 2.dp.toPx())
                            } else {
                                moveTo(14.dp.toPx(), h - 2.dp.toPx())
                                quadraticTo(2.dp.toPx(), h, -5.dp.toPx(), h + 1.dp.toPx())
                                quadraticTo(1.dp.toPx(), h - 6.dp.toPx(), 2.dp.toPx(), h - 14.dp.toPx())
                                lineTo(14.dp.toPx(), h - 2.dp.toPx())
                            }
                            close()
                        }
                        drawPath(tailPath, color = bubbleColor)
                    }
                }
                .clip(RoundedCornerShape(20.dp))
                .background(bubbleColor)
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            content()
        }
    }
}

@Composable
private fun MessageTypingIndicatorRow(isSolid: Boolean) {
    val bubbleColor = if (isSolid) Color(0xFF22251D) else Color(0xFF23252B)
    val transition = rememberInfiniteTransition(label = "msgTyping")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1050),
            repeatMode = RepeatMode.Restart
        ),
        label = "msgTypingPhase"
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp),
        horizontalArrangement = Arrangement.Start
    ) {
        Box(
            modifier = Modifier
                .drawBehind {
                    val tailPath = Path().apply {
                        val h = size.height
                        moveTo(14.dp.toPx(), h - 2.dp.toPx())
                        quadraticTo(2.dp.toPx(), h, -5.dp.toPx(), h + 1.dp.toPx())
                        quadraticTo(1.dp.toPx(), h - 6.dp.toPx(), 2.dp.toPx(), h - 14.dp.toPx())
                        close()
                    }
                    drawPath(tailPath, color = bubbleColor)
                }
                .clip(RoundedCornerShape(20.dp))
                .background(bubbleColor)
                .padding(horizontal = 14.dp, vertical = 11.dp)
        ) {
            Canvas(modifier = Modifier.width(34.dp).height(12.dp)) {
                val r = 3.2.dp.toPx()
                val cy = size.height / 2f
                val step = 11.dp.toPx()
                for (i in 0 until 3) {
                    val wave = 0.5f + 0.5f * sin(phase - i * 0.9f)
                    drawCircle(
                        color = Color.White.copy(alpha = 0.34f + 0.54f * wave),
                        radius = r * (0.86f + 0.18f * wave),
                        center = Offset(r + 2.dp.toPx() + i * step, cy - wave * 1.4.dp.toPx())
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MessageMapRichCardRow(
    entry: MessageBubbleEntry,
    words: List<TimedLyricToken>,
    sourceLabel: String,
    artistName: String,
    isActive: Boolean
) {
    val transition = rememberInfiniteTransition(label = "radarPulse")
    val radarT by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2000),
            repeatMode = RepeatMode.Restart
        ),
        label = "radarPulseT"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = if (entry.extraTopGap) 8.dp else 0.dp),
        horizontalArrangement = Arrangement.Start
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 296.dp)
                .fillMaxWidth(0.84f)
                .clip(RoundedCornerShape(20.dp))
                .background(Color(0xFF1A1D24))
                .border(0.75.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(20.dp))
                .animateContentSize(spring(dampingRatio = 0.86f, stiffness = 360f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(106.dp)
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height

                    // Dark Apple Maps style canvas
                    drawRect(
                        brush = Brush.verticalGradient(
                            listOf(Color(0xFF182234), Color(0xFF121823))
                        )
                    )
                    // Subtle river / park blocks
                    drawRoundRect(
                        color = Color(0xFF0E253D),
                        topLeft = Offset(-w * 0.1f, h * 0.15f),
                        size = Size(w * 0.48f, h * 0.34f),
                        cornerRadius = CornerRadius(24.dp.toPx())
                    )
                    drawRoundRect(
                        color = Color(0xFF1E293D),
                        topLeft = Offset(w * 0.52f, h * 0.50f),
                        size = Size(w * 0.44f, h * 0.42f),
                        cornerRadius = CornerRadius(14.dp.toPx())
                    )

                    // Subtle street grid
                    val gridColor = Color(0xFF28354C).copy(alpha = 0.65f)
                    for (gx in 1..6) {
                        val x = w * (gx / 7f)
                        drawLine(gridColor, Offset(x, 0f), Offset(x - 16f, h), strokeWidth = 1.dp.toPx())
                    }
                    for (gy in 1..4) {
                        val y = h * (gy / 5f)
                        drawLine(gridColor, Offset(0f, y), Offset(w, y + 10f), strokeWidth = 1.dp.toPx())
                    }

                    if (entry.cardKind == MessageCardKind.ROUTE_MAP) {
                        val p0 = Offset(w * 0.14f, h * 0.70f)
                        val p1 = Offset(w * 0.34f, h * 0.48f)
                        val p2 = Offset(w * 0.58f, h * 0.58f)
                        val p3 = Offset(w * 0.78f, h * 0.34f)
                        val route = Path().apply {
                            moveTo(p0.x, p0.y)
                            lineTo(p1.x, p1.y)
                            lineTo(p2.x, p2.y)
                            lineTo(p3.x, p3.y)
                        }
                        drawPath(
                            path = route,
                            color = Color(0xFF0A84FF).copy(alpha = 0.38f),
                            style = Stroke(width = 10.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                        drawPath(
                            path = route,
                            color = Color(0xFF3DA2FF),
                            style = Stroke(width = 4.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                        // Start origin GPS ring
                        drawCircle(color = Color.White, radius = 6.5.dp.toPx(), center = p0)
                        drawCircle(color = Color(0xFF0A84FF), radius = 4.2.dp.toPx(), center = p0)
                        // Destination red pin
                        val pinCenter = Offset(p3.x, p3.y - 10.dp.toPx())
                        drawCircle(color = Color(0xFFFF453A).copy(alpha = 0.28f), radius = 13.dp.toPx(), center = pinCenter)
                        drawCircle(color = Color(0xFFFF453A), radius = 7.5.dp.toPx(), center = pinCenter)
                        drawCircle(color = Color.White, radius = 2.6.dp.toPx(), center = pinCenter)
                    } else {
                        val center = Offset(w * 0.52f, h * 0.50f)
                        val ring1 = ((radarT) % 1f)
                        val ring2 = ((radarT + 0.5f) % 1f)
                        val pulseBoost = if (isActive) 1f else 0.45f
                        drawCircle(
                            color = Color(0xFF0A84FF).copy(alpha = (1f - ring1) * 0.32f * pulseBoost),
                            radius = (12f + ring1 * 34f).dp.toPx(),
                            center = center,
                            style = Stroke(width = 1.6.dp.toPx())
                        )
                        drawCircle(
                            color = Color(0xFF0A84FF).copy(alpha = (1f - ring2) * 0.32f * pulseBoost),
                            radius = (12f + ring2 * 34f).dp.toPx(),
                            center = center,
                            style = Stroke(width = 1.6.dp.toPx())
                        )
                        drawCircle(color = Color(0xFF0A84FF).copy(alpha = 0.22f), radius = 18.dp.toPx(), center = center)
                        drawCircle(color = Color.White, radius = 7.5.dp.toPx(), center = center)
                        drawCircle(color = Color(0xFF0A84FF), radius = 5.0.dp.toPx(), center = center)
                    }
                }

                // Subtle Maps watermark badge bottom-left of map area
                Text(
                    text = "Maps",
                    color = Color.White.copy(alpha = 0.85f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    words.forEachIndexed { wIdx, w ->
                        key("map_${entry.lineIndex}_$wIdx") {
                            MessageAnimatedWord(text = w.text)
                        }
                    }
                }
                Text(
                    text = "$sourceLabel · $artistName",
                    color = Color.White.copy(alpha = 0.50f),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CodeIdeStage(
    track: TrackInfo?,
    lines: List<LyricLine>,
    effPos: Long,
    isPlaying: Boolean,
    palette: ColorPalette,
    romanizeEnabled: Boolean,
    codeLang: CodeLang,
    ideMode: CodeIdeMode,
    albumBlurEnabled: Boolean,
    onDarkPhaseChanged: (Boolean) -> Unit,
    onSelectLang: (CodeLang) -> Unit
) {
    val doc = remember(track?.id, lines, codeLang, romanizeEnabled) {
        CodeLyricsBuilder.buildDocument(track, lines, codeLang, romanizeEnabled)
    }

    val activeLineIdx = remember(doc, effPos) {
        var idx = 0
        for (i in doc.lines.indices) {
            if (effPos >= doc.lines[i].startMs) idx = i
        }
        idx
    }

    val isDarkPhase = when (ideMode) {
        CodeIdeMode.AUTO_FLIP -> activeLineIdx >= doc.darkFlipLineIdx
        CodeIdeMode.LIGHT -> false
        CodeIdeMode.DARK -> true
    }

    LaunchedEffect(isDarkPhase) {
        onDarkPhaseChanged(isDarkPhase)
    }

    val centerColor by animateColorAsState(
        targetValue = if (isDarkPhase) Color(0xFF0A161C) else Color(0xFFF6F8FA),
        animationSpec = tween(durationMillis = 650),
        label = "ideCenterBg"
    )
    val edgeColor by animateColorAsState(
        targetValue = if (isDarkPhase) Color(0xFF030608) else Color(0xFFC9D2DC),
        animationSpec = tween(durationMillis = 650),
        label = "ideEdgeBg"
    )
    val accentGlow = palette.primary.toComposeColor()

    val gutterInk = if (isDarkPhase) Color(0xFF4F6070) else Color(0xFFA0AAB4)
    val activePillBg = if (isDarkPhase) Color(0xB80E3142) else Color(0xC2D1EAF5)
    val activePillBorder = if (isDarkPhase) Color(0x8A276C8A) else Color(0x9E98CBE0)
    val caretColor = if (isDarkPhase) Color(0xFF2CC5F2) else Color(0xFF1A96C7)

    val cursorBlink by rememberInfiniteTransition(label = "ideCaret").animateFloat(
        initialValue = 1f,
        targetValue = 0.15f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 520),
            repeatMode = RepeatMode.Reverse
        ),
        label = "ideCaretAlpha"
    )

    val listState = rememberLazyListState()
    val density = LocalDensity.current

    LaunchedEffect(activeLineIdx, doc.lines.size) {
        if (activeLineIdx in doc.lines.indices) {
            val offsetPx = with(density) { (-200).dp.roundToPx() }
            runCatching { listState.animateScrollToItem(activeLineIdx, scrollOffset = offsetPx) }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .drawBehind {
                val maxDim = max(size.width, size.height)
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(centerColor, edgeColor),
                        center = Offset(size.width * 0.48f, size.height * 0.46f),
                        radius = maxDim * 0.78f
                    )
                )
                if (albumBlurEnabled) {
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                accentGlow.copy(alpha = if (isDarkPhase) 0.16f else 0.10f),
                                Color.Transparent
                            ),
                            center = Offset(size.width * 0.25f, size.height * 0.25f),
                            radius = maxDim * 0.65f
                        )
                    )
                }
            }
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        if (doc.lines.size <= 1 && lines.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "Waiting for synced lyrics...",
                    color = if (isDarkPhase) Color.White.copy(alpha = 0.6f) else Color(0xFF475569),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 15.sp
                )
            }
            return
        }

        // Slanted floating code stage matching the reference video perspective
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    rotationZ = -2.2f
                    scaleX = 0.99f
                    scaleY = 0.99f
                },
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 128.dp, bottom = 210.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Floating rounded filename pill above line 01 (tap to cycle language)
            item(key = "ide_filename_pill") {
                Box(
                    modifier = Modifier
                        .padding(start = 28.dp, bottom = 10.dp)
                        .shadow(
                            elevation = if (isDarkPhase) 4.dp else 10.dp,
                            shape = RoundedCornerShape(12.dp),
                            ambientColor = Color.Black.copy(alpha = if (isDarkPhase) 0.45f else 0.12f),
                            spotColor = Color.Black.copy(alpha = if (isDarkPhase) 0.45f else 0.12f)
                        )
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isDarkPhase) Color(0xD91A242D) else Color.White)
                        .border(
                            width = 0.75.dp,
                            color = if (isDarkPhase) Color(0x36FFFFFF) else Color(0x18000000),
                            shape = RoundedCornerShape(12.dp)
                        )
                        .clickable { onSelectLang(codeLang.next()) }
                        .padding(horizontal = 13.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = doc.fileName,
                        color = if (isDarkPhase) Color(0xFFE6EEF5) else Color(0xFF1F2937),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            itemsIndexed(
                doc.lines,
                key = { idx, line -> "${codeLang.ext}_${idx}_${line.lineNo}" }
            ) { idx, codeLine ->
                val isCurrent = idx == activeLineIdx
                val visibleChars = if (codeLine.isSectionStart && idx == 0) {
                    codeLine.totalChars
                } else {
                    CodeLyricsBuilder.visibleCharsAt(codeLine, effPos)
                }

                if (visibleChars > 0 || isCurrent) {
                    val dist = activeLineIdx - idx
                    val targetAlpha = when {
                        isCurrent -> 1f
                        dist == 1 -> 0.90f
                        dist == 2 -> 0.58f
                        dist == 3 -> 0.34f
                        dist >= 4 -> 0.16f
                        else -> 0.85f
                    }
                    val blurDp = when {
                        isCurrent || dist <= 1 -> 0.dp
                        dist == 2 -> 1.4.dp
                        dist == 3 -> 2.8.dp
                        else -> 4.2.dp
                    }
                    val rowAlpha by animateFloatAsState(
                        targetValue = targetAlpha,
                        animationSpec = tween(durationMillis = 360),
                        label = "ideLineAlpha"
                    )

                    val isTypingNow = isPlaying && isCurrent && visibleChars < codeLine.totalChars
                    val effectiveCaretAlpha = if (isTypingNow) 1f else cursorBlink

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer { alpha = rowAlpha }
                            .then(if (blurDp > 0.dp) Modifier.blur(blurDp) else Modifier)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isCurrent) activePillBg else Color.Transparent)
                            .then(
                                if (isCurrent) {
                                    Modifier.border(0.9.dp, activePillBorder, RoundedCornerShape(10.dp))
                                } else Modifier
                            )
                            .padding(horizontal = 8.dp, vertical = if (isCurrent) 9.dp else 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = codeLine.lineNo.toString().padStart(2, '0'),
                            color = gutterInk,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.5.sp,
                            modifier = Modifier.width(24.dp)
                        )

                        FlowRow(
                            modifier = Modifier.weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            val indentStr = "  ".repeat(codeLine.indent)
                            val (rendered, errorRanges) = remember(codeLine, visibleChars, indentStr, isDarkPhase) {
                                buildCodeAnnotatedString(
                                    line = codeLine,
                                    visibleChars = visibleChars,
                                    indentStr = indentStr,
                                    isDark = isDarkPhase
                                )
                            }
                            var textLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
                            val squiggleColor = if (isDarkPhase) Color(0xFFFF5C5C) else Color(0xFFD93025)

                            Text(
                                text = rendered,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 14.sp,
                                lineHeight = 20.sp,
                                fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Medium,
                                onTextLayout = { textLayout = it },
                                modifier = Modifier.drawWithContent {
                                    drawContent()
                                    val layout = textLayout ?: return@drawWithContent

                                    // Crisp red wavy squiggly underline under ERROR_TARGET tokens
                                    for (range in errorRanges) {
                                        if (range.isEmpty() || range.last >= rendered.length) continue
                                        val startBox = layout.getBoundingBox(range.first)
                                        val endBox = layout.getBoundingBox(range.last.coerceAtLeast(range.first))
                                        val yBase = startBox.bottom - 1.dp.toPx()
                                        val xStart = startBox.left
                                        val xEnd = if (startBox.top == endBox.top) endBox.right else size.width
                                        if (xEnd > xStart + 2f) {
                                            val wavePath = Path()
                                            val step = 3.5.dp.toPx()
                                            val amp = 1.6.dp.toPx()
                                            var x = xStart
                                            wavePath.moveTo(x, yBase)
                                            while (x < xEnd) {
                                                val phase = ((x - xStart) / step) * PI.toFloat()
                                                wavePath.lineTo(x, yBase + sin(phase) * amp)
                                                x += 1.5f
                                            }
                                            drawPath(
                                                path = wavePath,
                                                color = squiggleColor,
                                                style = Stroke(width = 1.3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                                            )
                                        }
                                    }

                                    // Crisp cyan-blue vertical typing caret
                                    if (isCurrent) {
                                        val cursorIdx = rendered.length
                                        val caretRect = if (cursorIdx == 0) {
                                            androidx.compose.ui.geometry.Rect(0f, 0f, 0f, 18.sp.toPx())
                                        } else {
                                            val prevBox = layout.getBoundingBox((cursorIdx - 1).coerceAtLeast(0))
                                            androidx.compose.ui.geometry.Rect(
                                                prevBox.right + 1.5.dp.toPx(),
                                                prevBox.top + 1.dp.toPx(),
                                                prevBox.right + 4.dp.toPx(),
                                                prevBox.bottom - 1.dp.toPx()
                                            )
                                        }
                                        drawRoundRect(
                                            color = caretColor.copy(alpha = effectiveCaretAlpha),
                                            topLeft = Offset(caretRect.left, caretRect.top),
                                            size = Size(2.3.dp.toPx(), (caretRect.bottom - caretRect.top).coerceAtLeast(14.dp.toPx())),
                                            cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                                        )
                                    }
                                }
                            )

                            // Inline red diagnostic pill badge matching the reference video
                            val diag = codeLine.diagnostic
                            if (!diag.isNullOrBlank() && visibleChars >= codeLine.totalChars) {
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(7.dp))
                                        .background(if (isDarkPhase) Color(0xD93A171B) else Color(0xFFFDE8E8))
                                        .border(
                                            width = 0.75.dp,
                                            color = if (isDarkPhase) Color(0xFF752B34) else Color(0xFFF5C2C2),
                                            shape = RoundedCornerShape(7.dp)
                                        )
                                        .padding(horizontal = 8.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(5.dp)
                                            .clip(CircleShape)
                                            .background(if (isDarkPhase) Color(0xFFFF6B6B) else Color(0xFFD93025))
                                    )
                                    Text(
                                        text = diag,
                                        color = if (isDarkPhase) Color(0xFFFF9696) else Color(0xFFC43838),
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun buildCodeAnnotatedString(
    line: CodeLine,
    visibleChars: Int,
    indentStr: String,
    isDark: Boolean
): Pair<androidx.compose.ui.text.AnnotatedString, List<IntRange>> {
    val errorRanges = ArrayList<IntRange>()
    val annotated = buildAnnotatedString {
        append(indentStr)
        var remaining = visibleChars
        for (tok in line.tokens) {
            if (remaining <= 0) break
            val takeLen = min(tok.text.length, remaining)
            val slice = tok.text.substring(0, takeLen)
            val startIdx = length
            val color = when (tok.kind) {
                CodeTokenKind.KW, CodeTokenKind.KW_ITALIC -> if (isDark) Color(0xFF5AA2FF) else Color(0xFF2B64D8)
                CodeTokenKind.FN -> if (isDark) Color(0xFF36C4F0) else Color(0xFF1885B5)
                CodeTokenKind.DECORATOR -> if (isDark) Color(0xFF38D19A) else Color(0xFF158A68)
                CodeTokenKind.VAR -> if (isDark) Color(0xFFE6EEF5) else Color(0xFF1D2630)
                CodeTokenKind.TYPE -> if (isDark) Color(0xFFFFA657) else Color(0xFF953800)
                CodeTokenKind.STR -> if (isDark) Color(0xFFE88D4F) else Color(0xFFC84B14)
                CodeTokenKind.PUNCT -> if (isDark) Color(0xFF7E91A3) else Color(0xFF556270)
                CodeTokenKind.COMMENT -> if (isDark) Color(0xFF647484) else Color(0xFF7D8894)
                CodeTokenKind.ERROR_TARGET -> if (isDark) Color(0xFF36C4F0) else Color(0xFF1885B5)
            }
            val italic = tok.kind == CodeTokenKind.COMMENT || tok.kind == CodeTokenKind.KW_ITALIC
            withStyle(
                SpanStyle(
                    color = color,
                    fontStyle = if (italic) FontStyle.Italic else FontStyle.Normal
                )
            ) {
                append(slice)
            }
            if (tok.kind == CodeTokenKind.ERROR_TARGET) {
                errorRanges.add(startIdx until length)
            }
            remaining -= takeLen
        }
    }
    return annotated to errorRanges
}
