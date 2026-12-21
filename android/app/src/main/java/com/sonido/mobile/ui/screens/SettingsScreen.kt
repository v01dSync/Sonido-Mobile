package com.sonido.mobile.ui.screens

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.sonido.mobile.platform.AppUpdateState
import com.sonido.mobile.platform.UpdateStatus
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sonido.mobile.data.UiStyle
import com.sonido.mobile.ui.components.SonidoSurfaceCard
import com.sonido.mobile.ui.theme.LocalSonidoSurfaces
import com.sonido.mobile.ui.theme.LocalSonidoUiStyle
import com.sonido.mobile.ui.theme.SonidoColors
import com.sonido.mobile.ui.theme.SonidoSurfaceTokens
import uniffi.sonido_core.AccountsSummary
import uniffi.sonido_core.ResolverStatus

private val STORAGE_LIMITS = listOf(
    (500L * 1024L * 1024L) to "500 MB",
    (1024L * 1024L * 1024L) to "1 GB",
    (2L * 1024L * 1024L * 1024L) to "2 GB",
    (5L * 1024L * 1024L * 1024L) to "5 GB"
)

private val AUTO_CACHE_PLAY_OPTIONS = listOf(1, 2, 3, 5)

@Composable
fun SettingsScreen(
    accounts: AccountsSummary,
    resolverStatus: ResolverStatus,
    localTrackCount: Int,
    darkMode: Boolean,
    uiStyle: UiStyle,
    statusMessage: String?,
    onConnectYtm: () -> Unit,
    onDisconnectYtm: () -> Unit,
    onConnectSpotify: () -> Unit,
    onDisconnectSpotify: () -> Unit,
    onSyncAccounts: () -> Unit,
    onImportSpotifyLink: (String) -> Unit,
    onSetDownloadConfig: (Long?, Int?) -> Unit,
    onClearAudioCache: () -> Unit,
    onScanDeviceAudio: () -> Unit,
    onPickLocalAudioFile: () -> Unit,
    onToggleDarkMode: (Boolean) -> Unit,
    onSelectUiStyle: (UiStyle) -> Unit,
    updateState: AppUpdateState = AppUpdateState(),
    onCheckForUpdates: () -> Unit = {},
    onToggleAutoCheckUpdates: (Boolean) -> Unit = {},
    onToggleIncludePrereleases: (Boolean) -> Unit = {},
    onOpenReleasesPage: () -> Unit = {}
) {
    val s = LocalSonidoSurfaces.current
    var showSpotifyLinkDialog by remember { mutableStateOf(false) }
    var spotifyLinkText by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(s.canvas)
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 165.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Settings",
                        color = s.ink,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Appearance, accounts, cache & media",
                        color = s.inkMuted,
                        fontSize = 12.sp
                    )
                }
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(s.accent)
                        .clickable { onSyncAccounts() }
                        .padding(horizontal = 13.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Sync,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Sync All",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        if (!statusMessage.isNullOrBlank()) {
            item {
                Text(
                    text = statusMessage,
                    color = s.accent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(s.accent.copy(alpha = 0.14f))
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                )
            }
        }

        // Appearance -> UI Style Selector + Dark Mode Card
        item {
            SonidoSurfaceCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 22.dp,
                tint = s.accent
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(s.accent.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Palette,
                            contentDescription = null,
                            tint = s.accent,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "UI Style",
                            color = s.ink,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Switch between Liquid Glass (default) and Solid Expressive",
                            color = s.inkMuted,
                            fontSize = 12.sp
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    UiStyleOptionCard(
                        modifier = Modifier.weight(1f),
                        title = "Liquid Glass",
                        subtitle = "Frosted specular glass, wave scrubber & floating dock",
                        selected = uiStyle == UiStyle.LIQUID_GLASS,
                        surfaces = s,
                        onClick = { onSelectUiStyle(UiStyle.LIQUID_GLASS) }
                    )
                    UiStyleOptionCard(
                        modifier = Modifier.weight(1f),
                        title = "Solid Expressive",
                        subtitle = "Matte tonal Material cards & full-bleed cover player",
                        selected = uiStyle == UiStyle.SOLID_EXPRESSIVE,
                        surfaces = s,
                        onClick = { onSelectUiStyle(UiStyle.SOLID_EXPRESSIVE) }
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DarkMode,
                            contentDescription = null,
                            tint = s.accent
                        )
                        Column {
                            Text(
                                text = "Dark Mode",
                                color = s.ink,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (darkMode) "Dark appearance enabled (default)"
                                else "Light appearance enabled",
                                color = s.inkMuted,
                                fontSize = 11.5.sp
                            )
                        }
                    }
                    Switch(
                        checked = darkMode,
                        onCheckedChange = onToggleDarkMode,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = s.accent
                        )
                    )
                }
                }
            }
        }

        // YouTube Music Account Card
        item {
            AccountCard(
                title = "YouTube Music",
                connected = accounts.youtubeMusic.connected,
                displayName = accounts.youtubeMusic.displayName ?: accounts.youtubeMusic.handle,
                subtitle = if (accounts.youtubeMusic.connected) {
                    "${accounts.youtubeMusic.playlistCount} playlists · ${accounts.youtubeMusic.likedCount} liked"
                } else {
                    accounts.youtubeMusic.lastError ?: "Connect for playlists, Home picks & YTM streaming"
                },
                accentColor = Color(0xFFD93025),
                surfaces = s,
                onConnect = onConnectYtm,
                onDisconnect = onDisconnectYtm
            )
        }

        // Spotify Account Card + Link Import
        item {
            SonidoSurfaceCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 22.dp,
                tint = Color(0xFF1DB954)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                AccountCardContent(
                    title = "Spotify",
                    connected = accounts.spotify.connected,
                    displayName = accounts.spotify.displayName ?: accounts.spotify.handle,
                    subtitle = if (accounts.spotify.connected) {
                        "${accounts.spotify.playlistCount} playlists · ${accounts.spotify.likedCount} liked"
                    } else {
                        accounts.spotify.lastError ?: "Connect Spotify or import a public playlist link"
                    },
                    accentColor = Color(0xFF1DB954),
                    surfaces = s,
                    onConnect = onConnectSpotify,
                    onDisconnect = onDisconnectSpotify
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(s.surfaceAlt)
                        .clickable { showSpotifyLinkDialog = true }
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Link,
                        contentDescription = null,
                        tint = s.ink,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Import YouTube, YT Music, or Spotify link",
                        color = s.ink,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
                }
            }
        }

        // Smart Downloads & Cache Card
        item {
            val usedMb = resolverStatus.cacheBytes.toDouble() / (1024.0 * 1024.0)
            val limitMb = resolverStatus.cacheLimitBytes.toDouble() / (1024.0 * 1024.0)
            SonidoSurfaceCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 22.dp
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = null,
                        tint = s.accent
                    )
                    Column {
                        Text(
                            text = "Smart Downloads & Cache",
                            color = s.ink,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "%.1f MB used / %.0f MB limit · %d files".format(
                                usedMb,
                                limitMb,
                                resolverStatus.cacheFiles.toInt()
                            ),
                            color = s.inkMuted,
                            fontSize = 12.sp
                        )
                    }
                }

                Text(
                    text = "Cache storage limit",
                    color = s.ink,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    STORAGE_LIMITS.forEach { (bytes, label) ->
                        val active = resolverStatus.cacheLimitBytes == bytes.toULong()
                        Text(
                            text = label,
                            color = if (active) Color.White else s.ink,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (active) s.accent else s.surfaceAlt)
                                .clickable { onSetDownloadConfig(bytes, null) }
                                .padding(horizontal = 13.dp, vertical = 7.dp)
                        )
                    }
                }

                Text(
                    text = "Auto-download after repeat listens",
                    color = s.ink,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AUTO_CACHE_PLAY_OPTIONS.forEach { plays ->
                        val active = resolverStatus.autoCachePlays.toInt() == plays
                        Text(
                            text = "$plays ${if (plays == 1) "play" else "plays"}",
                            color = if (active) Color.White else s.ink,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (active) s.accent else s.surfaceAlt)
                                .clickable { onSetDownloadConfig(null, plays) }
                                .padding(horizontal = 13.dp, vertical = 7.dp)
                        )
                    }
                }

                OutlinedButton(
                    onClick = onClearAudioCache,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteSweep,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Clear Unpinned Audio Cache")
                }
                }
            }
        }

        // Local Media Card
        item {
            SonidoSurfaceCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 22.dp
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AudioFile,
                        contentDescription = null,
                        tint = s.accent
                    )
                    Column {
                        Text(
                            text = "Local Audio Library",
                            color = s.ink,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "$localTrackCount tracks indexed (FLAC, MP3, M4A, OGG, WAV)",
                            color = s.inkMuted,
                            fontSize = 12.sp
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onScanDeviceAudio,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = s.accent),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Rounded.FolderOpen, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Scan Device", fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = onPickLocalAudioFile,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Rounded.MusicNote, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Pick File", fontSize = 12.sp)
                    }
                }
                }
            }
        }

        // App & Updates Card (Manual check + optional auto-check / pre-release toggles)
        item {
            val isChecking = updateState.status == UpdateStatus.CHECKING
            val isBusy = isChecking || updateState.status == UpdateStatus.DOWNLOADING || updateState.status == UpdateStatus.VERIFYING
            SonidoSurfaceCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 22.dp
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SystemUpdate,
                                contentDescription = null,
                                tint = s.accent
                            )
                            Column {
                                Text(
                                    text = "App & Updates",
                                    color = s.ink,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Installed: v${updateState.currentVersion} (build ${updateState.currentVersionCode})",
                                    color = s.inkMuted,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }

                    updateState.message?.takeIf { it.isNotBlank() }?.let { msg ->
                        val msgColor = when (updateState.status) {
                            UpdateStatus.ERROR -> Color(0xFFFF6B6B)
                            UpdateStatus.AVAILABLE, UpdateStatus.UP_TO_DATE -> s.accent
                            else -> s.inkMuted
                        }
                        Text(
                            text = msg,
                            color = msgColor,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onCheckForUpdates,
                            enabled = !isBusy,
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = s.accent),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            if (isChecking) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    color = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("Checking...", fontSize = 12.sp)
                            } else {
                                Icon(Icons.Rounded.Sync, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (updateState.status == UpdateStatus.AVAILABLE) "View Update" else "Check for Updates",
                                    fontSize = 12.sp
                                )
                            }
                        }
                        OutlinedButton(
                            onClick = onOpenReleasesPage,
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text("Releases", fontSize = 12.sp)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Auto-check on launch",
                                color = s.ink,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Checks GitHub Releases every 12 hours",
                                color = s.inkMuted,
                                fontSize = 11.5.sp
                            )
                        }
                        Switch(
                            checked = updateState.autoCheckEnabled,
                            onCheckedChange = onToggleAutoCheckUpdates,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = s.accent
                            )
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Include pre-releases",
                                color = s.ink,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Receive alpha / RC builds in update checks",
                                color = s.inkMuted,
                                fontSize = 11.5.sp
                            )
                        }
                        Switch(
                            checked = updateState.includePrereleases,
                            onCheckedChange = onToggleIncludePrereleases,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = s.accent
                            )
                        )
                    }
                }
            }
        }
    }

    if (showSpotifyLinkDialog) {
        AlertDialog(
            onDismissRequest = { showSpotifyLinkDialog = false },
            title = { Text("Import Playlist Link") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Paste any public YouTube, YouTube Music, or Spotify playlist, album, or track URL:",
                        fontSize = 13.sp,
                        color = s.inkMuted
                    )
                    OutlinedTextField(
                        value = spotifyLinkText,
                        onValueChange = { spotifyLinkText = it },
                        placeholder = { Text("https://music.youtube.com/playlist?list=...") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val trimmed = spotifyLinkText.trim()
                        if (trimmed.isNotBlank()) {
                            onImportSpotifyLink(trimmed)
                            spotifyLinkText = ""
                            showSpotifyLinkDialog = false
                        }
                    }
                ) {
                    Text("Import")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSpotifyLinkDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun UiStyleOptionCard(
    modifier: Modifier = Modifier,
    title: String,
    subtitle: String,
    selected: Boolean,
    surfaces: SonidoSurfaceTokens,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) surfaces.accent.copy(alpha = 0.16f) else surfaces.surfaceAlt)
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) surfaces.accent else surfaces.border,
                shape = RoundedCornerShape(16.dp)
            )
            .clickable { onClick() }
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = if (selected) surfaces.accent else surfaces.inkMuted,
                modifier = Modifier.size(16.dp)
            )
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = "Selected",
                    tint = surfaces.accent,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
        Text(
            text = title,
            color = surfaces.ink,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = subtitle,
            color = surfaces.inkMuted,
            fontSize = 11.sp,
            lineHeight = 14.sp
        )
    }
}

@Composable
private fun AccountCard(
    title: String,
    connected: Boolean,
    displayName: String?,
    subtitle: String,
    accentColor: Color,
    surfaces: SonidoSurfaceTokens,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit
) {
    SonidoSurfaceCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 22.dp,
        tint = accentColor
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            AccountCardContent(
                title = title,
                connected = connected,
                displayName = displayName,
                subtitle = subtitle,
                accentColor = accentColor,
                surfaces = surfaces,
                onConnect = onConnect,
                onDisconnect = onDisconnect
            )
        }
    }
}

@Composable
private fun AccountCardContent(
    title: String,
    connected: Boolean,
    displayName: String?,
    subtitle: String,
    accentColor: Color,
    surfaces: SonidoSurfaceTokens,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(if (connected) accentColor else Color(0xFF64748B))
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (connected && !displayName.isNullOrBlank()) "$title · $displayName" else title,
                    color = surfaces.ink,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    color = surfaces.inkMuted,
                    fontSize = 12.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(modifier = Modifier.width(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = if (connected) "Reconnect" else "Connect",
                color = surfaces.pillSelectedInk,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(surfaces.pillSelectedBg)
                    .clickable { onConnect() }
                    .padding(horizontal = 12.dp, vertical = 7.dp)
            )
            if (connected) {
                Text(
                    text = "Sign out",
                    color = surfaces.inkMuted,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(surfaces.surfaceAlt)
                        .clickable { onDisconnect() }
                        .padding(horizontal = 10.dp, vertical = 7.dp)
                )
            }
        }
    }
}
