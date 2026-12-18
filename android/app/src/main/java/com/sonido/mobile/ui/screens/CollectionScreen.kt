package com.sonido.mobile.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.sonido.mobile.data.BatchDownloadState
import com.sonido.mobile.data.UiStyle
import com.sonido.mobile.ui.components.TrackRow
import com.sonido.mobile.ui.theme.LocalSonidoSurfaces
import com.sonido.mobile.ui.theme.LocalSonidoUiStyle
import com.sonido.mobile.ui.theme.SonidoColors
import com.sonido.mobile.ui.theme.collectionBackdropTint
import com.sonido.mobile.ui.theme.toComposeColor
import uniffi.sonido_core.ColorPalette
import uniffi.sonido_core.TrackInfo

enum class CollectionTab {
    QUEUE,
    DOWNLOADS,
    LIKED,
    LOCAL
}

@Composable
fun CollectionScreen(
    title: String,
    subtitle: String,
    coverUrl: String?,
    tracks: List<TrackInfo>,
    activeTrackId: String?,
    palette: ColorPalette,
    loading: Boolean,
    showBack: Boolean,
    selectedLibraryTab: CollectionTab? = null,
    onSelectLibraryTab: ((CollectionTab) -> Unit)? = null,
    onBack: (() -> Unit)? = null,
    onPlayAll: (List<TrackInfo>) -> Unit,
    onShufflePlay: (List<TrackInfo>) -> Unit,
    onTrackClick: (List<TrackInfo>, Int) -> Unit,
    onTrackMore: (TrackInfo) -> Unit,
    onDownloadAll: ((List<TrackInfo>) -> Unit)? = null,
    onCancelDownload: (() -> Unit)? = null,
    batchDownload: BatchDownloadState? = null,
    offlineLyricsByTrackKey: Map<String, String> = emptyMap(),
    onRemovePlaylist: (() -> Unit)? = null,
    onRemoveDownloadOrQueue: ((Int, TrackInfo) -> Unit)? = null
) {
    var sortAscending by remember { mutableStateOf(true) }
    var sortByTitle by remember { mutableStateOf(false) }

    val displayedTracks = remember(tracks, sortByTitle, sortAscending) {
        if (!sortByTitle) {
            if (sortAscending) tracks else tracks.reversed()
        } else {
            val sorted = tracks.sortedBy { it.title.lowercase() }
            if (sortAscending) sorted else sorted.reversed()
        }
    }

    val s = LocalSonidoSurfaces.current
    val isSolid = LocalSonidoUiStyle.current == UiStyle.SOLID_EXPRESSIVE
    val headerArt = coverUrl ?: tracks.firstOrNull()?.coverUrl
    val primaryTint = palette.primary.toComposeColor()
    val bgColor = if (isSolid) {
        lerp(Color(0xFF141510), primaryTint, 0.34f)
    } else {
        palette.collectionBackdropTint()
    }
    val playBtnBg = if (isSolid) SonidoColors.SolidWarmPeach else SonidoColors.AcidLime
    val playBtnInk = Color(0xFF12140D)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        bgColor,
                        lerp(bgColor, Color(0xFF04060A), 0.7f),
                        if (isSolid) Color(0xFF11120E) else Color(0xFF04060A)
                    )
                )
            )
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 185.dp)
        ) {
            // Full-bleed blurred header artwork melting into deep color (Screen 3 style)
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(315.dp)
                ) {
                    if (!headerArt.isNullOrBlank()) {
                        AsyncImage(
                            model = headerArt,
                            contentDescription = null,
                            modifier = Modifier
                                .fillMaxSize()
                                .blur(4.dp)
                                .alpha(0.75f),
                            contentScale = ContentScale.Crop
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.linearGradient(
                                        listOf(Color(0xFF1A434A), Color(0xFF0B1F24))
                                    )
                                )
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0f to Color(0x55000000),
                                    0.45f to Color(0x44081416),
                                    1f to bgColor
                                )
                            )
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .padding(horizontal = 18.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (showBack && onBack != null) {
                                IconButton(
                                    onClick = onBack,
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .background(Color(0x55000000))
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                        contentDescription = "Back",
                                        tint = Color.White
                                    )
                                }
                            } else {
                                Spacer(modifier = Modifier.size(38.dp))
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (onRemovePlaylist != null) {
                                    IconButton(
                                        onClick = onRemovePlaylist,
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(CircleShape)
                                            .background(Color(0x55000000))
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteOutline,
                                            contentDescription = "Remove imported playlist",
                                            tint = Color.White
                                        )
                                    }
                                }
                                if (onDownloadAll != null && displayedTracks.isNotEmpty()) {
                                    IconButton(
                                        onClick = { onDownloadAll(displayedTracks) },
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(CircleShape)
                                            .background(Color(0x55000000))
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Download,
                                            contentDescription = "Download all",
                                            tint = Color.White
                                        )
                                    }
                                }
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Column {
                                Text(
                                    text = title,
                                    color = Color.White,
                                    fontSize = 30.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = subtitle,
                                    color = Color(0xFFD2DCE4),
                                    fontSize = 13.5.sp
                                )
                            }

                            // Shuffle circle + AcidLime Play capsule (Screen 3 CTA)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .background(Color(0x33FFFFFF))
                                        .clickable(enabled = displayedTracks.isNotEmpty()) {
                                            onShufflePlay(displayedTracks)
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Shuffle,
                                        contentDescription = "Shuffle play",
                                        tint = Color.White,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }

                                Row(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(playBtnBg)
                                        .clickable(enabled = displayedTracks.isNotEmpty()) {
                                            onPlayAll(displayedTracks)
                                        }
                                        .padding(horizontal = 24.dp, vertical = 11.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.PlayArrow,
                                        contentDescription = null,
                                        tint = playBtnInk,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Text(
                                        text = "Play",
                                        color = playBtnInk,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }

                                if (onDownloadAll != null && displayedTracks.isNotEmpty()) {
                                    val allCached = displayedTracks.all { it.cached }
                                    val isDownloadingNow = batchDownload?.isRunning == true
                                    Row(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(Color(0x33FFFFFF))
                                            .clickable {
                                                if (isDownloadingNow && onCancelDownload != null) {
                                                    onCancelDownload()
                                                } else {
                                                    onDownloadAll(displayedTracks)
                                                }
                                            }
                                            .padding(horizontal = 15.dp, vertical = 11.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = when {
                                                isDownloadingNow -> Icons.Rounded.Close
                                                allCached -> Icons.Rounded.CheckCircle
                                                else -> Icons.Rounded.Download
                                            },
                                            contentDescription = null,
                                            tint = if (allCached && !isDownloadingNow) playBtnBg else Color.White,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = when {
                                                isDownloadingNow -> "${batchDownload?.completed ?: 0}/${batchDownload?.total ?: 0}"
                                                allCached -> "Offline"
                                                else -> "Download"
                                            },
                                            color = Color.White,
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (batchDownload != null && batchDownload.isRunning) {
                item {
                    val progress = if (batchDownload.total > 0) {
                        (batchDownload.completed.toFloat() / batchDownload.total.toFloat()).coerceIn(0f, 1f)
                    } else 0f
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 8.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(0x28FFFFFF))
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Downloading ${batchDownload.completed}/${batchDownload.total} + synced lyrics",
                                    color = Color.White,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                batchDownload.currentTrackTitle?.let { cur ->
                                    Text(
                                        text = cur,
                                        color = Color(0xFFB3C0C8),
                                        fontSize = 11.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            if (onCancelDownload != null) {
                                Text(
                                    text = "Cancel",
                                    color = playBtnBg,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .clickable { onCancelDownload() }
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(CircleShape),
                            color = playBtnBg,
                            trackColor = Color(0x33FFFFFF)
                        )
                    }
                }
            }

            // Optional Library switcher pills when inside Library tab
            if (selectedLibraryTab != null && onSelectLibraryTab != null) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(
                            CollectionTab.QUEUE to "Queue",
                            CollectionTab.DOWNLOADS to "Downloads",
                            CollectionTab.LIKED to "Liked",
                            CollectionTab.LOCAL to "Local"
                        ).forEach { (tab, label) ->
                            val selected = tab == selectedLibraryTab
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (selected) playBtnBg else Color(0x22FFFFFF))
                                    .border(
                                        width = if (!isSolid && !selected) 0.75.dp else 0.dp,
                                        color = Color(0x30FFFFFF),
                                        shape = CircleShape
                                    )
                                    .clickable { onSelectLibraryTab(tab) }
                                    .padding(horizontal = 14.dp, vertical = 7.dp)
                            ) {
                                Text(
                                    text = label,
                                    color = if (selected) playBtnInk else Color.White,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }

            // Sort pill + Tracks count bar (Screen 3)
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color(0x28FFFFFF))
                            .clickable {
                                if (!sortByTitle) {
                                    sortByTitle = true
                                } else {
                                    sortAscending = !sortAscending
                                }
                            }
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = if (sortByTitle) "Title" else "Default order",
                            color = playBtnBg,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Icon(
                            imageVector = if (sortAscending) Icons.Rounded.ArrowUpward else Icons.Rounded.ArrowDownward,
                            contentDescription = null,
                            tint = playBtnBg,
                            modifier = Modifier.size(14.dp)
                        )
                    }

                    Text(
                        text = "${displayedTracks.size} Tracks",
                        color = Color(0xFFB3C0C8),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            if (loading) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = playBtnBg)
                    }
                }
            } else if (displayedTracks.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 18.dp, vertical = 12.dp)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color(0x16FFFFFF))
                            .padding(20.dp)
                    ) {
                        Text(
                            text = "No tracks here yet.",
                            color = Color(0xFFD0D8E0),
                            fontSize = 14.sp
                        )
                    }
                }
            } else {
                itemsIndexed(displayedTracks, key = { idx, t -> "col_${t.id}_$idx" }) { idx, track ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val lyricsMode = offlineLyricsByTrackKey[track.id]
                            ?: track.sourceId?.let { offlineLyricsByTrackKey[it] }
                        TrackRow(
                            track = track,
                            isActive = track.id == activeTrackId,
                            darkTheme = true,
                            onClick = { onTrackClick(displayedTracks, idx) },
                            onMoreClick = { onTrackMore(track) },
                            modifier = Modifier.weight(1f),
                            offlineLyricsMode = lyricsMode
                        )
                        if (onRemoveDownloadOrQueue != null) {
                            IconButton(onClick = { onRemoveDownloadOrQueue(idx, track) }) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Remove",
                                    tint = Color(0xFF9FB0BC),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
