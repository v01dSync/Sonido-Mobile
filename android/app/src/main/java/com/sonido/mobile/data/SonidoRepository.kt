package com.sonido.mobile.data

import android.content.Context
import android.util.Log
import com.sonido.mobile.platform.AndroidPlatformBridge
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import uniffi.sonido_core.AudioFrame
import uniffi.sonido_core.ColorPalette
import uniffi.sonido_core.DiscoveredSpotifyPlaylist
import uniffi.sonido_core.DownloadedTrackItem
import uniffi.sonido_core.EqConfig
import uniffi.sonido_core.EqStateResponse
import uniffi.sonido_core.LyricsTrack
import uniffi.sonido_core.PlaybackSnapshot
import uniffi.sonido_core.ResolverStatus
import uniffi.sonido_core.SonidoCore
import uniffi.sonido_core.SonidoEventListener
import uniffi.sonido_core.SyncedLibraryPayload
import uniffi.sonido_core.TrackInfo

enum class UiStyle(val key: String, val label: String) {
    LIQUID_GLASS("liquid_glass", "Liquid Glass"),
    SOLID_EXPRESSIVE("solid_expressive", "Solid Expressive");

    companion object {
        fun fromKey(key: String?): UiStyle =
            entries.firstOrNull { it.key == key } ?: LIQUID_GLASS
    }
}

data class BatchDownloadState(
    val batchId: String,
    val title: String,
    val total: Int,
    val completed: Int,
    val failed: Int,
    val currentTrackTitle: String?,
    val isRunning: Boolean
)

class SonidoRepository(context: Context) : SonidoEventListener {

    companion object {
        private const val TAG = "SonidoRepository"
        private const val PREFS_NAME = "sonido_mobile_prefs"
        private const val KEY_DARK_MODE = "dark_mode"
        private const val KEY_UI_STYLE = "ui_style"
        private const val KEY_AUTO_ADD = "auto_add_enabled"
        private const val KEY_ROMANIZE = "romanize_lyrics"
        private const val KEY_LIKED_IDS = "liked_track_ids"
        const val DEFAULT_SAMPLE_RATE = 48_000u
    }

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val core: SonidoCore = SonidoCore(
        dataDir = appContext.filesDir.absolutePath,
        sampleRate = DEFAULT_SAMPLE_RATE,
        bridge = AndroidPlatformBridge(appContext)
    ).apply {
        setEventListener(this@SonidoRepository)
    }

    private val _playback = MutableStateFlow(core.getPlaybackState())
    val playback: StateFlow<PlaybackSnapshot> = _playback.asStateFlow()

    private val _playbackMeta = MutableStateFlow(core.getPlaybackState())
    val playbackMeta: StateFlow<PlaybackSnapshot> = _playbackMeta.asStateFlow()

    private val _positionMs = MutableStateFlow(core.getPlaybackState().positionMs.toLong())
    val positionMs: StateFlow<Long> = _positionMs.asStateFlow()

    private val _audioFrame = MutableStateFlow<AudioFrame?>(null)
    val audioFrame: StateFlow<AudioFrame?> = _audioFrame.asStateFlow()

    private val _palette = MutableStateFlow(core.getCurrentPalette())
    val palette: StateFlow<ColorPalette> = _palette.asStateFlow()

    private val _lyrics = MutableStateFlow<LyricsTrack?>(core.getCurrentLyrics())
    val lyrics: StateFlow<LyricsTrack?> = _lyrics.asStateFlow()

    private val _lyricsProvider = MutableStateFlow(core.getLyricsProvider())
    val lyricsProvider: StateFlow<String> = _lyricsProvider.asStateFlow()

    private val _lyricsOffsetMs = MutableStateFlow(0L)
    val lyricsOffsetMs: StateFlow<Long> = _lyricsOffsetMs.asStateFlow()

    private val _romanizeLyrics = MutableStateFlow(prefs.getBoolean(KEY_ROMANIZE, false))
    val romanizeLyrics: StateFlow<Boolean> = _romanizeLyrics.asStateFlow()

    private val _guestHomePicks = MutableStateFlow<List<TrackInfo>>(emptyList())
    val guestHomePicks: StateFlow<List<TrackInfo>> = _guestHomePicks.asStateFlow()

    private val _library = MutableStateFlow(core.getAccountsLibrary())
    val library: StateFlow<SyncedLibraryPayload> = _library.asStateFlow()

    private val _eqState = MutableStateFlow(core.getEqState())
    val eqState: StateFlow<EqStateResponse> = _eqState.asStateFlow()

    private val _resolverStatus = MutableStateFlow(core.getResolverStatus())
    val resolverStatus: StateFlow<ResolverStatus> = _resolverStatus.asStateFlow()

    private val _downloads = MutableStateFlow<List<DownloadedTrackItem>>(core.getDownloadedTracks())
    val downloads: StateFlow<List<DownloadedTrackItem>> = _downloads.asStateFlow()

    private val _localTracks = MutableStateFlow<List<TrackInfo>>(emptyList())
    val localTracks: StateFlow<List<TrackInfo>> = _localTracks.asStateFlow()

    private val _queue = MutableStateFlow<List<TrackInfo>>(emptyList())
    val queue: StateFlow<List<TrackInfo>> = _queue.asStateFlow()

    private val _queueIndex = MutableStateFlow(-1)
    val queueIndex: StateFlow<Int> = _queueIndex.asStateFlow()

    private val _shuffleEnabled = MutableStateFlow(false)
    val shuffleEnabled: StateFlow<Boolean> = _shuffleEnabled.asStateFlow()

    private val _shuffleOrder = MutableStateFlow<List<String>>(emptyList())
    val shuffleOrder: StateFlow<List<String>> = _shuffleOrder.asStateFlow()

    private val _repeatMode = MutableStateFlow(RepeatMode.OFF)
    val repeatMode: StateFlow<RepeatMode> = _repeatMode.asStateFlow()

    private val _autoAddEnabled = MutableStateFlow(prefs.getBoolean(KEY_AUTO_ADD, true))
    val autoAddEnabled: StateFlow<Boolean> = _autoAddEnabled.asStateFlow()

    private val _darkMode = MutableStateFlow(prefs.getBoolean(KEY_DARK_MODE, true))
    val darkMode: StateFlow<Boolean> = _darkMode.asStateFlow()

    private val _uiStyle = MutableStateFlow(UiStyle.fromKey(prefs.getString(KEY_UI_STYLE, UiStyle.LIQUID_GLASS.key)))
    val uiStyle: StateFlow<UiStyle> = _uiStyle.asStateFlow()

    private val _likedIds = MutableStateFlow(prefs.getStringSet(KEY_LIKED_IDS, emptySet())?.toSet() ?: emptySet())
    val likedIds: StateFlow<Set<String>> = _likedIds.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _batchDownload = MutableStateFlow<BatchDownloadState?>(null)
    val batchDownload: StateFlow<BatchDownloadState?> = _batchDownload.asStateFlow()

    private val offlinePlaylistsFile = File(appContext.filesDir, "offline_playlists.json")
    private val offlinePlaylistsCache = LinkedHashMap<String, List<TrackInfo>>()
    private val _offlinePlaylistKeys = MutableStateFlow<Set<String>>(emptySet())
    val offlinePlaylistKeys: StateFlow<Set<String>> = _offlinePlaylistKeys.asStateFlow()
    private val recentSeedHistoryIds = LinkedHashSet<String>()
    private val recentSeedHistoryKeys = LinkedHashSet<String>()
    private val autoQueueLock = Mutex()
    private var autoQueueJob: Job? = null
    private var batchDownloadJob: Job? = null

    private var lastListenedTrackId: String? = null
    private var lastTickMs: Long = 0L
    private var accumulatedListenMs: Long = 0L
    private var recordedListenForTrack: Boolean = false

    var onServiceStateInvalidated: (() -> Unit)? = null

    init {
        loadOfflinePlaylistsFromDisk()
        val lib = _library.value
        if (lib.accounts.youtubeMusic.connected || lib.accounts.spotify.connected) {
            scope.launch {
                runCatching { core.syncAccountsLibrary() }
                    .onFailure { Log.w(TAG, "Initial account sync failed: ${it.message}") }
            }
        }
        if (lib.homePicks.isEmpty() && lib.tastePicks.isEmpty()) {
            loadGuestHomePicksAsync()
        }
    }

    private fun loadGuestHomePicksAsync() {
        scope.launch {
            runCatching {
                val primary = core.searchSongs("top global hits", "ytm")
                val secondary = core.searchSongs("trending songs", "ytm")
                (primary + secondary)
                    .distinctBy { it.id }
                    .filter { !it.coverUrl.isNullOrBlank() }
                    .take(20)
            }.onSuccess { picks ->
                if (picks.isNotEmpty()) {
                    _guestHomePicks.value = picks
                }
            }.onFailure { Log.w(TAG, "Guest feed hydration skipped: ${it.message}") }
        }
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    fun playFromQueue(tracks: List<TrackInfo>, index: Int) {
        if (tracks.isEmpty()) return
        val safeIdx = index.coerceIn(0, tracks.lastIndex)
        val anchorId = tracks[safeIdx].id
        _queue.value = tracks
        _queueIndex.value = safeIdx
        if (_shuffleEnabled.value) {
            _shuffleOrder.value = PlaybackOrder.buildShuffleOrder(tracks.map { it.id }, anchorId = anchorId)
        }
        playTrackInternal(tracks[safeIdx])
    }

    fun playSingleTrack(track: TrackInfo) {
        val existingIdx = _queue.value.indexOfFirst { it.id == track.id }
        if (existingIdx >= 0) {
            _queueIndex.value = existingIdx
            if (_shuffleEnabled.value) {
                _shuffleOrder.value = PlaybackOrder.syncShuffleOrder(
                    _shuffleOrder.value,
                    _queue.value.map { it.id },
                    anchorId = track.id
                )
            }
        } else {
            _queue.value = listOf(track)
            _queueIndex.value = 0
            if (_shuffleEnabled.value) {
                _shuffleOrder.value = listOf(track.id)
            }
        }
        playTrackInternal(track)
    }

    fun playNext(track: TrackInfo) {
        val current = _queue.value.toMutableList()
        val curTrackId = _queue.value.getOrNull(_queueIndex.value)?.id
        val existingIdx = current.indexOfFirst { it.id == track.id }
        if (existingIdx == _queueIndex.value && existingIdx >= 0) return
        if (existingIdx >= 0) {
            current.removeAt(existingIdx)
            if (existingIdx < _queueIndex.value) {
                _queueIndex.value = (_queueIndex.value - 1).coerceAtLeast(0)
            }
        }
        val insertIdx = (_queueIndex.value + 1).coerceIn(0, current.size)
        current.add(insertIdx, track)
        _queue.value = current
        if (_shuffleEnabled.value) {
            _shuffleOrder.value = PlaybackOrder.syncShuffleOrder(
                _shuffleOrder.value,
                current.map { it.id },
                anchorId = curTrackId,
                insertNextId = track.id
            )
        }
        _statusMessage.value = "Playing next: ${track.title}"
    }

    fun addToQueue(track: TrackInfo) {
        if (_queue.value.none { it.id == track.id }) {
            val updated = _queue.value + track
            _queue.value = updated
            if (_shuffleEnabled.value) {
                val curId = _queue.value.getOrNull(_queueIndex.value)?.id
                _shuffleOrder.value = PlaybackOrder.syncShuffleOrder(
                    _shuffleOrder.value,
                    updated.map { it.id },
                    anchorId = curId
                )
            }
            _statusMessage.value = "Added to queue: ${track.title}"
        }
    }

    fun removeFromQueue(index: Int) {
        val list = _queue.value.toMutableList()
        if (index !in list.indices) return
        list.removeAt(index)
        _queue.value = list
        if (list.isEmpty()) {
            _queueIndex.value = -1
            stop()
            return
        }
        val cur = _queueIndex.value
        if (index < cur) {
            _queueIndex.value = (cur - 1).coerceAtLeast(0)
        } else if (index == cur) {
            val nextIdx = cur.coerceIn(0, list.lastIndex)
            _queueIndex.value = nextIdx
            playTrackInternal(list[nextIdx])
        }
    }

    private fun playTrackInternal(track: TrackInfo) {
        resetListenTracker(track.id)
        recordRecentSeed(track)
        _lyricsOffsetMs.value = 0L
        scope.launch {
            _statusMessage.value = "Loading ${track.title}..."
            runCatching { core.playTrack(track) }
                .onSuccess { snap ->
                    publishPlaybackState(snap)
                    _statusMessage.value = null
                    onServiceStateInvalidated?.invoke()
                    prefetchNextInQueue()
                    if (_autoAddEnabled.value &&
                        _repeatMode.value == RepeatMode.OFF &&
                        remainingTracksInOrder() <= 1
                    ) {
                        ensureAutoRecommendationsQueued(playIfTriggered = false, showFeedback = false)
                    }
                }
                .onFailure { err ->
                    _statusMessage.value = err.message ?: "Playback failed"
                    publishPlaybackState(core.getPlaybackState())
                    onServiceStateInvalidated?.invoke()
                }
        }
    }

    private fun recordRecentSeed(track: TrackInfo) {
        synchronized(recentSeedHistoryIds) {
            recentSeedHistoryIds.add(track.id)
            track.sourceId?.takeIf { it.isNotBlank() }?.let { recentSeedHistoryIds.add(it) }
            recentSeedHistoryKeys.add("${track.title.trim().lowercase()}|${track.artist.trim().lowercase()}")
            if (recentSeedHistoryIds.size > 120) {
                recentSeedHistoryIds.iterator().let { it.next(); it.remove() }
            }
            if (recentSeedHistoryKeys.size > 60) {
                recentSeedHistoryKeys.iterator().let { it.next(); it.remove() }
            }
        }
    }

    private fun remainingTracksInOrder(): Int {
        val list = _queue.value
        if (list.isEmpty()) return 0
        val order = PlaybackOrder.resolveOrderIndices(list, _shuffleEnabled.value, _shuffleOrder.value)
        val pos = order.indexOf(_queueIndex.value)
        return if (pos < 0) list.size else (order.size - 1 - pos).coerceAtLeast(0)
    }

    fun playLocalFile(path: String) {
        scope.launch {
            runCatching { core.playFile(path) }
                .onSuccess { snap ->
                    publishPlaybackState(snap)
                    snap.currentTrack?.let { t ->
                        resetListenTracker(t.id)
                        if (_localTracks.value.none { it.id == t.id }) {
                            _localTracks.value = listOf(t) + _localTracks.value
                        }
                        if (_queue.value.none { it.id == t.id }) {
                            _queue.value = listOf(t) + _queue.value
                            _queueIndex.value = 0
                        }
                    }
                    onServiceStateInvalidated?.invoke()
                }
                .onFailure { err ->
                    _statusMessage.value = err.message ?: "Failed playing local file"
                }
        }
    }

    fun togglePlayPause() {
        publishPlaybackState(core.togglePlayPause())
        onServiceStateInvalidated?.invoke()
    }

    fun setPlaying(playing: Boolean) {
        publishPlaybackState(core.setPlaying(playing))
        onServiceStateInvalidated?.invoke()
    }

    fun seekTo(positionMs: Long) {
        runCatching { core.seekTo(positionMs.coerceAtLeast(0L).toULong()) }
            .onSuccess { snap ->
                publishPlaybackState(snap)
                onServiceStateInvalidated?.invoke()
            }
    }

    fun setVolume(volume: Float) {
        publishPlaybackState(core.setVolume(volume))
    }

    fun stop() {
        publishPlaybackState(core.stopPlayback())
        onServiceStateInvalidated?.invoke()
    }

    fun toggleShuffle() {
        val next = !_shuffleEnabled.value
        _shuffleEnabled.value = next
        if (next) {
            val curId = _queue.value.getOrNull(_queueIndex.value)?.id
            _shuffleOrder.value = PlaybackOrder.buildShuffleOrder(
                _queue.value.map { it.id },
                anchorId = curId
            )
        }
    }

    fun cycleRepeatMode() {
        _repeatMode.value = _repeatMode.value.next()
    }

    fun toggleAutoAdd() {
        val next = !_autoAddEnabled.value
        _autoAddEnabled.value = next
        prefs.edit().putBoolean(KEY_AUTO_ADD, next).apply()
        if (next) {
            val active = _playback.value.currentTrack ?: _queue.value.getOrNull(_queueIndex.value)
            if (active != null && remainingTracksInOrder() <= 3) {
                _statusMessage.value = "Auto-Queue ON · finding vibe tracks..."
                ensureAutoRecommendationsQueued(playIfTriggered = false, showFeedback = true)
            } else {
                _statusMessage.value = "Auto-Queue ON · will queue vibe tracks automatically"
            }
        } else {
            autoQueueJob?.cancel()
            autoQueueJob = null
            _statusMessage.value = "Auto-Queue OFF"
        }
    }

    fun setDarkMode(enabled: Boolean) {
        _darkMode.value = enabled
        prefs.edit().putBoolean(KEY_DARK_MODE, enabled).apply()
    }

    fun setUiStyle(style: UiStyle) {
        _uiStyle.value = style
        prefs.edit().putString(KEY_UI_STYLE, style.key).apply()
    }

    fun toggleLike(track: TrackInfo) {
        val set = _likedIds.value.toMutableSet()
        if (!set.add(track.id)) {
            set.remove(track.id)
        }
        _likedIds.value = set
        prefs.edit().putStringSet(KEY_LIKED_IDS, set).apply()
    }

    fun nextTrack(isAuto: Boolean = false): Boolean {
        val list = _queue.value
        if (list.isEmpty()) {
            if (_autoAddEnabled.value && _playback.value.currentTrack != null) {
                ensureAutoRecommendationsQueued(playIfTriggered = true, showFeedback = true)
                return true
            }
            return false
        }
        val order = PlaybackOrder.resolveOrderIndices(list, _shuffleEnabled.value, _shuffleOrder.value)
        val nextIdx = PlaybackOrder.getNextTrackIndex(
            queueLength = list.size,
            currentIndex = _queueIndex.value,
            order = order,
            repeatMode = _repeatMode.value,
            isAuto = isAuto,
            autoAddEnabled = _autoAddEnabled.value
        )
        if (nextIdx == null) {
            if (_autoAddEnabled.value) {
                _statusMessage.value = "Queueing next vibe tracks..."
                ensureAutoRecommendationsQueued(playIfTriggered = true, showFeedback = true)
                return true
            }
            return false
        }
        if (isAuto && _repeatMode.value == RepeatMode.ONE && nextIdx == _queueIndex.value) {
            seekTo(0L)
            setPlaying(true)
            return true
        }
        _queueIndex.value = nextIdx
        playTrackInternal(list[nextIdx])
        return true
    }

    fun previousTrack(): Boolean {
        val snap = _playback.value
        if (snap.positionMs > 3500u) {
            seekTo(0L)
            return true
        }
        val list = _queue.value
        if (list.isEmpty()) return false
        val order = PlaybackOrder.resolveOrderIndices(list, _shuffleEnabled.value, _shuffleOrder.value)
        val prevIdx = PlaybackOrder.getPreviousTrackIndex(list.size, _queueIndex.value, order) ?: return false
        _queueIndex.value = prevIdx
        playTrackInternal(list[prevIdx])
        return true
    }

    suspend fun search(query: String, source: String = "all"): List<TrackInfo> {
        android.util.Log.i("SonidoSearch", "Searching query='$query' source='$source'")
        return runCatching { core.searchSongs(query, source) }
            .onSuccess { list ->
                android.util.Log.i("SonidoSearch", "Search returned ${list.size} results")
            }
            .onFailure { err ->
                android.util.Log.e("SonidoSearch", "Search failed: ${err.message}", err)
            }
            .getOrThrow()
    }

    suspend fun loadPlaylistTracks(provider: String, playlistId: String): List<TrackInfo> {
        val key = "${provider}:$playlistId"
        return runCatching {
            val remote = core.getPlaylistTracks(provider, playlistId)
            if (key in _offlinePlaylistKeys.value && remote.isNotEmpty()) {
                saveOfflinePlaylist(provider, playlistId, remote)
            }
            remote
        }.getOrElse { err ->
            val cached = synchronized(offlinePlaylistsCache) { offlinePlaylistsCache[key] }
            if (!cached.isNullOrEmpty()) {
                val downloaded = _downloads.value
                cached.map { tr ->
                    val isCached = downloaded.any {
                        it.track.id == tr.id || (tr.sourceId != null && it.track.sourceId == tr.sourceId)
                    }
                    tr.copy(cached = isCached)
                }
            } else {
                throw err
            }
        }
    }

    fun setLyricsProviderAndRefresh(provider: String) {
        _lyricsProvider.value = provider
        core.setLyricsProvider(provider)
        val track = _playback.value.currentTrack ?: return
        scope.launch {
            runCatching { core.fetchLyrics(track, provider) }
                .onSuccess { _lyrics.value = it }
        }
    }

    fun refreshCurrentLyrics() {
        val track = _playback.value.currentTrack ?: return
        scope.launch {
            runCatching { core.fetchLyrics(track, _lyricsProvider.value) }
                .onSuccess { _lyrics.value = it }
        }
    }

    fun toggleRomanizeLyrics() {
        val next = !_romanizeLyrics.value
        _romanizeLyrics.value = next
        prefs.edit().putBoolean(KEY_ROMANIZE, next).apply()
    }

    fun adjustLyricsOffset(deltaMs: Long) {
        _lyricsOffsetMs.value = (_lyricsOffsetMs.value + deltaMs).coerceIn(-10_000L, 10_000L)
    }

    fun resetLyricsOffset() {
        _lyricsOffsetMs.value = 0L
    }

    fun selectEqPreset(preset: String): EqStateResponse {
        val res = core.selectEqPreset(preset)
        _eqState.value = res
        return res
    }

    fun setEqConfig(config: EqConfig): EqStateResponse {
        val res = core.setEqConfig(config)
        _eqState.value = res
        return res
    }

    fun importAutoeqText(name: String?, text: String): Result<EqStateResponse> {
        return runCatching {
            val res = core.importAutoeqText(name, text)
            _eqState.value = res
            res
        }
    }

    fun refreshTasteAsync() {
        val lib = _library.value
        if (!lib.accounts.youtubeMusic.connected && !lib.accounts.spotify.connected) {
            loadGuestHomePicksAsync()
            return
        }
        scope.launch {
            runCatching { core.refreshTasteRecommendations() }
                .onSuccess { _library.value = it }
                .onFailure { _statusMessage.value = "Refresh failed: ${it.message}" }
        }
    }

    fun syncAccountsAsync() {
        scope.launch {
            runCatching { core.syncAccountsLibrary() }
                .onSuccess { _library.value = it }
                .onFailure { _statusMessage.value = "Sync failed: ${it.message}" }
        }
    }

    fun disconnectYtm() {
        _library.value = core.disconnectYtmAccount()
    }

    fun disconnectSpotify() {
        _library.value = core.disconnectSpotifyAccount()
    }

    suspend fun connectYtmCookiesSync(cookies: String): Result<SyncedLibraryPayload> {
        return runCatching { core.connectYtmCookies(cookies) }
            .onSuccess {
                _library.value = it
                _statusMessage.value = null
            }
    }

    suspend fun connectSpotifyCookieSync(cookies: String): Result<SyncedLibraryPayload> {
        return runCatching { core.connectSpotifyCookie(cookies) }
            .onSuccess {
                _library.value = it
                _statusMessage.value = null
            }
    }

    suspend fun connectSpotifyWebSessionSync(
        spDc: String,
        accessToken: String,
        clientToken: String?,
        expiresAtMs: ULong?,
        displayNameHint: String?,
        avatarHint: String?,
        discoveredPlaylists: List<DiscoveredSpotifyPlaylist>
    ): Result<SyncedLibraryPayload> {
        return runCatching {
            core.connectSpotifyWebSession(
                spDc = spDc,
                accessToken = accessToken,
                clientToken = clientToken,
                expiresAtMs = expiresAtMs,
                displayNameHint = displayNameHint,
                avatarHint = avatarHint,
                discoveredPlaylists = discoveredPlaylists
            )
        }.onSuccess {
            _library.value = it
            _statusMessage.value = null
        }
    }

    suspend fun connectSpotifyAccountSync(clientId: String?): Result<SyncedLibraryPayload> {
        return runCatching { core.connectSpotifyAccount(clientId) }
            .onSuccess {
                _library.value = it
                _statusMessage.value = null
            }
    }

    suspend fun importSpotifyLinkSync(url: String): Result<SyncedLibraryPayload> {
        return importPlaylistLinkSync(url)
    }

    suspend fun importPlaylistLinkSync(url: String): Result<SyncedLibraryPayload> {
        return runCatching { core.importPlaylistLink(url) }
            .onSuccess {
                _library.value = it
                _statusMessage.value = null
            }
    }

    fun removeImportedPlaylist(provider: String, playlistId: String) {
        val updated = core.removeImportedPlaylist(provider, playlistId)
        _library.value = updated
        val key = "${provider}:$playlistId"
        synchronized(offlinePlaylistsCache) {
            if (offlinePlaylistsCache.remove(key) != null) {
                persistOfflinePlaylistsLocked()
            }
        }
    }

    fun downloadTrackAsync(track: TrackInfo) {
        scope.launch {
            _statusMessage.value = "Downloading ${track.title} + lyrics..."
            runCatching { core.downloadTrack(track) }
                .onSuccess {
                    _resolverStatus.value = it
                    val updatedDownloads = core.getDownloadedTracks()
                    _downloads.value = updatedDownloads
                    val syncMode = updatedDownloads.firstOrNull {
                        it.track.id == track.id ||
                            (track.sourceId != null && it.track.sourceId == track.sourceId) ||
                            (it.track.title.equals(track.title, ignoreCase = true) &&
                                it.track.artist.equals(track.artist, ignoreCase = true))
                    }?.lyricsSyncMode
                    val lyricsLabel = when (syncMode) {
                        "word" -> " (word-synced lyrics)"
                        "line" -> " (line-synced lyrics)"
                        "plain" -> " (plain lyrics)"
                        else -> ""
                    }
                    _statusMessage.value = "Downloaded ${track.title}$lyricsLabel"
                }
                .onFailure { _statusMessage.value = "Download failed: ${it.message}" }
        }
    }

    fun downloadPlaylistTracks(
        batchId: String,
        title: String,
        tracks: List<TrackInfo>,
        provider: String? = null,
        playlistId: String? = null
    ) {
        val uniqueTracks = tracks.filter { !it.isDemo && it.source != "local" }.distinctBy { it.id }
        if (uniqueTracks.isEmpty()) {
            _statusMessage.value = "No downloadable tracks in $title"
            return
        }
        if (provider != null && playlistId != null) {
            saveOfflinePlaylist(provider, playlistId, uniqueTracks)
        }
        batchDownloadJob?.cancel()
        batchDownloadJob = scope.launch {
            _batchDownload.value = BatchDownloadState(
                batchId = batchId,
                title = title,
                total = uniqueTracks.size,
                completed = 0,
                failed = 0,
                currentTrackTitle = uniqueTracks.firstOrNull()?.title,
                isRunning = true
            )
            val semaphore = Semaphore(permits = 2)
            val stateLock = Mutex()
            val doneCount = AtomicInteger(0)
            val failCount = AtomicInteger(0)

            try {
                coroutineScope {
                    uniqueTracks.map { tr ->
                        async {
                            semaphore.withPermit {
                                stateLock.withLock {
                                    _batchDownload.value = _batchDownload.value?.copy(
                                        currentTrackTitle = tr.title
                                    )
                                }
                                val res = runCatching { core.downloadTrack(tr) }
                                if (res.isFailure) {
                                    failCount.incrementAndGet()
                                }
                                val completedNow = doneCount.incrementAndGet()
                                _resolverStatus.value = res.getOrElse { core.getResolverStatus() }
                                _downloads.value = core.getDownloadedTracks()
                                stateLock.withLock {
                                    _batchDownload.value = BatchDownloadState(
                                        batchId = batchId,
                                        title = title,
                                        total = uniqueTracks.size,
                                        completed = completedNow,
                                        failed = failCount.get(),
                                        currentTrackTitle = tr.title,
                                        isRunning = true
                                    )
                                }
                            }
                        }
                    }.awaitAll()
                }
                val failedTotal = failCount.get()
                val okTotal = uniqueTracks.size - failedTotal
                _statusMessage.value = if (failedTotal == 0) {
                    "Downloaded $title ($okTotal/${uniqueTracks.size}) + synced lyrics"
                } else {
                    "Downloaded $title: $okTotal saved, $failedTotal failed"
                }
            } catch (_: CancellationException) {
                _statusMessage.value = "Cancelled download for $title"
            } finally {
                _resolverStatus.value = core.getResolverStatus()
                _downloads.value = core.getDownloadedTracks()
                _batchDownload.value = null
            }
        }
    }

    fun cancelBatchDownload() {
        batchDownloadJob?.cancel()
        batchDownloadJob = null
        _batchDownload.value = null
    }

    private fun saveOfflinePlaylist(provider: String, playlistId: String, tracks: List<TrackInfo>) {
        val key = "${provider}:$playlistId"
        synchronized(offlinePlaylistsCache) {
            offlinePlaylistsCache[key] = tracks
            persistOfflinePlaylistsLocked()
        }
    }

    private fun persistOfflinePlaylistsLocked() {
        runCatching {
            val root = JSONObject()
            for ((key, list) in offlinePlaylistsCache) {
                val arr = JSONArray()
                for (tr in list) {
                    arr.put(JSONObject().apply {
                        put("id", tr.id)
                        put("path", tr.path)
                        put("title", tr.title)
                        put("artist", tr.artist)
                        put("album", tr.album)
                        put("durationMs", tr.durationMs.toLong())
                        put("coverUrl", tr.coverUrl ?: JSONObject.NULL)
                        put("source", tr.source)
                        put("sourceId", tr.sourceId ?: JSONObject.NULL)
                    })
                }
                root.put(key, arr)
            }
            offlinePlaylistsFile.writeText(root.toString())
            _offlinePlaylistKeys.value = offlinePlaylistsCache.keys.toSet()
        }.onFailure { Log.w(TAG, "Failed persisting offline playlists: ${it.message}") }
    }

    private fun loadOfflinePlaylistsFromDisk() {
        runCatching {
            if (!offlinePlaylistsFile.isFile) return
            val root = JSONObject(offlinePlaylistsFile.readText())
            synchronized(offlinePlaylistsCache) {
                offlinePlaylistsCache.clear()
                val keys = root.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val arr = root.optJSONArray(key) ?: continue
                    val tracks = ArrayList<TrackInfo>(arr.length())
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        val sid = if (o.isNull("sourceId")) null else o.optString("sourceId").ifBlank { null }
                        val cover = if (o.isNull("coverUrl")) null else o.optString("coverUrl").ifBlank { null }
                        tracks.add(
                            TrackInfo(
                                id = o.optString("id"),
                                path = o.optString("path", ""),
                                title = o.optString("title"),
                                artist = o.optString("artist"),
                                album = o.optString("album"),
                                durationMs = o.optLong("durationMs", 0L).coerceAtLeast(0L).toULong(),
                                coverDataUrl = null,
                                coverUrl = cover,
                                source = o.optString("source", "ytm"),
                                sourceId = sid,
                                isDemo = false,
                                cached = false
                            )
                        )
                    }
                    if (tracks.isNotEmpty()) {
                        offlinePlaylistsCache[key] = tracks
                    }
                }
                _offlinePlaylistKeys.value = offlinePlaylistsCache.keys.toSet()
            }
        }.onFailure { Log.w(TAG, "Failed loading offline playlists: ${it.message}") }
    }

    fun removeDownload(key: String) {
        runCatching { core.removeDownloadedTrack(key) }
            .onSuccess {
                _resolverStatus.value = it
                _downloads.value = core.getDownloadedTracks()
            }
    }

    fun setDownloadConfig(maxBytes: Long?, autoCachePlays: Int?) {
        val status = core.setDownloadConfig(
            maxBytes = maxBytes?.coerceAtLeast(0L)?.toULong(),
            autoCachePlays = autoCachePlays?.coerceAtLeast(1)?.toUInt()
        )
        _resolverStatus.value = status
    }

    fun clearAudioCache() {
        runCatching { core.clearAudioCache() }
            .onSuccess {
                _resolverStatus.value = it
                _downloads.value = core.getDownloadedTracks()
                _statusMessage.value = "Cleared cached downloads"
            }
    }

    fun refreshDownloads() {
        _resolverStatus.value = core.getResolverStatus()
        _downloads.value = core.getDownloadedTracks()
    }

    fun scanAndStoreLocalPaths(paths: List<String>): List<TrackInfo> {
        val scanned = core.scanFiles(paths)
        _localTracks.value = scanned
        return scanned
    }

    private fun prefetchNextInQueue() {
        val list = _queue.value
        if (list.isEmpty()) return
        val order = PlaybackOrder.resolveOrderIndices(list, _shuffleEnabled.value, _shuffleOrder.value)
        val nextIdx = PlaybackOrder.getNextTrackIndex(
            queueLength = list.size,
            currentIndex = _queueIndex.value,
            order = order,
            repeatMode = _repeatMode.value,
            isAuto = true
        ) ?: return
        if (nextIdx != _queueIndex.value && nextIdx in list.indices) {
            val next = list[nextIdx]
            scope.launch { runCatching { core.prefetchTrack(next) } }
        }
    }

    private fun ensureAutoRecommendationsQueued(
        playIfTriggered: Boolean,
        showFeedback: Boolean
    ) {
        if (playIfTriggered) {
            autoQueueJob?.cancel()
        } else if (autoQueueJob?.isActive == true) {
            return
        }
        autoQueueJob = scope.launch {
            autoAppendRecommendations(playNextNow = playIfTriggered, showFeedback = showFeedback)
        }
    }

    private suspend fun autoAppendRecommendations(
        playNextNow: Boolean = true,
        showFeedback: Boolean = false
    ) {
        autoQueueLock.withLock {
            val seed = _playback.value.currentTrack
                ?: _queue.value.getOrNull(_queueIndex.value)
                ?: _queue.value.lastOrNull()
                ?: return

            val currentQueue = _queue.value
            val (excludeIds, excludeKeys) = synchronized(recentSeedHistoryIds) {
                val ids = (currentQueue.flatMap { listOfNotNull(it.id, it.sourceId) } + recentSeedHistoryIds)
                    .distinct()
                val keys = (currentQueue.map { "${it.title.trim().lowercase()}|${it.artist.trim().lowercase()}" } +
                    recentSeedHistoryKeys).distinct()
                ids to keys
            }

            var recs = runCatching {
                core.getAutoplayRecommendations(seed, excludeIds, excludeKeys, 6u)
            }.getOrDefault(emptyList())

            // Fallback pool (account taste + home picks + downloaded offline tracks) if network radio missed
            if (recs.isEmpty()) {
                val excludeIdSet = excludeIds.toHashSet()
                val excludeKeySet = excludeKeys.toHashSet()
                val fallbackPool = (_library.value.tastePicks +
                    _library.value.homePicks +
                    _guestHomePicks.value +
                    _downloads.value.map { it.track })
                recs = fallbackPool
                    .filter { tr ->
                        val key = "${tr.title.trim().lowercase()}|${tr.artist.trim().lowercase()}"
                        tr.id !in excludeIdSet &&
                            (tr.sourceId == null || tr.sourceId !in excludeIdSet) &&
                            key !in excludeKeySet
                    }
                    .distinctBy { it.id }
                    .take(6)
            }

            if (recs.isEmpty()) {
                if (playNextNow) {
                    _statusMessage.value = "End of queue · no more tracks available"
                    onServiceStateInvalidated?.invoke()
                }
                return
            }

            val existing = _queue.value
            val startIdx = existing.size
            val updated = existing + recs
            _queue.value = updated
            if (_shuffleEnabled.value) {
                val anchorId = existing.getOrNull(_queueIndex.value)?.id ?: seed.id
                _shuffleOrder.value = PlaybackOrder.syncShuffleOrder(
                    _shuffleOrder.value,
                    updated.map { it.id },
                    anchorId = anchorId
                )
            }
            if (playNextNow) {
                val targetIdx = if (_shuffleEnabled.value) {
                    val order = PlaybackOrder.resolveOrderIndices(updated, true, _shuffleOrder.value)
                    val curPos = order.indexOf(_queueIndex.value)
                    if (curPos >= 0 && curPos + 1 < order.size) order[curPos + 1] else startIdx
                } else {
                    startIdx
                }
                if (targetIdx in updated.indices) {
                    _queueIndex.value = targetIdx
                    playTrackInternal(updated[targetIdx])
                }
            } else {
                prefetchNextInQueue()
                if (showFeedback) {
                    _statusMessage.value = "Queued ${recs.size} tracks matching vibe"
                }
                onServiceStateInvalidated?.invoke()
            }
        }
    }

    private fun resetListenTracker(trackId: String) {
        lastListenedTrackId = trackId
        lastTickMs = System.currentTimeMillis()
        accumulatedListenMs = 0L
        recordedListenForTrack = false
    }

    private fun publishPlaybackState(snap: PlaybackSnapshot) {
        _playback.value = snap
        _positionMs.value = snap.positionMs.toLong()
        val prev = _playbackMeta.value
        val changed = prev.currentTrack?.id != snap.currentTrack?.id ||
            prev.currentTrack?.title != snap.currentTrack?.title ||
            prev.currentTrack?.coverUrl != snap.currentTrack?.coverUrl ||
            prev.isPlaying != snap.isPlaying ||
            prev.durationMs != snap.durationMs ||
            prev.audioQuality != snap.audioQuality ||
            prev.sampleRate != snap.sampleRate
        if (changed) {
            _playbackMeta.value = snap
        }
    }

    override fun onAudioFrame(frame: AudioFrame) {
        val now = System.currentTimeMillis()
        _audioFrame.value = frame
        val snap = core.getPlaybackState()
        publishPlaybackState(snap)

        val track = snap.currentTrack
        if (frame.isPlaying && track != null && track.id == lastListenedTrackId) {
            val delta = (now - lastTickMs).coerceIn(0L, 500L)
            accumulatedListenMs += delta
            if (!recordedListenForTrack && accumulatedListenMs >= 30_000L) {
                recordedListenForTrack = true
                scope.launch {
                    core.recordTrackListen(track, accumulatedListenMs.toULong())
                }
            }
        }
        lastTickMs = now
    }

    override fun onPlaybackEnded() {
        publishPlaybackState(core.getPlaybackState())
        if (!nextTrack(isAuto = true)) {
            onServiceStateInvalidated?.invoke()
        }
    }

    override fun onPlaybackError(message: String) {
        _statusMessage.value = message
        publishPlaybackState(core.getPlaybackState())
        onServiceStateInvalidated?.invoke()
    }

    override fun onPaletteUpdated(palette: ColorPalette) {
        _palette.value = palette
    }

    override fun onLyricsUpdated(lyrics: LyricsTrack) {
        _lyrics.value = lyrics
    }

    override fun onAccountsUpdated(payload: SyncedLibraryPayload) {
        _library.value = payload
    }

    override fun onDownloadsUpdated(status: ResolverStatus) {
        _resolverStatus.value = status
        _downloads.value = core.getDownloadedTracks()
    }
}
