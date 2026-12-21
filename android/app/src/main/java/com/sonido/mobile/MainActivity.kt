package com.sonido.mobile

import android.Manifest
import android.app.Activity
import android.content.ComponentName
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import com.sonido.mobile.audio.SonidoPlaybackService
import com.sonido.mobile.auth.WebLoginActivity
import com.sonido.mobile.auth.WebLoginProvider
import com.sonido.mobile.data.SonidoRepository
import com.sonido.mobile.platform.AppUpdateManager
import com.sonido.mobile.platform.LocalMediaScanner
import com.sonido.mobile.platform.UpdateStatus
import com.sonido.mobile.ui.components.FloatingBottomChrome
import com.sonido.mobile.ui.components.MainTab
import com.sonido.mobile.ui.components.TrackActionsSheet
import com.sonido.mobile.ui.screens.AutoEqScreen
import com.sonido.mobile.ui.screens.CinemaStageOverlay
import com.sonido.mobile.ui.screens.CollectionScreen
import com.sonido.mobile.ui.screens.CollectionTab
import com.sonido.mobile.ui.screens.HomeScreen
import com.sonido.mobile.ui.screens.LibraryScreen
import com.sonido.mobile.ui.screens.LyricsSheet
import com.sonido.mobile.ui.screens.NowPlayingScreen
import com.sonido.mobile.ui.screens.QueueSheet
import com.sonido.mobile.ui.screens.SearchScreen
import com.sonido.mobile.ui.screens.SettingsScreen
import com.sonido.mobile.ui.theme.LocalSonidoBackdrop
import com.sonido.mobile.ui.theme.LocalSonidoLiquidState
import com.sonido.mobile.ui.theme.SonidoTheme
import com.sonido.mobile.ui.theme.rememberSonidoLayerBackdrop
import com.sonido.mobile.ui.theme.rememberSonidoLiquidState
import com.sonido.mobile.ui.theme.sonidoGlassSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uniffi.sonido_core.PlaylistSummary
import uniffi.sonido_core.TrackInfo
import kotlin.random.Random

class MainActivity : ComponentActivity() {

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private lateinit var updateManager: AppUpdateManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestNeededPermissions()

        val repo = (application as SonidoApp).repository
        updateManager = AppUpdateManager(applicationContext)

        setContent {
            val darkMode by repo.darkMode.collectAsState()
            val uiStyle by repo.uiStyle.collectAsState()
            SonidoTheme(darkTheme = darkMode, uiStyle = uiStyle) {
                SonidoAppShell(
                    repo = repo,
                    updateManager = updateManager,
                    darkMode = darkMode,
                    uiStyle = uiStyle
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (::updateManager.isInitialized) {
            updateManager.onHostResume()
        }
    }

    override fun onStart() {
        super.onStart()
        val token = SessionToken(this, ComponentName(this, SonidoPlaybackService::class.java))
        controllerFuture = MediaController.Builder(this, token).buildAsync().apply {
            addListener({}, MoreExecutors.directExecutor())
        }
    }

    override fun onStop() {
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        super.onStop()
    }

    private fun requestNeededPermissions() {
        val perms = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
                add(Manifest.permission.READ_MEDIA_AUDIO)
            } else {
                add(Manifest.permission.READ_EXTERNAL_STORAGE)
            }
        }.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (perms.isNotEmpty()) {
            requestPermissions(perms.toTypedArray(), 1001)
        }
    }
}

@Composable
private fun SonidoAppShell(
    repo: SonidoRepository,
    updateManager: AppUpdateManager,
    darkMode: Boolean,
    uiStyle: com.sonido.mobile.data.UiStyle
) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val updateState by updateManager.state.collectAsState()

    LaunchedEffect(Unit) {
        updateManager.autoCheckIfDue()
    }

    val playback by repo.playbackMeta.collectAsState()
    val palette by repo.palette.collectAsState()
    val lyrics by repo.lyrics.collectAsState()
    val lyricsProvider by repo.lyricsProvider.collectAsState()
    val lyricsOffsetMs by repo.lyricsOffsetMs.collectAsState()
    val romanizeLyrics by repo.romanizeLyrics.collectAsState()

    val library by repo.library.collectAsState()
    val guestHomePicks by repo.guestHomePicks.collectAsState()
    val eqState by repo.eqState.collectAsState()
    val resolverStatus by repo.resolverStatus.collectAsState()
    val downloads by repo.downloads.collectAsState()
    val batchDownload by repo.batchDownload.collectAsState()
    val offlinePlaylistKeys by repo.offlinePlaylistKeys.collectAsState()
    val localTracks by repo.localTracks.collectAsState()
    val queue by repo.queue.collectAsState()
    val queueIndex by repo.queueIndex.collectAsState()
    val shuffleEnabled by repo.shuffleEnabled.collectAsState()
    val repeatMode by repo.repeatMode.collectAsState()
    val autoAddEnabled by repo.autoAddEnabled.collectAsState()
    val likedIds by repo.likedIds.collectAsState()
    val statusMessage by repo.statusMessage.collectAsState()

    val offlineLyricsByTrackKey = remember(downloads) {
        buildMap {
            for (item in downloads) {
                val mode = item.lyricsSyncMode ?: continue
                put(item.track.id, mode)
                item.track.sourceId?.let { put(it, mode) }
            }
        }
    }
    val downloadedTrackIds = remember(downloads) {
        buildSet {
            for (item in downloads) {
                add(item.track.id)
                item.track.sourceId?.let { add(it) }
            }
        }
    }

    var currentTab by remember { mutableStateOf(MainTab.FEED) }
    var collectionTab by remember { mutableStateOf(CollectionTab.QUEUE) }
    var showVaultCollection by remember { mutableStateOf(false) }
    var showSearch by remember { mutableStateOf(false) }

    var activePlaylist by remember { mutableStateOf<PlaylistSummary?>(null) }
    var playlistTracks by remember { mutableStateOf<List<TrackInfo>>(emptyList()) }
    var playlistLoading by remember { mutableStateOf(false) }
    var importingPlaylistLink by remember { mutableStateOf(false) }

    var showNowPlaying by remember { mutableStateOf(false) }
    var showQueue by remember { mutableStateOf(false) }
    var showLyrics by remember { mutableStateOf(false) }
    var showCinema by remember { mutableStateOf(false) }
    var sheetTrack by remember { mutableStateOf<TrackInfo?>(null) }

    val autoeqPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            LocalMediaScanner.readTextFromUri(context, uri)?.let { (name, text) ->
                repo.importAutoeqText(name, text)
                    .onSuccess { Toast.makeText(context, "Loaded AutoEQ: ${name ?: "Profile"}", Toast.LENGTH_SHORT).show() }
                    .onFailure { Toast.makeText(context, "AutoEQ import error: ${it.message}", Toast.LENGTH_SHORT).show() }
            }
        }
    }

    val audioFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                LocalMediaScanner.copyAudioUriToLocalCache(context, uri)?.let { path ->
                    repo.playLocalFile(path)
                }
            }
        }
    }

    fun scanDeviceAudio() {
        scope.launch(Dispatchers.IO) {
            val paths = LocalMediaScanner.queryDeviceAudioPaths(context)
            val scanned = repo.scanAndStoreLocalPaths(paths)
            withContext(Dispatchers.Main) {
                Toast.makeText(context, "Indexed ${scanned.size} local tracks", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun openPlaylist(playlist: PlaylistSummary) {
        activePlaylist = playlist
        playlistLoading = true
        playlistTracks = emptyList()
        scope.launch {
            val loaded = withContext(Dispatchers.IO) {
                runCatching { repo.loadPlaylistTracks(playlist.provider, playlist.id) }
                    .getOrDefault(emptyList())
            }
            playlistTracks = loaded
            playlistLoading = false
        }
    }

    fun shuffleAndPlay(list: List<TrackInfo>) {
        if (list.isEmpty()) return
        if (!shuffleEnabled) repo.toggleShuffle()
        val startIdx = Random.nextInt(list.size)
        repo.playFromQueue(list, startIdx)
    }

    val likedTracks = remember(likedIds, library, downloads, localTracks, queue, playlistTracks) {
        if (likedIds.isEmpty()) {
            emptyList()
        } else {
            val seen = LinkedHashMap<String, TrackInfo>()
            val pools = sequenceOf(
                queue,
                downloads.map { it.track },
                library.homePicks,
                library.tastePicks,
                localTracks,
                playlistTracks
            )
            for (pool in pools) {
                for (track in pool) {
                    if (track.id in likedIds && !seen.containsKey(track.id)) {
                        seen[track.id] = track
                    }
                }
            }
            seen.values.toList()
        }
    }

    val activeTrackId = playback.currentTrack?.id
    val isCurrentScreenDark = darkMode || activePlaylist != null || (currentTab == MainTab.LIBRARY && showVaultCollection) || showNowPlaying || showQueue || showLyrics || showCinema

    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val insetsController = WindowCompat.getInsetsController(window, view)
            insetsController.isAppearanceLightStatusBars = !isCurrentScreenDark
            insetsController.isAppearanceLightNavigationBars = !isCurrentScreenDark
        }
    }

    BackHandler(
        enabled = showCinema || showQueue || showLyrics || showNowPlaying || showSearch || activePlaylist != null || (currentTab == MainTab.LIBRARY && showVaultCollection) || currentTab != MainTab.FEED
    ) {
        when {
            showCinema -> showCinema = false
            showQueue -> showQueue = false
            showLyrics -> showLyrics = false
            showNowPlaying -> showNowPlaying = false
            showSearch -> showSearch = false
            activePlaylist != null -> activePlaylist = null
            currentTab == MainTab.LIBRARY && showVaultCollection -> showVaultCollection = false
            currentTab != MainTab.FEED -> currentTab = MainTab.FEED
        }
    }

    val layerBackdrop = rememberSonidoLayerBackdrop()
    val liquidState = rememberSonidoLiquidState()

    CompositionLocalProvider(
        LocalSonidoBackdrop provides layerBackdrop,
        LocalSonidoLiquidState provides liquidState
    ) {
    Box(modifier = Modifier.fillMaxSize()) {
        // Primary screen layer (sibling source captured for real-time glass refraction)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .sonidoGlassSource(layerBackdrop, liquidState)
        ) {
        when {
            showSearch -> {
                SearchScreen(
                    activeTrackId = activeTrackId,
                    onSearch = { q, src -> repo.search(q, src) },
                    onPlayFromList = { list, idx -> repo.playFromQueue(list, idx) },
                    onTrackMore = { sheetTrack = it },
                    onBack = { showSearch = false }
                )
            }

            activePlaylist != null -> {
                val pl = activePlaylist!!
                val liveTracks = remember(playlistTracks, downloadedTrackIds) {
                    playlistTracks.map { tr ->
                        val isCached = tr.cached ||
                            tr.id in downloadedTrackIds ||
                            (tr.sourceId != null && tr.sourceId in downloadedTrackIds)
                        if (isCached == tr.cached) tr else tr.copy(cached = isCached)
                    }
                }
                CollectionScreen(
                    title = pl.title,
                    subtitle = "${pl.provider.uppercase()} · ${pl.subtitle ?: "${pl.trackCount} tracks"}",
                    coverUrl = pl.coverUrl,
                    tracks = liveTracks,
                    activeTrackId = activeTrackId,
                    palette = palette,
                    loading = playlistLoading,
                    showBack = true,
                    onBack = { activePlaylist = null },
                    onPlayAll = { list -> repo.playFromQueue(list, 0) },
                    onShufflePlay = { list -> shuffleAndPlay(list) },
                    onTrackClick = { list, idx -> repo.playFromQueue(list, idx) },
                    onTrackMore = { sheetTrack = it },
                    onDownloadAll = { list ->
                        repo.downloadPlaylistTracks(
                            batchId = pl.id,
                            title = pl.title,
                            tracks = list,
                            provider = pl.provider,
                            playlistId = pl.id
                        )
                    },
                    onCancelDownload = { repo.cancelBatchDownload() },
                    batchDownload = batchDownload?.takeIf { it.batchId == pl.id || it.isRunning },
                    offlineLyricsByTrackKey = offlineLyricsByTrackKey,
                    onRemovePlaylist = if (pl.id.startsWith("imported:")) {
                        {
                            repo.removeImportedPlaylist(pl.provider, pl.id)
                            activePlaylist = null
                            Toast.makeText(context, "Removed ${pl.title}", Toast.LENGTH_SHORT).show()
                        }
                    } else null
                )
            }

            currentTab == MainTab.FEED -> {
                HomeScreen(
                    library = library,
                    guestPicks = guestHomePicks,
                    activeTrackId = activeTrackId,
                    currentTrack = playback.currentTrack,
                    isPlaying = playback.isPlaying,
                    queueSize = queue.size,
                    palette = palette,
                    downloadedCount = downloads.size,
                    likedCount = likedIds.size,
                    localCount = localTracks.size,
                    statusMessage = statusMessage,
                    onOpenSearch = { showSearch = true },
                    onOpenDownloads = {
                        collectionTab = CollectionTab.DOWNLOADS
                        showVaultCollection = true
                        currentTab = MainTab.LIBRARY
                    },
                    onOpenLiked = {
                        collectionTab = CollectionTab.LIKED
                        showVaultCollection = true
                        currentTab = MainTab.LIBRARY
                    },
                    onOpenLocal = {
                        if (localTracks.isEmpty()) scanDeviceAudio()
                        collectionTab = CollectionTab.LOCAL
                        showVaultCollection = true
                        currentTab = MainTab.LIBRARY
                    },
                    onOpenQueueTab = {
                        collectionTab = CollectionTab.QUEUE
                        showVaultCollection = true
                        currentTab = MainTab.LIBRARY
                    },
                    onOpenNowPlaying = {
                        if (playback.currentTrack != null) showNowPlaying = true
                    },
                    onOpenAccounts = { currentTab = MainTab.SETTINGS },
                    onOpenPlaylist = { openPlaylist(it) },
                    onPlayFromList = { list, idx -> repo.playFromQueue(list, idx) },
                    onRefreshTaste = { repo.refreshTasteAsync() },
                    onTrackMore = { sheetTrack = it }
                )
            }

            currentTab == MainTab.LIBRARY && !showVaultCollection -> {
                LibraryScreen(
                    playlists = library.playlists,
                    queueCount = queue.size,
                    downloadsCount = downloads.size,
                    likedCount = likedTracks.size,
                    localCount = localTracks.size,
                    offlinePlaylistKeys = offlinePlaylistKeys,
                    batchDownload = batchDownload,
                    importingLink = importingPlaylistLink,
                    onOpenVaultTab = { newTab ->
                        collectionTab = newTab
                        if (newTab == CollectionTab.LOCAL && localTracks.isEmpty()) {
                            scanDeviceAudio()
                        }
                        showVaultCollection = true
                    },
                    onOpenPlaylist = { openPlaylist(it) },
                    onDownloadPlaylist = { pl ->
                        scope.launch {
                            Toast.makeText(context, "Fetching tracks for ${pl.title}...", Toast.LENGTH_SHORT).show()
                            val fetched = withContext(Dispatchers.IO) {
                                runCatching { repo.loadPlaylistTracks(pl.provider, pl.id) }
                            }
                            fetched.onSuccess { list ->
                                repo.downloadPlaylistTracks(
                                    batchId = pl.id,
                                    title = pl.title,
                                    tracks = list,
                                    provider = pl.provider,
                                    playlistId = pl.id
                                )
                            }.onFailure { err ->
                                Toast.makeText(context, err.message ?: "Failed loading playlist", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    onCancelBatchDownload = { repo.cancelBatchDownload() },
                    onImportPlaylistLink = { url, downloadAfter ->
                        scope.launch {
                            importingPlaylistLink = true
                            val prevIds = library.playlists.map { "${it.provider}:${it.id}" }.toSet()
                            repo.importPlaylistLinkSync(url)
                                .onSuccess { payload ->
                                    val added = payload.playlists.firstOrNull {
                                        "${it.provider}:${it.id}" !in prevIds && it.id.startsWith("imported:")
                                    } ?: payload.playlists.firstOrNull { it.id.startsWith("imported:") }
                                    Toast.makeText(
                                        context,
                                        added?.let { "Imported ${it.title} (${it.trackCount} tracks)" } ?: "Playlist imported",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                    if (downloadAfter && added != null) {
                                        val loaded = withContext(Dispatchers.IO) {
                                            runCatching { repo.loadPlaylistTracks(added.provider, added.id) }
                                                .getOrDefault(emptyList())
                                        }
                                        if (loaded.isNotEmpty()) {
                                            repo.downloadPlaylistTracks(
                                                batchId = added.id,
                                                title = added.title,
                                                tracks = loaded,
                                                provider = added.provider,
                                                playlistId = added.id
                                            )
                                        }
                                    }
                                }
                                .onFailure { err ->
                                    Toast.makeText(context, err.message ?: "Import failed", Toast.LENGTH_LONG).show()
                                }
                            importingPlaylistLink = false
                        }
                    },
                    onRemoveImportedPlaylist = { pl ->
                        repo.removeImportedPlaylist(pl.provider, pl.id)
                        Toast.makeText(context, "Removed ${pl.title}", Toast.LENGTH_SHORT).show()
                    },
                    onPlayLiked = {
                        if (likedTracks.isNotEmpty()) repo.playFromQueue(likedTracks, 0)
                        else {
                            collectionTab = CollectionTab.LIKED
                            showVaultCollection = true
                        }
                    },
                    onScanLocal = { scanDeviceAudio() }
                )
            }

            currentTab == MainTab.LIBRARY -> {
                val (tabTitle, tabSubtitle, tabTracks) = when (collectionTab) {
                    CollectionTab.QUEUE -> Triple("Up Next", "${queue.size} queued", queue)
                    CollectionTab.DOWNLOADS -> Triple(
                        "Offline Vault",
                        "${downloads.size} cached tracks",
                        downloads.map { it.track }
                    )
                    CollectionTab.LIKED -> Triple("Liked Songs", "${likedTracks.size} favorites", likedTracks)
                    CollectionTab.LOCAL -> Triple("Local Audio", "${localTracks.size} device files", localTracks)
                }
                CollectionScreen(
                    title = tabTitle,
                    subtitle = tabSubtitle,
                    coverUrl = tabTracks.firstOrNull()?.coverUrl ?: playback.currentTrack?.coverUrl,
                    tracks = tabTracks,
                    activeTrackId = activeTrackId,
                    palette = palette,
                    loading = false,
                    showBack = true,
                    onBack = { showVaultCollection = false },
                    selectedLibraryTab = collectionTab,
                    onSelectLibraryTab = { newTab ->
                        collectionTab = newTab
                        if (newTab == CollectionTab.LOCAL && localTracks.isEmpty()) {
                            scanDeviceAudio()
                        }
                    },
                    onPlayAll = { list -> repo.playFromQueue(list, 0) },
                    onShufflePlay = { list -> shuffleAndPlay(list) },
                    onTrackClick = { list, idx -> repo.playFromQueue(list, idx) },
                    onTrackMore = { sheetTrack = it },
                    onDownloadAll = if (collectionTab == CollectionTab.LIKED || collectionTab == CollectionTab.QUEUE) {
                        { list ->
                            repo.downloadPlaylistTracks(
                                batchId = "vault_${collectionTab.name}",
                                title = tabTitle,
                                tracks = list
                            )
                        }
                    } else null,
                    onCancelDownload = { repo.cancelBatchDownload() },
                    batchDownload = batchDownload?.takeIf { it.batchId == "vault_${collectionTab.name}" || it.isRunning },
                    offlineLyricsByTrackKey = offlineLyricsByTrackKey,
                    onRemoveDownloadOrQueue = when (collectionTab) {
                        CollectionTab.QUEUE -> { idx, _ -> repo.removeFromQueue(idx) }
                        CollectionTab.DOWNLOADS -> { _, track ->
                            downloads.firstOrNull { it.track.id == track.id }?.let { repo.removeDownload(it.key) }
                        }
                        else -> null
                    }
                )
            }

            currentTab == MainTab.AUTOEQ -> {
                AutoEqScreen(
                    eqState = eqState,
                    onSelectPreset = { repo.selectEqPreset(it) },
                    onUpdateConfig = { repo.setEqConfig(it) },
                    onImportAutoeqClick = { autoeqPicker.launch(arrayOf("text/plain", "*/*")) }
                )
            }

            currentTab == MainTab.SETTINGS -> {
                SettingsScreen(
                    accounts = library.accounts,
                    resolverStatus = resolverStatus,
                    localTrackCount = localTracks.size,
                    darkMode = darkMode,
                    uiStyle = uiStyle,
                    statusMessage = statusMessage,
                    onConnectYtm = {
                        context.startActivity(WebLoginActivity.createIntent(context, WebLoginProvider.YOUTUBE_MUSIC))
                    },
                    onDisconnectYtm = { repo.disconnectYtm() },
                    onConnectSpotify = {
                        context.startActivity(WebLoginActivity.createIntent(context, WebLoginProvider.SPOTIFY))
                    },
                    onDisconnectSpotify = { repo.disconnectSpotify() },
                    onSyncAccounts = { repo.syncAccountsAsync() },
                    onImportSpotifyLink = { url ->
                        scope.launch {
                            repo.importPlaylistLinkSync(url)
                                .onSuccess { Toast.makeText(context, "Playlist link imported", Toast.LENGTH_SHORT).show() }
                                .onFailure { Toast.makeText(context, it.message ?: "Import failed", Toast.LENGTH_LONG).show() }
                        }
                    },
                    onSetDownloadConfig = { bytes, plays -> repo.setDownloadConfig(bytes, plays) },
                    onClearAudioCache = { repo.clearAudioCache() },
                    onScanDeviceAudio = { scanDeviceAudio() },
                    onPickLocalAudioFile = { audioFilePicker.launch(arrayOf("audio/*")) },
                    onToggleDarkMode = { repo.setDarkMode(it) },
                    onSelectUiStyle = { repo.setUiStyle(it) },
                    updateState = updateState,
                    onCheckForUpdates = { updateManager.checkForUpdates(manual = true) },
                    onToggleAutoCheckUpdates = { updateManager.setAutoCheckEnabled(it) },
                    onToggleIncludePrereleases = { updateManager.setIncludePrereleases(it) },
                    onOpenReleasesPage = { updateManager.openReleasePage() }
                )
            }
        }
        }

        // Detached Floating Mini-Player + Bottom Capsule Nav (Screen 1 & Screen 3)
        val hideChrome = showNowPlaying || showQueue || showLyrics || showCinema
        if (!hideChrome) {
            val isDarkSurface = darkMode || activePlaylist != null || (currentTab == MainTab.LIBRARY && showVaultCollection)
            FloatingBottomChrome(
                currentTab = currentTab,
                playback = playback,
                positionMsFlow = repo.positionMs,
                palette = palette,
                isDarkSurface = isDarkSurface,
                onSelectTab = { tab ->
                    activePlaylist = null
                    showSearch = false
                    if (tab == MainTab.LIBRARY && currentTab == MainTab.LIBRARY) {
                        showVaultCollection = false
                    } else if (tab != MainTab.LIBRARY) {
                        showVaultCollection = false
                    }
                    currentTab = tab
                },
                onOpenNowPlaying = {
                    if (playback.currentTrack != null) showNowPlaying = true
                },
                onTogglePlayPause = { repo.togglePlayPause() },
                onNext = { repo.nextTrack(isAuto = false) },
                onPrevious = { repo.previousTrack() },
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }

        // Fullscreen Now Playing (Screen 2)
        AnimatedVisibility(
            visible = showNowPlaying && playback.currentTrack != null,
            enter = slideInVertically(initialOffsetY = { it / 2 }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it / 2 }) + fadeOut()
        ) {
            NowPlayingScreen(
                playback = playback,
                positionMsFlow = repo.positionMs,
                audioFrameFlow = repo.audioFrame,
                palette = palette,
                lyrics = lyrics,
                lyricsOffsetMs = lyricsOffsetMs,
                romanizeLyrics = romanizeLyrics,
                eqState = eqState,
                isLiked = playback.currentTrack?.id?.let { it in likedIds } == true,
                shuffleEnabled = shuffleEnabled,
                repeatMode = repeatMode,
                autoAddEnabled = autoAddEnabled,
                isForeground = !showLyrics && !showCinema,
                queueLabel = activePlaylist?.title ?: if (queue.size > 1) "${queue.size} tracks in queue" else "",
                onCollapse = { showNowPlaying = false },
                onOpenMenu = { sheetTrack = it },
                onToggleLike = { repo.toggleLike(it) },
                onOpenLyrics = { showLyrics = true },
                onOpenQueue = { showQueue = true },
                onOpenCinema = { showCinema = true },
                onOpenAutoEq = {
                    showNowPlaying = false
                    currentTab = MainTab.AUTOEQ
                },
                onSeek = { repo.seekTo(it) },
                onTogglePlayPause = { repo.togglePlayPause() },
                onPrevious = { repo.previousTrack() },
                onNext = { repo.nextTrack(isAuto = false) },
                onToggleShuffle = { repo.toggleShuffle() },
                onToggleAutoAdd = {
                    val enabling = !autoAddEnabled
                    repo.toggleAutoAdd()
                    Toast.makeText(
                        context,
                        if (enabling) "Auto-Queue ON · queueing vibe & account picks" else "Auto-Queue OFF",
                        Toast.LENGTH_SHORT
                    ).show()
                },
                onCycleRepeat = { repo.cycleRepeatMode() }
            )
        }

        // Swipe-up Queue Drawer from Now Playing
        AnimatedVisibility(
            visible = showQueue && playback.currentTrack != null,
            enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it }) + fadeOut()
        ) {
            QueueSheet(
                queue = queue,
                queueIndex = queueIndex,
                currentTrack = playback.currentTrack,
                palette = palette,
                shuffleEnabled = shuffleEnabled,
                autoAddEnabled = autoAddEnabled,
                onClose = { showQueue = false },
                onPlayAt = { idx -> repo.playFromQueue(queue, idx) },
                onRemoveAt = { idx -> repo.removeFromQueue(idx) },
                onToggleShuffle = { repo.toggleShuffle() },
                onToggleAutoAdd = {
                    val enabling = !autoAddEnabled
                    repo.toggleAutoAdd()
                    Toast.makeText(
                        context,
                        if (enabling) "Auto-Queue ON · queueing vibe & account picks" else "Auto-Queue OFF",
                        Toast.LENGTH_SHORT
                    ).show()
                },
                onTrackMore = { sheetTrack = it }
            )
        }

        // Synced Lyrics Sheet
        AnimatedVisibility(
            visible = showLyrics && playback.currentTrack != null,
            enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it }) + fadeOut()
        ) {
            playback.currentTrack?.let { current ->
                LyricsSheet(
                    track = current,
                    lyrics = lyrics,
                    palette = palette,
                    positionMsFlow = repo.positionMs,
                    durationMs = playback.durationMs.toLong(),
                    isPlaying = playback.isPlaying,
                    selectedProvider = lyricsProvider,
                    offsetMs = lyricsOffsetMs,
                    romanizeEnabled = romanizeLyrics,
                    onClose = { showLyrics = false },
                    onOpenCinema = {
                        showLyrics = false
                        showCinema = true
                    },
                    onSelectProvider = { repo.setLyricsProviderAndRefresh(it) },
                    onRefresh = { repo.refreshCurrentLyrics() },
                    onToggleRomanize = { repo.toggleRomanizeLyrics() },
                    onAdjustOffset = { repo.adjustLyricsOffset(it) },
                    onResetOffset = { repo.resetLyricsOffset() },
                    onSeek = { repo.seekTo(it) },
                    onTogglePlayPause = { repo.togglePlayPause() },
                    onPrevious = { repo.previousTrack() },
                    onNext = { repo.nextTrack(isAuto = false) }
                )
            }
        }

        // 4-Mode Cinema Stage Fullscreen Overlay
        AnimatedVisibility(
            visible = showCinema,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            CinemaStageOverlay(
                track = playback.currentTrack,
                playback = playback,
                positionMsFlow = repo.positionMs,
                audioFrameFlow = repo.audioFrame,
                lyrics = lyrics,
                palette = palette,
                offsetMs = lyricsOffsetMs,
                romanizeEnabled = romanizeLyrics,
                onTogglePlayPause = { repo.togglePlayPause() },
                onNext = { repo.nextTrack(isAuto = false) },
                onOpenNowPlaying = {
                    showCinema = false
                    showNowPlaying = true
                },
                onAdjustOffset = { repo.adjustLyricsOffset(it) },
                onResetOffset = { repo.resetLyricsOffset() },
                onClose = { showCinema = false }
            )
        }
    }
    }

    if (updateState.showDialog) {
        val info = updateState.updateInfo
        AlertDialog(
            onDismissRequest = {
                if (updateState.status != UpdateStatus.DOWNLOADING && updateState.status != UpdateStatus.VERIFYING) {
                    updateManager.dismissDialog()
                }
            },
            title = {
                Text(
                    text = when (updateState.status) {
                        UpdateStatus.DOWNLOADING -> "Downloading ${info?.tagName ?: "Update"}"
                        UpdateStatus.VERIFYING -> "Verifying Update"
                        UpdateStatus.NEEDS_INSTALL_PERMISSION -> "Permission Needed"
                        UpdateStatus.READY_TO_INSTALL -> "Ready to Install"
                        UpdateStatus.ERROR -> "Update Error"
                        else -> "Update Available: ${info?.tagName ?: ""}"
                    }
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    when (updateState.status) {
                        UpdateStatus.DOWNLOADING -> {
                            val pct = (updateState.progress * 100f).toInt().coerceIn(0, 100)
                            val readMb = updateState.bytesRead / (1024f * 1024f)
                            val totalMb = updateState.totalBytes / (1024f * 1024f)
                            LinearProgressIndicator(
                                progress = { updateState.progress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(CircleShape)
                            )
                            Text(
                                text = if (totalMb > 0f) {
                                    "$pct% · %.1f / %.1f MB".format(readMb, totalMb)
                                } else {
                                    "$pct% · %.1f MB".format(readMb)
                                },
                                fontSize = 12.5.sp
                            )
                        }
                        UpdateStatus.VERIFYING -> {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(CircleShape)
                            )
                            Text("Verifying SHA-256 checksum against SHA256SUMS.txt...", fontSize = 12.5.sp)
                        }
                        UpdateStatus.NEEDS_INSTALL_PERMISSION -> {
                            Text(
                                text = "Enable \"Allow from this source\" for Sonido Mobile in the screen that opened, then return here to install ${info?.tagName ?: "the update"}.",
                                fontSize = 13.sp
                            )
                        }
                        UpdateStatus.READY_TO_INSTALL -> {
                            Text(
                                text = "Installer opened for ${info?.tagName ?: "the update"}. Tap Install to update without losing your playlists or downloads.",
                                fontSize = 13.sp
                            )
                        }
                        UpdateStatus.ERROR -> {
                            Text(
                                text = updateState.message ?: "Could not complete update.",
                                fontSize = 13.sp
                            )
                        }
                        else -> {
                            val sizeMb = (info?.apkSizeBytes ?: 0L) / (1024f * 1024f)
                            Text(
                                text = buildString {
                                    append("Current: v${updateState.currentVersion} → New: ${info?.tagName ?: ""}")
                                    if (sizeMb > 0f) append(" (%.1f MB)".format(sizeMb))
                                },
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            if (!info?.releaseNotes.isNullOrBlank()) {
                                Text(
                                    text = info!!.releaseNotes.take(1800),
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                when (updateState.status) {
                    UpdateStatus.DOWNLOADING, UpdateStatus.VERIFYING -> {
                        TextButton(onClick = { updateManager.cancelDownload() }) {
                            Text("Cancel")
                        }
                    }
                    UpdateStatus.NEEDS_INSTALL_PERMISSION -> {
                        TextButton(onClick = { updateManager.openUnknownAppsSettings() }) {
                            Text("Open Settings")
                        }
                    }
                    UpdateStatus.READY_TO_INSTALL -> {
                        TextButton(onClick = { updateManager.installDownloadedApk() }) {
                            Text("Install Again")
                        }
                    }
                    UpdateStatus.ERROR -> {
                        TextButton(onClick = { updateManager.downloadAndInstall() }) {
                            Text("Retry")
                        }
                    }
                    else -> {
                        TextButton(onClick = { updateManager.downloadAndInstall() }) {
                            Text("Update Now")
                        }
                    }
                }
            },
            dismissButton = {
                when (updateState.status) {
                    UpdateStatus.AVAILABLE -> {
                        Row {
                            TextButton(onClick = { updateManager.skipCurrentUpdate() }) {
                                Text("Skip")
                            }
                            TextButton(onClick = { updateManager.dismissDialog() }) {
                                Text("Later")
                            }
                        }
                    }
                    UpdateStatus.ERROR -> {
                        Row {
                            TextButton(onClick = { updateManager.openReleasePage() }) {
                                Text("Releases")
                            }
                            TextButton(onClick = { updateManager.dismissDialog() }) {
                                Text("Close")
                            }
                        }
                    }
                    UpdateStatus.NEEDS_INSTALL_PERMISSION, UpdateStatus.READY_TO_INSTALL -> {
                        TextButton(onClick = { updateManager.dismissDialog() }) {
                            Text("Close")
                        }
                    }
                    else -> {}
                }
            }
        )
    }

    sheetTrack?.let { target ->
        TrackActionsSheet(
            track = target,
            isLiked = target.id in likedIds,
            onDismiss = { sheetTrack = null },
            onPlayNow = { repo.playSingleTrack(target) },
            onPlayNext = { repo.playNext(target) },
            onAddToQueue = { repo.addToQueue(target) },
            onToggleLike = { repo.toggleLike(target) },
            onDownload = { repo.downloadTrackAsync(target) }
        )
    }
}
