pub mod audio;
pub mod metadata;
pub mod models;
pub mod sources;
pub mod visuals;

use std::fmt;
use std::path::PathBuf;
use std::sync::{Arc, Mutex, OnceLock};

use audio::dsp::{parse_autoeq_text, EqConfig, EqStateResponse};
use audio::engine::{AudioEngine, AudioEventSink};
use metadata::{read_track_metadata, scan_audio_folder};
use models::{
    AudioFrame, DownloadedTrackItem, LyricsTrack, PlaybackSnapshot, ResolverStatus,
    SyncedLibraryPayload, TrackInfo,
};
use sources::accounts::{
    fetch_spotify_oembed_thumb, is_placeholder_or_collage_cover, AccountsManager,
    DiscoveredSpotifyPlaylist,
};
use sources::cache::{AudioCacheManager, StreamPlayTarget};
use sources::dns::ResilientDnsResolver;
use sources::lyrics::{ensure_offline_lyrics, resolve_lyrics_for_track, LyricsCacheManager};
use sources::puller::{resolve_audio_stream, resolve_video_id};
use sources::search::{search_music, upgrade_artwork_url};
use visuals::colors::{ColorPalette, PaletteCache};

uniffi::setup_scaffolding!();

static RUNTIME: OnceLock<tokio::runtime::Runtime> = OnceLock::new();
static PLATFORM_BRIDGE: OnceLock<Arc<dyn PlatformBridge>> = OnceLock::new();

pub(crate) fn runtime() -> &'static tokio::runtime::Runtime {
    RUNTIME.get_or_init(|| {
        tokio::runtime::Builder::new_multi_thread()
            .enable_all()
            .thread_name("sonido-tokio")
            .build()
            .expect("Failed to create Sonido Tokio runtime")
    })
}

pub(crate) fn platform_bridge() -> Option<Arc<dyn PlatformBridge>> {
    PLATFORM_BRIDGE.get().cloned()
}

#[derive(Debug, uniffi::Error)]
pub enum SonidoError {
    Message { msg: String },
}

impl fmt::Display for SonidoError {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        match self {
            SonidoError::Message { msg } => f.write_str(msg),
        }
    }
}

impl std::error::Error for SonidoError {}

impl From<String> for SonidoError {
    fn from(msg: String) -> Self {
        Self::Message { msg }
    }
}

impl From<&str> for SonidoError {
    fn from(msg: &str) -> Self {
        Self::Message {
            msg: msg.to_string(),
        }
    }
}

#[uniffi::export(with_foreign)]
pub trait PlatformBridge: Send + Sync {
    fn open_url(&self, url: String);
    fn protect_secret(&self, plain: Vec<u8>) -> Option<Vec<u8>>;
    fn unprotect_secret(&self, cipher: Vec<u8>) -> Option<Vec<u8>>;
}

#[uniffi::export(with_foreign)]
pub trait SonidoEventListener: Send + Sync {
    fn on_audio_frame(&self, frame: AudioFrame);
    fn on_playback_ended(&self);
    fn on_playback_error(&self, message: String);
    fn on_palette_updated(&self, palette: ColorPalette);
    fn on_lyrics_updated(&self, lyrics: LyricsTrack);
    fn on_accounts_updated(&self, payload: SyncedLibraryPayload);
    fn on_downloads_updated(&self, status: ResolverStatus);
}

struct EngineSinkAdapter {
    listener: Arc<dyn SonidoEventListener>,
}

impl AudioEventSink for EngineSinkAdapter {
    fn on_audio_frame(&self, frame: AudioFrame) {
        self.listener.on_audio_frame(frame);
    }

    fn on_playback_ended(&self) {
        self.listener.on_playback_ended();
    }

    fn on_playback_error(&self, message: String) {
        self.listener.on_playback_error(message);
    }
}

#[derive(uniffi::Object)]
pub struct SonidoCore {
    engine: Arc<AudioEngine>,
    http: reqwest::Client,
    cache: Arc<AudioCacheManager>,
    lyrics_cache: Arc<LyricsCacheManager>,
    palette_cache: Arc<PaletteCache>,
    current_palette: Arc<Mutex<ColorPalette>>,
    current_lyrics: Arc<Mutex<Option<LyricsTrack>>>,
    lyrics_provider: Arc<Mutex<String>>,
    eq_config_path: PathBuf,
    accounts: Arc<AccountsManager>,
    listener: Arc<Mutex<Option<Arc<dyn SonidoEventListener>>>>,
}

#[uniffi::export(async_runtime = "tokio")]
impl SonidoCore {
    #[uniffi::constructor]
    pub fn new(
        data_dir: String,
        sample_rate: u32,
        bridge: Option<Arc<dyn PlatformBridge>>,
    ) -> Result<Self, SonidoError> {
        let _ = runtime();
        if let Some(b) = bridge {
            let _ = PLATFORM_BRIDGE.set(b);
        }

        let engine = Arc::new(AudioEngine::new(sample_rate).map_err(SonidoError::from)?);
        let http = reqwest::Client::builder()
            .dns_resolver(Arc::new(ResilientDnsResolver::new()))
            .connect_timeout(std::time::Duration::from_secs(10))
            .build()
            .map_err(|e| SonidoError::from(format!("Failed to build HTTP client: {e}")))?;

        let app_data = PathBuf::from(data_dir);
        let cache_dir = app_data.join("cache").join("audio");
        let lyrics_cache_dir = app_data.join("cache").join("lyrics");
        let eq_config_path = app_data.join("eq_config.json");

        let accounts = Arc::new(AccountsManager::new(app_data.join("accounts.dat")));

        if let Ok(raw) = std::fs::read_to_string(&eq_config_path) {
            if let Ok(saved_eq) = serde_json::from_str::<EqConfig>(&raw) {
                let _ = engine.set_eq_config(saved_eq);
            }
        }

        let cache = Arc::new(AudioCacheManager::new(cache_dir));

        Ok(Self {
            engine,
            http,
            cache,
            lyrics_cache: Arc::new(LyricsCacheManager::new(lyrics_cache_dir)),
            palette_cache: Arc::new(PaletteCache::new()),
            current_palette: Arc::new(Mutex::new(ColorPalette::default())),
            current_lyrics: Arc::new(Mutex::new(None)),
            lyrics_provider: Arc::new(Mutex::new(String::from("auto"))),
            eq_config_path,
            accounts,
            listener: Arc::new(Mutex::new(None)),
        })
    }

    pub fn set_event_listener(&self, listener: Option<Arc<dyn SonidoEventListener>>) {
        if let Ok(mut guard) = self.listener.lock() {
            *guard = listener.clone();
        }
        let sink = listener
            .map(|l| Arc::new(EngineSinkAdapter { listener: l }) as Arc<dyn AudioEventSink>);
        self.engine.set_event_sink(sink);
    }

    pub fn set_output_sample_rate(&self, sample_rate: u32) {
        self.engine.set_output_sample_rate(sample_rate);
    }

    /// Pulls `frame_count` stereo frames (length = frame_count * 2) through 64-bit AutoEQ + FFT.
    pub fn render_pcm_i16(&self, frame_count: u32) -> Vec<i16> {
        self.engine.render_pcm_i16(frame_count)
    }

    pub fn render_pcm_f32(&self, frame_count: u32) -> Vec<f32> {
        self.engine.render_pcm_f32(frame_count)
    }

    pub fn set_lyrics_provider(&self, provider: String) {
        if let Ok(mut guard) = self.lyrics_provider.lock() {
            *guard = if provider.trim().is_empty() {
                String::from("auto")
            } else {
                provider
            };
        }
    }

    pub fn get_lyrics_provider(&self) -> String {
        self.lyrics_provider
            .lock()
            .map(|g| g.clone())
            .unwrap_or_else(|_| String::from("auto"))
    }

    pub fn get_current_lyrics(&self) -> Option<LyricsTrack> {
        self.current_lyrics.lock().ok().and_then(|g| g.clone())
    }

    pub async fn fetch_lyrics(
        &self,
        track: TrackInfo,
        provider: Option<String>,
    ) -> Result<LyricsTrack, SonidoError> {
        let chosen = provider.unwrap_or_else(|| self.get_lyrics_provider());
        let http = self.http.clone();
        let lyrics_cache = Arc::clone(&self.lyrics_cache);
        let resolved = runtime()
            .spawn(async move {
                resolve_lyrics_for_track(&http, &lyrics_cache, &track, true, Some(chosen.as_str()))
                    .await
            })
            .await
            .map_err(|e| SonidoError::from(format!("Lyrics task failed: {e}")))?;

        if let Ok(mut guard) = self.current_lyrics.lock() {
            *guard = Some(resolved.clone());
        }
        if let Some(l) = self.current_listener() {
            l.on_lyrics_updated(resolved.clone());
        }
        Ok(resolved)
    }

    pub fn get_current_palette(&self) -> ColorPalette {
        self.current_palette
            .lock()
            .map(|g| g.clone())
            .unwrap_or_default()
    }

    pub async fn extract_palette_for_track(&self, track: TrackInfo) -> ColorPalette {
        let http = self.http.clone();
        let palette_cache = Arc::clone(&self.palette_cache);
        let palette = runtime()
            .spawn(async move { palette_cache.palette_for_track(&http, &track).await })
            .await
            .unwrap_or_default();
        if let Ok(mut guard) = self.current_palette.lock() {
            *guard = palette.clone();
        }
        if let Some(l) = self.current_listener() {
            l.on_palette_updated(palette.clone());
        }
        palette
    }

    pub fn get_eq_state(&self) -> EqStateResponse {
        self.engine.get_eq_state()
    }

    pub fn set_eq_config(&self, config: EqConfig) -> EqStateResponse {
        let res = self.engine.set_eq_config(config);
        persist_eq_config(&self.eq_config_path, &res.config);
        res
    }

    pub fn select_eq_preset(&self, preset: String) -> EqStateResponse {
        let current = self.engine.get_eq_state().config;
        let mut next = EqConfig::from_preset(&preset);
        next.enabled = current.enabled;
        next.auto_preamp = current.auto_preamp;
        let res = self.engine.set_eq_config(next);
        persist_eq_config(&self.eq_config_path, &res.config);
        res
    }

    pub fn import_autoeq_text(
        &self,
        name: Option<String>,
        text: String,
    ) -> Result<EqStateResponse, SonidoError> {
        let cfg = parse_autoeq_text(name, &text).map_err(SonidoError::from)?;
        let res = self.engine.set_eq_config(cfg);
        persist_eq_config(&self.eq_config_path, &res.config);
        Ok(res)
    }

    pub fn scan_files(&self, paths: Vec<String>) -> Vec<TrackInfo> {
        paths
            .into_iter()
            .filter_map(|p| read_track_metadata(&PathBuf::from(p)).ok())
            .collect()
    }

    pub fn scan_folder(&self, path: String) -> Vec<TrackInfo> {
        scan_audio_folder(&PathBuf::from(path))
    }

    pub async fn search_songs(
        &self,
        query: String,
        source: Option<String>,
    ) -> Result<Vec<TrackInfo>, SonidoError> {
        let http = self.http.clone();
        let accounts = Arc::clone(&self.accounts);
        let cache = Arc::clone(&self.cache);
        let mode = source.unwrap_or_else(|| String::from("ytm"));

        let mut results = runtime()
            .spawn(async move {
                match mode.as_str() {
                    "spotify" => accounts.search_spotify(&http, &query).await,
                    "all" if accounts.is_spotify_connected() => {
                        let (ytm_res, sp_res) = tokio::join!(
                            search_music(&http, &query),
                            accounts.search_spotify(&http, &query)
                        );
                        let ytm = ytm_res.unwrap_or_default();
                        let sp = sp_res.unwrap_or_default();
                        let mut combined = Vec::with_capacity(ytm.len() + sp.len());
                        let max_len = ytm.len().max(sp.len());
                        for i in 0..max_len {
                            if let Some(t) = ytm.get(i) {
                                combined.push(t.clone());
                            }
                            if let Some(t) = sp.get(i) {
                                combined.push(t.clone());
                            }
                        }
                        Ok(combined)
                    }
                    _ => search_music(&http, &query).await,
                }
            })
            .await
            .map_err(|e| SonidoError::from(format!("Search task failed: {e}")))?
            .map_err(SonidoError::from)?;

        mark_cached_flags(&cache, &mut results);
        Ok(results)
    }

    pub fn get_accounts_library(&self) -> SyncedLibraryPayload {
        let mut payload = self.accounts.payload();
        mark_payload_cached(&self.cache, &mut payload);
        payload
    }

    pub async fn sync_accounts_library(&self) -> Result<SyncedLibraryPayload, SonidoError> {
        let accounts = Arc::clone(&self.accounts);
        let http = self.http.clone();
        let mut payload = runtime()
            .spawn(async move { accounts.sync_all(&http).await })
            .await
            .map_err(|e| SonidoError::from(format!("Sync task failed: {e}")))?;
        mark_payload_cached(&self.cache, &mut payload);
        self.emit_accounts_updated(&payload);
        Ok(payload)
    }

    pub async fn refresh_taste_recommendations(&self) -> Result<SyncedLibraryPayload, SonidoError> {
        let accounts = Arc::clone(&self.accounts);
        let http = self.http.clone();
        let mut payload = runtime()
            .spawn(async move { accounts.refresh_taste_recommendations(&http).await })
            .await
            .map_err(|e| SonidoError::from(format!("Refresh taste failed: {e}")))?;
        mark_payload_cached(&self.cache, &mut payload);
        self.emit_accounts_updated(&payload);
        Ok(payload)
    }

    pub async fn get_autoplay_recommendations(
        &self,
        seed_track: TrackInfo,
        exclude_ids: Vec<String>,
        exclude_keys: Vec<String>,
        limit: Option<u32>,
    ) -> Result<Vec<TrackInfo>, SonidoError> {
        let accounts = Arc::clone(&self.accounts);
        let http = self.http.clone();
        let lim = limit.unwrap_or(6) as usize;
        let mut tracks = runtime()
            .spawn(async move {
                accounts
                    .autoplay_recommendations(&http, &seed_track, &exclude_ids, &exclude_keys, lim)
                    .await
            })
            .await
            .map_err(|e| SonidoError::from(format!("Autoplay task failed: {e}")))?;
        mark_cached_flags(&self.cache, &mut tracks);
        Ok(tracks)
    }

    pub fn set_spotify_client_id(&self, client_id: String) -> SyncedLibraryPayload {
        let payload = self.accounts.set_spotify_client_id(client_id);
        self.emit_accounts_updated(&payload);
        payload
    }

    pub async fn connect_spotify_account(
        &self,
        client_id: Option<String>,
    ) -> Result<SyncedLibraryPayload, SonidoError> {
        let accounts = Arc::clone(&self.accounts);
        let http = self.http.clone();
        let mut payload = runtime()
            .spawn(async move { accounts.connect_spotify_pkce(&http, client_id).await })
            .await
            .map_err(|e| SonidoError::from(format!("Spotify connect task failed: {e}")))?
            .map_err(SonidoError::from)?;
        mark_payload_cached(&self.cache, &mut payload);
        self.emit_accounts_updated(&payload);
        Ok(payload)
    }

    pub fn disconnect_spotify_account(&self) -> SyncedLibraryPayload {
        let payload = self.accounts.disconnect_spotify();
        self.emit_accounts_updated(&payload);
        payload
    }

    pub async fn connect_spotify_cookie(
        &self,
        cookies: String,
    ) -> Result<SyncedLibraryPayload, SonidoError> {
        let accounts = Arc::clone(&self.accounts);
        let http = self.http.clone();
        let mut payload = runtime()
            .spawn(async move { accounts.connect_spotify_cookie(&http, &cookies).await })
            .await
            .map_err(|e| SonidoError::from(format!("Spotify cookie task failed: {e}")))?
            .map_err(SonidoError::from)?;
        mark_payload_cached(&self.cache, &mut payload);
        self.emit_accounts_updated(&payload);
        Ok(payload)
    }

    pub async fn connect_spotify_web_session(
        &self,
        sp_dc: String,
        access_token: String,
        client_token: Option<String>,
        expires_at_ms: Option<u64>,
        display_name_hint: Option<String>,
        avatar_hint: Option<String>,
        discovered_playlists: Vec<DiscoveredSpotifyPlaylist>,
    ) -> Result<SyncedLibraryPayload, SonidoError> {
        let accounts = Arc::clone(&self.accounts);
        let http = self.http.clone();
        let mut payload = runtime()
            .spawn(async move {
                accounts
                    .connect_spotify_web_session(
                        &http,
                        sp_dc,
                        access_token,
                        client_token,
                        expires_at_ms,
                        display_name_hint,
                        avatar_hint,
                        discovered_playlists,
                    )
                    .await
            })
            .await
            .map_err(|e| SonidoError::from(format!("Spotify web session task failed: {e}")))?
            .map_err(SonidoError::from)?;
        mark_payload_cached(&self.cache, &mut payload);
        self.emit_accounts_updated(&payload);
        Ok(payload)
    }

    pub async fn import_spotify_link(
        &self,
        url: String,
    ) -> Result<SyncedLibraryPayload, SonidoError> {
        let accounts = Arc::clone(&self.accounts);
        let http = self.http.clone();
        let mut payload = runtime()
            .spawn(async move { accounts.import_spotify_link(&http, &url).await })
            .await
            .map_err(|e| SonidoError::from(format!("Spotify import task failed: {e}")))?
            .map_err(SonidoError::from)?;
        mark_payload_cached(&self.cache, &mut payload);
        self.emit_accounts_updated(&payload);
        Ok(payload)
    }

    pub async fn import_youtube_link(
        &self,
        url: String,
    ) -> Result<SyncedLibraryPayload, SonidoError> {
        let accounts = Arc::clone(&self.accounts);
        let http = self.http.clone();
        let mut payload = runtime()
            .spawn(async move { accounts.import_youtube_link(&http, &url).await })
            .await
            .map_err(|e| SonidoError::from(format!("YouTube import task failed: {e}")))?
            .map_err(SonidoError::from)?;
        mark_payload_cached(&self.cache, &mut payload);
        self.emit_accounts_updated(&payload);
        Ok(payload)
    }

    pub async fn import_playlist_link(
        &self,
        url: String,
    ) -> Result<SyncedLibraryPayload, SonidoError> {
        let accounts = Arc::clone(&self.accounts);
        let http = self.http.clone();
        let mut payload = runtime()
            .spawn(async move { accounts.import_playlist_link(&http, &url).await })
            .await
            .map_err(|e| SonidoError::from(format!("Playlist import task failed: {e}")))?
            .map_err(SonidoError::from)?;
        mark_payload_cached(&self.cache, &mut payload);
        self.emit_accounts_updated(&payload);
        Ok(payload)
    }

    pub fn remove_imported_playlist(
        &self,
        provider: String,
        playlist_id: String,
    ) -> SyncedLibraryPayload {
        let mut payload = self
            .accounts
            .remove_imported_playlist(&provider, &playlist_id);
        mark_payload_cached(&self.cache, &mut payload);
        self.emit_accounts_updated(&payload);
        payload
    }

    pub async fn connect_ytm_cookies(
        &self,
        cookies: String,
    ) -> Result<SyncedLibraryPayload, SonidoError> {
        let accounts = Arc::clone(&self.accounts);
        let http = self.http.clone();
        let mut payload = runtime()
            .spawn(async move { accounts.connect_youtube_music_cookies(&http, &cookies).await })
            .await
            .map_err(|e| SonidoError::from(format!("YTM connect task failed: {e}")))?
            .map_err(SonidoError::from)?;
        mark_payload_cached(&self.cache, &mut payload);
        self.emit_accounts_updated(&payload);
        Ok(payload)
    }

    pub fn disconnect_ytm_account(&self) -> SyncedLibraryPayload {
        let payload = self.accounts.disconnect_youtube_music();
        self.emit_accounts_updated(&payload);
        payload
    }

    pub async fn get_playlist_tracks(
        &self,
        provider: String,
        playlist_id: String,
    ) -> Result<Vec<TrackInfo>, SonidoError> {
        let accounts = Arc::clone(&self.accounts);
        let http = self.http.clone();
        let mut tracks = runtime()
            .spawn(async move {
                accounts
                    .fetch_playlist_tracks(&http, &provider, &playlist_id)
                    .await
            })
            .await
            .map_err(|e| SonidoError::from(format!("Playlist task failed: {e}")))?
            .map_err(SonidoError::from)?;
        mark_cached_flags(&self.cache, &mut tracks);
        Ok(tracks)
    }

    pub async fn play_track(&self, mut track: TrackInfo) -> Result<PlaybackSnapshot, SonidoError> {
        track.cover_url = track.cover_url.map(|u| upgrade_artwork_url(&u));
        let keep_key = track.source_id.clone();
        self.cache.cancel_inflight_except(keep_key.as_deref());
        self.engine.prepare_track_switch(track.clone());

        if track.is_demo || track.source == "demo" {
            return Err(SonidoError::from("Demo playback has been disabled."));
        }

        if track.source == "local" {
            let pb = PathBuf::from(&track.path);
            let fresh_meta = read_track_metadata(&pb).map_err(SonidoError::from)?;
            self.spawn_palette_refresh(fresh_meta.clone());
            self.spawn_lyrics_refresh(fresh_meta.clone());
            return self
                .engine
                .load_and_play_file(pb, fresh_meta)
                .map_err(SonidoError::from);
        }

        if let Some((_dl_key, cached_path, saved_meta)) = self.cache.find_downloaded_track(&track)
        {
            track.cached = true;
            if track.cover_url.is_none() {
                track.cover_url = saved_meta.and_then(|m| m.cover_url);
            }
            self.spawn_palette_refresh(track.clone());
            self.spawn_lyrics_refresh(track.clone());
            return self
                .engine
                .load_and_play_file(cached_path, track)
                .map_err(SonidoError::from);
        }

        let http = self.http.clone();
        let cache = Arc::clone(&self.cache);
        let engine = Arc::clone(&self.engine);

        let prepared = runtime()
            .spawn(async move {
                if track.source == "spotify"
                    && is_placeholder_or_collage_cover(track.cover_url.as_deref(), None)
                {
                    if let Some(sp_id) = track.source_id.as_deref().filter(|s| !s.is_empty()) {
                        if let Some(real_cover) = fetch_spotify_oembed_thumb(&http, sp_id).await {
                            track.cover_url = Some(real_cover);
                        }
                    }
                }

                let video_id = resolve_video_id(&http, &track).await?;
                track.source_id = Some(video_id.clone());

                if let Some(cached_path) = cache.get_cached_path(&video_id) {
                    track.cached = true;
                    return Ok((track, Some(cached_path), None));
                }

                let resolved = resolve_audio_stream(&http, &track).await?;
                let target = cache
                    .start_or_attach_with_options(
                        &http,
                        &resolved.video_id,
                        &resolved,
                        Some(track.clone()),
                        false,
                    )
                    .await?;
                Ok::<_, String>((track, None, Some((target, resolved.ext))))
            })
            .await
            .map_err(|e| SonidoError::from(format!("Playback task failed: {e}")))?
            .map_err(SonidoError::from)?;

        let (mut track, direct_cached, stream_opt) = prepared;
        if let Some(cached_path) = direct_cached {
            self.spawn_palette_refresh(track.clone());
            self.spawn_lyrics_refresh(track.clone());
            return engine
                .load_and_play_file(cached_path, track)
                .map_err(SonidoError::from);
        }

        let (target, ext) =
            stream_opt.ok_or_else(|| SonidoError::from("Missing stream target"))?;
        match target {
            StreamPlayTarget::CachedFile(path) => {
                track.cached = true;
                self.spawn_palette_refresh(track.clone());
                self.spawn_lyrics_refresh(track.clone());
                engine
                    .load_and_play_file(path, track)
                    .map_err(SonidoError::from)
            }
            StreamPlayTarget::Progressive(prog_source) => {
                track.cached = self.cache.is_track_downloaded(&track);
                let final_path = prog_source.final_path();
                self.spawn_palette_refresh(track.clone());
                self.spawn_lyrics_refresh(track.clone());
                engine
                    .load_and_play_stream(Box::new(prog_source), ext, Some(final_path), track)
                    .map_err(SonidoError::from)
            }
        }
    }

    pub async fn prefetch_track(&self, track: TrackInfo) -> Result<(), SonidoError> {
        if track.is_demo || track.source == "local" || self.cache.is_track_downloaded(&track) {
            return Ok(());
        }
        let http = self.http.clone();
        let cache = Arc::clone(&self.cache);
        runtime()
            .spawn(async move {
                let video_id = resolve_video_id(&http, &track).await?;
                if cache.get_cached_path(&video_id).is_some() {
                    return Ok(());
                }
                let mut track_with_id = track;
                track_with_id.source_id = Some(video_id);
                let resolved = resolve_audio_stream(&http, &track_with_id).await?;
                let _ = cache
                    .start_or_attach_with_options(
                        &http,
                        &resolved.video_id,
                        &resolved,
                        Some(track_with_id),
                        false,
                    )
                    .await?;
                Ok::<(), String>(())
            })
            .await
            .map_err(|e| SonidoError::from(format!("Prefetch task failed: {e}")))?
            .map_err(SonidoError::from)
    }

    pub fn play_file(&self, path: String) -> Result<PlaybackSnapshot, SonidoError> {
        let pb = PathBuf::from(&path);
        let track = read_track_metadata(&pb).map_err(SonidoError::from)?;
        self.spawn_palette_refresh(track.clone());
        self.spawn_lyrics_refresh(track.clone());
        self.engine
            .load_and_play_file(pb, track)
            .map_err(SonidoError::from)
    }

    pub fn toggle_play_pause(&self) -> PlaybackSnapshot {
        self.engine.toggle_play_pause()
    }

    pub fn set_playing(&self, playing: bool) -> PlaybackSnapshot {
        self.engine.set_playing(playing)
    }

    pub fn seek_to(&self, position_ms: u64) -> Result<PlaybackSnapshot, SonidoError> {
        self.engine.seek_to(position_ms).map_err(SonidoError::from)
    }

    pub fn set_volume(&self, volume: f32) -> PlaybackSnapshot {
        self.engine.set_volume(volume)
    }

    pub fn stop_playback(&self) -> PlaybackSnapshot {
        self.engine.stop()
    }

    pub fn get_playback_state(&self) -> PlaybackSnapshot {
        self.engine.snapshot()
    }

    pub fn get_resolver_status(&self) -> ResolverStatus {
        self.resolver_status()
    }

    pub fn get_downloaded_tracks(&self) -> Vec<DownloadedTrackItem> {
        let mut items = self.cache.list_downloaded_tracks();
        for item in &mut items {
            item.lyrics_sync_mode = self.lyrics_cache.cached_sync_mode(&item.track);
        }
        items
    }

    pub async fn download_track(&self, mut track: TrackInfo) -> Result<ResolverStatus, SonidoError> {
        let http = self.http.clone();
        let cache = Arc::clone(&self.cache);
        let lyrics_cache = Arc::clone(&self.lyrics_cache);
        if track.is_demo || track.source == "local" {
            if track.source == "local" {
                let _ = runtime()
                    .spawn(async move {
                        ensure_offline_lyrics(&http, &lyrics_cache, &track).await;
                    })
                    .await;
            }
            return Ok(self.resolver_status());
        }
        let already_cached = self.cache.is_track_downloaded(&track);
        runtime()
            .spawn(async move {
                if !already_cached {
                    if track.source == "spotify"
                        && is_placeholder_or_collage_cover(track.cover_url.as_deref(), None)
                    {
                        if let Some(sp_id) = track.source_id.as_deref().filter(|s| !s.is_empty()) {
                            if let Some(real_cover) = fetch_spotify_oembed_thumb(&http, sp_id).await {
                                track.cover_url = Some(real_cover);
                            }
                        }
                    }
                    let resolved = resolve_audio_stream(&http, &track).await?;
                    if track.source != "spotify" {
                        track.source_id = Some(resolved.video_id.clone());
                    }
                    match cache
                        .start_or_attach_with_options(
                            &http,
                            &resolved.video_id,
                            &resolved,
                            Some(track.clone()),
                            true,
                        )
                        .await?
                    {
                        StreamPlayTarget::CachedFile(_) => {}
                        StreamPlayTarget::Progressive(prog) => {
                            cache
                                .wait_until_download_finished(&resolved.video_id, &prog)
                                .await?;
                        }
                    }
                }
                ensure_offline_lyrics(&http, &lyrics_cache, &track).await;
                Ok::<(), String>(())
            })
            .await
            .map_err(|e| SonidoError::from(format!("Download task failed: {e}")))?
            .map_err(SonidoError::from)?;

        let status = self.resolver_status();
        self.emit_downloads_updated(&status);
        Ok(status)
    }

    pub fn remove_downloaded_track(&self, key: String) -> Result<ResolverStatus, SonidoError> {
        self.cache.remove_entry(&key).map_err(SonidoError::from)?;
        let status = self.resolver_status();
        self.emit_downloads_updated(&status);
        Ok(status)
    }

    pub fn set_download_config(
        &self,
        max_bytes: Option<u64>,
        auto_cache_plays: Option<u32>,
    ) -> ResolverStatus {
        let active_key = self
            .engine
            .snapshot()
            .current_track
            .and_then(|t| t.source_id);
        self.cache
            .set_config(max_bytes, auto_cache_plays, active_key.as_deref());
        let status = self.resolver_status();
        self.emit_downloads_updated(&status);
        status
    }

    pub fn record_track_listen(&self, track: TrackInfo, listened_ms: u64) -> bool {
        if track.is_demo || track.source == "local" {
            return false;
        }
        let active_sid = self
            .engine
            .snapshot()
            .current_track
            .filter(|ct| ct.id == track.id)
            .and_then(|ct| ct.source_id);
        let key = active_sid
            .or_else(|| self.cache.find_downloaded_track(&track).map(|(k, _, _)| k))
            .or_else(|| track.source_id.clone())
            .unwrap_or_else(|| track.id.clone());

        let promoted = self
            .cache
            .record_qualified_listen(&key, Some(&track), listened_ms);
        if promoted {
            let status = self.resolver_status();
            self.emit_downloads_updated(&status);
        }
        promoted
    }

    pub fn clear_audio_cache(&self) -> Result<ResolverStatus, SonidoError> {
        self.cache.clear().map_err(SonidoError::from)?;
        let status = self.resolver_status();
        self.emit_downloads_updated(&status);
        Ok(status)
    }
}

impl SonidoCore {
    fn current_listener(&self) -> Option<Arc<dyn SonidoEventListener>> {
        self.listener.lock().ok().and_then(|g| g.clone())
    }

    fn resolver_status(&self) -> ResolverStatus {
        let (cache_bytes, cache_files, cache_limit_bytes, auto_cache_plays) = self.cache.stats();
        ResolverStatus {
            direct_streamer: String::from("Native Rust InnerTube + Piped"),
            cache_bytes,
            cache_files: cache_files as u32,
            cache_limit_bytes,
            auto_cache_plays,
        }
    }

    fn emit_accounts_updated(&self, payload: &SyncedLibraryPayload) {
        if let Some(l) = self.current_listener() {
            l.on_accounts_updated(payload.clone());
        }
    }

    fn emit_downloads_updated(&self, status: &ResolverStatus) {
        if let Some(l) = self.current_listener() {
            l.on_downloads_updated(status.clone());
        }
    }

    fn spawn_palette_refresh(&self, track: TrackInfo) {
        let http = self.http.clone();
        let palette_cache = Arc::clone(&self.palette_cache);
        let current_palette = Arc::clone(&self.current_palette);
        let listener = Arc::clone(&self.listener);

        runtime().spawn(async move {
            let palette = palette_cache.palette_for_track(&http, &track).await;
            if let Ok(mut guard) = current_palette.lock() {
                *guard = palette.clone();
            }
            if let Ok(guard) = listener.lock() {
                if let Some(ref l) = *guard {
                    l.on_palette_updated(palette);
                }
            }
        });
    }

    fn spawn_lyrics_refresh(&self, track: TrackInfo) {
        let http = self.http.clone();
        let lyrics_cache = Arc::clone(&self.lyrics_cache);
        let current_lyrics = Arc::clone(&self.current_lyrics);
        let engine = Arc::clone(&self.engine);
        let listener = Arc::clone(&self.listener);
        let provider = self.get_lyrics_provider();

        runtime().spawn(async move {
            let resolved =
                resolve_lyrics_for_track(&http, &lyrics_cache, &track, false, Some(provider.as_str()))
                    .await;
            let still_current = engine
                .snapshot()
                .current_track
                .map(|t| t.id == track.id)
                .unwrap_or(true);
            if !still_current {
                return;
            }
            if let Ok(mut guard) = current_lyrics.lock() {
                *guard = Some(resolved.clone());
            }
            if let Ok(guard) = listener.lock() {
                if let Some(ref l) = *guard {
                    l.on_lyrics_updated(resolved);
                }
            }
        });
    }
}

fn mark_cached_flags(cache: &AudioCacheManager, tracks: &mut [TrackInfo]) {
    for track in tracks {
        track.cached = cache.is_track_downloaded(track);
    }
}

fn mark_payload_cached(cache: &AudioCacheManager, payload: &mut SyncedLibraryPayload) {
    mark_cached_flags(cache, &mut payload.home_picks);
    mark_cached_flags(cache, &mut payload.taste_picks);
}

fn persist_eq_config(path: &PathBuf, config: &EqConfig) {
    if let Some(parent) = path.parent() {
        let _ = std::fs::create_dir_all(parent);
    }
    if let Ok(json) = serde_json::to_string_pretty(config) {
        let _ = std::fs::write(path, json);
    }
}
