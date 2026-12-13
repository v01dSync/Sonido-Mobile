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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.sonido.mobile.data.UiStyle
import com.sonido.mobile.ui.components.CoverArt
import com.sonido.mobile.ui.components.TrackRow
import com.sonido.mobile.ui.theme.LocalSonidoSurfaces
import com.sonido.mobile.ui.theme.LocalSonidoUiStyle
import com.sonido.mobile.ui.theme.SonidoColors
import uniffi.sonido_core.PlaylistSummary
import uniffi.sonido_core.SyncedLibraryPayload
import uniffi.sonido_core.TrackInfo
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private enum class HomeFilter(val label: String) {
    ALL("All"),
    YTM("YouTube Music"),
    SPOTIFY("Spotify"),
    TASTE("Your Taste")
}

@Composable
fun HomeScreen(
    library: SyncedLibraryPayload,
    activeTrackId: String?,
    downloadedCount: Int,
    likedCount: Int,
    localCount: Int,
    statusMessage: String?,
    onOpenSearch: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenLiked: () -> Unit,
    onOpenLocal: () -> Unit,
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
        !isSolid && dark -> Color(0xFF000000)
        isSolid && dark -> Color(0xFF14110D)
        else -> s.canvas
    }

    val greeting = remember {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        when {
            hour < 12 -> "Good morning"
            hour < 17 -> "Good afternoon"
            else -> "Good evening"
        }
    }
    val dateLabel = remember {
        SimpleDateFormat("EEEE, MMMM d", Locale.getDefault()).format(Date()).uppercase(Locale.getDefault())
    }

    val allPicks = remember(library, selectedFilter) {
        when (selectedFilter) {
            HomeFilter.ALL -> library.tastePicks.ifEmpty { library.homePicks }
            HomeFilter.YTM -> (library.tastePicks + library.homePicks).filter {
                it.source == "ytm" || it.source == "youtube"
            }.distinctBy { it.id }
            HomeFilter.SPOTIFY -> (library.tastePicks + library.homePicks).filter {
                it.source == "spotify"
            }.distinctBy { it.id }
            HomeFilter.TASTE -> library.tastePicks.ifEmpty { library.homePicks }
        }
    }

    val heroCover = allPicks.firstOrNull()?.coverUrl
        ?: library.playlists.firstOrNull()?.coverUrl

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(homeBg),
        contentPadding = PaddingValues(bottom = 175.dp)
    ) {
        // Header: Video-style bold glass vs Image 5 matte top bar
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Home",
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Black,
                    color = s.ink,
                    modifier = Modifier.weight(1f)
                )
                if (!isSolid) {
                    HeaderIconCircle(
                        icon = Icons.Rounded.Download,
                        contentDescription = "Downloads",
                        dark = dark,
                        isSolid = false,
                        tint = s.ink,
                        onClick = onOpenDownloads
                    )
                }
                HeaderIconCircle(
                    icon = Icons.Rounded.Search,
                    contentDescription = "Search",
                    dark = dark,
                    isSolid = isSolid,
                    tint = s.ink,
                    onClick = onOpenSearch
                )
                val avatar = library.accounts.youtubeMusic.avatarUrl
                    ?: library.accounts.spotify.avatarUrl
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(if (isSolid && dark) Color(0xFF2B241C) else s.surfaceAlt)
                        .border(
                            width = if (!isSolid && dark) 0.8.dp else 0.dp,
                            color = Color(0x38FFFFFF),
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

        // Filter Pills: Unified warm tonal strip in Solid Expressive (Image 5) OR Floating Glass Capsules in Liquid Glass
        item {
            if (isSolid) {
                LazyRow(
                    modifier = Modifier
                        .padding(horizontal = 18.dp)
                        .clip(CircleShape)
                        .background(if (dark) Color(0xFF211C16) else Color(0xFFE7E2D6))
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(HomeFilter.entries) { filter ->
                        val selected = filter == selectedFilter
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(
                                    when {
                                        selected && dark -> Color(0xFF42362A)
                                        selected -> Color.White
                                        else -> Color.Transparent
                                    }
                                )
                                .clickable { selectedFilter = filter }
                                .padding(horizontal = 15.dp, vertical = 7.dp)
                        ) {
                            Text(
                                text = filter.label,
                                color = if (selected) s.ink else s.inkMuted,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            } else {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(HomeFilter.entries) { filter ->
                        val selected = filter == selectedFilter
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(
                                    when {
                                        selected && dark -> Color(0x32FFFFFF)
                                        selected -> SonidoColors.InkDark
                                        dark -> Color(0x16FFFFFF)
                                        else -> Color.White
                                    }
                                )
                                .border(
                                    width = 0.9.dp,
                                    color = when {
                                        selected && dark -> Color(0x66FFFFFF)
                                        dark -> Color(0x28FFFFFF)
                                        else -> Color(0x18000000)
                                    },
                                    shape = CircleShape
                                )
                                .clickable { selectedFilter = filter }
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = filter.label,
                                color = if (selected && !dark) Color.White else s.ink,
                                fontSize = 13.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }

        // Greeting + Date
        item {
            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp)) {
                Text(
                    text = greeting,
                    fontSize = 25.sp,
                    fontWeight = FontWeight.Black,
                    color = s.ink
                )
                Text(
                    text = dateLabel,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.8.sp,
                    color = s.inkMuted
                )
                statusMessage?.let { msg ->
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = msg,
                        fontSize = 12.sp,
                        color = s.accent,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        // Hero Radio / Taste Mix Card (Video Glass vs Screenshot 5 Infinite Radio)
        item {
            val heroGradient = when {
                isSolid && dark -> listOf(Color(0xFF33291F), Color(0xFF231D16), Color(0xFF1A1612))
                isSolid -> listOf(Color(0xFFEAE3D5), Color(0xFFE0D7C5), Color(0xFFD5CCB8))
                dark -> listOf(Color(0xFF161D28), Color(0xFF1E2836), Color(0xFF10151D))
                else -> listOf(Color(0xFFD5E1E8), Color(0xFFE7EAEE), Color(0xFFC9D8E2))
            }
            val heroOverlay = when {
                isSolid && dark -> listOf(Color(0x9E211A13), Color(0x741E1812), Color(0x4C18140F))
                isSolid -> listOf(Color(0xB8FAF7F0), Color(0x70EDE8DC), Color(0x30E4DDD0))
                dark -> listOf(Color(0xBA090D12), Color(0x70101620), Color(0x38152030))
                else -> listOf(Color(0xC9FFFFFF), Color(0x66F2F5F8), Color(0x33D9E3EA))
            }
            val playCtaBg = when {
                isSolid && dark -> SonidoColors.SolidWarmPeach
                isSolid -> Color(0xFF2E3323)
                dark -> Color(0xFFE53935)
                else -> SonidoColors.HomeTeal
            }
            val playCtaInk = when {
                isSolid && dark -> Color(0xFF1E1710)
                else -> Color.White
            }
            val madeForYouTint = when {
                isSolid && dark -> SonidoColors.SolidWarmPeach
                isSolid -> Color(0xFF475628)
                dark -> Color.White
                else -> SonidoColors.HomeTeal
            }
            Box(
                modifier = Modifier
                    .padding(horizontal = 20.dp)
                    .fillMaxWidth()
                    .height(176.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(Brush.linearGradient(heroGradient))
                    .border(
                        width = if (!isSolid) 1.dp else 0.dp,
                        color = if (dark) Color(0x36FFFFFF) else Color(0x22000000),
                        shape = RoundedCornerShape(24.dp)
                    )
                    .clickable {
                        if (allPicks.isNotEmpty()) {
                            onPlayFromList(allPicks, 0)
                        } else {
                            onOpenSearch()
                        }
                    }
            ) {
                if (!heroCover.isNullOrBlank()) {
                    AsyncImage(
                        model = heroCover,
                        contentDescription = null,
                        modifier = Modifier
                            .fillMaxSize()
                            .blur(18.dp)
                            .alpha(if (dark) 0.48f else 0.45f),
                        contentScale = ContentScale.Crop
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Brush.horizontalGradient(heroOverlay))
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
                            Row(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (dark) Color(0x33FFFFFF) else Color(0x99FFFFFF))
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    tint = madeForYouTint,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = "MADE FOR YOU",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = madeForYouTint
                                )
                            }
                            IconButton(
                                onClick = onRefreshTaste,
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(if (dark) Color(0x28FFFFFF) else Color(0x88FFFFFF))
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "Refresh taste",
                                    tint = s.ink,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }

                        Column {
                            Text(
                                text = "Infinite Radio",
                                fontSize = 23.sp,
                                fontWeight = FontWeight.Black,
                                color = s.ink
                            )
                            Text(
                                text = if (allPicks.isNotEmpty()) {
                                    "An endless station shaped by your listening"
                                } else {
                                    "Connect an account or search to start your mix"
                                },
                                fontSize = 12.5.sp,
                                color = if (dark) Color(0xFFD6CEC2) else Color(0xFF475569),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(playCtaBg)
                                .padding(horizontal = 18.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                tint = playCtaInk,
                                modifier = Modifier.size(17.dp)
                            )
                            Text(
                                text = "Play",
                                color = playCtaInk,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        // Quick access squircles
        item {
            Spacer(modifier = Modifier.height(22.dp))
            Text(
                text = "Quick access",
                fontSize = 19.sp,
                fontWeight = FontWeight.Black,
                color = s.ink,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
            )
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    QuickAccessCard(
                        title = "Liked Songs",
                        subtitle = "$likedCount tracks",
                        frameColor = if (isSolid && dark) Color(0xFF3E2D20) else Color.Transparent,
                        tileCenter = if (isSolid && dark) Color(0xFFE0BEA0) else Color(0xFF28556E),
                        tileEdge = if (isSolid && dark) Color(0xFF7D6048) else Color(0xFF152A38),
                        darkTheme = dark,
                        isSolid = isSolid,
                        icon = Icons.Rounded.Favorite,
                        onClick = onOpenLiked
                    )
                }
                item {
                    QuickAccessCard(
                        title = "Discover",
                        subtitle = "YTM & Spotify",
                        frameColor = if (isSolid && dark) Color(0xFF2B341E) else Color.Transparent,
                        tileCenter = if (isSolid && dark) Color(0xFFB4C886) else Color(0xFF6B4EA8),
                        tileEdge = if (isSolid && dark) Color(0xFF4B5C31) else Color(0xFF2C1E4B),
                        darkTheme = dark,
                        isSolid = isSolid,
                        icon = Icons.Rounded.Explore,
                        onClick = onOpenSearch
                    )
                }
                item {
                    QuickAccessCard(
                        title = "Downloads",
                        subtitle = "$downloadedCount offline",
                        frameColor = if (isSolid && dark) Color(0xFF1F332A) else Color.Transparent,
                        tileCenter = if (isSolid && dark) Color(0xFF8CC4A7) else Color(0xFF1D7A5E),
                        tileEdge = if (isSolid && dark) Color(0xFF325244) else Color(0xFF0E392C),
                        darkTheme = dark,
                        isSolid = isSolid,
                        icon = Icons.Rounded.Download,
                        onClick = onOpenDownloads
                    )
                }
                item {
                    QuickAccessCard(
                        title = "Local Audio",
                        subtitle = "$localCount files",
                        frameColor = if (isSolid && dark) Color(0xFF3A2D1B) else Color.Transparent,
                        tileCenter = if (isSolid && dark) Color(0xFFD5B178) else Color(0xFFA67834),
                        tileEdge = if (isSolid && dark) Color(0xFF69502C) else Color(0xFF483111),
                        darkTheme = dark,
                        isSolid = isSolid,
                        icon = Icons.Rounded.Folder,
                        onClick = onOpenLocal
                    )
                }
            }
        }

        // Jump back in playlists
        if (library.playlists.isNotEmpty()) {
            item {
                Spacer(modifier = Modifier.height(22.dp))
                Text(
                    text = "Jump back in",
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Black,
                    color = s.ink,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(library.playlists, key = { "${it.provider}_${it.id}" }) { playlist ->
                        Column(
                            modifier = Modifier
                                .width(142.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .clickable { onOpenPlaylist(playlist) }
                        ) {
                            CoverArt(
                                coverUrl = playlist.coverUrl,
                                coverDataUrl = null,
                                size = 142.dp,
                                cornerRadius = 18.dp
                            )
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
                                text = if (playlist.provider == "spotify") "Spotify" else "YouTube Music",
                                fontSize = 11.5.sp,
                                color = s.inkMuted,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        // Quick picks / Your Sound header with "▶ Play all" capsule (Video 00:32!)
        item {
            Spacer(modifier = Modifier.height(22.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Quick picks",
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Black,
                        color = s.ink
                    )
                    Text(
                        text = if (allPicks.isNotEmpty()) "Tap any track to play" else "Sign in or search to populate picks",
                        fontSize = 12.sp,
                        color = s.inkMuted
                    )
                }
                if (allPicks.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (isSolid && dark) Color(0xFF28221A) else if (dark) Color(0x20FFFFFF) else s.surfaceAlt)
                            .border(
                                width = if (!isSolid && dark) 0.8.dp else 0.dp,
                                color = Color(0x36FFFFFF),
                                shape = CircleShape
                            )
                            .clickable { onPlayFromList(allPicks, 0) }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(Icons.Rounded.PlayArrow, null, tint = s.ink, modifier = Modifier.size(15.dp))
                        Text("Play all", color = s.ink, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }

        if (allPicks.isEmpty()) {
            item {
                Box(
                    modifier = Modifier
                        .padding(horizontal = 20.dp, vertical = 10.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(s.surface)
                        .border(1.dp, s.border, RoundedCornerShape(20.dp))
                        .clickable { onOpenSearch() }
                        .padding(20.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            "Search songs or connect YTM / Spotify",
                            fontWeight = FontWeight.Bold,
                            color = s.ink
                        )
                        Text(
                            "Tap here to search across YouTube Music & Spotify, or open Settings to link accounts.",
                            fontSize = 12.5.sp,
                            color = s.inkMuted
                        )
                    }
                }
            }
        } else {
            itemsIndexed(allPicks, key = { idx, t -> "home_${t.id}_$idx" }) { idx, track ->
                TrackRow(
                    track = track,
                    isActive = track.id == activeTrackId,
                    darkTheme = dark,
                    onClick = { onPlayFromList(allPicks, idx) },
                    onMoreClick = { onTrackMore(track) },
                    modifier = Modifier.padding(horizontal = 10.dp)
                )
            }
        }
    }
}

@Composable
private fun HeaderIconCircle(
    icon: ImageVector,
    contentDescription: String,
    dark: Boolean,
    isSolid: Boolean,
    tint: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(
                when {
                    isSolid && dark -> Color(0xFF28221B)
                    isSolid -> Color(0xFFE7E2D6)
                    dark -> Color(0x1EFFFFFF)
                    else -> Color.White
                }
            )
            .border(
                width = if (!isSolid && dark) 0.8.dp else 0.dp,
                color = Color(0x34FFFFFF),
                shape = CircleShape
            )
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription, tint = tint, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun QuickAccessCard(
    title: String,
    subtitle: String,
    frameColor: Color,
    tileCenter: Color,
    tileEdge: Color,
    darkTheme: Boolean,
    isSolid: Boolean,
    icon: ImageVector,
    onClick: () -> Unit
) {
    if (isSolid) {
        // Authentic Screenshot 5 Solid Quick Access Card: dark matte frame enclosing soft radial-lit tile
        Column(
            modifier = Modifier
                .width(136.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(if (darkTheme) frameColor else Color(0xFFEAE5DA))
                .clickable(onClick = onClick)
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(94.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        Brush.radialGradient(
                            colors = listOf(tileCenter, tileEdge)
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = Color(0xFFF6E7D7),
                    modifier = Modifier.size(30.dp)
                )
            }
            Column {
                Text(
                    text = title,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (darkTheme) Color.White else SonidoColors.InkDark,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    fontSize = 11.sp,
                    color = if (darkTheme) Color(0xFFC9C0B5) else Color(0xFF5C584F),
                    maxLines = 1
                )
            }
        }
    } else {
        // Liquid Glass Quick Access Tile
        Box(
            modifier = Modifier
                .width(128.dp)
                .height(146.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(Brush.radialGradient(listOf(tileCenter, tileEdge)))
                .border(1.dp, Color(0x36FFFFFF), RoundedCornerShape(22.dp))
                .clickable(onClick = onClick)
                .padding(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .align(Alignment.Center)
                    .clip(CircleShape)
                    .background(Color(0x38FFFFFF))
                    .border(0.8.dp, Color(0x52FFFFFF), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, null, tint = Color.White, modifier = Modifier.size(22.dp))
            }
            Column(modifier = Modifier.align(Alignment.BottomStart)) {
                Text(
                    text = title,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    fontSize = 11.sp,
                    color = Color(0xFFD6E0EC),
                    maxLines = 1
                )
            }
        }
    }
}
