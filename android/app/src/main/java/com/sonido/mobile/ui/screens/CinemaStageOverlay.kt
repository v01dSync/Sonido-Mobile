package com.sonido.mobile.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sonido.mobile.data.CodeLang
import com.sonido.mobile.data.CodeLine
import com.sonido.mobile.data.CodeLyricsBuilder
import com.sonido.mobile.data.CodeTokenKind
import com.sonido.mobile.ui.theme.SonidoColors
import com.sonido.mobile.ui.theme.immersiveBottomTint
import com.sonido.mobile.ui.theme.immersiveTopTint
import com.sonido.mobile.ui.theme.toComposeColor
import uniffi.sonido_core.AudioFrame
import uniffi.sonido_core.ColorPalette
import uniffi.sonido_core.LyricLine
import uniffi.sonido_core.LyricsTrack
import uniffi.sonido_core.PlaybackSnapshot
import uniffi.sonido_core.TrackInfo
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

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
    lyrics: LyricsTrack?,
    palette: ColorPalette,
    audioFrame: AudioFrame?,
    offsetMs: Long,
    romanizeEnabled: Boolean,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit
) {
    var selectedTheme by remember { mutableStateOf(CinemaTheme.CONSTELLATION) }
    var codeLang by remember { mutableStateOf(CodeLang.PYTHON) }

    val lines = lyrics?.lines ?: emptyList()
    val effPos = max(0L, playback.positionMs.toLong() + 80L - offsetMs)
    val activeIdx = remember(lines, effPos) {
        findActiveLyricLineIndex(lines, effPos)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF06080E))
    ) {
        when (selectedTheme) {
            CinemaTheme.CONSTELLATION -> ConstellationStage(
                lines = lines,
                activeIdx = activeIdx,
                palette = palette,
                audioFrame = audioFrame
            )
            CinemaTheme.EDITORIAL -> EditorialStage(
                track = track,
                lines = lines,
                activeIdx = activeIdx,
                effPos = effPos,
                palette = palette,
                audioFrame = audioFrame,
                romanizeEnabled = romanizeEnabled
            )
            CinemaTheme.MESSAGES -> MessagesStage(
                track = track,
                lines = lines,
                activeIdx = activeIdx,
                palette = palette,
                romanizeEnabled = romanizeEnabled
            )
            CinemaTheme.CODE -> CodeIdeStage(
                track = track,
                lines = lines,
                effPos = effPos,
                codeLang = codeLang,
                onSelectLang = { codeLang = it }
            )
        }

        // Top floating Cinema HUD
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.48f))
                    .border(0.8.dp, Color.White.copy(alpha = 0.2f), CircleShape)
                    .clickable { onClose() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Exit Cinema Stage",
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
            }

            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                CinemaTheme.entries.forEach { theme ->
                    val active = theme == selectedTheme
                    Text(
                        text = theme.label,
                        color = if (active) SonidoColors.InkDark else Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(
                                if (active) SonidoColors.AcidLime else Color.Black.copy(alpha = 0.45f)
                            )
                            .border(
                                0.8.dp,
                                if (active) Color.Transparent else Color.White.copy(alpha = 0.18f),
                                RoundedCornerShape(50)
                            )
                            .clickable { selectedTheme = theme }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }

            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color.Black.copy(alpha = 0.48f))
                    .border(0.8.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(50))
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = if (playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = "Play/Pause",
                    tint = Color.White,
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .clickable { onTogglePlayPause() }
                        .padding(5.dp)
                )
                Icon(
                    imageVector = Icons.Rounded.SkipNext,
                    contentDescription = "Next",
                    tint = Color.White,
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .clickable { onNext() }
                        .padding(5.dp)
                )
            }
        }
    }
}

@Composable
private fun ConstellationStage(
    lines: List<LyricLine>,
    activeIdx: Int,
    palette: ColorPalette,
    audioFrame: AudioFrame?
) {
    val accent = palette.accent.toComposeColor()
    val glow = palette.glow.toComposeColor()
    val textMeasurer = rememberTextMeasurer()

    // Deterministic golden-angle 2D positions per phrase with gentle spread
    val coords = remember(lines.size) {
        val list = ArrayList<Offset>(lines.size)
        for (i in lines.indices) {
            val angle = i * 2.3999632f // golden angle radians
            val radius = 120f + (i % 7) * 58f + (i * 42f)
            list.add(Offset(cos(angle) * radius, sin(angle) * radius))
        }
        list
    }

    val bass = audioFrame?.bass ?: 0.2f
    val beat = audioFrame?.beat ?: 0.15f

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        palette.immersiveTopTint().copy(alpha = 0.85f),
                        Color(0xFF04060B)
                    )
                )
            )
    ) {
        if (lines.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "Waiting for synced lyrics...",
                    color = Color.White.copy(alpha = 0.6f),
                    fontSize = 18.sp
                )
            }
            return
        }

        val focusIdx = activeIdx.coerceIn(0, lines.lastIndex)
        val camCenter = coords[focusIdx]

        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val toScreen = { world: Offset ->
                Offset(cx + (world.x - camCenter.x), cy + (world.y - camCenter.y))
            }

            // Ambient subtle starfield specks
            for (s in 0 until 48) {
                val sx = ((s * 173 + 41) % 997) / 997f * size.width
                val sy = ((s * 293 + 97) % 991) / 991f * size.height
                drawCircle(
                    color = Color.White.copy(alpha = 0.14f + (s % 4) * 0.06f),
                    radius = 1.4f + (s % 3),
                    center = Offset(sx, sy)
                )
            }

            val windowStart = max(0, focusIdx - 4)
            val windowEnd = min(lines.lastIndex, focusIdx + 4)

            // Constellation connecting filaments
            for (i in windowStart until windowEnd) {
                val p1 = toScreen(coords[i])
                val p2 = toScreen(coords[i + 1])
                val nearFocus = (i == focusIdx || i + 1 == focusIdx)
                drawLine(
                    color = if (nearFocus) accent.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.16f),
                    start = p1,
                    end = p2,
                    strokeWidth = if (nearFocus) 2.2.dp.toPx() else 1.1.dp.toPx()
                )
            }

            // Nodes & lyric captions
            for (i in windowStart..windowEnd) {
                val pt = toScreen(coords[i])
                val isCurrent = i == focusIdx
                val nodeRadius = if (isCurrent) {
                    (11f + bass * 8f + beat * 7f).dp.toPx()
                } else {
                    4.5.dp.toPx()
                }

                if (isCurrent) {
                    drawCircle(
                        color = glow.copy(alpha = 0.30f + beat * 0.25f),
                        radius = nodeRadius * 2.4f,
                        center = pt
                    )
                }

                drawCircle(
                    color = if (isCurrent) Color.White else accent.copy(alpha = 0.55f),
                    radius = nodeRadius,
                    center = pt
                )

                val distFactor = (1f - abs(i - focusIdx) * 0.22f).coerceIn(0.18f, 1f)
                val maxTextWidth = (size.width * 0.72f).toInt().coerceAtLeast(180)
                val layout = textMeasurer.measure(
                    text = lines[i].text,
                    style = TextStyle(
                        color = Color.White.copy(alpha = if (isCurrent) 1f else distFactor * 0.65f),
                        fontSize = if (isCurrent) 22.sp else 14.sp,
                        fontWeight = if (isCurrent) FontWeight.ExtraBold else FontWeight.Medium,
                        textAlign = TextAlign.Center
                    ),
                    constraints = androidx.compose.ui.unit.Constraints(maxWidth = maxTextWidth)
                )
                val textX = (pt.x - layout.size.width / 2f).coerceIn(24f, max(24f, size.width - layout.size.width - 24f))
                val textY = (pt.y + nodeRadius + 10.dp.toPx()).coerceIn(90f, max(90f, size.height - layout.size.height - 32f))
                drawText(layout, topLeft = Offset(textX, textY))
            }
        }
    }
}

@Composable
private fun EditorialStage(
    track: TrackInfo?,
    lines: List<LyricLine>,
    activeIdx: Int,
    effPos: Long,
    palette: ColorPalette,
    audioFrame: AudioFrame?,
    romanizeEnabled: Boolean
) {
    val topTint = palette.immersiveTopTint()
    val bottomTint = palette.immersiveBottomTint()
    val accent = palette.accent.toComposeColor()
    val beat = audioFrame?.beat ?: 0f

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        lerp(topTint, accent, (beat * 0.25f).coerceIn(0f, 0.25f)),
                        bottomTint,
                        Color(0xFF05070C)
                    )
                )
            )
            .padding(horizontal = 26.dp, vertical = 40.dp),
        contentAlignment = Alignment.Center
    ) {
        val current = lines.getOrNull(activeIdx)
        val next = lines.getOrNull(activeIdx + 1)

        if (current == null) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = track?.title ?: "Sonido Cinema",
                    color = Color.White,
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Black,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = track?.artist ?: "",
                    color = Color.White.copy(alpha = 0.65f),
                    fontSize = 16.sp
                )
            }
            return
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            val showRom = romanizeEnabled && !current.romanized.isNullOrBlank()
            val primaryText = if (showRom) current.romanized!! else current.text
            val secondaryOriginal = if (showRom) current.text else null

            if (current.isWordSynced && current.words.isNotEmpty() && !showRom) {
                val styled = buildAnnotatedString {
                    current.words.forEachIndexed { idx, w ->
                        val start = w.startMs.toLong()
                        val end = max(start + 40L, w.endMs.toLong())
                        val lit = effPos >= start
                        val progress = ((effPos - start).toFloat() / (end - start).toFloat()).coerceIn(0f, 1f)
                        val color = if (lit) {
                            lerp(Color.White.copy(alpha = 0.55f), Color.White, 0.4f + 0.6f * progress)
                        } else {
                            Color.White.copy(alpha = 0.26f)
                        }
                        withStyle(SpanStyle(color = color, fontWeight = FontWeight.Black)) {
                            append(w.text)
                        }
                        if (idx < current.words.lastIndex && !w.text.endsWith(" ")) append(" ")
                    }
                }
                Text(
                    text = styled,
                    fontSize = 34.sp,
                    lineHeight = 42.sp,
                    textAlign = TextAlign.Center
                )
            } else {
                Text(
                    text = primaryText,
                    color = Color.White,
                    fontSize = 34.sp,
                    lineHeight = 42.sp,
                    fontWeight = FontWeight.Black,
                    textAlign = TextAlign.Center
                )
            }

            if (!secondaryOriginal.isNullOrBlank()) {
                Text(
                    text = secondaryOriginal,
                    color = Color.White.copy(alpha = 0.72f),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center
                )
            }

            if (next != null) {
                val nextText = if (romanizeEnabled && !next.romanized.isNullOrBlank()) next.romanized!! else next.text
                Text(
                    text = nextText,
                    color = Color.White.copy(alpha = 0.34f),
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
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
