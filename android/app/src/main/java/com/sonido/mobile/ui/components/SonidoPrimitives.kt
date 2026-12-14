package com.sonido.mobile.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sonido.mobile.data.UiStyle
import com.sonido.mobile.ui.theme.LocalSonidoSurfaces
import com.sonido.mobile.ui.theme.LocalSonidoUiStyle
import com.sonido.mobile.ui.theme.SonidoColors
import com.sonido.mobile.ui.theme.SquircleShape
import com.sonido.mobile.ui.theme.sonidoBubbleHighlight
import kotlin.math.PI
import kotlin.math.sin

/**
 * Unified container adapting between specular Liquid Glass and matte Solid Expressive surfaces.
 */
@Composable
fun SonidoSurfaceCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 22.dp,
    tint: Color? = null,
    highlighted: Boolean = false,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val s = LocalSonidoSurfaces.current
    val uiStyle = LocalSonidoUiStyle.current
    val isSolid = uiStyle == UiStyle.SOLID_EXPRESSIVE
    val dark = s.isDark
    val shape = SquircleShape(cornerRadius)

    val bgBrush = when {
        !isSolid && dark -> {
            val base = tint?.let { lerp(Color(0xC4111622), it, 0.24f) } ?: Color(0xC2111622)
            val edge = tint?.let { lerp(Color(0x9E0B0E17), it, 0.14f) } ?: Color(0xAA0B0E16)
            Brush.verticalGradient(listOf(base, edge))
        }
        !isSolid -> {
            val top = tint?.let { lerp(Color(0xEBFFFFFF), it, 0.12f) } ?: Color(0xEBFFFFFF)
            val bot = tint?.let { lerp(Color(0xCCF3F6FA), it, 0.08f) } ?: Color(0xCCF3F6FA)
            Brush.verticalGradient(listOf(top, bot))
        }
        dark -> {
            val base = tint?.let { lerp(s.surface, it, 0.22f) } ?: s.surface
            Brush.verticalGradient(listOf(base, base))
        }
        else -> {
            val base = tint?.let { lerp(s.surface, it, 0.14f) } ?: s.surface
            Brush.verticalGradient(listOf(base, base))
        }
    }

    var mod = modifier
        .then(
            if (!isSolid) {
                Modifier.shadow(
                    elevation = if (dark) 12.dp else 8.dp,
                    shape = shape,
                    ambientColor = Color(0x45000000),
                    spotColor = Color(0x35000000)
                )
            } else Modifier
        )
        .clip(shape)
        .background(bgBrush)
        .then(
            if (!isSolid) Modifier.sonidoBubbleHighlight(dark, cornerRadius = cornerRadius) { 0.48f }
            else Modifier
        )

    if (onClick != null) {
        mod = mod.clickable(onClick = onClick)
    }

    Box(modifier = mod, content = content)
}

@Composable
fun SonidoCircleButton(
    icon: ImageVector,
    contentDescription: String,
    modifier: Modifier = Modifier,
    size: Dp = 38.dp,
    iconSize: Dp = 19.dp,
    highlighted: Boolean = false,
    accentTint: Color? = null,
    onClick: () -> Unit
) {
    val s = LocalSonidoSurfaces.current
    val uiStyle = LocalSonidoUiStyle.current
    val isSolid = uiStyle == UiStyle.SOLID_EXPRESSIVE
    val dark = s.isDark

    val bg = when {
        !isSolid && highlighted -> (accentTint ?: s.accent).copy(alpha = 0.30f)
        !isSolid && dark -> Color(0x28FFFFFF)
        !isSolid -> Color(0xD8FFFFFF)
        highlighted -> accentTint ?: s.pillSelectedBg
        dark -> s.surfaceAlt
        else -> Color(0xFFE7E2D6)
    }

    val tint = when {
        !isSolid && dark -> Color.White
        !isSolid -> SonidoColors.InkDark
        highlighted && dark -> s.pillSelectedInk
        highlighted -> Color.White
        else -> s.ink
    }

    val borderBrush = if (!isSolid) {
        Brush.verticalGradient(
            if (dark) {
                listOf(Color.White.copy(alpha = if (highlighted) 0.52f else 0.34f), Color.White.copy(alpha = 0.10f))
            } else {
                listOf(Color.White, Color(0x20000000))
            }
        )
    } else null

    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(bg)
            .then(
                if (borderBrush != null) Modifier.border(0.85.dp, borderBrush, CircleShape) else Modifier
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription, tint = tint, modifier = Modifier.size(iconSize))
    }
}

@Composable
fun SonidoSectionHeader(
    title: String,
    subtitle: String? = null,
    actionLabel: String? = null,
    actionIcon: ImageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
    onActionClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val s = LocalSonidoSurfaces.current
    val isSolid = LocalSonidoUiStyle.current == UiStyle.SOLID_EXPRESSIVE
    val dark = s.isDark

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = s.ink,
                fontSize = 19.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = (-0.3).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = s.inkMuted,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (onActionClick != null) {
            if (!actionLabel.isNullOrBlank()) {
                val solidHeroCta = isSolid && actionLabel.contains("Play", ignoreCase = true)
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(
                            when {
                                solidHeroCta && dark -> SonidoColors.SolidOliveLime
                                solidHeroCta -> Color(0xFF2E3323)
                                isSolid && dark -> Color(0xFF23281D)
                                isSolid -> Color(0xFFE7E2D6)
                                dark -> Color(0x22FFFFFF)
                                else -> Color.White
                            }
                        )
                        .then(
                            if (!isSolid) {
                                Modifier.border(
                                    width = 0.85.dp,
                                    color = if (dark) Color(0x38FFFFFF) else Color(0x1E000000),
                                    shape = CircleShape
                                )
                            } else Modifier
                        )
                        .clickable(onClick = onActionClick)
                        .padding(horizontal = 13.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val ctaInk = when {
                        solidHeroCta && dark -> Color(0xFF13170A)
                        solidHeroCta -> Color.White
                        else -> s.ink
                    }
                    Icon(actionIcon, null, tint = ctaInk, modifier = Modifier.size(14.dp))
                    Text(actionLabel, color = ctaInk, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            } else {
                SonidoCircleButton(
                    icon = actionIcon,
                    contentDescription = title,
                    size = 32.dp,
                    iconSize = 18.dp,
                    onClick = onActionClick
                )
            }
        }
    }
}

/**
 * Custom glowing waveform mark matching the Sonido Mobile app icon identity.
 */
@Composable
fun SonidoBrandMark(
    modifier: Modifier = Modifier,
    size: Dp = 32.dp
) {
    val s = LocalSonidoSurfaces.current
    val isSolid = LocalSonidoUiStyle.current == UiStyle.SOLID_EXPRESSIVE
    val dark = s.isDark

    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(10.dp))
            .background(
                if (isSolid) {
                    Brush.linearGradient(
                        if (dark) listOf(Color(0xFF2F3523), Color(0xFF1D2016))
                        else listOf(Color(0xFF3E4B28), Color(0xFF252D19))
                    )
                } else {
                    Brush.linearGradient(
                        listOf(Color(0xFF9C27B0), Color(0xFF2962FF), Color(0xFF00BCD4))
                    )
                }
            )
            .border(
                width = if (!isSolid) 0.9.dp else 0.dp,
                color = Color.White.copy(alpha = 0.55f),
                shape = RoundedCornerShape(10.dp)
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(size * 0.64f)) {
            val heights = listOf(0.32f, 0.62f, 1.0f, 0.68f, 0.36f)
            val barW = this.size.width / 8.5f
            val gap = (this.size.width - barW * heights.size) / (heights.size - 1)
            val tint = if (isSolid && dark) SonidoColors.SolidWarmPeach else Color.White
            heights.forEachIndexed { idx, frac ->
                val h = this.size.height * frac
                val x = idx * (barW + gap)
                val y = (this.size.height - h) / 2f
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(x, y),
                    size = Size(barW, h),
                    cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                )
            }
        }
    }
}

/**
 * Animated 3-bar equalizer visualizer used on currently playing items and radio hero badges.
 */
@Composable
fun EqualizerBarsIndicator(
    isPlaying: Boolean,
    color: Color,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "eqBars")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "eqBarsPhase"
    )

    Canvas(modifier = modifier.size(16.dp, 13.dp)) {
        val barW = size.width / 4.8f
        val gap = (size.width - barW * 3f) / 2f
        for (i in 0 until 3) {
            val frac = if (isPlaying) {
                0.32f + 0.65f * ((sin(phase + i * 1.4f) + 1f) * 0.5f)
            } else {
                listOf(0.45f, 0.72f, 0.38f)[i]
            }
            val h = size.height * frac
            val x = i * (barW + gap)
            drawRoundRect(
                color = color,
                topLeft = Offset(x, size.height - h),
                size = Size(barW, h),
                cornerRadius = CornerRadius(barW / 2f, barW / 2f)
            )
        }
    }
}
