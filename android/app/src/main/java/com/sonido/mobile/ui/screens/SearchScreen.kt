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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sonido.mobile.data.UiStyle
import com.sonido.mobile.ui.components.CoverArt
import com.sonido.mobile.ui.components.TrackRow
import com.sonido.mobile.ui.theme.LocalSonidoSurfaces
import com.sonido.mobile.ui.theme.LocalSonidoUiStyle
import com.sonido.mobile.ui.theme.SonidoColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uniffi.sonido_core.TrackInfo

@Composable
fun SearchScreen(
    activeTrackId: String?,
    onSearch: suspend (String, String) -> List<TrackInfo>,
    onPlayFromList: (List<TrackInfo>, Int) -> Unit,
    onTrackMore: (TrackInfo) -> Unit,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var source by remember { mutableStateOf("all") }
    var results by remember { mutableStateOf<List<TrackInfo>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }

    val s = LocalSonidoSurfaces.current
    val isSolid = LocalSonidoUiStyle.current == UiStyle.SOLID_EXPRESSIVE
    val dark = s.isDark
    val bg = when {
        !isSolid && dark -> Color(0xFF000000)
        isSolid && dark -> Color(0xFF14110D)
        else -> s.canvas
    }

    fun runSearch() {
        val q = query.trim()
        if (q.isEmpty()) return
        searching = true
        scope.launch {
            results = withContext(Dispatchers.IO) {
                runCatching { onSearch(q, source) }.getOrDefault(emptyList())
            }
            searching = false
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(bg)
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = s.ink)
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.weight(1f),
                singleLine = true,
                shape = CircleShape,
                placeholder = { Text("Search songs, artists, albums", color = s.inkMuted) },
                leadingIcon = { Icon(Icons.Rounded.Search, null, tint = s.inkMuted) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = ""; results = emptyList() }) {
                            Icon(Icons.Rounded.Close, "Clear", tint = s.inkMuted)
                        }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { runSearch() }),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = if (!isSolid && dark) Color(0xFF13161E) else s.surface,
                    unfocusedContainerColor = if (!isSolid && dark) Color(0xFF101319) else s.surface,
                    focusedTextColor = s.ink,
                    unfocusedTextColor = s.ink,
                    focusedBorderColor = if (!isSolid && dark) Color(0x58FFFFFF) else s.accent,
                    unfocusedBorderColor = s.border
                )
            )
        }

        // Source segmented pills
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf("all" to "All", "ytm" to "YouTube Music", "spotify" to "Spotify").forEach { (id, label) ->
                val selected = source == id
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(
                            when {
                                selected && !isSolid && dark -> Color.White
                                selected -> s.pillSelectedBg
                                !isSolid && dark -> Color(0x18FFFFFF)
                                else -> s.pillBg
                            }
                        )
                        .border(
                            width = if (!isSolid && dark && !selected) 0.8.dp else 0.dp,
                            color = Color(0x2EFFFFFF),
                            shape = CircleShape
                        )
                        .clickable {
                            source = id
                            if (query.isNotBlank()) runSearch()
                        }
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = label,
                        color = if (selected && !isSolid && dark) SonidoColors.InkDark else if (selected) s.pillSelectedInk else s.ink,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            Spacer(modifier = Modifier.weight(1f))
            if (searching) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = s.accent)
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        if (results.isEmpty() && !searching) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(s.surface)
                    .border(1.dp, s.border, RoundedCornerShape(22.dp))
                    .padding(20.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Discover music", fontWeight = FontWeight.Black, fontSize = 17.sp, color = s.ink)
                    Text(
                        "Search across YouTube Music and Spotify. Tap any result to stream or download offline.",
                        fontSize = 13.sp,
                        color = s.inkMuted
                    )
                }
            }
        } else {
            val topHit = results.firstOrNull()
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 180.dp)
            ) {
                // Featured TOP RESULT card (Video 00:02 - 00:05)
                if (topHit != null) {
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 8.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .background(
                                    if (isSolid && dark) {
                                        Brush.horizontalGradient(listOf(Color(0xFF28221A), Color(0xFF1D1914)))
                                    } else if (dark) {
                                        Brush.horizontalGradient(listOf(Color(0x28FFFFFF), Color(0x14FFFFFF)))
                                    } else {
                                        Brush.horizontalGradient(listOf(s.surface, s.surfaceAlt))
                                    }
                                )
                                .border(1.dp, s.border, RoundedCornerShape(20.dp))
                                .clickable { onPlayFromList(results, 0) }
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CoverArt(
                                coverUrl = topHit.coverUrl,
                                coverDataUrl = topHit.coverDataUrl,
                                size = 62.dp,
                                cornerRadius = 14.dp
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "TOP RESULT",
                                    color = if (isSolid) s.accent else Color(0xFFE53935),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Black,
                                    letterSpacing = 1.sp
                                )
                                Text(
                                    text = topHit.title,
                                    color = s.ink,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${topHit.artist} · ${topHit.source.uppercase()}",
                                    color = s.inkMuted,
                                    fontSize = 12.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(if (isSolid) RoundedCornerShape(12.dp) else CircleShape)
                                    .background(if (isSolid && dark) SonidoColors.SolidWarmPeach else Color(0xFFE53935))
                                    .clickable { onPlayFromList(results, 0) },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Rounded.PlayArrow,
                                    "Play top result",
                                    tint = if (isSolid && dark) SonidoColors.InkDark else Color.White
                                )
                            }
                        }
                    }
                }

                itemsIndexed(results, key = { idx, t -> "search_${t.id}_$idx" }) { idx, track ->
                    TrackRow(
                        track = track,
                        isActive = track.id == activeTrackId,
                        darkTheme = dark,
                        onClick = { onPlayFromList(results, idx) },
                        onMoreClick = { onTrackMore(track) }
                    )
                }
            }
        }
    }
}
