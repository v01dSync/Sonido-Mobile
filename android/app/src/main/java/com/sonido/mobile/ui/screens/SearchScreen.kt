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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sonido.mobile.data.UiStyle
import com.sonido.mobile.ui.components.CoverArt
import com.sonido.mobile.ui.components.SonidoCircleButton
import com.sonido.mobile.ui.components.SonidoSurfaceCard
import com.sonido.mobile.ui.components.TrackRow
import com.sonido.mobile.ui.theme.LocalSonidoSurfaces
import com.sonido.mobile.ui.theme.LocalSonidoUiStyle
import com.sonido.mobile.ui.theme.SonidoColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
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
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current

    var query by remember { mutableStateOf("") }
    var source by remember { mutableStateOf("all") }
    var results by remember { mutableStateOf<List<TrackInfo>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var hasSearched by remember { mutableStateOf(false) }
    var searchError by remember { mutableStateOf<String?>(null) }
    var searchTriggerId by remember { mutableIntStateOf(0) }
    var activeJob by remember { mutableStateOf<Job?>(null) }

    val s = LocalSonidoSurfaces.current
    val isSolid = LocalSonidoUiStyle.current == UiStyle.SOLID_EXPRESSIVE
    val dark = s.isDark
    val bg = when {
        !isSolid && dark -> Color(0xFF04060A)
        isSolid && dark -> Color(0xFF12130F)
        else -> s.canvas
    }

    fun executeSearch(qRaw: String, src: String) {
        val q = qRaw.trim()
        if (q.isEmpty()) {
            activeJob?.cancel()
            searching = false
            hasSearched = false
            searchError = null
            results = emptyList()
            return
        }
        activeJob?.cancel()
        searching = true
        searchError = null
        activeJob = scope.launch {
            val outcome = withContext(Dispatchers.IO) {
                runCatching { onSearch(q, src) }
            }
            outcome.onSuccess { list ->
                results = list
                hasSearched = true
                searchError = null
            }.onFailure { err ->
                results = emptyList()
                hasSearched = true
                searchError = err.message ?: "Search failed. Check connection or account login."
            }
            searching = false
        }
    }

    // Auto-focus search input when screen opens
    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    // Debounced live search when typing or switching source
    LaunchedEffect(query, source, searchTriggerId) {
        val q = query.trim()
        if (q.isEmpty()) {
            activeJob?.cancel()
            results = emptyList()
            hasSearched = false
            searchError = null
            searching = false
            return@LaunchedEffect
        }
        if (searchTriggerId == 0) {
            if (q.length < 2) return@LaunchedEffect
            delay(360L)
        }
        executeSearch(q, source)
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
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SonidoCircleButton(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "Back",
                size = 38.dp,
                iconSize = 19.dp,
                onClick = onBack
            )

            OutlinedTextField(
                value = query,
                onValueChange = {
                    query = it
                    searchTriggerId = 0
                },
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(focusRequester)
                    .onPreviewKeyEvent { ev ->
                        if (ev.type == KeyEventType.KeyUp &&
                            (ev.key == Key.Enter || ev.key == Key.NumPadEnter)
                        ) {
                            keyboardController?.hide()
                            searchTriggerId++
                            executeSearch(query, source)
                            true
                        } else {
                            false
                        }
                    },
                singleLine = true,
                shape = CircleShape,
                placeholder = { Text("Search songs, artists, albums", color = s.inkMuted) },
                leadingIcon = { Icon(Icons.Rounded.Search, null, tint = s.inkMuted) },
                trailingIcon = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(end = 4.dp)
                    ) {
                        if (query.isNotEmpty()) {
                            IconButton(
                                onClick = {
                                    query = ""
                                    results = emptyList()
                                    hasSearched = false
                                    searchError = null
                                },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(Icons.Rounded.Close, "Clear", tint = s.inkMuted, modifier = Modifier.size(18.dp))
                            }
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(if (!isSolid && dark) Color.White else s.accent)
                                    .clickable {
                                        keyboardController?.hide()
                                        searchTriggerId++
                                        executeSearch(query, source)
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = "Run search",
                                    tint = if (!isSolid && dark) SonidoColors.InkDark else Color.White,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                        }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = {
                        keyboardController?.hide()
                        searchTriggerId++
                        executeSearch(query, source)
                    }
                ),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = if (!isSolid && dark) Color(0xFF10141D) else s.surface,
                    unfocusedContainerColor = if (!isSolid && dark) Color(0xFF0C1018) else s.surface,
                    focusedTextColor = s.ink,
                    unfocusedTextColor = s.ink,
                    focusedBorderColor = if (!isSolid && dark) Color(0x58FFFFFF) else s.accent,
                    unfocusedBorderColor = s.border
                )
            )
        }

        // Source filter pills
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
                            width = if (!isSolid && dark && !selected) 0.85.dp else 0.dp,
                            color = Color(0x2EFFFFFF),
                            shape = CircleShape
                        )
                        .clickable {
                            source = id
                            if (query.isNotBlank()) {
                                searchTriggerId++
                                executeSearch(query, id)
                            }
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
            SonidoSurfaceCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                cornerRadius = 22.dp
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = when {
                            searchError != null -> "Search couldn't complete"
                            hasSearched -> "No tracks found for \"${query.trim()}\""
                            else -> "Discover music"
                        },
                        fontWeight = FontWeight.Black,
                        fontSize = 17.sp,
                        color = s.ink
                    )
                    Text(
                        text = when {
                            searchError != null -> searchError!!
                            hasSearched -> "Try another spelling or switch between All, YouTube Music, and Spotify."
                            else -> "Start typing to live-search across YouTube Music and Spotify, or tap the search button."
                        },
                        fontSize = 13.sp,
                        color = s.inkMuted
                    )
                }
            }
        } else {
            val topHit = results.firstOrNull()
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 185.dp)
            ) {
                if (topHit != null) {
                    item {
                        SonidoSurfaceCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                            cornerRadius = 22.dp,
                            tint = s.accent,
                            onClick = { onPlayFromList(results, 0) }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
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
                                        color = if (isSolid) s.accent else SonidoColors.AcidLime,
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
                                        .background(if (isSolid && dark) SonidoColors.SolidWarmPeach else SonidoColors.AcidLime)
                                        .clickable { onPlayFromList(results, 0) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Rounded.PlayArrow,
                                        "Play top result",
                                        tint = SonidoColors.InkDark
                                    )
                                }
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
