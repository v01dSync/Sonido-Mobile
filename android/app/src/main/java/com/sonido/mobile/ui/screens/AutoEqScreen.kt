package com.sonido.mobile.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sonido.mobile.ui.theme.LocalSonidoSurfaces
import com.sonido.mobile.ui.theme.SonidoColors
import com.sonido.mobile.ui.theme.SonidoSurfaceTokens
import uniffi.sonido_core.EqConfig
import uniffi.sonido_core.EqStateResponse
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.roundToInt

private val EQ_PRESETS = listOf(
    "flat" to "Flat",
    "harman" to "Harman",
    "warm" to "Warm",
    "vocal" to "Vocal",
    "vshape" to "V-Shape"
)

@Composable
fun AutoEqScreen(
    eqState: EqStateResponse,
    onSelectPreset: (String) -> Unit,
    onUpdateConfig: (EqConfig) -> Unit,
    onImportAutoeqClick: () -> Unit
) {
    val cfg = eqState.config
    val s = LocalSonidoSurfaces.current
    var selectedMode by remember { mutableIntStateOf(0) } // 0 = AutoEQ / PEQ, 1 = Graphic Bands

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(s.eqCanvas)
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 165.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header: AutoEQ + master enable switch
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "AutoEQ",
                        color = s.ink,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "64-bit Parametric & Graphic Engine",
                        color = s.inkMuted,
                        fontSize = 12.sp
                    )
                }
                Switch(
                    checked = cfg.enabled,
                    onCheckedChange = { enabled ->
                        onUpdateConfig(cfg.copy(enabled = enabled))
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = s.eqAccent,
                        uncheckedThumbColor = Color.White,
                        uncheckedTrackColor = s.eqTrack
                    )
                )
            }
        }

        // Segmented Pill Tabs: AutoEQ / PEQ | 10-Band EQ
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(50))
                    .background(s.eqCard)
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                SegmentedEqTab(
                    modifier = Modifier.weight(1f),
                    label = "AutoEQ / PEQ",
                    icon = Icons.Rounded.Headphones,
                    selected = selectedMode == 0,
                    surfaces = s,
                    onClick = { selectedMode = 0 }
                )
                SegmentedEqTab(
                    modifier = Modifier.weight(1f),
                    label = "${cfg.bands.size}-Band EQ",
                    icon = Icons.Rounded.Equalizer,
                    selected = selectedMode == 1,
                    surfaces = s,
                    onClick = { selectedMode = 1 }
                )
            }
        }

        // Active Profile & Preset / Import Card
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(s.eqCard)
                    .border(1.dp, s.eqBorder, RoundedCornerShape(22.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(s.eqSurface),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Headphones,
                            contentDescription = null,
                            tint = s.eqAccent,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = cfg.profileName?.takeIf { it.isNotBlank() }
                                ?: EQ_PRESETS.firstOrNull { it.first == cfg.preset }?.second
                                ?: cfg.preset.replaceFirstChar { it.uppercase() },
                            color = s.ink,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Effective preamp: %+.1f dB · %d filters"
                                .format(eqState.effectivePreampDb, cfg.bands.count { it.enabled }),
                            color = s.inkMuted,
                            fontSize = 12.sp
                        )
                    }
                }

                // Import AutoEQ .txt CTA
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(50))
                        .background(s.eqAccent)
                        .clickable { onImportAutoeqClick() }
                        .padding(vertical = 11.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FileOpen,
                        contentDescription = null,
                        tint = if (s.isDark) SonidoColors.InkDark else Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Import AutoEQ Parametric .txt",
                        color = if (s.isDark) SonidoColors.InkDark else Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                // Preset Pills
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    EQ_PRESETS.forEach { (key, label) ->
                        val active = cfg.preset == key && cfg.profileName.isNullOrBlank()
                        Text(
                            text = label,
                            color = if (active) s.pillSelectedInk else s.ink,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (active) s.pillSelectedBg else s.eqSurface)
                                .clickable { onSelectPreset(key) }
                                .padding(horizontal = 13.dp, vertical = 7.dp)
                        )
                    }
                }
            }
        }

        // Frequency Response Bezier Graph Card
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(s.eqSurface)
                    .border(1.dp, s.eqBorder, RoundedCornerShape(22.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Frequency response",
                        color = s.ink,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (cfg.enabled) "Active" else "Bypassed",
                        color = if (cfg.enabled) s.eqAccent else s.inkMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                FrequencyResponseGraph(
                    freqsHz = eqState.curveFreqsHz,
                    gainsDb = eqState.curveGainsDb,
                    enabled = cfg.enabled,
                    surfaces = s
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LegendDot(color = s.eqAccent, textColor = s.inkMuted, label = "EQ Curve")
                    LegendDot(color = s.accent, textColor = s.inkMuted, label = "0 dB Target")
                    LegendDot(color = s.inkMuted, textColor = s.inkMuted, label = "20 Hz – 20 kHz")
                }
            }
        }

        if (selectedMode == 0) {
            // Target & Global Shaping Card (Bass, Tilt, Preamp + Auto Preamp)
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(s.eqSurface)
                        .border(1.dp, s.eqBorder, RoundedCornerShape(22.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        text = "Target",
                        color = s.ink,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Shape sub-bass shelf and spectral tilt on top of your headphone curve.",
                        color = s.inkMuted,
                        fontSize = 12.sp,
                        lineHeight = 17.sp
                    )

                    OchreCapsuleSlider(
                        label = "Bass",
                        value = cfg.bassShelfDb,
                        valueRange = -12f..12f,
                        valueText = "%+.1f dB".format(cfg.bassShelfDb),
                        surfaces = s,
                        onValueChange = { v ->
                            onUpdateConfig(cfg.copy(bassShelfDb = (v * 2f).roundToInt() / 2f))
                        }
                    )

                    OchreCapsuleSlider(
                        label = "Tilt",
                        value = cfg.tiltDb,
                        valueRange = -6f..6f,
                        valueText = "%+.1f dB/oct".format(cfg.tiltDb),
                        surfaces = s,
                        onValueChange = { v ->
                            onUpdateConfig(cfg.copy(tiltDb = (v * 2f).roundToInt() / 2f))
                        }
                    )

                    OchreCapsuleSlider(
                        label = "Preamp",
                        value = cfg.preampDb,
                        valueRange = -12f..6f,
                        valueText = "%+.1f dB".format(cfg.preampDb),
                        surfaces = s,
                        onValueChange = { v ->
                            onUpdateConfig(cfg.copy(preampDb = (v * 2f).roundToInt() / 2f))
                        }
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Auto Preamp Protection",
                                color = s.ink,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Prevents clipping above 0 dBFS",
                                color = s.inkMuted,
                                fontSize = 11.sp
                            )
                        }
                        Switch(
                            checked = cfg.autoPreamp,
                            onCheckedChange = { auto ->
                                onUpdateConfig(cfg.copy(autoPreamp = auto))
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = s.eqAccent,
                                uncheckedThumbColor = Color.White,
                                uncheckedTrackColor = s.eqTrack
                            )
                        )
                    }
                }
            }
        } else {
            // Parametric / Graphic Bands Card
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(s.eqSurface)
                        .border(1.dp, s.eqBorder, RoundedCornerShape(22.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = null,
                                tint = s.eqAccent,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Graphic & Parametric Bands",
                                color = s.ink,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text(
                            text = "Reset",
                            color = s.eqAccent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.clickable { onSelectPreset("flat") }
                        )
                    }

                    cfg.bands.forEachIndexed { idx, band ->
                        val freqLabel = if (band.freqHz >= 1000f) {
                            "%.1f kHz".format(band.freqHz / 1000f)
                        } else {
                            "${band.freqHz.roundToInt()} Hz"
                        }
                        OchreCapsuleSlider(
                            label = "$freqLabel (${band.filterType.uppercase()})",
                            value = band.gainDb,
                            valueRange = -12f..12f,
                            valueText = "%+.1f dB".format(band.gainDb),
                            surfaces = s,
                            onValueChange = { newGain ->
                                val rounded = (newGain * 2f).roundToInt() / 2f
                                val updated = cfg.bands.mapIndexed { bIdx, b ->
                                    if (bIdx == idx) b.copy(gainDb = rounded, enabled = true) else b
                                }
                                onUpdateConfig(cfg.copy(bands = updated, preset = "custom"))
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SegmentedEqTab(
    modifier: Modifier = Modifier,
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    surfaces: SonidoSurfaceTokens,
    onClick: () -> Unit
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) surfaces.eqSurface else Color.Transparent)
            .clickable { onClick() }
            .padding(vertical = 9.dp, horizontal = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (selected) surfaces.ink else surfaces.inkMuted,
            modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            color = if (selected) surfaces.ink else surfaces.inkMuted,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun LegendDot(color: Color, textColor: Color, label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = label,
            color = textColor,
            fontSize = 11.sp
        )
    }
}

@Composable
private fun FrequencyResponseGraph(
    freqsHz: List<Float>,
    gainsDb: List<Float>,
    enabled: Boolean,
    surfaces: SonidoSurfaceTokens
) {
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(155.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(surfaces.eqGraphBg)
    ) {
        val padX = 12.dp.toPx()
        val padY = 14.dp.toPx()
        val plotW = (size.width - padX * 2f).coerceAtLeast(10f)
        val plotH = (size.height - padY * 2f).coerceAtLeast(10f)

        val dbMin = -14f
        val dbMax = 14f
        fun yForDb(db: Float): Float {
            val norm = ((db - dbMin) / (dbMax - dbMin)).coerceIn(0f, 1f)
            return padY + plotH * (1f - norm)
        }

        val minLog = ln(20f)
        val maxLog = ln(20000f)
        fun xForFreq(hz: Float): Float {
            val norm = ((ln(hz.coerceIn(20f, 20000f)) - minLog) / (maxLog - minLog)).coerceIn(0f, 1f)
            return padX + plotW * norm
        }

        listOf(-12f, -6f, 0f, 6f, 12f).forEach { db ->
            val y = yForDb(db)
            drawLine(
                color = if (db == 0f) surfaces.accent.copy(alpha = 0.55f) else surfaces.eqGrid,
                start = Offset(padX, y),
                end = Offset(padX + plotW, y),
                strokeWidth = if (db == 0f) 1.3.dp.toPx() else 0.8.dp.toPx(),
                pathEffect = if (db == 0f) PathEffect.dashPathEffect(floatArrayOf(10f, 8f)) else null
            )
        }

        listOf(50f, 200f, 1000f, 5000f, 15000f).forEach { hz ->
            val x = xForFreq(hz)
            drawLine(
                color = surfaces.eqGrid.copy(alpha = 0.65f),
                start = Offset(x, padY),
                end = Offset(x, padY + plotH),
                strokeWidth = 0.8.dp.toPx()
            )
        }

        val count = minOf(freqsHz.size, gainsDb.size)
        if (count >= 2) {
            val linePath = Path()
            val fillPath = Path()
            val zeroY = yForDb(0f)

            val pts = ArrayList<Offset>(count)
            for (i in 0 until count) {
                pts.add(Offset(xForFreq(freqsHz[i]), yForDb(gainsDb[i])))
            }

            linePath.moveTo(pts.first().x, pts.first().y)
            fillPath.moveTo(pts.first().x, zeroY)
            fillPath.lineTo(pts.first().x, pts.first().y)

            for (i in 0 until pts.lastIndex) {
                val cur = pts[i]
                val next = pts[i + 1]
                val midX = (cur.x + next.x) / 2f
                val midY = (cur.y + next.y) / 2f
                linePath.quadraticTo(cur.x, cur.y, midX, midY)
                fillPath.quadraticTo(cur.x, cur.y, midX, midY)
            }
            linePath.lineTo(pts.last().x, pts.last().y)
            fillPath.lineTo(pts.last().x, pts.last().y)
            fillPath.lineTo(pts.last().x, zeroY)
            fillPath.close()

            val curveColor = if (enabled) surfaces.eqAccent else surfaces.inkMuted
            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(
                    colors = listOf(curveColor.copy(alpha = 0.24f), Color.Transparent),
                    startY = padY,
                    endY = padY + plotH
                )
            )
            drawPath(
                path = linePath,
                color = curveColor,
                style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round)
            )
        }
    }
}

@Composable
private fun OchreCapsuleSlider(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    valueText: String,
    surfaces: SonidoSurfaceTokens,
    onValueChange: (Float) -> Unit
) {
    val span = max(0.001f, valueRange.endInclusive - valueRange.start)
    val norm = ((value - valueRange.start) / span).coerceIn(0f, 1f)

    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                color = surfaces.ink,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = valueText,
                color = surfaces.inkMuted,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(26.dp)
                .pointerInput(valueRange) {
                    detectTapGestures { offset ->
                        val frac = (offset.x / max(1f, size.width.toFloat())).coerceIn(0f, 1f)
                        onValueChange(valueRange.start + frac * span)
                    }
                }
                .pointerInput(valueRange) {
                    detectHorizontalDragGestures { change, _ ->
                        change.consume()
                        val frac = (change.position.x / max(1f, size.width.toFloat())).coerceIn(0f, 1f)
                        onValueChange(valueRange.start + frac * span)
                    }
                }
        ) {
            val trackH = 12.dp.toPx()
            val trackTop = (size.height - trackH) / 2f
            val corner = CornerRadius(trackH / 2f, trackH / 2f)

            drawRoundRect(
                color = surfaces.eqTrack,
                topLeft = Offset(0f, trackTop),
                size = Size(size.width, trackH),
                cornerRadius = corner
            )

            val fillW = (size.width * norm).coerceAtLeast(trackH)
            drawRoundRect(
                color = surfaces.eqAccent,
                topLeft = Offset(0f, trackTop),
                size = Size(fillW, trackH),
                cornerRadius = corner
            )

            val thumbW = 6.dp.toPx()
            val thumbH = 22.dp.toPx()
            val thumbX = (size.width * norm - thumbW / 2f).coerceIn(0f, size.width - thumbW)
            drawRoundRect(
                color = surfaces.eqThumb,
                topLeft = Offset(thumbX, (size.height - thumbH) / 2f),
                size = Size(thumbW, thumbH),
                cornerRadius = CornerRadius(thumbW / 2f, thumbW / 2f)
            )
        }
    }
}
