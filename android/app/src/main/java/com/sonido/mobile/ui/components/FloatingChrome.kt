package com.sonido.mobile.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sonido.mobile.data.UiStyle
import com.sonido.mobile.ui.theme.LocalSonidoSurfaces
import com.sonido.mobile.ui.theme.LocalSonidoUiStyle
import com.sonido.mobile.ui.theme.SonidoColors
import com.sonido.mobile.ui.theme.toComposeColor
import uniffi.sonido_core.ColorPalette
import uniffi.sonido_core.PlaybackSnapshot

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
    palette: ColorPalette,
    isDarkSurface: Boolean,
    onSelectTab: (MainTab) -> Unit,
    onOpenNowPlaying: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier
) {
    val uiStyle = LocalSonidoUiStyle.current
    if (uiStyle == UiStyle.SOLID_EXPRESSIVE) {
        SolidExpressiveBottomChrome(
            currentTab = currentTab,
            playback = playback,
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
            palette = palette,
            isDarkSurface = isDarkSurface,
            onSelectTab = onSelectTab,
            onOpenNowPlaying = onOpenNowPlaying,
            onTogglePlayPause = onTogglePlayPause,
            onNext = onNext,
            modifier = modifier
        )
    }
}

@Composable
private fun LiquidGlassBottomChrome(
    currentTab: MainTab,
    playback: PlaybackSnapshot,
    palette: ColorPalette,
    isDarkSurface: Boolean,
    onSelectTab: (MainTab) -> Unit,
    onOpenNowPlaying: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier
) {
    val track = playback.currentTrack
    val paletteAccent = palette.accent.toComposeColor()
    // True translucent frosted glass tint (lets scrolling album artwork bleed softly through!)
    val miniGlassTop = if (isDarkSurface) Color(0xAE171C26) else Color(0xCCFFFFFF)
    val miniGlassBot = if (isDarkSurface) Color(0x9E0D1118) else Color(0xB8F5F7FA)
    val navGlassBg = if (isDarkSurface) Color(0xB80E1117) else Color(0xD2FFFFFF)
    val specularRim = Brush.verticalGradient(
        if (isDarkSurface) {
            listOf(Color(0x62FFFFFF), Color(0x1EFFFFFF), Color(0x36FFFFFF))
        } else {
            listOf(Color(0x52FFFFFF), Color(0x1E000000), Color(0x28000000))
        }
    )
    val primaryInk = if (isDarkSurface) Color.White else SonidoColors.InkDark
    val mutedInk = if (isDarkSurface) Color(0xFFAAB4C4) else SonidoColors.InkMuted

    Column(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (track != null) {
            val progress = if (playback.durationMs > 0u) {
                (playback.positionMs.toFloat() / playback.durationMs.toFloat()).coerceIn(0f, 1f)
            } else 0f

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .shadow(20.dp, RoundedCornerShape(26.dp), ambientColor = Color(0x55000000))
                    .clip(RoundedCornerShape(26.dp))
                    .background(
                        Brush.horizontalGradient(
                            listOf(
                                miniGlassTop,
                                lerp(miniGlassBot, paletteAccent, if (isDarkSurface) 0.22f else 0.08f),
                                miniGlassTop
                            )
                        )
                    )
                    .border(1.dp, specularRim, RoundedCornerShape(26.dp))
                    .clickable { onOpenNowPlaying() }
            ) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CoverArt(
                            coverUrl = track.coverUrl,
                            coverDataUrl = track.coverDataUrl,
                            size = 42.dp,
                            cornerRadius = 13.dp
                        )
                        Spacer(modifier = Modifier.width(11.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = track.title,
                                color = primaryInk,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = track.artist,
                                color = mutedInk,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isDarkSurface) Color(0x2EFFFFFF) else SonidoColors.HomeTeal
                                )
                                .border(
                                    width = 0.8.dp,
                                    color = if (isDarkSurface) Color(0x55FFFFFF) else Color.Transparent,
                                    shape = CircleShape
                                )
                                .clickable { onTogglePlayPause() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = "Play/Pause",
                                tint = Color.White,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        IconButton(
                            onClick = onNext,
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SkipNext,
                                contentDescription = "Next",
                                tint = primaryInk,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp)
                            .padding(horizontal = 18.dp),
                        color = if (isDarkSurface) Color.White else SonidoColors.HomeTeal,
                        trackColor = Color.Transparent
                    )
                }
            }
        }

        // Translucent floating Liquid Glass Capsule Bottom Navigation
        Surface(
            modifier = Modifier
                .shadow(22.dp, CircleShape, ambientColor = Color(0x4D000000))
                .border(1.dp, specularRim, CircleShape),
            shape = CircleShape,
            color = navGlassBg
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 5.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MainTab.entries.forEach { tab ->
                    val selected = tab == currentTab
                    val pillBg = when {
                        selected && isDarkSurface -> Color(0x32FFFFFF)
                        selected -> Color(0xFFE7ECF2)
                        else -> Color.Transparent
                    }
                    val contentColor = when {
                        selected && isDarkSurface -> Color.White
                        selected -> SonidoColors.InkDark
                        else -> mutedInk
                    }
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(pillBg)
                            .border(
                                width = if (selected && isDarkSurface) 0.7.dp else 0.dp,
                                color = Color(0x44FFFFFF),
                                shape = CircleShape
                            )
                            .clickable { onSelectTab(tab) }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = tab.label,
                            tint = contentColor,
                            modifier = Modifier.size(18.dp)
                        )
                        if (selected) {
                            Text(
                                text = tab.label,
                                color = contentColor,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SolidExpressiveBottomChrome(
    currentTab: MainTab,
    playback: PlaybackSnapshot,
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
        lerp(Color(0xFF42372A), coverPrimary, 0.22f)
    } else {
        Color(0xFFE5DFD2)
    }
    val playBtnBg = if (isDarkSurface) SonidoColors.SolidWarmPeach else Color(0xFF2E3323)
    val playBtnInk = if (isDarkSurface) Color(0xFF1B1510) else Color.White
    val activePillBg = if (isDarkSurface) Color(0xFF3A3429) else Color(0xFFD6DEC2)

    Column(modifier = modifier.fillMaxWidth()) {
        if (track != null) {
            val progress = if (playback.durationMs > 0u) {
                (playback.positionMs.toFloat() / playback.durationMs.toFloat()).coerceIn(0f, 1f)
            } else 0f

            Box(
                modifier = Modifier
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(miniBg)
                    .clickable { onOpenNowPlaying() }
            ) {
                Column {
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp),
                        color = playBtnBg,
                        trackColor = Color.Transparent
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CoverArt(
                            coverUrl = track.coverUrl,
                            coverDataUrl = track.coverDataUrl,
                            size = 42.dp,
                            cornerRadius = 11.dp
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
                                color = if (isDarkSurface) Color(0xFFD0C9BC) else Color(0xFF56594E),
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(12.dp))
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
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SkipNext,
                                contentDescription = "Next",
                                tint = if (isDarkSurface) Color.White else SonidoColors.InkDark,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }
                }
            }
        }

        // Solid matte Material 3 bottom bar (Images 3 & 5)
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
