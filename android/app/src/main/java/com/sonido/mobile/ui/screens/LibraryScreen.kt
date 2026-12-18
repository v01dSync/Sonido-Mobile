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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.AddLink
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sonido.mobile.data.BatchDownloadState
import com.sonido.mobile.data.UiStyle
import com.sonido.mobile.ui.components.CoverArt
import com.sonido.mobile.ui.components.SonidoCircleButton
import com.sonido.mobile.ui.components.SonidoSectionHeader
import com.sonido.mobile.ui.components.SonidoSurfaceCard
import com.sonido.mobile.ui.theme.LocalSonidoSurfaces
import com.sonido.mobile.ui.theme.LocalSonidoUiStyle
import com.sonido.mobile.ui.theme.SonidoColors
import uniffi.sonido_core.PlaylistSummary

private enum class LibraryFilter(val label: String) {
    ALL("All"),
    YTM("YouTube Music"),
    SPOTIFY("Spotify")
}

@Composable
fun LibraryScreen(
    playlists: List<PlaylistSummary>,
    queueCount: Int,
    downloadsCount: Int,
    likedCount: Int,
    localCount: Int,
    offlinePlaylistKeys: Set<String> = emptySet(),
    batchDownload: BatchDownloadState? = null,
    importingLink: Boolean = false,
    onOpenVaultTab: (CollectionTab) -> Unit,
    onOpenPlaylist: (PlaylistSummary) -> Unit,
    onDownloadPlaylist: (PlaylistSummary) -> Unit = {},
    onCancelBatchDownload: () -> Unit = {},
    onImportPlaylistLink: (String, Boolean) -> Unit = { _, _ -> },
    onRemoveImportedPlaylist: (PlaylistSummary) -> Unit = {},
    onPlayLiked: () -> Unit,
    onScanLocal: () -> Unit
) {
    val s = LocalSonidoSurfaces.current
    val isSolid = LocalSonidoUiStyle.current == UiStyle.SOLID_EXPRESSIVE
    val dark = s.isDark

    var searchQuery by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(LibraryFilter.ALL) }
    var sortAlpha by remember { mutableStateOf(false) }
    var showImportDialog by remember { mutableStateOf(false) }
    var importUrlText by remember { mutableStateOf("") }
    var downloadAfterImport by remember { mutableStateOf(false) }

    val filteredPlaylists = remember(playlists, searchQuery, filter, sortAlpha) {
        val byProvider = when (filter) {
            LibraryFilter.ALL -> playlists
            LibraryFilter.YTM -> playlists.filter { it.provider == "ytm" || it.provider == "youtube" }
            LibraryFilter.SPOTIFY -> playlists.filter { it.provider == "spotify" }
        }
        val byQuery = if (searchQuery.isBlank()) {
            byProvider
        } else {
            val q = searchQuery.trim().lowercase()
            byProvider.filter {
                it.title.lowercase().contains(q) || (it.subtitle?.lowercase()?.contains(q) == true)
            }
        }
        if (sortAlpha) byQuery.sortedBy { it.title.lowercase() } else byQuery
    }

    val totalSaved = likedCount + downloadsCount + localCount

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(s.canvas),
        contentPadding = PaddingValues(bottom = 185.dp)
    ) {
        // Header
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Library",
                        fontSize = 30.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = (-0.5).sp,
                        color = s.ink
                    )
                    Text(
                        text = "${playlists.size} Playlists · $totalSaved Saved Tracks",
                        fontSize = 12.5.sp,
                        color = s.inkMuted
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(s.pillSelectedBg)
                            .clickable { showImportDialog = true }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        if (importingLink) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                color = s.pillSelectedInk,
                                modifier = Modifier.size(14.dp)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.AddLink,
                                contentDescription = "Import link",
                                tint = s.pillSelectedInk,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                        Text(
                            text = if (importingLink) "Importing..." else "Import",
                            color = s.pillSelectedInk,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (sortAlpha) s.pillSelectedBg else s.surfaceAlt)
                            .then(
                                if (!isSolid) {
                                    Modifier.border(
                                        width = 0.85.dp,
                                        color = if (dark) Color(0x36FFFFFF) else s.border,
                                        shape = CircleShape
                                    )
                                } else Modifier
                            )
                            .clickable { sortAlpha = !sortAlpha }
                            .padding(horizontal = 13.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SwapVert,
                            contentDescription = "Sort",
                            tint = if (sortAlpha) s.pillSelectedInk else s.ink,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = if (sortAlpha) "A–Z" else "Recent",
                            color = if (sortAlpha) s.pillSelectedInk else s.ink,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // Inline Filter Chips
        item {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(LibraryFilter.entries) { entry ->
                    val selected = entry == filter
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (selected) s.pillSelectedBg else s.pillBg)
                            .then(
                                if (!isSolid && !selected) {
                                    Modifier.border(
                                        width = 0.85.dp,
                                        color = if (dark) Color(0x36FFFFFF) else s.border,
                                        shape = CircleShape
                                    )
                                } else Modifier
                            )
                            .clickable { filter = entry }
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = entry.label,
                            color = if (selected) s.pillSelectedInk else s.ink,
                            fontSize = 13.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
        }

        // Search Box inside Library
        item {
            SonidoSurfaceCard(
                modifier = Modifier
                    .padding(horizontal = 20.dp)
                    .fillMaxWidth(),
                cornerRadius = 18.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Rounded.Search, null, tint = s.inkMuted, modifier = Modifier.size(19.dp))
                    BasicTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        singleLine = true,
                        textStyle = TextStyle(color = s.ink, fontSize = 14.sp, fontWeight = FontWeight.Medium),
                        cursorBrush = SolidColor(s.accent),
                        modifier = Modifier.weight(1f),
                        decorationBox = { innerTextField ->
                            if (searchQuery.isEmpty()) {
                                Text("Filter playlists & vaults...", color = s.inkMuted, fontSize = 14.sp)
                            }
                            innerTextField()
                        }
                    )
                    if (searchQuery.isNotEmpty()) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Clear",
                            tint = s.inkMuted,
                            modifier = Modifier
                                .size(18.dp)
                                .clickable { searchQuery = "" }
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }

        // Vault Tiles Row (Up Next, Offline Vault, Local Audio)
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                VaultCompactTile(
                    modifier = Modifier.weight(1f),
                    title = "Up Next",
                    countLabel = "$queueCount queued",
                    icon = Icons.AutoMirrored.Rounded.QueueMusic,
                    accentTint = if (isSolid && dark) SonidoColors.SolidWarmPeach else Color(0xFF60A5FA),
                    onClick = { onOpenVaultTab(CollectionTab.QUEUE) }
                )
                VaultCompactTile(
                    modifier = Modifier.weight(1f),
                    title = "Downloads",
                    countLabel = "$downloadsCount offline",
                    icon = Icons.Rounded.Download,
                    accentTint = if (isSolid && dark) SonidoColors.SolidOliveLime else Color(0xFF4ADE80),
                    onClick = { onOpenVaultTab(CollectionTab.DOWNLOADS) }
                )
                VaultCompactTile(
                    modifier = Modifier.weight(1f),
                    title = "Local",
                    countLabel = if (localCount > 0) "$localCount files" else "Tap to scan",
                    icon = Icons.Rounded.Folder,
                    accentTint = Color(0xFFFBBF24),
                    onClick = {
                        if (localCount == 0) onScanLocal()
                        onOpenVaultTab(CollectionTab.LOCAL)
                    }
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
        }

        // Pinned Liked Songs Card
        item {
            SonidoSurfaceCard(
                modifier = Modifier
                    .padding(horizontal = 20.dp)
                    .fillMaxWidth(),
                cornerRadius = 22.dp,
                tint = Color(0xFFFF375F),
                onClick = { onOpenVaultTab(CollectionTab.LIKED) }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(54.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                Brush.linearGradient(
                                    if (isSolid) listOf(Color(0xFF8C3B2B), Color(0xFF5C2318))
                                    else listOf(Color(0xFFFF2D78), Color(0xFF8A2BE2))
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Favorite, null, tint = Color.White, modifier = Modifier.size(26.dp))
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Liked Songs",
                            color = s.ink,
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = "$likedCount saved favorites · Pinned vault",
                            color = s.inkMuted,
                            fontSize = 12.sp
                        )
                    }
                    SonidoCircleButton(
                        icon = Icons.Rounded.PlayArrow,
                        contentDescription = "Play liked songs",
                        highlighted = likedCount > 0,
                        size = 38.dp,
                        iconSize = 21.dp,
                        onClick = onPlayLiked
                    )
                }
            }
            Spacer(modifier = Modifier.height(22.dp))
        }

        // Synced Playlists Section
        item {
            SonidoSectionHeader(
                title = "Playlists",
                subtitle = "${filteredPlaylists.size} collections",
                modifier = Modifier.padding(horizontal = 20.dp)
            )
            Spacer(modifier = Modifier.height(10.dp))
        }

        if (batchDownload != null && batchDownload.isRunning) {
            item {
                val progress = if (batchDownload.total > 0) {
                    (batchDownload.completed.toFloat() / batchDownload.total.toFloat()).coerceIn(0f, 1f)
                } else 0f
                SonidoSurfaceCard(
                    modifier = Modifier
                        .padding(horizontal = 20.dp, vertical = 4.dp)
                        .fillMaxWidth(),
                    cornerRadius = 18.dp,
                    tint = s.accent
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Downloading ${batchDownload.title} (${batchDownload.completed}/${batchDownload.total})",
                                    color = s.ink,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                batchDownload.currentTrackTitle?.let { cur ->
                                    Text(
                                        text = "$cur · audio + synced lyrics",
                                        color = s.inkMuted,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Text(
                                text = "Cancel",
                                color = s.accent,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable { onCancelBatchDownload() }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(CircleShape),
                            color = s.accent,
                            trackColor = s.surfaceAlt
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
            }
        }

        if (filteredPlaylists.isEmpty()) {
            item {
                SonidoSurfaceCard(
                    modifier = Modifier
                        .padding(horizontal = 20.dp)
                        .fillMaxWidth(),
                    cornerRadius = 20.dp
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = if (searchQuery.isNotBlank()) "No matching playlists" else "No synced playlists yet",
                            color = s.ink,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Tap Import above to paste any YouTube, YT Music, or Spotify playlist link, or connect accounts in Settings.",
                            color = s.inkMuted,
                            fontSize = 12.5.sp
                        )
                    }
                }
            }
        } else {
            items(filteredPlaylists, key = { "${it.provider}_${it.id}" }) { playlist ->
                val isImported = playlist.id.startsWith("imported:")
                val isSavedOffline = "${playlist.provider}:${playlist.id}" in offlinePlaylistKeys
                val isDownloadingThis = batchDownload?.isRunning == true && batchDownload.batchId == playlist.id
                SonidoSurfaceCard(
                    modifier = Modifier
                        .padding(horizontal = 20.dp, vertical = 5.dp)
                        .fillMaxWidth(),
                    cornerRadius = 18.dp,
                    onClick = { onOpenPlaylist(playlist) }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CoverArt(
                            coverUrl = playlist.coverUrl,
                            coverDataUrl = null,
                            size = 54.dp,
                            cornerRadius = 13.dp
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = playlist.title,
                                color = s.ink,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = buildString {
                                    append(if (playlist.provider == "spotify") "Spotify" else "YouTube Music")
                                    if (isImported) append(" · Imported")
                                    if (playlist.trackCount > 0u) append(" · ${playlist.trackCount} tracks")
                                },
                                color = s.inkMuted,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (isImported) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(if (dark) Color(0x1EFFFFFF) else s.surfaceAlt)
                                    .clickable { onRemoveImportedPlaylist(playlist) },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Remove imported playlist",
                                    tint = s.inkMuted,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isDownloadingThis) s.accent.copy(alpha = 0.22f)
                                    else if (dark) Color(0x1EFFFFFF) else s.surfaceAlt
                                )
                                .clickable {
                                    if (isDownloadingThis) onCancelBatchDownload()
                                    else onDownloadPlaylist(playlist)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            if (isDownloadingThis) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    color = s.accent,
                                    modifier = Modifier.size(16.dp)
                                )
                            } else {
                                Icon(
                                    imageVector = if (isSavedOffline) Icons.Rounded.CheckCircle else Icons.Rounded.Download,
                                    contentDescription = "Download playlist",
                                    tint = if (isSavedOffline) s.accent else s.ink,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(if (dark) Color(0x1EFFFFFF) else s.surfaceAlt),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = "Open playlist",
                                tint = s.ink,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    if (showImportDialog) {
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            title = { Text("Import Playlist Link") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Paste a public or shared YouTube, YouTube Music, or Spotify playlist, album, or track URL:",
                        fontSize = 13.sp,
                        color = s.inkMuted
                    )
                    OutlinedTextField(
                        value = importUrlText,
                        onValueChange = { importUrlText = it },
                        placeholder = { Text("https://music.youtube.com/playlist?list=... or Spotify link") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { downloadAfterImport = !downloadAfterImport }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = downloadAfterImport,
                            onCheckedChange = { downloadAfterImport = it }
                        )
                        Text(
                            text = "Download tracks + word-synced lyrics after import",
                            fontSize = 12.5.sp,
                            color = s.ink
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val trimmed = importUrlText.trim()
                        if (trimmed.isNotBlank()) {
                            onImportPlaylistLink(trimmed, downloadAfterImport)
                            importUrlText = ""
                            showImportDialog = false
                        }
                    }
                ) {
                    Text("Import")
                }
            },
            dismissButton = {
                TextButton(onClick = { showImportDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun VaultCompactTile(
    modifier: Modifier = Modifier,
    title: String,
    countLabel: String,
    icon: ImageVector,
    accentTint: Color,
    onClick: () -> Unit
) {
    val s = LocalSonidoSurfaces.current
    val dark = s.isDark

    SonidoSurfaceCard(
        modifier = modifier,
        cornerRadius = 18.dp,
        tint = accentTint,
        onClick = onClick
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(accentTint.copy(alpha = if (dark) 0.22f else 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, null, tint = accentTint, modifier = Modifier.size(19.dp))
            }
            Column {
                Text(
                    text = title,
                    color = s.ink,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = countLabel,
                    color = s.inkMuted,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
