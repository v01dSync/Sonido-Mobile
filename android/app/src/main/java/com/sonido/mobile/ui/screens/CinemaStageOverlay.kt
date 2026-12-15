package com.sonido.mobile.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow as UiShadow
import androidx.compose.ui.graphics.StrokeCap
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
    onClose: () -> Unit
) {
    val uiStyle = LocalSonidoUiStyle.current
    val isSolid = uiStyle == UiStyle.SOLID_EXPRESSIVE
    var selectedTheme by remember { mutableStateOf(CinemaTheme.CONSTELLATION) }
    var codeLang by remember { mutableStateOf(CodeLang.PYTHON) }
    val lines = lyrics?.lines ?: emptyList()
    val cinemaBackdrop = rememberSonidoLayerBackdrop()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(if (isSolid) Color(0xFF0E100C) else Color(0xFF04060B))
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
                CinemaTheme.MESSAGES -> {
                    val rawPos by positionMsFlow.collectAsState()
                    val effPos = max(0L, rawPos + 80L - offsetMs)
                    val activeIdx = remember(lines, effPos) { findActiveLyricLineIndex(lines, effPos) }
                    MessagesStage(
                        track = track,
                        lines = lines,
                        activeIdx = activeIdx,
                        palette = palette,
                        romanizeEnabled = romanizeEnabled
                    )
                }
                CinemaTheme.CODE -> {
                    val rawPos by positionMsFlow.collectAsState()
                    val effPos = max(0L, rawPos + 80L - offsetMs)
                    CodeIdeStage(
                        track = track,
                        lines = lines,
                        effPos = effPos,
                        codeLang = codeLang,
                        onSelectLang = { codeLang = it }
                    )
                }
            }
        }

        // Video-style Minimal Ambient Top Clock (Constellation & Editorial stage)
        if (selectedTheme == CinemaTheme.CONSTELLATION || selectedTheme == CinemaTheme.EDITORIAL) {
            CinemaTopClock(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 14.dp)
            )
        }

        // Video-style Floating Bottom Cinema Control Dock (adapted to Liquid Glass & Solid Expressive)
        val dockModifier = Modifier
            .align(Alignment.BottomCenter)
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 12.dp)
            .then(
                if (!isSolid) {
                    Modifier
                        .sonidoLiquidGlass(
                            backdrop = cinemaBackdrop,
                            shape = CircleShape,
                            interactive = false,
                            blurDp = 10f,
                            scrimAlpha = 0.36f,
                            forceDark = true
                        )
                        .sonidoBubbleHighlight(isDark = true, cornerFraction = 0.5f)
                } else {
                    Modifier
                        .clip(CircleShape)
                        .background(Color(0xF0191C15))
                }
            )
            .padding(horizontal = 8.dp, vertical = 6.dp)

        Row(
            modifier = dockModifier,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (track != null) {
                Row(
                    modifier = Modifier.widthIn(max = 126.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    CoverArt(
                        coverUrl = track.coverUrl,
                        coverDataUrl = track.coverDataUrl,
                        size = 30.dp,
                        cornerRadius = 15.dp
                    )
                    Column {
                        Text(
                            text = track.title,
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = track.artist,
                            color = Color.White.copy(alpha = 0.65f),
                            fontSize = 9.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CinemaTheme.entries.forEach { theme ->
                    val active = theme == selectedTheme
                    val activePillBg = if (isSolid) SonidoColors.SolidOliveLime else Color.White
                    val activePillInk = if (isSolid) Color(0xFF13170A) else SonidoColors.InkDark
                    Text(
                        text = theme.label,
                        color = if (active) activePillInk else Color.White.copy(alpha = 0.82f),
                        fontSize = 11.5.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (active) activePillBg else Color.Transparent)
                            .clickable { selectedTheme = theme }
                            .padding(horizontal = 11.dp, vertical = 6.dp)
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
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
                        modifier = Modifier.size(16.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.10f))
                        .clickable { onNext() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.SkipNext, "Next", tint = Color.White, modifier = Modifier.size(16.dp))
                }
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.10f))
                        .clickable { onClose() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Close, "Exit", tint = Color.White, modifier = Modifier.size(15.dp))
                }
            }
        }
    }
}

@Composable
private fun CinemaTopClock(modifier: Modifier = Modifier) {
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
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = dateTimePair.first,
            color = Color.White.copy(alpha = 0.72f),
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium
        )
        Text(
            text = dateTimePair.second,
            color = Color.White,
            fontSize = 36.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = (-1.0).sp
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
    val focusIdx = remember(nodes, effPos) { findActiveWordNodeIndex(nodes, effPos) }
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
            val cy = size.height * 0.49f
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

private fun buildEditorialWords(
    trackId: String,
    lineIndex: Int,
    line: LyricLine,
    nextLineStartMs: Long?,
    romanizeEnabled: Boolean
): List<EditorialWord> {
    val showRom = romanizeEnabled && !line.romanized.isNullOrBlank()
    val timedRaw = mutableListOf<Triple<String, Long, Long>>()

    if (!showRom && line.isWordSynced && line.words.isNotEmpty()) {
        for (w in line.words) {
            val tok = w.text.trim()
            if (tok.isNotEmpty()) {
                val st = w.startMs.toLong()
                val en = max(st + 45L, w.endMs.toLong())
                timedRaw.add(Triple(tok, st, en))
            }
        }
    } else {
        val phrase = if (showRom) line.romanized!! else line.text
        val tokens = phrase.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        if (tokens.isNotEmpty()) {
            val lStart = line.startMs.toLong()
            val rawEnd = line.endMs.toLong()
            val lEnd = when {
                rawEnd > lStart + 180L -> rawEnd
                nextLineStartMs != null && nextLineStartMs > lStart + 220L ->
                    min(lStart + 4200L, nextLineStartMs - 60L)
                else -> lStart + max(900L, tokens.size * 340L)
            }
            val totalSpan = max(240L, lEnd - lStart)
            val totalChars = tokens.sumOf { max(2, it.length) }.toFloat()
            var cur = lStart
            tokens.forEachIndexed { idx, tok ->
                val weight = max(2, tok.length) / totalChars
                val seg = max(90L, (totalSpan * weight).toLong())
                val end = if (idx == tokens.lastIndex) lEnd else min(lEnd, cur + seg)
                timedRaw.add(Triple(tok, cur, max(cur + 60L, end)))
                cur = end
            }
        }
    }

    if (timedRaw.isEmpty()) return emptyList()

    var prevStyle: EditorialWordStyle? = null
    var lastEmojiIdx = -99
    var emojiCount = 0
    val lineSeed = trackId.hashCode() * 31 + lineIndex * 17

    return timedRaw.mapIndexed { idx, (tok, st, en) ->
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

    val rawPosMs by positionMsFlow.collectAsState()
    var smoothPosMs by remember(trackId) { mutableLongStateOf(rawPosMs) }
    LaunchedEffect(rawPosMs, isPlaying, trackId) {
        if (abs(rawPosMs - smoothPosMs) > 340L || !isPlaying) {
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

    val audioFrame by audioFrameFlow.collectAsState()
    val beat = (audioFrame?.beat ?: 0f).coerceIn(0f, 1f)
    val effPos = max(0L, smoothPosMs + 80L - offsetMs)
    val activeIdx = remember(lines, effPos) { findActiveLyricLineIndex(lines, effPos) }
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

    val activeWordIdx = remember(editorialWords, effPos) {
        findActiveWordTimeIndex(editorialWords, effPos)
    }
    val visibleWords = remember(editorialWords, activeWordIdx) {
        if (activeWordIdx < 0) emptyList() else editorialWords.take(activeWordIdx + 1)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(if (isSolid) Color(0xFF0E100C) else Color(0xFF06090F))
    ) {
        // Atmospheric album-palette ambient radial wash (vibrant glass vs matte olive wash in Solid)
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

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 96.dp),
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
                val showRom = romanizeEnabled && !current.romanized.isNullOrBlank()
                val secondaryOriginal = if (showRom) current.text else null

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(18.dp)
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

                    if (!secondaryOriginal.isNullOrBlank()) {
                        Text(
                            text = secondaryOriginal,
                            color = Color.White.copy(alpha = 0.58f),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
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

@Composable
private fun MessagesStage(
    track: TrackInfo?,
    lines: List<LyricLine>,
    activeIdx: Int,
    palette: ColorPalette,
    romanizeEnabled: Boolean
) {
    val accent = palette.accent.toComposeColor()
    val visibleCount = if (activeIdx >= 0) (activeIdx + 1).coerceAtMost(lines.size) else 0
    val visibleLines = lines.take(visibleCount)
    val listState = rememberLazyListState()

    LaunchedEffect(visibleLines.size) {
        if (visibleLines.isNotEmpty()) {
            runCatching { listState.animateScrollToItem(visibleLines.lastIndex) }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0A0D14))
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(top = 60.dp)
    ) {
        // Chat header bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.Center
        ) {
            Text(
                text = "${track?.artist ?: "Artist"} · iMessage Lyrics",
                color = Color.White.copy(alpha = 0.56f),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            itemsIndexed(visibleLines, key = { idx, line -> "msg_${idx}_${line.startMs}" }) { idx, line ->
                val isRight = idx % 2 == 1
                val isLatest = idx == visibleLines.lastIndex
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = if (isRight) Arrangement.End else Arrangement.Start
                ) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = 290.dp)
                            .clip(
                                RoundedCornerShape(
                                    topStart = 18.dp,
                                    topEnd = 18.dp,
                                    bottomStart = if (isRight) 18.dp else 4.dp,
                                    bottomEnd = if (isRight) 4.dp else 18.dp
                                )
                            )
                            .background(
                                if (isRight) lerp(accent, Color(0xFF1D6CE0), 0.45f)
                                else Color(0xFF1F2430)
                            )
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        val showRom = romanizeEnabled && !line.romanized.isNullOrBlank()
                        Text(
                            text = if (showRom) line.romanized!! else line.text,
                            color = Color.White,
                            fontSize = if (isLatest) 17.sp else 15.sp,
                            fontWeight = if (isLatest) FontWeight.SemiBold else FontWeight.Normal
                        )
                        if (showRom) {
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = line.text,
                                color = Color.White.copy(alpha = 0.72f),
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CodeIdeStage(
    track: TrackInfo?,
    lines: List<LyricLine>,
    effPos: Long,
    codeLang: CodeLang,
    onSelectLang: (CodeLang) -> Unit
) {
    val doc = remember(track?.id, lines, codeLang) {
        CodeLyricsBuilder.buildDocument(track, lines, codeLang)
    }

    val activeLineIdx = remember(doc, effPos) {
        var idx = 0
        for (i in doc.lines.indices) {
            if (effPos >= doc.lines[i].startMs) idx = i
        }
        idx
    }

    val isDarkPhase = activeLineIdx >= doc.darkFlipLineIdx
    val bgColor by animateColorAsState(
        targetValue = if (isDarkPhase) Color(0xFF0D1117) else Color(0xFFFAF8F4),
        animationSpec = tween(durationMillis = 650),
        label = "codeBg"
    )
    val gutterInk = if (isDarkPhase) Color(0xFF6E7681) else Color(0xFF8C867A)
    val listState = rememberLazyListState()

    LaunchedEffect(activeLineIdx) {
        if (activeLineIdx in doc.lines.indices) {
            runCatching { listState.animateScrollToItem(activeLineIdx, scrollOffset = -220) }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(top = 56.dp)
    ) {
        // Editor tab bar + Python / TS / Rust selector
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(if (isDarkPhase) Color(0xFF161B22) else Color(0xFFEFECE4))
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = doc.fileName,
                color = if (isDarkPhase) Color(0xFFE6EDF3) else SonidoColors.InkDark,
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                CodeLang.entries.forEach { lang ->
                    val active = lang == codeLang
                    Text(
                        text = lang.label,
                        color = when {
                            active && isDarkPhase -> SonidoColors.InkDark
                            active -> Color.White
                            isDarkPhase -> Color(0xFF8B949E)
                            else -> SonidoColors.InkMuted
                        },
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(
                                when {
                                    active && isDarkPhase -> SonidoColors.AcidLime
                                    active -> SonidoColors.OchreAccent
                                    else -> Color.Transparent
                                }
                            )
                            .clickable { onSelectLang(lang) }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            itemsIndexed(doc.lines, key = { idx, line -> "${codeLang.ext}_${idx}_${line.lineNo}" }) { idx, codeLine ->
                val isCurrent = idx == activeLineIdx
                val visibleChars = if (codeLine.isSectionStart) {
                    codeLine.totalChars
                } else {
                    CodeLyricsBuilder.visibleCharsAt(codeLine, effPos)
                }

                if (visibleChars > 0 || isCurrent) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                if (isCurrent) {
                                    if (isDarkPhase) Color(0x1FFFFFFF) else Color(0x14000000)
                                } else Color.Transparent
                            )
                            .padding(vertical = 3.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            text = codeLine.lineNo.toString().padStart(2, ' '),
                            color = gutterInk,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            modifier = Modifier.width(26.dp)
                        )

                        Column(modifier = Modifier.weight(1f)) {
                            val indentStr = "  ".repeat(codeLine.indent)
                            val rendered = buildCodeAnnotatedString(
                                line = codeLine,
                                visibleChars = visibleChars,
                                indentStr = indentStr,
                                isDark = isDarkPhase,
                                showCursor = isCurrent
                            )
                            Text(
                                text = rendered,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 13.sp,
                                lineHeight = 19.sp
                            )

                            val diag = codeLine.diagnostic
                            if (!diag.isNullOrBlank() && visibleChars >= codeLine.totalChars) {
                                Text(
                                    text = "// $diag",
                                    color = if (isDarkPhase) Color(0xFFF85149) else Color(0xFFB42318),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    fontStyle = FontStyle.Italic
                                )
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
    isDark: Boolean,
    showCursor: Boolean
) = buildAnnotatedString {
    append(indentStr)
    var remaining = visibleChars
    for (tok in line.tokens) {
        if (remaining <= 0) break
        val takeLen = min(tok.text.length, remaining)
        val slice = tok.text.substring(0, takeLen)
        val color = when (tok.kind) {
            CodeTokenKind.KW -> if (isDark) Color(0xFFFF7B72) else Color(0xFFCF222E)
            CodeTokenKind.FN -> if (isDark) Color(0xFFD2A8FF) else Color(0xFF8250DF)
            CodeTokenKind.VAR -> if (isDark) Color(0xFF79C0FF) else Color(0xFF0550AE)
            CodeTokenKind.TYPE -> if (isDark) Color(0xFFFFA657) else Color(0xFF953800)
            CodeTokenKind.STR -> if (isDark) Color(0xFFA5D6FF) else Color(0xFF0A3069)
            CodeTokenKind.PUNCT -> if (isDark) Color(0xFFC9D1D9) else Color(0xFF24292F)
            CodeTokenKind.COMMENT -> if (isDark) Color(0xFF8B949E) else Color(0xFF6E7781)
            CodeTokenKind.ERROR_TARGET -> if (isDark) Color(0xFFFFA198) else Color(0xFFB42318)
        }
        val decoration = if (tok.kind == CodeTokenKind.ERROR_TARGET) {
            TextDecoration.Underline
        } else {
            TextDecoration.None
        }
        withStyle(
            SpanStyle(
                color = color,
                textDecoration = decoration,
                fontStyle = if (tok.kind == CodeTokenKind.COMMENT) FontStyle.Italic else FontStyle.Normal
            )
        ) {
            append(slice)
        }
        remaining -= takeLen
    }
    if (showCursor) {
        withStyle(
            SpanStyle(
                color = if (isDark) SonidoColors.AcidLime else SonidoColors.OchreAccent,
                fontWeight = FontWeight.Bold
            )
        ) {
            append("|")
        }
    }
}
