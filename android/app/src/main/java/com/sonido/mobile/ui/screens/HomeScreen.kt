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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.sonido.mobile.data.UiStyle
import com.sonido.mobile.ui.components.CoverArt
import com.sonido.mobile.ui.components.EqualizerBarsIndicator
import com.sonido.mobile.ui.components.SonidoBrandMark
import com.sonido.mobile.ui.components.SonidoCircleButton
import com.sonido.mobile.ui.components.SonidoSectionHeader
import com.sonido.mobile.ui.components.SonidoSurfaceCard
import com.sonido.mobile.ui.components.TrackRow
import com.sonido.mobile.ui.theme.LocalSonidoSurfaces
import com.sonido.mobile.ui.theme.LocalSonidoUiStyle
import com.sonido.mobile.ui.theme.SonidoColors
import com.sonido.mobile.ui.theme.SquircleShape
import com.sonido.mobile.ui.theme.sonidoBubbleHighlight
import com.sonido.mobile.ui.theme.toComposeColor
import uniffi.sonido_core.ColorPalette
import uniffi.sonido_core.PlaylistSummary
import uniffi.sonido_core.SyncedLibraryPayload
import uniffi.sonido_core.TrackInfo
import java.util.Calendar

private enum class HomeFilter(val label: String) {
    ALL("All"),
    YTM("YouTube Music"),
    SPOTIFY("Spotify"),
    TASTE("Your Taste")
}

@Composable
fun HomeScreen(
    library: SyncedLibraryPayload,
    guestPicks: List<TrackInfo> = emptyList(),
    activeTrackId: String?,
    currentTrack: TrackInfo?,
    isPlaying: Boolean,
    queueSize: Int,
    palette: ColorPalette,
    downloadedCount: Int,
    likedCount: Int,
    localCount: Int,
    statusMessage: String?,
    onOpenSearch: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenLiked: () -> Unit,
    onOpenLocal: () -> Unit,
    onOpenQueueTab: () -> Unit,
    onOpenNowPlaying: () -> Unit,
    onOpenAccounts: () -> Unit,
    onOpenPlaylist: (PlaylistSummary) -> Unit,
    onPlayFromList: (List<TrackInfo>, Int) -> Unit,
    onRefreshTaste: () -> Unit,
    onTrackMore: (TrackInfo) -> Unit
) {
    var selectedFilter by remember { mutableStateOf(HomeFilter.ALL) }
    val s = LocalSonidoSurfaces.current
    val uiStyle = LocalSonidoUiStyle.current
    val isSolid = uiStyle == UiStyle.SOLID_EXPRESSIVE
    val dark = s.isDark

    val homeBg = when {
        !isSolid && dark -> Color(0xFF04060A)
        isSolid && dark -> Color(0xFF12130F)
        else -> s.canvas
    }
    val topGlowAccent = palette.primary.toComposeColor()

    val greeting = remember {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        when {
            hour < 12 -> "Good morning"
            hour < 17 -> "Good afternoon"
            else -> "Good evening"
        }
    }

    val allPicks = remember(library, guestPicks, selectedFilter) {
        val baseFeed = (library.tastePicks.ifEmpty { library.homePicks }).ifEmpty { guestPicks }
        val pool = (library.tastePicks + library.homePicks + guestPicks).distinctBy { it.id }
        when (selectedFilter) {
            HomeFilter.ALL -> baseFeed
            HomeFilter.YTM -> pool.filter {
                it.source == "ytm" || it.source == "youtube"
            }
            HomeFilter.SPOTIFY -> pool.filter {
                it.source == "spotify"
            }
            HomeFilter.TASTE -> baseFeed
        }
    }

    val showcasePicks = remember(library, allPicks, guestPicks) {
        val merged = (library.homePicks + allPicks + guestPicks).distinctBy { it.id }
        merged.take(10)
    }

    val spotlightTrack = remember(allPicks) {
        allPicks.firstOrNull { it.artist.isNotBlank() && !it.coverUrl.isNullOrBlank() }
    }

    val artistPicks = remember(allPicks, library.homePicks) {
        (allPicks + library.homePicks)
            .filter { it.artist.isNotBlank() }
            .distinctBy { it.artist.trim().lowercase() }
            .take(10)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(homeBg)
    ) {
        // Subtle ambient top aura wash in Liquid Glass
        if (!isSolid && dark) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(280.dp)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                topGlowAccent.copy(alpha = 0.18f),
                                Color(0xFF080D16).copy(alpha = 0.25f),
                                Color.Transparent
                            )
                        )
                    )
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 185.dp)
        ) {
            // Custom Sonido Header
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SonidoBrandMark(size = 34.dp)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Sonido",
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Black,
                            letterSpacing = (-0.5).sp,
                            color = s.ink
                        )
                    }

                    SonidoCircleButton(
                        icon = Icons.Rounded.Search,
                        contentDescription = "Search",
                        size = 38.dp,
                        iconSize = 19.dp,
                        onClick = onOpenSearch
                    )

                    val avatar = library.accounts.youtubeMusic.avatarUrl
                        ?: library.accounts.spotify.avatarUrl
                    val anyConnected = library.accounts.youtubeMusic.connected || library.accounts.spotify.connected
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(if (isSolid && dark) Color(0xFF282B20) else s.surfaceAlt)
                            .border(
                                width = if (anyConnected) 1.5.dp else if (!isSolid && dark) 0.9.dp else 0.dp,
                                brush = if (anyConnected) {
                                    Brush.linearGradient(
                                        listOf(SonidoColors.AcidLime, Color(0xFF38BDF8))
                                    )
                                } else {
                                    Brush.linearGradient(listOf(Color(0x38FFFFFF), Color(0x18FFFFFF)))
                                },
                                shape = CircleShape
                            )
                            .clickable(onClick = onOpenAccounts),
                        contentAlignment = Alignment.Center
                    ) {
                        if (!avatar.isNullOrBlank()) {
                            AsyncImage(
                                model = avatar,
                                contentDescription = "Accounts",
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.AccountCircle,
                                contentDescription = "Accounts",
                                tint = s.ink,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                }
            }

            // Compact Quick-Access Vault Strip + Optional Filter Strip
            item {
                Spacer(modifier = Modifier.height(6.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item {
                        QuickVaultChip(
                            label = "Liked · $likedCount",
                            icon = Icons.Rounded.Favorite,
                            tint = if (isSolid && dark) SonidoColors.SolidWarmPeach else Color(0xFFFF5C8A),
                            onClick = onOpenLiked
                        )
                    }
                    item {
                        QuickVaultChip(
                            label = "Offline · $downloadedCount",
                            icon = Icons.Rounded.Download,
                            tint = if (isSolid && dark) SonidoColors.SolidOliveLime else Color(0xFF4ADE80),
                            onClick = onOpenDownloads
                        )
                    }
                    item {
                        QuickVaultChip(
                            label = "Local · $localCount",
                            icon = Icons.Rounded.Folder,
                            tint = if (isSolid && dark) Color(0xFFE3C07A) else Color(0xFFFBBF24),
                            onClick = onOpenLocal
                        )
                    }
                    items(HomeFilter.entries) { filter ->
                        val selected = filter == selectedFilter
                        Box(
                            modifier = Modifier
                                .height(36.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        isSolid && selected -> s.pillSelectedBg
                                        isSolid -> s.pillBg
                                        selected && dark -> Color(0x36FFFFFF)
                                        selected -> SonidoColors.InkDark
                                        dark -> Color(0x16FFFFFF)
                                        else -> Color.White
                                    }
                                )
                                .then(
                                    if (!isSolid) {
                                        Modifier.border(
                                            width = 0.85.dp,
                                            color = when {
                                                selected && dark -> Color(0x64FFFFFF)
                                                dark -> Color(0x22FFFFFF)
                                                else -> Color(0x1A000000)
                                            },
                                            shape = CircleShape
                                        )
                                    } else Modifier
                                )
                                .clickable { selectedFilter = filter }
                                .padding(horizontal = 14.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = filter.label,
                                color = when {
                                    isSolid && selected -> s.pillSelectedInk
                                    selected && !dark -> Color.White
                                    else -> s.ink
                                },
                                fontSize = 12.5.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                }
                statusMessage?.let { msg ->
                    Text(
                        text = msg,
                        fontSize = 12.sp,
                        color = s.accent,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)
                    )
                }
            }

            // HERO SECTION 1: Music-First 2x2 Quick Picks Art Grid (Video 00:32)
            if (allPicks.isNotEmpty()) {
                item {
                    Spacer(modifier = Modifier.height(18.dp))
                    SonidoSectionHeader(
                        title = "Quick picks",
                        subtitle = "$greeting · Curated for you",
                        actionLabel = "Play all",
                        actionIcon = Icons.Rounded.PlayArrow,
                        onActionClick = { onPlayFromList(allPicks, 0) },
                        modifier = Modifier.padding(horizontal = 20.dp)
                    )
                    Spacer(modifier = Modifier.height(12.dp))

                    val gridPicks = allPicks.take(4)
                    Column(
                        modifier = Modifier.padding(horizontal = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        gridPicks.chunked(2).forEachIndexed { rowIdx, rowTracks ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                rowTracks.forEachIndexed { colIdx, track ->
                                    val globalIdx = rowIdx * 2 + colIdx
                                    val tileShape = SquircleShape(22.dp)
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .aspectRatio(1.0f)
                                            .then(
                                                if (!isSolid) {
                                                    Modifier.shadow(16.dp, tileShape, ambientColor = Color(0x55000000))
                                                } else Modifier
                                            )
                                            .clip(tileShape)
                                            .then(
                                                if (!isSolid) {
                                                    Modifier.sonidoBubbleHighlight(isDark = dark, cornerRadius = 22.dp)
                                                } else Modifier
                                            )
                                            .clickable { onPlayFromList(allPicks, globalIdx) }
                                    ) {
                                        CoverArt(
                                            coverUrl = track.coverUrl,
                                            coverDataUrl = track.coverDataUrl,
                                            size = 240.dp,
                                            cornerRadius = 0.dp,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                        // Rich feathered gradient at bottom so text inside art is crystal-crisp
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .fillMaxHeight(0.58f)
                                                .align(Alignment.BottomCenter)
                                                .background(
                                                    Brush.verticalGradient(
                                                        listOf(Color.Transparent, Color(0xE205070B))
                                                    )
                                                )
                                        )
                                        // Top-right subtle source dot
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(9.dp)
                                                .size(28.dp)
                                                .clip(CircleShape)
                                                .background(Color(0x90070A10))
                                                .border(0.75.dp, Color(0x50FFFFFF), CircleShape),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.PlayArrow,
                                                contentDescription = null,
                                                tint = Color.White,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                        Column(
                                            modifier = Modifier
                                                .align(Alignment.BottomStart)
                                                .padding(12.dp)
                                        ) {
                                            Text(
                                                text = track.title,
                                                color = Color.White,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = track.artist,
                                                color = Color.White.copy(alpha = 0.78f),
                                                fontSize = 11.5.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                                if (rowTracks.size == 1) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }

            // HERO SECTION 2: Featured Discovery Carousel ("Discover New..." style, Video 00:34)
            if (showcasePicks.size > 4 || allPicks.isEmpty()) {
                val discoveryList = if (showcasePicks.size > 4) showcasePicks.drop(4) else showcasePicks
                if (discoveryList.isNotEmpty()) {
                    item {
                        Spacer(modifier = Modifier.height(24.dp))
                        SonidoSectionHeader(
                            title = "Discover new",
                            subtitle = "Handpicked sounds across YTM & Spotify",
                            actionLabel = "See all",
                            onActionClick = { onPlayFromList(discoveryList, 0) },
                            modifier = Modifier.padding(horizontal = 20.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(discoveryList.size) { idx ->
                                val track = discoveryList[idx]
                                val cardShape = SquircleShape(24.dp)
                                Box(
                                    modifier = Modifier
                                        .size(258.dp, 152.dp)
                                        .clip(cardShape)
                                        .then(
                                            if (!isSolid) {
                                                Modifier.sonidoBubbleHighlight(isDark = dark, cornerRadius = 24.dp)
                                            } else Modifier
                                        )
                                        .clickable { onPlayFromList(discoveryList, idx) }
                                ) {
                                    CoverArt(
                                        coverUrl = track.coverUrl,
                                        coverDataUrl = track.coverDataUrl,
                                        size = 280.dp,
                                        cornerRadius = 0.dp,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(
                                                Brush.horizontalGradient(
                                                    listOf(
                                                        Color(0xE007090E),
                                                        Color(0x9007090E),
                                                        Color(0x2807090E)
                                                    )
                                                )
                                            )
                                    )
                                    Column(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(14.dp),
                                        verticalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = if (track.source == "spotify") "SPOTIFY · PICK" else "DISCOVER",
                                            color = Color.White,
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.Black,
                                            letterSpacing = 0.8.sp,
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .background(Color(0x8A0A0D14))
                                                .border(0.75.dp, Color(0x45FFFFFF), CircleShape)
                                                .padding(horizontal = 9.dp, vertical = 3.dp)
                                        )
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.Bottom,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = track.title,
                                                    color = Color.White,
                                                    fontSize = 17.sp,
                                                    fontWeight = FontWeight.Black,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = track.artist,
                                                    color = Color.White.copy(alpha = 0.78f),
                                                    fontSize = 12.5.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .size(38.dp)
                                                    .clip(CircleShape)
                                                    .background(if (isSolid) SonidoColors.SolidOliveLime else topGlowAccent),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.PlayArrow,
                                                    contentDescription = "Play",
                                                    tint = if (isSolid) Color(0xFF13170A) else Color.White,
                                                    modifier = Modifier.size(21.dp)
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

            // HERO SECTION 3: Circular "Artists for you" Row (Video 00:38)
            if (artistPicks.isNotEmpty()) {
                item {
                    Spacer(modifier = Modifier.height(24.dp))
                    SonidoSectionHeader(
                        title = "Artists for you",
                        subtitle = "Worth another listen",
                        modifier = Modifier.padding(horizontal = 20.dp)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        items(artistPicks.size) { idx ->
                            val item = artistPicks[idx]
                            Column(
                                modifier = Modifier
                                    .width(96.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable {
                                        val playIdx = allPicks.indexOfFirst { it.id == item.id }.coerceAtLeast(0)
                                        onPlayFromList(allPicks.ifEmpty { artistPicks }, playIdx)
                                    },
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                CoverArt(
                                    coverUrl = item.coverUrl,
                                    coverDataUrl = item.coverDataUrl,
                                    size = 92.dp,
                                    cornerRadius = 46.dp,
                                    modifier = Modifier.then(
                                        if (!isSolid) {
                                            Modifier.border(1.dp, Color.White.copy(alpha = 0.28f), CircleShape)
                                        } else Modifier
                                    )
                                )
                                Text(
                                    text = item.artist,
                                    color = s.ink,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }
            }

            // Fallback Radio Card only when user has zero picks yet
            if (allPicks.isEmpty()) {
                item {
                    Spacer(modifier = Modifier.height(16.dp))
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 20.dp)
                            .fillMaxWidth()
                            .height(176.dp)
                            .clip(SquircleShape(26.dp))
                            .background(
                                Brush.linearGradient(
                                    if (dark) listOf(Color(0xFF141B29), Color(0xFF0D1119))
                                    else listOf(Color(0xFFE6ECF2), Color(0xFFD6E0EA))
                                )
                            )
                            .border(1.dp, s.border, SquircleShape(26.dp))
                            .clickable(onClick = onOpenSearch)
                            .padding(18.dp)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "INFINITE WAVE · START",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Black,
                                    color = s.accent,
                                    letterSpacing = 0.8.sp
                                )
                                IconButton(
                                    onClick = onRefreshTaste,
                                    modifier = Modifier.size(30.dp)
                                ) {
                                    Icon(Icons.Rounded.Refresh, "Refresh", tint = s.ink, modifier = Modifier.size(16.dp))
                                }
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text("Your Sonic Radio", fontSize = 23.sp, fontWeight = FontWeight.Black, color = s.ink)
                                Text("Search music or sign in via Settings to populate your feed", fontSize = 12.5.sp, color = s.inkMuted)
                            }
                            Row(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (dark) Color.White else SonidoColors.HomeTeal)
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Rounded.Search, null, tint = if (dark) SonidoColors.InkDark else Color.White, modifier = Modifier.size(16.dp))
                                Text("Discover Music", color = if (dark) SonidoColors.InkDark else Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            // Active Session / Preview Queue Banner
            if (currentTrack != null || queueSize > 0) {
                item {
                    Spacer(modifier = Modifier.height(22.dp))
                    SonidoSectionHeader(
                        title = "Active session",
                        subtitle = if (queueSize > 1) "$queueSize tracks queued" else "Currently loaded in player",
                        onActionClick = onOpenQueueTab,
                        modifier = Modifier.padding(horizontal = 20.dp)
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    SonidoSurfaceCard(
                        modifier = Modifier
                            .padding(horizontal = 20.dp)
                            .fillMaxWidth(),
                        cornerRadius = 22.dp,
                        tint = topGlowAccent,
                        onClick = onOpenQueueTab
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CoverArt(
                                coverUrl = currentTrack?.coverUrl,
                                coverDataUrl = currentTrack?.coverDataUrl,
                                size = 54.dp,
                                cornerRadius = 14.dp
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = currentTrack?.title ?: "Up Next Queue",
                                    color = s.ink,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = currentTrack?.artist?.let { "$it · $queueSize in queue" } ?: "$queueSize tracks ready",
                                    color = s.inkMuted,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (dark) Color(0x26FFFFFF) else s.surfaceAlt)
                                    .padding(horizontal = 11.dp, vertical = 6.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.QueueMusic, null, tint = s.ink, modifier = Modifier.size(15.dp))
                                    Text("Queue", color = s.ink, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }

            // Playlists ("Jump back in")
            if (library.playlists.isNotEmpty()) {
                item {
                    Spacer(modifier = Modifier.height(24.dp))
                    SonidoSectionHeader(
                        title = "Jump back in",
                        subtitle = "${library.playlists.size} synced playlists",
                        onActionClick = onOpenLiked,
                        modifier = Modifier.padding(horizontal = 20.dp)
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(library.playlists, key = { "${it.provider}_${it.id}" }) { playlist ->
                            Column(
                                modifier = Modifier
                                    .width(146.dp)
                                    .clip(RoundedCornerShape(20.dp))
                                    .clickable { onOpenPlaylist(playlist) }
                            ) {
                                Box(modifier = Modifier.size(146.dp)) {
                                    CoverArt(
                                        coverUrl = playlist.coverUrl,
                                        coverDataUrl = null,
                                        size = 146.dp,
                                        cornerRadius = 20.dp,
                                        modifier = Modifier.border(
                                            width = if (!isSolid) 0.85.dp else 0.dp,
                                            color = Color.White.copy(alpha = if (dark) 0.24f else 0.7f),
                                            shape = RoundedCornerShape(20.dp)
                                        )
                                    )
                                    // Top-left provider pill
                                    Text(
                                        text = if (playlist.provider == "spotify") "SPOTIFY" else "YTM",
                                        color = Color.White,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Black,
                                        letterSpacing = 0.6.sp,
                                        modifier = Modifier
                                            .align(Alignment.TopStart)
                                            .padding(8.dp)
                                            .clip(CircleShape)
                                            .background(Color(0x9A080A0E))
                                            .padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                    // Bottom-right play orb
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .padding(8.dp)
                                            .size(30.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xAA0A0D14))
                                            .border(0.75.dp, Color(0x55FFFFFF), CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.PlayArrow,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(17.dp)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = playlist.title,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = s.ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (playlist.trackCount > 0u) "${playlist.trackCount} tracks"
                                    else if (playlist.provider == "spotify") "Spotify" else "YouTube Music",
                                    fontSize = 11.5.sp,
                                    color = s.inkMuted,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            // Curated Showcase Art Cards
            if (showcasePicks.size >= 2) {
                item {
                    Spacer(modifier = Modifier.height(24.dp))
                    SonidoSectionHeader(
                        title = "Fresh picks",
                        subtitle = "Handpicked tracks matched to your taste",
                        actionLabel = "Play",
                        actionIcon = Icons.Rounded.PlayArrow,
                        onActionClick = { onPlayFromList(showcasePicks, 0) },
                        modifier = Modifier.padding(horizontal = 20.dp)
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(showcasePicks.size) { idx ->
                            val track = showcasePicks[idx]
                            Box(
                                modifier = Modifier
                                    .size(164.dp, 184.dp)
                                    .clip(RoundedCornerShape(22.dp))
                                    .border(
                                        width = if (!isSolid) 0.9.dp else 1.dp,
                                        color = if (!isSolid) Color.White.copy(alpha = if (dark) 0.25f else 0.7f) else s.border,
                                        shape = RoundedCornerShape(22.dp)
                                    )
                                    .clickable { onPlayFromList(showcasePicks, idx) }
                            ) {
                                CoverArt(
                                    coverUrl = track.coverUrl,
                                    coverDataUrl = track.coverDataUrl,
                                    size = 184.dp,
                                    cornerRadius = 0.dp,
                                    modifier = Modifier.fillMaxSize()
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .fillMaxHeight(0.56f)
                                        .align(Alignment.BottomCenter)
                                        .background(
                                            Brush.verticalGradient(
                                                listOf(Color.Transparent, Color(0xD805070B))
                                            )
                                        )
                                )
                                Text(
                                    text = if (track.source == "spotify") "SPOTIFY" else "DISCOVER",
                                    color = Color.White,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Black,
                                    letterSpacing = 0.6.sp,
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .padding(10.dp)
                                        .clip(CircleShape)
                                        .background(Color(0x9E070A0E))
                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                                Column(
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .padding(12.dp)
                                ) {
                                    Text(
                                        text = track.title,
                                        color = Color.White,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = track.artist,
                                        color = Color.White.copy(alpha = 0.76f),
                                        fontSize = 11.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Dynamic Artist Spotlight Bento Card
            spotlightTrack?.let { artistPick ->
                item {
                    Spacer(modifier = Modifier.height(24.dp))
                    SonidoSurfaceCard(
                        modifier = Modifier
                            .padding(horizontal = 20.dp)
                            .fillMaxWidth(),
                        cornerRadius = 24.dp,
                        tint = topGlowAccent,
                        onClick = { onPlayFromList(allPicks, allPicks.indexOfFirst { it.id == artistPick.id }.coerceAtLeast(0)) }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            CoverArt(
                                coverUrl = artistPick.coverUrl,
                                coverDataUrl = artistPick.coverDataUrl,
                                size = 70.dp,
                                cornerRadius = 35.dp
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "✦ ARTIST SPOTLIGHT",
                                    color = s.accent,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Black,
                                    letterSpacing = 0.8.sp
                                )
                                Text(
                                    text = artistPick.artist,
                                    color = s.ink,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Black,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "♪ ${artistPick.title}",
                                    color = s.inkMuted,
                                    fontSize = 12.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            SonidoCircleButton(
                                icon = Icons.Rounded.PlayArrow,
                                contentDescription = "Play artist spotlight",
                                highlighted = true,
                                size = 40.dp,
                                iconSize = 22.dp,
                                onClick = {
                                    onPlayFromList(allPicks, allPicks.indexOfFirst { it.id == artistPick.id }.coerceAtLeast(0))
                                }
                            )
                        }
                    }
                }
            }

            // Quick Picks Header + Enclosed Bento Track Deck
            item {
                Spacer(modifier = Modifier.height(24.dp))
                SonidoSectionHeader(
                    title = "Quick picks",
                    subtitle = if (allPicks.isNotEmpty()) "Trending from your connected feeds" else "Sign in or search to populate picks",
                    actionLabel = if (allPicks.isNotEmpty()) "Play all" else null,
                    actionIcon = if (allPicks.isNotEmpty()) Icons.Rounded.PlayArrow else Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    onActionClick = {
                        if (allPicks.isNotEmpty()) onPlayFromList(allPicks, 0) else onOpenSearch()
                    },
                    modifier = Modifier.padding(horizontal = 20.dp)
                )
                Spacer(modifier = Modifier.height(10.dp))
            }

            if (allPicks.isEmpty()) {
                item {
                    SonidoSurfaceCard(
                        modifier = Modifier
                            .padding(horizontal = 20.dp)
                            .fillMaxWidth(),
                        cornerRadius = 22.dp,
                        onClick = onOpenSearch
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text(
                                "Search songs or connect YTM / Spotify",
                                fontWeight = FontWeight.Bold,
                                color = s.ink,
                                fontSize = 15.sp
                            )
                            Text(
                                "Tap here to search across YouTube Music & Spotify, or open Settings to link your accounts.",
                                fontSize = 12.5.sp,
                                color = s.inkMuted
                            )
                        }
                    }
                }
            } else {
                item {
                    val deckTracks = allPicks.take(15)
                    SonidoSurfaceCard(
                        modifier = Modifier
                            .padding(horizontal = 16.dp)
                            .fillMaxWidth(),
                        cornerRadius = 24.dp
                    ) {
                        Column(modifier = Modifier.padding(vertical = 6.dp, horizontal = 4.dp)) {
                            deckTracks.forEachIndexed { idx, track ->
                                TrackRow(
                                    track = track,
                                    isActive = track.id == activeTrackId,
                                    darkTheme = dark,
                                    onClick = { onPlayFromList(allPicks, idx) },
                                    onMoreClick = { onTrackMore(track) }
                                )
                                if (idx < deckTracks.lastIndex) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(start = 68.dp, end = 16.dp),
                                        color = if (dark) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.06f)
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

@Composable
private fun QuickVaultChip(
    label: String,
    icon: ImageVector,
    tint: Color,
    onClick: () -> Unit
) {
    val s = LocalSonidoSurfaces.current
    val isSolid = LocalSonidoUiStyle.current == UiStyle.SOLID_EXPRESSIVE
    val dark = s.isDark
    Row(
        modifier = Modifier
            .height(36.dp)
            .clip(CircleShape)
            .background(
                when {
                    isSolid -> s.pillBg
                    dark -> Color(0x1EFFFFFF)
                    else -> Color.White
                }
            )
            .then(
                if (!isSolid) {
                    Modifier.border(
                        width = 0.85.dp,
                        color = if (dark) Color(0x36FFFFFF) else s.border,
                        shape = CircleShape
                    )
                } else Modifier
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(15.dp))
        Text(
            text = label,
            color = s.ink,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}
