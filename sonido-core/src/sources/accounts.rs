use std::collections::HashSet;
use std::io::{Read, Write};
use std::net::TcpListener;
use std::path::PathBuf;
use std::sync::Mutex;
use std::time::{Duration, SystemTime, UNIX_EPOCH};

use base64::engine::general_purpose::{STANDARD, URL_SAFE_NO_PAD};
use base64::Engine as _;
use futures_util::stream::{self, StreamExt};
use serde::{Deserialize, Serialize};
use serde_json::{json, Value};

use crate::models::{
    AccountProviderStatus, AccountsSummary, PlaylistSummary, SyncedLibraryPayload, TrackInfo,
};
use crate::sources::search::{search_ytm_innertube, upgrade_artwork_url};

pub const SPOTIFY_REDIRECT_URI: &str = "http://127.0.0.1:43821/callback";
pub const SPOTIFY_CALLBACK_ADDR: &str = "127.0.0.1:43821";
const SPOTIFY_SCOPES: &str =
    "user-read-private user-library-read playlist-read-private playlist-read-collaborative user-read-recently-played";

const YTM_CLIENT_NAME: &str = "WEB_REMIX";
const YTM_CLIENT_VERSION: &str = "1.20241127.01.00";
const YTM_ORIGIN: &str = "https://music.youtube.com";
const BROWSER_UA: &str =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";

#[derive(Debug, Clone, Serialize, Deserialize, Default)]
#[serde(rename_all = "camelCase")]
struct SpotifySession {
    access_token: String,
    refresh_token: String,
    expires_at_ms: u64,
    #[serde(default)]
    auth_mode: String, // "oauth" | "web"
    #[serde(default)]
    sp_dc: Option<String>,
    #[serde(default)]
    client_token: Option<String>,
    display_name: Option<String>,
    handle: Option<String>,
    avatar_url: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize, Default)]
#[serde(rename_all = "camelCase")]
struct YtmSession {
    cookie_header: String,
    sapisid: String,
    display_name: Option<String>,
    handle: Option<String>,
    avatar_url: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize, Default, uniffi::Record)]
#[serde(rename_all = "camelCase")]
pub struct DiscoveredSpotifyPlaylist {
    pub id: String,
    pub title: String,
    pub cover_url: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize, Default)]
#[serde(rename_all = "camelCase")]
pub struct ImportedPlaylist {
    id: String,
    kind: String, // "playlist" | "album" | "track"
    title: String,
    subtitle: Option<String>,
    cover_url: Option<String>,
    tracks: Vec<TrackInfo>,
}

pub type ImportedSpotifyPlaylist = ImportedPlaylist;

#[derive(Debug, Clone, Serialize, Deserialize, Default)]
#[serde(rename_all = "camelCase")]
struct StoredAccounts {
    #[serde(default)]
    spotify_client_id: String,
    #[serde(default)]
    spotify: Option<SpotifySession>,
    #[serde(default)]
    youtube_music: Option<YtmSession>,
    #[serde(default)]
    imported_spotify_playlists: Vec<ImportedPlaylist>,
    #[serde(default)]
    imported_ytm_playlists: Vec<ImportedPlaylist>,
}

#[derive(Debug, Default)]
struct RuntimeLibraryState {
    stored: StoredAccounts,
    ytm_status: AccountProviderStatus,
    spotify_status: AccountProviderStatus,
    playlists: Vec<PlaylistSummary>,
    home_picks: Vec<TrackInfo>,
    taste_picks: Vec<TrackInfo>,
    spotify_rate_limited_until_ms: u64,
}

pub struct AccountsManager {
    store_path: PathBuf,
    state: Mutex<RuntimeLibraryState>,
    oauth_lock: tokio::sync::Mutex<()>,
}

impl AccountsManager {
    pub fn new(store_path: PathBuf) -> Self {
        let stored = load_stored_accounts(&store_path).unwrap_or_default();
        let mut runtime = RuntimeLibraryState {
            stored: stored.clone(),
            ..Default::default()
        };
        if let Some(ref ytm) = stored.youtube_music {
            runtime.ytm_status = AccountProviderStatus {
                connected: true,
                display_name: ytm.display_name.clone(),
                handle: ytm.handle.clone(),
                avatar_url: ytm.avatar_url.clone(),
                ..Default::default()
            };
        }
        let mut init_playlists = Vec::new();
        let mut init_picks = Vec::new();
        append_imported_playlists(&stored.imported_spotify_playlists, "spotify", &mut init_playlists, &mut init_picks);
        append_imported_playlists(&stored.imported_ytm_playlists, "ytm", &mut init_playlists, &mut init_picks);

        let imp_sp_count = stored.imported_spotify_playlists.len() as u32;
        let imp_ytm_count = stored.imported_ytm_playlists.len() as u32;
        if imp_ytm_count > 0 {
            runtime.ytm_status.playlist_count += imp_ytm_count;
        }
        if let Some(ref sp) = stored.spotify {
            runtime.spotify_status = AccountProviderStatus {
                connected: true,
                display_name: sp.display_name.clone(),
                handle: sp.handle.clone(),
                avatar_url: sp.avatar_url.clone(),
                playlist_count: imp_sp_count,
                ..Default::default()
            };
        } else if imp_sp_count > 0 {
            runtime.spotify_status.playlist_count = imp_sp_count;
        }
        runtime.playlists = init_playlists;
        runtime.home_picks = init_picks;
        Self {
            store_path,
            state: Mutex::new(runtime),
            oauth_lock: tokio::sync::Mutex::new(()),
        }
    }

    pub fn payload(&self) -> SyncedLibraryPayload {
        let guard = self.state.lock().unwrap_or_else(|e| e.into_inner());
        SyncedLibraryPayload {
            accounts: AccountsSummary {
                youtube_music: guard.ytm_status.clone(),
                spotify: guard.spotify_status.clone(),
                spotify_client_id: guard.stored.spotify_client_id.clone(),
                spotify_redirect_uri: String::from(SPOTIFY_REDIRECT_URI),
            },
            playlists: guard.playlists.clone(),
            home_picks: guard.home_picks.clone(),
            taste_picks: guard.taste_picks.clone(),
        }
    }

    pub fn set_spotify_client_id(&self, client_id: String) -> SyncedLibraryPayload {
        let trimmed = client_id.trim().to_string();
        {
            let mut guard = self.state.lock().unwrap_or_else(|e| e.into_inner());
            guard.stored.spotify_client_id = trimmed;
            let _ = save_stored_accounts(&self.store_path, &guard.stored);
        }
        self.payload()
    }

    pub fn is_ytm_connected(&self) -> bool {
        self.state
            .lock()
            .map(|g| g.stored.youtube_music.is_some())
            .unwrap_or(false)
    }

    pub fn is_spotify_connected(&self) -> bool {
        self.state
            .lock()
            .map(|g| g.stored.spotify.is_some() || !g.stored.imported_spotify_playlists.is_empty())
            .unwrap_or(false)
    }

    pub fn disconnect_youtube_music(&self) -> SyncedLibraryPayload {
        {
            let mut guard = self.state.lock().unwrap_or_else(|e| e.into_inner());
            guard.stored.youtube_music = None;
            guard.ytm_status = AccountProviderStatus::default();
            guard.ytm_status.playlist_count = guard.stored.imported_ytm_playlists.len() as u32;
            guard.playlists.retain(|p| p.provider != "ytm" || p.id.starts_with("imported:"));
            guard.home_picks.retain(|t| t.source != "ytm");
            let _ = save_stored_accounts(&self.store_path, &guard.stored);
        }
        self.payload()
    }

    pub fn remove_imported_playlist(&self, provider: &str, playlist_id: &str) -> SyncedLibraryPayload {
        let raw_id = playlist_id.strip_prefix("imported:").unwrap_or(playlist_id);
        {
            let mut guard = self.state.lock().unwrap_or_else(|e| e.into_inner());
            match provider {
                "spotify" => {
                    guard.stored.imported_spotify_playlists.retain(|p| p.id != raw_id);
                }
                "ytm" | "youtube" => {
                    guard.stored.imported_ytm_playlists.retain(|p| p.id != raw_id);
                }
                _ => {}
            }
            let target_id = format!("imported:{raw_id}");
            guard.playlists.retain(|p| !(p.provider == provider && p.id == target_id));
            let _ = save_stored_accounts(&self.store_path, &guard.stored);
        }
        self.payload()
    }

    pub fn disconnect_spotify(&self) -> SyncedLibraryPayload {
        {
            let mut guard = self.state.lock().unwrap_or_else(|e| e.into_inner());
            guard.stored.spotify = None;
            guard.stored.imported_spotify_playlists.clear();
            guard.spotify_status = AccountProviderStatus::default();
            guard.playlists.retain(|p| p.provider != "spotify");
            guard.home_picks.retain(|t| t.source != "spotify");
            let _ = save_stored_accounts(&self.store_path, &guard.stored);
        }
        self.payload()
    }

    pub async fn connect_youtube_music_cookies(
        &self,
        client: &reqwest::Client,
        raw_cookies: &str,
    ) -> Result<SyncedLibraryPayload, String> {
        let cookie_header = normalize_cookie_input(raw_cookies)?;
        let sapisid = extract_sapisid(&cookie_header).ok_or_else(|| {
            String::from(
                "Missing YouTube Music auth cookie (SAPISID / __Secure-3PAPISID). Make sure you are signed into music.youtube.com.",
            )
        })?;

        let (display_name, handle, avatar_url) =
            verify_ytm_account(client, &cookie_header, &sapisid).await?;

        let session = YtmSession {
            cookie_header,
            sapisid,
            display_name: display_name.clone(),
            handle: handle.clone(),
            avatar_url: avatar_url.clone(),
        };

        {
            let mut guard = self.state.lock().unwrap_or_else(|e| e.into_inner());
            guard.stored.youtube_music = Some(session);
            guard.ytm_status = AccountProviderStatus {
                connected: true,
                display_name,
                handle,
                avatar_url,
                last_error: None,
                ..Default::default()
            };
            let _ = save_stored_accounts(&self.store_path, &guard.stored);
        }

        self.sync_all(client).await;
        Ok(self.payload())
    }

    pub async fn connect_spotify_pkce(
        &self,
        client: &reqwest::Client,
        client_id: Option<String>,
    ) -> Result<SyncedLibraryPayload, String> {
        let _guard = self.oauth_lock.lock().await;

        let effective_client_id = {
            let mut guard = self.state.lock().unwrap_or_else(|e| e.into_inner());
            if let Some(cid) = client_id {
                let t = cid.trim().to_string();
                if !t.is_empty() {
                    guard.stored.spotify_client_id = t;
                    let _ = save_stored_accounts(&self.store_path, &guard.stored);
                }
            }
            guard.stored.spotify_client_id.clone()
        };

        if effective_client_id.is_empty() {
            return Err(format!(
                "Enter your Spotify App Client ID first (create a free app at developer.spotify.com with Redirect URI: {SPOTIFY_REDIRECT_URI})."
            ));
        }

        let verifier_bytes = generate_random_bytes(48);
        let code_verifier = URL_SAFE_NO_PAD.encode(verifier_bytes);
        let code_challenge = URL_SAFE_NO_PAD.encode(sha256_digest(code_verifier.as_bytes()));
        let state_nonce = URL_SAFE_NO_PAD.encode(generate_random_bytes(16));

        let listener = TcpListener::bind(SPOTIFY_CALLBACK_ADDR).map_err(|e| {
            format!(
                "Could not open local OAuth callback port ({SPOTIFY_CALLBACK_ADDR}): {e}. Close any previous login attempt and retry."
            )
        })?;
        listener
            .set_nonblocking(true)
            .map_err(|e| format!("Failed configuring OAuth listener: {e}"))?;

        let auth_url = format!(
            "https://accounts.spotify.com/authorize?client_id={}&response_type=code&redirect_uri={}&code_challenge_method=S256&code_challenge={}&state={}&scope={}",
            url_encode(&effective_client_id),
            url_encode(SPOTIFY_REDIRECT_URI),
            url_encode(&code_challenge),
            url_encode(&state_nonce),
            url_encode(SPOTIFY_SCOPES),
        );

        open_external_url(&auth_url)?;

        let expected_state = state_nonce.clone();
        let code = tokio::task::spawn_blocking(move || wait_for_spotify_callback(listener, &expected_state))
            .await
            .map_err(|e| format!("Spotify login task failed: {e}"))??;

        let token_res = client
            .post("https://accounts.spotify.com/api/token")
            .form(&[
                ("client_id", effective_client_id.as_str()),
                ("grant_type", "authorization_code"),
                ("code", code.as_str()),
                ("redirect_uri", SPOTIFY_REDIRECT_URI),
                ("code_verifier", code_verifier.as_str()),
            ])
            .send()
            .await
            .map_err(|e| format!("Spotify token exchange failed: {e}"))?;

        if !token_res.status().is_success() {
            let status = token_res.status();
            let body = token_res.text().await.unwrap_or_default();
            return Err(format!("Spotify token error (HTTP {status}): {body}"));
        }

        let tok: SpotifyTokenResponse = token_res
            .json()
            .await
            .map_err(|e| format!("Invalid Spotify token JSON: {e}"))?;

        let expires_at_ms = now_ms().saturating_add(tok.expires_in.saturating_mul(1000));
        let mut session = SpotifySession {
            access_token: tok.access_token,
            refresh_token: tok.refresh_token.unwrap_or_default(),
            expires_at_ms,
            auth_mode: String::from("oauth"),
            sp_dc: None,
            client_token: None,
            display_name: None,
            handle: None,
            avatar_url: None,
        };
        let (profile, initial_err) = match fetch_spotify_profile(client, &session).await {
            Ok(p) => (p, None),
            Err(err) => (
                SpotifyProfile {
                    display_name: Some(String::from("Spotify Linked")),
                    handle: Some(String::from("Web API Restricted")),
                    avatar_url: None,
                },
                Some(format_spotify_api_error(&err)),
            ),
        };
        session.display_name = profile.display_name.clone();
        session.handle = profile.handle.clone();
        session.avatar_url = profile.avatar_url.clone();

        {
            let mut guard = self.state.lock().unwrap_or_else(|e| e.into_inner());
            guard.stored.spotify = Some(session);
            guard.spotify_status = AccountProviderStatus {
                connected: true,
                display_name: profile.display_name,
                handle: profile.handle,
                avatar_url: profile.avatar_url,
                last_error: initial_err,
                ..Default::default()
            };
            let _ = save_stored_accounts(&self.store_path, &guard.stored);
        }

        self.sync_all(client).await;
        Ok(self.payload())
    }

    pub async fn connect_spotify_web_session(
        &self,
        client: &reqwest::Client,
        sp_dc: String,
        access_token: String,
        client_token: Option<String>,
        expires_at_ms: Option<u64>,
        display_name_hint: Option<String>,
        avatar_hint: Option<String>,
        discovered_playlists: Vec<DiscoveredSpotifyPlaylist>,
    ) -> Result<SyncedLibraryPayload, String> {
        let token_trimmed = access_token.trim().to_string();
        if token_trimmed.is_empty() {
            return Err(String::from("Captured Spotify web access token was empty."));
        }
        let exp = expires_at_ms.unwrap_or_else(|| now_ms().saturating_add(3_300_000));
        let mut session = SpotifySession {
            access_token: token_trimmed,
            refresh_token: String::new(),
            expires_at_ms: exp,
            auth_mode: String::from("web"),
            sp_dc: Some(sp_dc.trim().to_string()).filter(|s| !s.is_empty()),
            client_token: client_token.map(|s| s.trim().to_string()).filter(|s| !s.is_empty()),
            display_name: display_name_hint.clone(),
            handle: Some(String::from("Web Session")),
            avatar_url: avatar_hint.clone(),
        };

        let mut initial_err: Option<String> = None;
        if session.display_name.is_none() {
            match fetch_spotify_profile(client, &session).await {
                Ok(p) => {
                    session.display_name = p.display_name;
                    session.handle = p.handle;
                    session.avatar_url = p.avatar_url;
                }
                Err(err) => {
                    session.display_name = Some(String::from("Spotify Web Account"));
                    session.handle = Some(String::from("Cookie Session"));
                    if !err.contains("429") {
                        initial_err = Some(format_spotify_api_error(&err));
                    }
                }
            }
        }

        // Import any playlists discovered from the logged-in Spotify WebView sidebar/Pathfinder
        if !discovered_playlists.is_empty() {
            let existing_ids: HashSet<String> = {
                let guard = self.state.lock().unwrap_or_else(|e| e.into_inner());
                guard
                    .stored
                    .imported_spotify_playlists
                    .iter()
                    .map(|p| p.id.clone())
                    .collect()
            };
            let to_fetch: Vec<DiscoveredSpotifyPlaylist> = discovered_playlists
                .into_iter()
                .filter(|p| !p.id.is_empty() && !existing_ids.contains(&p.id))
                .take(25)
                .collect();

            if !to_fetch.is_empty() {
                let fetched: Vec<Option<ImportedSpotifyPlaylist>> = stream::iter(to_fetch)
                    .map(|d| async move {
                        let embed_url = format!("https://open.spotify.com/embed/playlist/{}", d.id);
                        let html = client
                            .get(&embed_url)
                            .header("User-Agent", BROWSER_UA)
                            .timeout(Duration::from_secs(12))
                            .send()
                            .await
                            .ok()?
                            .error_for_status()
                            .ok()?
                            .text()
                            .await
                            .ok()?;
                        let mut imp = parse_spotify_embed_html("playlist", &d.id, &html).ok()?;
                        if imp.title == "Spotify Import" && !d.title.is_empty() {
                            imp.title = d.title;
                        }
                        if imp.cover_url.is_none() {
                            imp.cover_url = d.cover_url;
                        }
                        enrich_spotify_tracks_artwork(client, imp.cover_url.as_deref(), &mut imp.tracks).await;
                        Some(imp)
                    })
                    .buffer_unordered(4)
                    .collect()
                    .await;

                let mut guard = self.state.lock().unwrap_or_else(|e| e.into_inner());
                for imp in fetched.into_iter().flatten() {
                    guard
                        .stored
                        .imported_spotify_playlists
                        .retain(|p| p.id != imp.id);
                    guard.stored.imported_spotify_playlists.push(imp);
                }
                let _ = save_stored_accounts(&self.store_path, &guard.stored);
            }
        }

        let display_name = session.display_name.clone();
        let handle = session.handle.clone();
        let avatar_url = session.avatar_url.clone();

        {
            let mut guard = self.state.lock().unwrap_or_else(|e| e.into_inner());
            guard.stored.spotify = Some(session);
            guard.spotify_rate_limited_until_ms = 0;
            guard.spotify_status = AccountProviderStatus {
                connected: true,
                display_name,
                handle,
                avatar_url,
                last_error: initial_err,
                ..Default::default()
            };
            let _ = save_stored_accounts(&self.store_path, &guard.stored);
        }

        self.sync_all(client).await;
        Ok(self.payload())
    }

    pub async fn connect_spotify_cookie(
        &self,
        client: &reqwest::Client,
        raw_cookie: &str,
    ) -> Result<SyncedLibraryPayload, String> {
        let sp_dc = extract_sp_dc(raw_cookie).ok_or_else(|| {
            String::from(
                "Missing Spotify 'sp_dc' cookie. Paste your sp_dc value, Cookie header, or Cookie-Editor JSON from open.spotify.com.",
            )
        })?;
        let (access_token, web_cid, expires_at_ms) = fetch_spotify_web_token_from_sp_dc(client, &sp_dc).await?;
        let client_token = match web_cid.as_deref() {
            Some(cid) => fetch_spotify_client_token(client, cid).await,
            None => None,
        };
        self.connect_spotify_web_session(
            client,
            sp_dc,
            access_token,
            client_token,
            Some(expires_at_ms),
            None,
            None,
            Vec::new(),
        )
        .await
    }

    pub async fn import_playlist_link(
        &self,
        client: &reqwest::Client,
        raw_url: &str,
    ) -> Result<SyncedLibraryPayload, String> {
        let trimmed = raw_url.trim();
        if trimmed.is_empty() {
            return Err(String::from("Enter a Spotify or YouTube / YouTube Music playlist link."));
        }
        let lower = trimmed.to_ascii_lowercase();
        if lower.starts_with("spotify:") || lower.contains("spotify.com") || lower.contains("spotify.link") {
            let resolved = if lower.contains("spotify.link") {
                resolve_redirect_url(client, trimmed).await.unwrap_or_else(|| trimmed.to_string())
            } else {
                trimmed.to_string()
            };
            return self.import_spotify_link(client, &resolved).await;
        }
        if lower.contains("youtube.com") || lower.contains("youtu.be") {
            return self.import_youtube_link(client, trimmed).await;
        }
        if parse_youtube_resource_url(trimmed).is_ok() {
            return self.import_youtube_link(client, trimmed).await;
        }
        if parse_spotify_resource_url(trimmed).is_ok() {
            return self.import_spotify_link(client, trimmed).await;
        }
        Err(String::from(
            "Unsupported link. Paste a Spotify (open.spotify.com/...) or YouTube / YouTube Music playlist URL.",
        ))
    }

    pub async fn import_youtube_link(
        &self,
        client: &reqwest::Client,
        raw_url: &str,
    ) -> Result<SyncedLibraryPayload, String> {
        let (kind, id) = parse_youtube_resource_url(raw_url)?;
        let ytm_opt = {
            let guard = self.state.lock().unwrap_or_else(|e| e.into_inner());
            guard.stored.youtube_music.clone()
        };
        let auth = ytm_opt.as_ref().map(|y| (y.cookie_header.as_str(), y.sapisid.as_str()));

        let imported = match kind.as_str() {
            "playlist" => fetch_public_or_auth_ytm_playlist(client, auth, &id).await?,
            "track" => fetch_ytm_single_video_import(client, auth, &id).await?,
            _ => return Err(String::from("Unsupported YouTube resource type.")),
        };

        {
            let mut guard = self.state.lock().unwrap_or_else(|e| e.into_inner());
            guard
                .stored
                .imported_ytm_playlists
                .retain(|p| p.id != imported.id);
            guard.stored.imported_ytm_playlists.insert(0, imported);
            let _ = save_stored_accounts(&self.store_path, &guard.stored);
        }
        Ok(self.sync_all(client).await)
    }

    pub async fn import_spotify_link(
        &self,
        client: &reqwest::Client,
        raw_url: &str,
    ) -> Result<SyncedLibraryPayload, String> {
        let (kind, id) = parse_spotify_resource_url(raw_url)?;

        // When Spotify is connected and importing a playlist, fetch the full paginated Web API playlist (>100 tracks).
        let mut imported_opt: Option<ImportedPlaylist> = None;
        if kind == "playlist" {
            let sp_and_cid = {
                let guard = self.state.lock().unwrap_or_else(|e| e.into_inner());
                guard
                    .stored
                    .spotify
                    .clone()
                    .map(|sp| (sp, guard.stored.spotify_client_id.clone()))
            };
            if let Some((mut sp, cid)) = sp_and_cid {
                if ensure_fresh_spotify(client, &mut sp, &cid).await.unwrap_or(false) {
                    let mut guard = self.state.lock().unwrap_or_else(|e| e.into_inner());
                    guard.stored.spotify = Some(sp.clone());
                    let _ = save_stored_accounts(&self.store_path, &guard.stored);
                }
                if let Ok(full_pl) = fetch_full_spotify_playlist_for_import(client, &sp, &id).await {
                    imported_opt = Some(full_pl);
                }
            }
        }

        let mut imported = match imported_opt {
            Some(pl) => pl,
            None => {
                let embed_url = format!("https://open.spotify.com/embed/{kind}/{id}");
                let html = client
                    .get(&embed_url)
                    .header("User-Agent", BROWSER_UA)
                    .timeout(Duration::from_secs(15))
                    .send()
                    .await
                    .map_err(|e| format!("Failed fetching Spotify link: {e}"))?
                    .error_for_status()
                    .map_err(|e| format!("Spotify link unavailable ({e}) — make sure it is public or shared."))?
                    .text()
                    .await
                    .map_err(|e| format!("Failed reading Spotify embed page: {e}"))?;

                parse_spotify_embed_html(&kind, &id, &html)?
            }
        };

        enrich_spotify_tracks_artwork(client, imported.cover_url.as_deref(), &mut imported.tracks).await;
        {
            let mut guard = self.state.lock().unwrap_or_else(|e| e.into_inner());
            guard
                .stored
                .imported_spotify_playlists
                .retain(|p| p.id != imported.id);
            guard.stored.imported_spotify_playlists.insert(0, imported);
            let _ = save_stored_accounts(&self.store_path, &guard.stored);
        }
        Ok(self.sync_all(client).await)
    }

    pub async fn sync_all(&self, client: &reqwest::Client) -> SyncedLibraryPayload {
        let (ytm_opt, sp_opt, sp_client_id, mut imported_sp, imported_ytm) = {
            let guard = self.state.lock().unwrap_or_else(|e| e.into_inner());
            (
                guard.stored.youtube_music.clone(),
                guard.stored.spotify.clone(),
                guard.stored.spotify_client_id.clone(),
                guard.stored.imported_spotify_playlists.clone(),
                guard.stored.imported_ytm_playlists.clone(),
            )
        };

        // Backfill real per-track artwork for any previously imported playlist tracks
        let mut backfilled_any = false;
        for imp in &mut imported_sp {
            if needs_artwork_backfill(imp.cover_url.as_deref(), &imp.tracks) {
                if enrich_spotify_tracks_artwork(client, imp.cover_url.as_deref(), &mut imp.tracks).await > 0 {
                    backfilled_any = true;
                }
            }
        }
        if backfilled_any {
            let mut guard = self.state.lock().unwrap_or_else(|e| e.into_inner());
            guard.stored.imported_spotify_playlists = imported_sp.clone();
            let _ = save_stored_accounts(&self.store_path, &guard.stored);
        }

        let mut new_playlists: Vec<PlaylistSummary> = Vec::new();
        let mut ytm_picks: Vec<TrackInfo> = Vec::new();
        let mut spotify_picks: Vec<TrackInfo> = Vec::new();

        // Always include persisted Spotify & YouTube imported playlists/albums
        let imported_sp_count = imported_sp.len() as u32;
        append_imported_playlists(&imported_sp, "spotify", &mut new_playlists, &mut spotify_picks);
        let imported_ytm_count = imported_ytm.len() as u32;
        append_imported_playlists(&imported_ytm, "ytm", &mut new_playlists, &mut ytm_picks);

        // 1. Sync YouTube Music if connected
        if let Some(ytm) = ytm_opt {
            match sync_ytm_account_library(client, &ytm).await {
                Ok((pls, liked_count, picks)) => {
                    let pl_count = pls.len() as u32 + imported_ytm_count;
                    new_playlists.extend(pls);
                    ytm_picks.extend(picks);
                    let mut guard = self.state.lock().unwrap_or_else(|e| e.into_inner());
                    guard.ytm_status.connected = true;
                    guard.ytm_status.playlist_count = pl_count;
                    guard.ytm_status.liked_count = liked_count as u32;
                    guard.ytm_status.last_sync_ms = Some(now_ms());
                    guard.ytm_status.last_error = None;
                }
                Err(e) => {
                    let mut guard = self.state.lock().unwrap_or_else(|e| e.into_inner());
                    guard.ytm_status.playlist_count = imported_ytm_count;
                    guard.ytm_status.last_error = Some(e);
                }
            }
        } else if imported_ytm_count > 0 {
            let mut guard = self.state.lock().unwrap_or_else(|e| e.into_inner());
            guard.ytm_status.playlist_count = imported_ytm_count;
        }

        // 2. Sync Spotify if connected (respecting 429 cooldown so we don't spam api.spotify.com)
        if let Some(mut sp) = sp_opt {
            let cooldown_until = self
                .state
                .lock()
                .map(|g| g.spotify_rate_limited_until_ms)
                .unwrap_or(0);
            if now_ms() < cooldown_until {
                let mut guard = self.state.lock().unwrap_or_else(|e| e.into_inner());
                guard.spotify_status.connected = true;
                guard.spotify_status.playlist_count = imported_sp_count;
                guard.spotify_status.last_error = if imported_sp_count > 0 {
                    None
                } else {
                    Some(format_spotify_api_error("429"))
                };
            } else {
                match ensure_fresh_spotify(client, &mut sp, &sp_client_id).await {
                    Ok(updated) => {
                        if updated {
                            let mut guard = self.state.lock().unwrap_or_else(|e| e.into_inner());
                            guard.stored.spotify = Some(sp.clone());
                            let _ = save_stored_accounts(&self.store_path, &guard.stored);
                        }
                        match sync_spotify_account_library(client, &sp).await {
                            Ok((pls, liked_count, picks)) => {
                                let pl_count = pls.len() as u32 + imported_sp_count;
                                new_playlists.extend(pls);
                                spotify_picks.extend(picks);
                                let mut guard = self.state.lock().unwrap_or_else(|e| e.into_inner());
                                guard.spotify_status.connected = true;
                                guard.spotify_status.playlist_count = pl_count;
                                guard.spotify_status.liked_count = liked_count as u32;
                                guard.spotify_status.last_sync_ms = Some(now_ms());
                                guard.spotify_status.last_error = None;
                            }
                            Err(e) => {
                                let is_429 = e.contains("429");
                                let mut guard = self.state.lock().unwrap_or_else(|e| e.into_inner());
                                guard.spotify_status.connected = true;
                                guard.spotify_status.playlist_count = imported_sp_count;
                                if is_429 {
                                    guard.spotify_rate_limited_until_ms = now_ms().saturating_add(600_000);
                                }
                                guard.spotify_status.last_error = if is_429 && imported_sp_count > 0 {
                                    None
                                } else {
                                    Some(format_spotify_api_error(&e))
                                };
                            }
                        }
                    }
                    Err(e) => {
                        let mut guard = self.state.lock().unwrap_or_else(|e| e.into_inner());
                        guard.spotify_status.playlist_count = imported_sp_count;
                        guard.spotify_status.last_error = Some(e);
                    }
                }
            }
        } else if imported_sp_count > 0 {
            let mut guard = self.state.lock().unwrap_or_else(|e| e.into_inner());
            guard.spotify_status.playlist_count = imported_sp_count;
        }

        // Interleave full recommendations from both YouTube Music and Spotify & deduplicate by id
        let mut seen = HashSet::new();
        let mut dedup_picks = Vec::new();
        let max_side = ytm_picks.len().max(spotify_picks.len());
        for i in 0..max_side {
            if let Some(y) = ytm_picks.get(i) {
                if seen.insert(y.id.clone()) {
                    dedup_picks.push(y.clone());
                }
            }
            if let Some(s) = spotify_picks.get(i) {
                if seen.insert(s.id.clone()) {
                    dedup_picks.push(s.clone());
                }
            }
            if dedup_picks.len() >= 120 {
                break;
            }
        }

        let ytm_for_taste = self
            .state
            .lock()
            .ok()
            .and_then(|g| g.stored.youtube_music.clone());

        {
            let mut guard = self.state.lock().unwrap_or_else(|e| e.into_inner());
            guard.playlists = new_playlists;
            guard.home_picks = dedup_picks.clone();
        }

        let taste = generate_taste_recommendations(client, ytm_for_taste.as_ref(), &dedup_picks).await;
        {
            let mut guard = self.state.lock().unwrap_or_else(|e| e.into_inner());
            guard.taste_picks = taste;
        }

        self.payload()
    }

    pub async fn refresh_taste_recommendations(&self, client: &reqwest::Client) -> SyncedLibraryPayload {
        let (ytm_opt, seeds) = {
            let guard = self.state.lock().unwrap_or_else(|e| e.into_inner());
            (guard.stored.youtube_music.clone(), guard.home_picks.clone())
        };
        let taste = generate_taste_recommendations(client, ytm_opt.as_ref(), &seeds).await;
        {
            let mut guard = self.state.lock().unwrap_or_else(|e| e.into_inner());
            guard.taste_picks = taste;
        }
        self.payload()
    }

    pub async fn autoplay_recommendations(
        &self,
        client: &reqwest::Client,
        seed_track: &TrackInfo,
        exclude_ids: &[String],
        exclude_keys: &[String],
        limit: usize,
    ) -> Vec<TrackInfo> {
        let max_out = limit.clamp(1, 20);
        let primary_artist = seed_track
            .artist
            .split([',', '&', '•'])
            .next()
            .unwrap_or(&seed_track.artist)
            .trim()
            .to_string();

        let (ytm_opt, sp_opt, sp_client_id, sp_cooldown_until, account_taste_pool, account_home_pool) = {
            let guard = self.state.lock().unwrap_or_else(|e| e.into_inner());
            let taste_pool: Vec<TrackInfo> = guard.taste_picks.clone();
            let mut home_pool: Vec<TrackInfo> = guard.home_picks.clone();
            for imp in &guard.stored.imported_spotify_playlists {
                home_pool.extend(imp.tracks.iter().cloned());
            }
            for imp in &guard.stored.imported_ytm_playlists {
                home_pool.extend(imp.tracks.iter().cloned());
            }
            (
                guard.stored.youtube_music.clone(),
                guard.stored.spotify.clone(),
                guard.stored.spotify_client_id.clone(),
                guard.spotify_rate_limited_until_ms,
                taste_pool,
                home_pool,
            )
        };

        let ytm_fut = async {
            let mut out = Vec::new();
            let vid = if matches!(seed_track.source.as_str(), "ytm" | "youtube") {
                seed_track.source_id.clone()
            } else {
                let q = if !primary_artist.is_empty()
                    && !primary_artist.eq_ignore_ascii_case("Unknown Artist")
                {
                    format!("{} - {}", primary_artist, seed_track.title)
                } else {
                    seed_track.title.clone()
                };
                search_ytm_innertube(client, &q)
                    .await
                    .ok()
                    .and_then(|list| list.into_iter().next())
                    .and_then(|m| m.source_id)
            };
            if let Some(v) = vid {
                out.extend(fetch_ytm_radio_for_seed(client, ytm_opt.as_ref(), &v).await);
            }
            out.retain(|t| !is_non_official_audio_track(t));
            if out.len() < 6
                && !primary_artist.is_empty()
                && !primary_artist.eq_ignore_ascii_case("YouTube Music")
                && !primary_artist.eq_ignore_ascii_case("Unknown Artist")
            {
                let vibe_q = format!("{} {} songs mix", primary_artist, seed_track.title);
                if let Ok(mut vibe_hits) = search_ytm_innertube(client, &vibe_q).await {
                    vibe_hits.retain(|t| !is_non_official_audio_track(t));
                    shuffle_with_rng(&mut vibe_hits);
                    vibe_hits.truncate(6);
                    out.extend(vibe_hits);
                }
                if out.len() < 6 {
                    if let Ok(mut hits) = search_ytm_innertube(client, &primary_artist).await {
                        hits.retain(|t| !is_non_official_audio_track(t));
                        shuffle_with_rng(&mut hits);
                        hits.truncate(6);
                        out.extend(hits);
                    }
                }
            }
            out
        };

        let sp_fut = async {
            let mut out = Vec::new();
            let mut hit_429 = false;
            if let Some(mut sp) = sp_opt {
                if now_ms() >= sp_cooldown_until {
                    match ensure_fresh_spotify(client, &mut sp, &sp_client_id).await {
                        Ok(updated) => {
                            if updated {
                                let mut guard = self.state.lock().unwrap_or_else(|e| e.into_inner());
                                guard.stored.spotify = Some(sp.clone());
                                let _ = save_stored_accounts(&self.store_path, &guard.stored);
                            }
                            let (recs, rate_limited) = fetch_spotify_recommendations_for_seed(
                                client,
                                &sp,
                                seed_track,
                                &primary_artist,
                            )
                            .await;
                            out = recs;
                            hit_429 = rate_limited;
                        }
                        Err(e) => {
                            hit_429 = e.contains("429");
                        }
                    }
                }
            }
            (out, hit_429)
        };

        let (ytm_recs, (mut sp_recs, sp_hit_429)) = tokio::join!(ytm_fut, sp_fut);

        if sp_hit_429 {
            let mut guard = self.state.lock().unwrap_or_else(|e| e.into_inner());
            guard.spotify_rate_limited_until_ms = now_ms().saturating_add(600_000);
        }

        // Supplement with connected-account taste & vibe-scored library picks so queues blend
        // current track vibe with the user's connected YTM/Spotify recommendations.
        if sp_recs.len() < max_out {
            let primary_lower = primary_artist.to_ascii_lowercase();
            let album_lower = seed_track.album.trim().to_ascii_lowercase();
            let mut scored_account: Vec<(i32, TrackInfo)> = Vec::new();
            for t in account_taste_pool {
                let mut score = 20; // account taste base boost
                let al = t.artist.to_ascii_lowercase();
                if !primary_lower.is_empty() && primary_lower != "unknown artist" && al.contains(&primary_lower) {
                    score += 35;
                }
                if !album_lower.is_empty() && t.album.to_ascii_lowercase() == album_lower {
                    score += 15;
                }
                scored_account.push((score, t));
            }
            for t in account_home_pool {
                let mut score = 5;
                let al = t.artist.to_ascii_lowercase();
                if !primary_lower.is_empty() && primary_lower != "unknown artist" && al.contains(&primary_lower) {
                    score += 30;
                }
                if t.source == seed_track.source {
                    score += 8;
                }
                scored_account.push((score, t));
            }
            shuffle_with_rng(&mut scored_account);
            scored_account.sort_by(|a, b| b.0.cmp(&a.0));
            for (_, t) in scored_account.into_iter().take(12) {
                sp_recs.push(t);
            }
        }

        merge_autoplay_recommendations(
            seed_track,
            ytm_recs,
            sp_recs,
            exclude_ids,
            exclude_keys,
            max_out,
        )
    }

    pub async fn fetch_playlist_tracks(
        &self,
        client: &reqwest::Client,
        provider: &str,
        playlist_id: &str,
    ) -> Result<Vec<TrackInfo>, String> {
        match provider {
            "spotify" => {
                if let Some(raw_id) = playlist_id.strip_prefix("imported:") {
                    let imp_opt = {
                        let guard = self.state.lock().unwrap_or_else(|e| e.into_inner());
                        guard
                            .stored
                            .imported_spotify_playlists
                            .iter()
                            .find(|p| p.id == raw_id)
                            .cloned()
                    };
                    let Some(mut imp) = imp_opt else {
                        return Err(String::from("Imported Spotify playlist not found."));
                    };
                    if needs_artwork_backfill(imp.cover_url.as_deref(), &imp.tracks)
                        && enrich_spotify_tracks_artwork(client, imp.cover_url.as_deref(), &mut imp.tracks).await > 0
                    {
                        let mut guard = self.state.lock().unwrap_or_else(|e| e.into_inner());
                        if let Some(slot) = guard
                            .stored
                            .imported_spotify_playlists
                            .iter_mut()
                            .find(|p| p.id == raw_id)
                        {
                            slot.tracks = imp.tracks.clone();
                            let _ = save_stored_accounts(&self.store_path, &guard.stored);
                        }
                    }
                    return Ok(imp.tracks);
                }
                let (mut sp, cid) = {
                    let guard = self.state.lock().unwrap_or_else(|e| e.into_inner());
                    (
                        guard
                            .stored
                            .spotify
                            .clone()
                            .ok_or_else(|| String::from("Spotify account is not connected"))?,
                        guard.stored.spotify_client_id.clone(),
                    )
                };
                if ensure_fresh_spotify(client, &mut sp, &cid).await? {
                    let mut guard = self.state.lock().unwrap_or_else(|e| e.into_inner());
                    guard.stored.spotify = Some(sp.clone());
                    let _ = save_stored_accounts(&self.store_path, &guard.stored);
                }
                fetch_spotify_playlist_tracks(client, &sp, playlist_id).await
            }
            "ytm" => {
                if let Some(raw_id) = playlist_id.strip_prefix("imported:") {
                    let imp_opt = {
                        let guard = self.state.lock().unwrap_or_else(|e| e.into_inner());
                        guard
                            .stored
                            .imported_ytm_playlists
                            .iter()
                            .find(|p| p.id == raw_id)
                            .cloned()
                    };
                    if let Some(imp) = imp_opt {
                        return Ok(imp.tracks);
                    }
                    // Fallback: re-fetch public playlist if missing from store
                    let ytm_opt = {
                        let guard = self.state.lock().unwrap_or_else(|e| e.into_inner());
                        guard.stored.youtube_music.clone()
                    };
                    let auth = ytm_opt.as_ref().map(|y| (y.cookie_header.as_str(), y.sapisid.as_str()));
                    let imp = fetch_public_or_auth_ytm_playlist(client, auth, raw_id).await?;
                    return Ok(imp.tracks);
                }
                let ytm = {
                    let guard = self.state.lock().unwrap_or_else(|e| e.into_inner());
                    guard
                        .stored
                        .youtube_music
                        .clone()
                        .ok_or_else(|| String::from("YouTube Music account is not connected"))?
                };
                fetch_ytm_playlist_tracks(client, &ytm, playlist_id).await
            }
            other => Err(format!("Unknown playlist provider: {other}")),
        }
    }

    pub async fn search_spotify(
        &self,
        client: &reqwest::Client,
        query: &str,
    ) -> Result<Vec<TrackInfo>, String> {
        let trimmed = query.trim();
        if trimmed.is_empty() {
            return Ok(Vec::new());
        }
        let (mut sp, cid) = {
            let guard = self.state.lock().unwrap_or_else(|e| e.into_inner());
            (
                guard
                    .stored
                    .spotify
                    .clone()
                    .ok_or_else(|| String::from("Spotify account is not connected"))?,
                guard.stored.spotify_client_id.clone(),
            )
        };
        if ensure_fresh_spotify(client, &mut sp, &cid).await? {
            let mut guard = self.state.lock().unwrap_or_else(|e| e.into_inner());
            guard.stored.spotify = Some(sp.clone());
            let _ = save_stored_accounts(&self.store_path, &guard.stored);
        }
        search_spotify_tracks(client, &sp, trimmed).await
    }

    pub fn ytm_auth_headers(&self) -> Option<(String, String)> {
        let guard = self.state.lock().ok()?;
        let ytm = guard.stored.youtube_music.as_ref()?;
        let ts = now_secs();
        let auth = build_sapisidhash(&ytm.sapisid, ts);
        Some((ytm.cookie_header.clone(), auth))
    }
}

pub fn format_cookies_to_header(cookies: &[(String, String)]) -> String {
    cookies
        .iter()
        .filter(|(k, v)| !k.trim().is_empty() && !v.trim().is_empty())
        .map(|(k, v)| format!("{}={}", k.trim(), v.trim()))
        .collect::<Vec<_>>()
        .join("; ")
}

pub fn normalize_cookie_input(raw: &str) -> Result<String, String> {
    let trimmed = raw.trim();
    if trimmed.is_empty() {
        return Err(String::from("Cookie input is empty"));
    }

    // Strip optional "Cookie:" prefix if pasted from DevTools network tab
    let without_prefix = if trimmed.to_ascii_lowercase().starts_with("cookie:") {
        trimmed[7..].trim()
    } else {
        trimmed
    };

    // Support JSON array of {name, value} cookies (e.g. Cookie-Editor export)
    if without_prefix.starts_with('[') {
        if let Ok(arr) = serde_json::from_str::<Vec<Value>>(without_prefix) {
            let pairs: Vec<(String, String)> = arr
                .into_iter()
                .filter_map(|item| {
                    let name = item.get("name")?.as_str()?.to_string();
                    let val = item.get("value")?.as_str()?.to_string();
                    Some((name, val))
                })
                .collect();
            if !pairs.is_empty() {
                return Ok(format_cookies_to_header(&pairs));
            }
        }
    }

    Ok(without_prefix.replace(['\r', '\n'], "; ").trim().to_string())
}

pub fn extract_sapisid(cookie_header: &str) -> Option<String> {
    let mut fallback_1p = None;
    let mut fallback_plain = None;
    for part in cookie_header.split(';') {
        let mut split = part.trim().splitn(2, '=');
        let name = split.next()?.trim();
        let value = split.next()?.trim();
        if value.is_empty() {
            continue;
        }
        if name == "__Secure-3PAPISID" {
            return Some(value.to_string());
        } else if name == "SAPISID" {
            fallback_plain = Some(value.to_string());
        } else if name == "__Secure-1PAPISID" {
            fallback_1p = Some(value.to_string());
        }
    }
    fallback_plain.or(fallback_1p)
}

pub fn build_sapisidhash(sapisid: &str, unix_secs: u64) -> String {
    let input = format!("{unix_secs} {sapisid} {YTM_ORIGIN}");
    let digest = sha1_hex(input.as_bytes());
    format!("SAPISIDHASH {unix_secs}_{digest}")
}

fn now_secs() -> u64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .unwrap_or_default()
        .as_secs()
}

fn now_ms() -> u64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .unwrap_or_default()
        .as_millis() as u64
}

fn open_external_url(url: &str) -> Result<(), String> {
    if let Some(bridge) = crate::platform_bridge() {
        bridge.open_url(url.to_string());
        return Ok(());
    }
    #[cfg(target_os = "windows")]
    {
        std::process::Command::new("rundll32.exe")
            .args(["url.dll,FileProtocolHandler", url])
            .spawn()
            .map_err(|e| format!("Failed opening browser: {e}"))?;
        return Ok(());
    }
    #[cfg(target_os = "macos")]
    {
        std::process::Command::new("open")
            .arg(url)
            .spawn()
            .map_err(|e| format!("Failed opening browser: {e}"))?;
        return Ok(());
    }
    #[cfg(not(any(target_os = "windows", target_os = "macos")))]
    {
        let _ = url;
        Err(String::from("No platform URL handler registered"))
    }
}

// ---------------------------------------------------------------------------
// Spotify OAuth PKCE & Web API
// ---------------------------------------------------------------------------

#[derive(Deserialize)]
struct SpotifyTokenResponse {
    access_token: String,
    #[serde(default)]
    refresh_token: Option<String>,
    #[serde(default = "default_expires")]
    expires_in: u64,
}

fn default_expires() -> u64 {
    3600
}

struct SpotifyProfile {
    display_name: Option<String>,
    handle: Option<String>,
    avatar_url: Option<String>,
}

fn wait_for_spotify_callback(listener: TcpListener, expected_state: &str) -> Result<String, String> {
    let deadline = std::time::Instant::now() + Duration::from_secs(180);
    loop {
        if std::time::Instant::now() > deadline {
            return Err(String::from("Timed out waiting for Spotify authorization in browser."));
        }
        match listener.accept() {
            Ok((mut stream, _)) => {
                let _ = stream.set_read_timeout(Some(Duration::from_secs(5)));
                let mut buf = [0u8; 4096];
                let n = stream.read(&mut buf).unwrap_or(0);
                let req = String::from_utf8_lossy(&buf[..n]);
                let first_line = req.lines().next().unwrap_or("");
                let path = first_line.split_whitespace().nth(1).unwrap_or("/");

                if !path.starts_with("/callback") {
                    let _ = stream.write_all(
                        b"HTTP/1.1 404 Not Found\r\nContent-Length: 9\r\n\r\nNot Found",
                    );
                    continue;
                }

                let query = path.split_once('?').map(|x| x.1).unwrap_or("");
                let mut code: Option<String> = None;
                let mut state: Option<String> = None;
                let mut err: Option<String> = None;

                for pair in query.split('&') {
                    if let Some((k, v)) = pair.split_once('=') {
                        let dv = url_decode(v);
                        match k {
                            "code" => code = Some(dv),
                            "state" => state = Some(dv),
                            "error" => err = Some(dv),
                            _ => {}
                        }
                    }
                }

                if let Some(e) = err {
                    let body = format!(
                        "<html><body style='background:#0b0b0f;color:#f5f5f7;font-family:system-ui;padding:40px;text-align:center'><h2>Spotify Sign-In Cancelled</h2><p>{e}</p><p>You can close this browser tab.</p></body></html>"
                    );
                    let resp = format!(
                        "HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{}",
                        body.len(),
                        body
                    );
                    let _ = stream.write_all(resp.as_bytes());
                    return Err(format!("Spotify authorization declined: {e}"));
                }

                if state.as_deref() != Some(expected_state) {
                    let _ = stream.write_all(
                        b"HTTP/1.1 400 Bad Request\r\nContent-Length: 14\r\n\r\nInvalid state.",
                    );
                    return Err(String::from("Spotify OAuth state mismatch."));
                }

                if let Some(auth_code) = code.filter(|c| !c.is_empty()) {
                    let body = "<html><body style='background:#0b0b0f;color:#f5f5f7;font-family:system-ui;padding:40px;text-align:center'><h2>Connected to Sonido</h2><p>Your Spotify account is now linked. You can close this tab and return to Sonido.</p></body></html>";
                    let resp = format!(
                        "HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{}",
                        body.len(),
                        body
                    );
                    let _ = stream.write_all(resp.as_bytes());
                    return Ok(auth_code);
                }
            }
            Err(ref e) if e.kind() == std::io::ErrorKind::WouldBlock => {
                std::thread::sleep(Duration::from_millis(80));
            }
            Err(e) => {
                return Err(format!("OAuth callback socket error: {e}"));
            }
        }
    }
}

async fn ensure_fresh_spotify(
    client: &reqwest::Client,
    session: &mut SpotifySession,
    client_id: &str,
) -> Result<bool, String> {
    if now_ms() + 60_000 < session.expires_at_ms {
        return Ok(false);
    }

    if session.auth_mode == "web" {
        let Some(ref sp_dc) = session.sp_dc.clone() else {
            return Err(String::from(
                "Spotify web session expired — click Sign in with Spotify Web to refresh.",
            ));
        };
        let (access_token, web_cid, expires_at_ms) =
            fetch_spotify_web_token_from_sp_dc(client, sp_dc).await?;
        session.access_token = access_token;
        session.expires_at_ms = expires_at_ms;
        if let Some(cid) = web_cid.as_deref() {
            if let Some(ct) = fetch_spotify_client_token(client, cid).await {
                session.client_token = Some(ct);
            }
        }
        return Ok(true);
    }

    if session.refresh_token.is_empty() || client_id.trim().is_empty() {
        return Err(String::from("Spotify session expired — please reconnect Spotify."));
    }

    let resp = client
        .post("https://accounts.spotify.com/api/token")
        .form(&[
            ("client_id", client_id.trim()),
            ("grant_type", "refresh_token"),
            ("refresh_token", session.refresh_token.as_str()),
        ])
        .send()
        .await
        .map_err(|e| format!("Spotify refresh failed: {e}"))?;

    if !resp.status().is_success() {
        return Err(format!("Spotify token refresh HTTP {}", resp.status()));
    }

    let tok: SpotifyTokenResponse = resp
        .json()
        .await
        .map_err(|e| format!("Invalid Spotify refresh JSON: {e}"))?;
    session.access_token = tok.access_token;
    if let Some(rt) = tok.refresh_token.filter(|s| !s.is_empty()) {
        session.refresh_token = rt;
    }
    session.expires_at_ms = now_ms().saturating_add(tok.expires_in.saturating_mul(1000));
    Ok(true)
}

pub async fn fetch_spotify_oembed_thumb(client: &reqwest::Client, track_id: &str) -> Option<String> {
    let url = format!(
        "https://open.spotify.com/oembed?url={}",
        url_encode(&format!("https://open.spotify.com/track/{track_id}"))
    );
    let resp = client
        .get(&url)
        .header("User-Agent", BROWSER_UA)
        .timeout(Duration::from_secs(6))
        .send()
        .await
        .ok()?;
    if !resp.status().is_success() {
        return None;
    }
    let v: Value = resp.json().await.ok()?;
    v.get("thumbnail_url")
        .and_then(|u| u.as_str())
        .map(|s| s.to_string())
        .filter(|s| !s.is_empty())
}

pub fn is_placeholder_or_collage_cover(cover_url: Option<&str>, playlist_cover: Option<&str>) -> bool {
    let Some(c) = cover_url.filter(|s| !s.is_empty()) else {
        return true;
    };
    if c.contains("mosaic.scdn.co") {
        return true;
    }
    if let Some(pc) = playlist_cover {
        if c == pc {
            return true;
        }
    }
    false
}

fn needs_artwork_backfill(playlist_cover: Option<&str>, tracks: &[TrackInfo]) -> bool {
    tracks.iter().any(|t| {
        t.source == "spotify"
            && t.source_id.as_ref().is_some_and(|s| !s.is_empty())
            && is_placeholder_or_collage_cover(t.cover_url.as_deref(), playlist_cover)
    })
}

async fn enrich_spotify_tracks_artwork(
    client: &reqwest::Client,
    playlist_cover: Option<&str>,
    tracks: &mut [TrackInfo],
) -> usize {
    let jobs: Vec<(usize, String)> = tracks
        .iter()
        .enumerate()
        .filter_map(|(idx, t)| {
            if t.source == "spotify"
                && is_placeholder_or_collage_cover(t.cover_url.as_deref(), playlist_cover)
            {
                t.source_id
                    .as_ref()
                    .filter(|s| !s.is_empty())
                    .map(|sid| (idx, sid.clone()))
            } else {
                None
            }
        })
        .collect();

    if jobs.is_empty() {
        return 0;
    }

    let results: Vec<(usize, Option<String>)> = stream::iter(jobs)
        .map(|(idx, sid)| async move {
            let thumb = fetch_spotify_oembed_thumb(client, &sid).await;
            (idx, thumb)
        })
        .buffer_unordered(12)
        .collect()
        .await;

    let mut updated = 0usize;
    for (idx, thumb) in results {
        if let Some(url) = thumb {
            if let Some(t) = tracks.get_mut(idx) {
                t.cover_url = Some(url);
                updated += 1;
            }
        }
    }
    updated
}

fn format_spotify_api_error(raw: &str) -> String {
    if raw.contains("403") && raw.to_ascii_lowercase().contains("premium") {
        return String::from(
            "Spotify OAuth linked, but Spotify's Web API requires the Developer App owner to hold an active Spotify Premium subscription (HTTP 403). Use \"Sign in with Spotify Web\" or \"Import Playlist Link\" below!",
        );
    }
    if raw.contains("429") {
        return String::from(
            "Spotify rate-limited api.spotify.com (HTTP 429). Click \"Switch / Refresh Web\" to pull playlists directly from Spotify Web, or paste any Spotify playlist link below.",
        );
    }
    raw.to_string()
}

pub fn parse_spotify_resource_url(raw: &str) -> Result<(String, String), String> {
    let trimmed = raw.trim();
    if trimmed.is_empty() {
        return Err(String::from("Enter a Spotify playlist, album, or track URL."));
    }

    // Handle spotify:playlist:<id> URI syntax
    if let Some(rest) = trimmed.strip_prefix("spotify:") {
        let parts: Vec<&str> = rest.split(':').collect();
        if parts.len() >= 2 {
            let kind = parts[0].to_ascii_lowercase();
            let id = parts[1].trim().to_string();
            if matches!(kind.as_str(), "playlist" | "album" | "track") && !id.is_empty() {
                return Ok((kind, id));
            }
        }
    }

    let without_query = trimmed.split(['?', '#']).next().unwrap_or(trimmed);
    let segments: Vec<&str> = without_query
        .split('/')
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .collect();
    for i in 0..segments.len().saturating_sub(1) {
        let kind = segments[i].to_ascii_lowercase();
        if matches!(kind.as_str(), "playlist" | "album" | "track") {
            let id = segments[i + 1].to_string();
            if !id.is_empty() {
                return Ok((kind, id));
            }
        }
    }

    Err(String::from(
        "Could not recognize Spotify URL. Expected a link like https://open.spotify.com/playlist/...",
    ))
}

pub fn parse_spotify_embed_html(
    kind: &str,
    id: &str,
    html: &str,
) -> Result<ImportedSpotifyPlaylist, String> {
    let marker = r#"<script id="__NEXT_DATA__""#;
    let start_tag = html
        .find(marker)
        .ok_or_else(|| String::from("Could not find playlist data in Spotify embed page."))?;
    let after_tag = &html[start_tag..];
    let gt = after_tag
        .find('>')
        .ok_or_else(|| String::from("Malformed __NEXT_DATA__ tag in Spotify embed."))?;
    let json_start = &after_tag[gt + 1..];
    let end_script = json_start
        .find("</script>")
        .ok_or_else(|| String::from("Unterminated __NEXT_DATA__ script in Spotify embed."))?;
    let json_text = &json_start[..end_script];

    let root: Value = serde_json::from_str(json_text)
        .map_err(|e| format!("Failed parsing Spotify embed JSON: {e}"))?;

    let entity = root
        .get("props")
        .and_then(|p| p.get("pageProps"))
        .and_then(|p| p.get("state"))
        .and_then(|s| s.get("data"))
        .and_then(|d| d.get("entity"))
        .ok_or_else(|| String::from("Spotify embed payload missing entity metadata."))?;

    let entity_title = entity
        .get("name")
        .or_else(|| entity.get("title"))
        .and_then(|x| x.as_str())
        .unwrap_or("Spotify Import")
        .to_string();
    let entity_sub = entity
        .get("subtitle")
        .and_then(|x| x.as_str())
        .map(|s| s.to_string())
        .or_else(|| Some(format!("Imported Spotify {kind}")));
    let cover_url = entity
        .get("coverArt")
        .and_then(|c| c.get("sources"))
        .and_then(|s| s.as_array())
        .and_then(|arr| {
            arr.iter()
                .max_by_key(|src| src.get("width").and_then(|w| w.as_u64()).unwrap_or(0))
        })
        .and_then(|src| src.get("url"))
        .and_then(|u| u.as_str())
        .map(upgrade_artwork_url);

    let mut tracks = Vec::new();
    if let Some(list) = entity.get("trackList").and_then(|l| l.as_array()) {
        for (idx, item) in list.iter().enumerate() {
            let t_title = item
                .get("title")
                .and_then(|x| x.as_str())
                .unwrap_or("")
                .trim()
                .to_string();
            if t_title.is_empty() {
                continue;
            }
            let artist = item
                .get("subtitle")
                .and_then(|x| x.as_str())
                .map(|s| s.replace('\u{00A0}', " "))
                .filter(|s| !s.trim().is_empty())
                .unwrap_or_else(|| String::from("Unknown Artist"));
            let duration_ms = item.get("duration").and_then(|d| d.as_u64()).unwrap_or(0);
            let uri_id = item
                .get("uri")
                .and_then(|u| u.as_str())
                .and_then(|u| u.rsplit(':').next())
                .map(|s| s.to_string())
                .unwrap_or_else(|| format!("{id}_{idx}"));

            tracks.push(TrackInfo {
                id: format!("sp_{uri_id}"),
                path: String::new(),
                title: t_title,
                artist,
                album: entity_title.clone(),
                duration_ms,
                cover_data_url: None,
                cover_url: cover_url.clone(),
                source: String::from("spotify"),
                source_id: Some(uri_id),
                is_demo: false,
                cached: false,
            });
        }
    } else if kind == "track" {
        let artist = entity
            .get("artists")
            .and_then(|a| a.as_array())
            .map(|arr| {
                arr.iter()
                    .filter_map(|x| x.get("name").and_then(|n| n.as_str()))
                    .collect::<Vec<_>>()
                    .join(", ")
            })
            .filter(|s| !s.is_empty())
            .or_else(|| {
                entity
                    .get("subtitle")
                    .and_then(|x| x.as_str())
                    .map(|s| s.to_string())
            })
            .unwrap_or_else(|| String::from("Unknown Artist"));
        let duration_ms = entity.get("duration").and_then(|d| d.as_u64()).unwrap_or(0);
        tracks.push(TrackInfo {
            id: format!("sp_{id}"),
            path: String::new(),
            title: entity_title.clone(),
            artist,
            album: String::from("Spotify"),
            duration_ms,
            cover_data_url: None,
            cover_url: cover_url.clone(),
            source: String::from("spotify"),
            source_id: Some(id.to_string()),
            is_demo: false,
            cached: false,
        });
    }

    if tracks.is_empty() {
        return Err(String::from("No tracks found in that Spotify link."));
    }

    Ok(ImportedSpotifyPlaylist {
        id: id.to_string(),
        kind: kind.to_string(),
        title: entity_title,
        subtitle: entity_sub,
        cover_url,
        tracks,
    })
}

pub fn extract_sp_dc(raw: &str) -> Option<String> {
    let trimmed = raw.trim();
    if trimmed.is_empty() {
        return None;
    }

    if let Ok(normalized) = normalize_cookie_input(trimmed) {
        if !normalized.contains('=') && normalized.len() >= 16 && !normalized.contains(' ') {
            return Some(normalized);
        }
        for part in normalized.split(';') {
            let mut kv = part.trim().splitn(2, '=');
            let k = kv.next()?.trim();
            let v = kv.next()?.trim();
            if k == "sp_dc" && !v.is_empty() {
                return Some(v.to_string());
            }
        }
    }
    None
}

pub fn parse_spotify_web_session_html(html: &str) -> Result<(String, Option<String>, u64), String> {
    let extract_script_json = |script_id: &str| -> Option<Value> {
        let marker = format!(r#"id="{script_id}""#);
        let start = html.find(&marker)?;
        let after = &html[start..];
        let gt = after.find('>')?;
        let content_start = &after[gt + 1..];
        let end = content_start.find("</script>")?;
        serde_json::from_str::<Value>(content_start[..end].trim()).ok()
    };

    let sess = extract_script_json("session").ok_or_else(|| {
        String::from(
            "Spotify did not return a web session payload from sp_dc. Try using \"Sign in with Spotify Web\" instead.",
        )
    })?;

    if sess.get("isAnonymous").and_then(|b| b.as_bool()) == Some(true) {
        return Err(String::from(
            "Your sp_dc cookie is expired or not signed in. Please grab a fresh sp_dc or use \"Sign in with Spotify Web\".",
        ));
    }

    let access_token = sess
        .get("accessToken")
        .and_then(|t| t.as_str())
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .ok_or_else(|| String::from("Spotify web session payload missing accessToken."))?
        .to_string();

    let client_id = sess
        .get("clientId")
        .and_then(|c| c.as_str())
        .map(|s| s.to_string())
        .or_else(|| {
            extract_script_json("appServerConfig")
                .and_then(|v| v.get("clientId").and_then(|c| c.as_str()).map(|s| s.to_string()))
        });

    let expires_at_ms = sess
        .get("accessTokenExpirationTimestampMs")
        .and_then(|e| e.as_u64())
        .unwrap_or_else(|| now_ms().saturating_add(3_300_000));

    Ok((access_token, client_id, expires_at_ms))
}

async fn fetch_spotify_web_token_from_sp_dc(
    client: &reqwest::Client,
    sp_dc: &str,
) -> Result<(String, Option<String>, u64), String> {
    let html = client
        .get("https://open.spotify.com/")
        .header("User-Agent", BROWSER_UA)
        .header("Cookie", format!("sp_dc={sp_dc}"))
        .timeout(Duration::from_secs(14))
        .send()
        .await
        .map_err(|e| format!("Failed connecting to open.spotify.com: {e}"))?
        .error_for_status()
        .map_err(|e| format!("open.spotify.com HTTP error: {e}"))?
        .text()
        .await
        .map_err(|e| format!("Failed reading open.spotify.com response: {e}"))?;

    parse_spotify_web_session_html(&html)
}

async fn fetch_spotify_client_token(client: &reqwest::Client, client_id: &str) -> Option<String> {
    let dev_id = URL_SAFE_NO_PAD.encode(generate_random_bytes(16));
    let payload = json!({
        "client_data": {
            "client_version": "1.2.50.0",
            "client_id": client_id,
            "js_sdk_data": {
                "device_brand": "unknown",
                "device_model": "unknown",
                "os": "windows",
                "os_version": "NT 10.0",
                "device_id": dev_id,
                "device_type": "computer"
            }
        }
    });
    let resp = client
        .post("https://clienttoken.spotify.com/v1/clienttoken")
        .header("Accept", "application/json")
        .header("User-Agent", BROWSER_UA)
        .json(&payload)
        .timeout(Duration::from_secs(8))
        .send()
        .await
        .ok()?;
    if !resp.status().is_success() {
        return None;
    }
    let v: Value = resp.json().await.ok()?;
    v.get("granted_token")
        .and_then(|g| g.get("token"))
        .and_then(|t| t.as_str())
        .map(|s| s.to_string())
        .filter(|s| !s.is_empty())
}

async fn spotify_get_json(
    client: &reqwest::Client,
    session: &SpotifySession,
    url: &str,
) -> Result<Value, String> {
    let mut req = client
        .get(url)
        .bearer_auth(&session.access_token)
        .timeout(Duration::from_secs(12));
    if session.auth_mode == "web" {
        req = req
            .header("User-Agent", BROWSER_UA)
            .header("Origin", "https://open.spotify.com")
            .header("Referer", "https://open.spotify.com/")
            .header("App-Platform", "WebPlayer");
        if let Some(ref ct) = session.client_token {
            req = req.header("client-token", ct);
        }
    }

    let resp = req
        .send()
        .await
        .map_err(|e| format!("Spotify API request failed: {e}"))?;

    if !resp.status().is_success() {
        let code = resp.status();
        let body = resp.text().await.unwrap_or_default();
        return Err(format!("Spotify API HTTP {code}: {body}"));
    }

    resp.json::<Value>()
        .await
        .map_err(|e| format!("Spotify JSON parse failed: {e}"))
}

async fn fetch_spotify_profile(
    client: &reqwest::Client,
    session: &SpotifySession,
) -> Result<SpotifyProfile, String> {
    let v = spotify_get_json(client, session, "https://api.spotify.com/v1/me").await?;
    let display_name = v
        .get("display_name")
        .and_then(|x| x.as_str())
        .map(|s| s.to_string())
        .or_else(|| v.get("id").and_then(|x| x.as_str()).map(|s| s.to_string()));
    let handle = v.get("id").and_then(|x| x.as_str()).map(|s| format!("@{s}"));
    let avatar_url = v
        .get("images")
        .and_then(|x| x.as_array())
        .and_then(|arr| arr.first())
        .and_then(|img| img.get("url"))
        .and_then(|u| u.as_str())
        .map(|s| s.to_string());
    Ok(SpotifyProfile {
        display_name,
        handle,
        avatar_url,
    })
}

async fn sync_spotify_account_library(
    client: &reqwest::Client,
    session: &SpotifySession,
) -> Result<(Vec<PlaylistSummary>, usize, Vec<TrackInfo>), String> {
    let mut playlists = Vec::new();
    let mut liked_count = 0usize;

    // Fetch playlists first so if Spotify rate-limits (429) or rejects (403), we abort cleanly
    // instead of firing multiple wasted requests.
    let pls_json =
        spotify_get_json(client, session, "https://api.spotify.com/v1/me/playlists?limit=50").await?;
    playlists.extend(parse_spotify_playlists_json(&pls_json));

    if let Ok(liked_meta) =
        spotify_get_json(client, session, "https://api.spotify.com/v1/me/tracks?limit=1").await
    {
        liked_count = liked_meta
            .get("total")
            .and_then(|t| t.as_u64())
            .unwrap_or(0) as usize;
        playlists.insert(
            0,
            PlaylistSummary {
                id: String::from("__liked__"),
                provider: String::from("spotify"),
                title: String::from("Liked Songs"),
                subtitle: Some(String::from("Spotify Saved Tracks")),
                cover_url: None,
                track_count: liked_count as u32,
                is_liked_songs: true,
            },
        );
    }

    let mut picks = Vec::new();
    if let Ok(recent_json) = spotify_get_json(
        client,
        session,
        "https://api.spotify.com/v1/me/player/recently-played?limit=25",
    )
    .await
    {
        if let Some(items) = recent_json.get("items").and_then(|i| i.as_array()) {
            for item in items {
                if let Some(track) = item.get("track").and_then(parse_spotify_track_json) {
                    picks.push(track);
                }
            }
        }
    }
    if let Ok(top_json) = spotify_get_json(
        client,
        session,
        "https://api.spotify.com/v1/me/top/tracks?limit=25",
    )
    .await
    {
        if let Some(items) = top_json.get("items").and_then(|i| i.as_array()) {
            for item in items {
                if let Some(track) = parse_spotify_track_json(item) {
                    picks.push(track);
                }
            }
        }
    }

    Ok((playlists, liked_count, picks))
}

async fn fetch_spotify_playlist_tracks(
    client: &reqwest::Client,
    session: &SpotifySession,
    playlist_id: &str,
) -> Result<Vec<TrackInfo>, String> {
    let mut tracks = Vec::new();
    let mut next_url = if playlist_id == "__liked__" {
        Some(String::from("https://api.spotify.com/v1/me/tracks?limit=50"))
    } else {
        Some(format!(
            "https://api.spotify.com/v1/playlists/{}/tracks?limit=50",
            url_encode(playlist_id)
        ))
    };

    for _ in 0..20 {
        let Some(url) = next_url.take() else { break };
        let v = spotify_get_json(client, session, &url).await?;
        if let Some(items) = v.get("items").and_then(|i| i.as_array()) {
            for item in items {
                if let Some(track_val) = item.get("track") {
                    if let Some(t) = parse_spotify_track_json(track_val) {
                        tracks.push(t);
                    }
                }
            }
        }
        next_url = v
            .get("next")
            .and_then(|n| n.as_str())
            .map(|s| s.to_string());
    }
    Ok(tracks)
}

async fn search_spotify_tracks(
    client: &reqwest::Client,
    session: &SpotifySession,
    query: &str,
) -> Result<Vec<TrackInfo>, String> {
    let url = format!(
        "https://api.spotify.com/v1/search?q={}&type=track&limit=18",
        url_encode(query)
    );
    let v = spotify_get_json(client, session, &url).await?;
    let mut out = Vec::new();
    if let Some(items) = v
        .get("tracks")
        .and_then(|t| t.get("items"))
        .and_then(|i| i.as_array())
    {
        for item in items {
            if let Some(t) = parse_spotify_track_json(item) {
                out.push(t);
            }
        }
    }
    Ok(out)
}

pub fn parse_spotify_playlists_json(root: &Value) -> Vec<PlaylistSummary> {
    let mut out = Vec::new();
    let Some(items) = root.get("items").and_then(|i| i.as_array()) else {
        return out;
    };
    for item in items {
        let Some(id) = item.get("id").and_then(|x| x.as_str()) else {
            continue;
        };
        let title = item
            .get("name")
            .and_then(|x| x.as_str())
            .unwrap_or("Playlist")
            .to_string();
        let owner = item
            .get("owner")
            .and_then(|o| o.get("display_name"))
            .and_then(|x| x.as_str())
            .map(|s| format!("by {s}"));
        let cover_url = item
            .get("images")
            .and_then(|x| x.as_array())
            .and_then(|arr| arr.first())
            .and_then(|img| img.get("url"))
            .and_then(|u| u.as_str())
            .map(|s| s.to_string());
        let track_count = item
            .get("tracks")
            .and_then(|t| t.get("total"))
            .and_then(|n| n.as_u64())
            .unwrap_or(0) as u32;
        out.push(PlaylistSummary {
            id: id.to_string(),
            provider: String::from("spotify"),
            title,
            subtitle: owner,
            cover_url,
            track_count,
            is_liked_songs: false,
        });
    }
    out
}

pub fn parse_spotify_track_json(v: &Value) -> Option<TrackInfo> {
    if v.get("is_local").and_then(|b| b.as_bool()) == Some(true) {
        return None;
    }
    let sid = v.get("id").and_then(|x| x.as_str())?;
    let title = v.get("name").and_then(|x| x.as_str())?.trim().to_string();
    if title.is_empty() {
        return None;
    }
    let artist = v
        .get("artists")
        .and_then(|a| a.as_array())
        .map(|arr| {
            arr.iter()
                .filter_map(|x| x.get("name").and_then(|n| n.as_str()))
                .collect::<Vec<_>>()
                .join(", ")
        })
        .filter(|s| !s.is_empty())
        .unwrap_or_else(|| String::from("Unknown Artist"));
    let album = v
        .get("album")
        .and_then(|a| a.get("name"))
        .and_then(|n| n.as_str())
        .unwrap_or("Spotify")
        .to_string();
    let cover_url = v
        .get("album")
        .and_then(|a| a.get("images"))
        .and_then(|i| i.as_array())
        .and_then(|arr| arr.first())
        .and_then(|img| img.get("url"))
        .and_then(|u| u.as_str())
        .map(|s| s.to_string());
    let duration_ms = v.get("duration_ms").and_then(|d| d.as_u64()).unwrap_or(0);

    Some(TrackInfo {
        id: format!("sp_{sid}"),
        path: String::new(),
        title,
        artist,
        album,
        duration_ms,
        cover_data_url: None,
        cover_url,
        source: String::from("spotify"),
        source_id: Some(sid.to_string()),
        is_demo: false,
        cached: false,
    })
}

// ---------------------------------------------------------------------------
// YouTube Music Authenticated InnerTube Client
// ---------------------------------------------------------------------------

async fn ytm_innertube_post(
    client: &reqwest::Client,
    endpoint: &str,
    auth_opt: Option<(&str, &str)>,
    body: Value,
) -> Result<Value, String> {
    let url = format!("https://music.youtube.com/youtubei/v1/{endpoint}?prettyPrint=false");
    let mut req = client
        .post(&url)
        .header("User-Agent", BROWSER_UA)
        .header("Origin", YTM_ORIGIN)
        .header("Referer", "https://music.youtube.com/")
        .header("X-Origin", YTM_ORIGIN);

    if let Some((cookie_header, sapisid)) = auth_opt {
        let auth = build_sapisidhash(sapisid, now_secs());
        req = req
            .header("X-Goog-AuthUser", "0")
            .header("Cookie", cookie_header)
            .header("Authorization", auth);
    }

    let resp = req
        .json(&body)
        .timeout(Duration::from_secs(14))
        .send()
        .await
        .map_err(|e| format!("YouTube Music request failed: {e}"))?;

    if !resp.status().is_success() {
        return Err(format!("YouTube Music HTTP {}", resp.status()));
    }

    resp.json::<Value>()
        .await
        .map_err(|e| format!("YouTube Music JSON parse failed: {e}"))
}

async fn ytm_auth_post(
    client: &reqwest::Client,
    endpoint: &str,
    cookie_header: &str,
    sapisid: &str,
    body: Value,
) -> Result<Value, String> {
    ytm_innertube_post(client, endpoint, Some((cookie_header, sapisid)), body).await
}

fn ytm_context() -> Value {
    json!({
        "client": {
            "clientName": YTM_CLIENT_NAME,
            "clientVersion": YTM_CLIENT_VERSION,
            "hl": "en",
            "gl": "US"
        }
    })
}

async fn verify_ytm_account(
    client: &reqwest::Client,
    cookie_header: &str,
    sapisid: &str,
) -> Result<(Option<String>, Option<String>, Option<String>), String> {
    let body = json!({ "context": ytm_context() });
    let root = ytm_auth_post(client, "account/account_menu", cookie_header, sapisid, body).await?;
    parse_ytm_account_menu(&root).ok_or_else(|| {
        String::from(
            "YouTube Music cookies are not signed in or expired. Please sign in again.",
        )
    })
}

pub fn parse_ytm_account_menu(root: &Value) -> Option<(Option<String>, Option<String>, Option<String>)> {
    fn find_header(v: &Value) -> Option<&Value> {
        match v {
            Value::Object(map) => {
                if let Some(h) = map.get("activeAccountHeaderRenderer") {
                    return Some(h);
                }
                for val in map.values() {
                    if let Some(found) = find_header(val) {
                        return Some(found);
                    }
                }
                None
            }
            Value::Array(arr) => arr.iter().find_map(find_header),
            _ => None,
        }
    }

    let hdr = find_header(root)?;
    let display_name = extract_runs_text(hdr.get("accountName")?);
    let handle = hdr.get("channelHandle").and_then(extract_runs_text);
    let avatar_url = hdr
        .get("accountPhoto")
        .and_then(|p| p.get("thumbnails"))
        .and_then(|t| t.as_array())
        .and_then(|arr| arr.last())
        .and_then(|x| x.get("url"))
        .and_then(|u| u.as_str())
        .map(|s| s.to_string());
    Some((display_name, handle, avatar_url))
}

async fn sync_ytm_account_library(
    client: &reqwest::Client,
    ytm: &YtmSession,
) -> Result<(Vec<PlaylistSummary>, usize, Vec<TrackInfo>), String> {
    let mut playlists = Vec::new();
    let liked_tracks = fetch_ytm_playlist_tracks(client, ytm, "FEmusic_liked_videos")
        .await
        .unwrap_or_default();
    let liked_count = liked_tracks.len();

    playlists.push(PlaylistSummary {
        id: String::from("FEmusic_liked_videos"),
        provider: String::from("ytm"),
        title: String::from("Liked Music"),
        subtitle: Some(String::from("YouTube Music Liked Songs")),
        cover_url: liked_tracks.first().and_then(|t| t.cover_url.clone()),
        track_count: liked_count as u32,
        is_liked_songs: true,
    });

    let body = json!({
        "context": ytm_context(),
        "browseId": "FEmusic_liked_playlists"
    });
    if let Ok(root) =
        ytm_auth_post(client, "browse", &ytm.cookie_header, &ytm.sapisid, body).await
    {
        for pl in parse_ytm_library_playlists(&root) {
            if pl.id != "FEmusic_liked_videos" && pl.id != "VLLM" {
                playlists.push(pl);
            }
        }
    }

    // Fetch personalized YouTube Music Home recommendations, History & Liked Music
    let mut picks = Vec::new();
    let home_body = json!({
        "context": ytm_context(),
        "browseId": "FEmusic_home"
    });
    if let Ok(home) =
        ytm_auth_post(client, "browse", &ytm.cookie_header, &ytm.sapisid, home_body).await
    {
        collect_ytm_tracks(&home, &mut picks);
    }

    let hist_body = json!({
        "context": ytm_context(),
        "browseId": "FEmusic_history"
    });
    if let Ok(hist) =
        ytm_auth_post(client, "browse", &ytm.cookie_header, &ytm.sapisid, hist_body).await
    {
        collect_ytm_tracks(&hist, &mut picks);
    }

    picks.extend(liked_tracks.iter().cloned());
    let mut seen_ytm = HashSet::new();
    picks.retain(|t| seen_ytm.insert(t.id.clone()));
    picks.truncate(60);

    Ok((playlists, liked_count, picks))
}

async fn fetch_ytm_playlist_tracks(
    client: &reqwest::Client,
    ytm: &YtmSession,
    browse_id: &str,
) -> Result<Vec<TrackInfo>, String> {
    let (_meta, tracks) = fetch_ytm_playlist_with_meta(
        client,
        Some((ytm.cookie_header.as_str(), ytm.sapisid.as_str())),
        browse_id,
    )
    .await?;
    Ok(tracks)
}

async fn fetch_ytm_playlist_with_meta(
    client: &reqwest::Client,
    auth_opt: Option<(&str, &str)>,
    browse_id: &str,
) -> Result<(Option<(String, Option<String>, Option<String>)>, Vec<TrackInfo>), String> {
    let normalized_id = if browse_id.starts_with("FEmusic_") || browse_id.starts_with("VL") {
        browse_id.to_string()
    } else if browse_id.starts_with("PL")
        || browse_id.starts_with("LM")
        || browse_id.starts_with("RD")
        || browse_id.starts_with("OLAK")
    {
        format!("VL{browse_id}")
    } else {
        browse_id.to_string()
    };

    let body = json!({
        "context": ytm_context(),
        "browseId": normalized_id
    });
    let root = ytm_innertube_post(client, "browse", auth_opt, body).await?;
    let meta = extract_ytm_playlist_header(&root);

    let mut tracks = Vec::new();
    collect_ytm_tracks(&root, &mut tracks);

    let mut next_cont = extract_ytm_continuation(&root);
    let mut seen_cont = HashSet::new();
    for _ in 0..20 {
        let Some(token) = next_cont.take() else { break };
        if !seen_cont.insert(token.clone()) {
            break;
        }
        let cont_body = json!({
            "context": ytm_context(),
            "continuation": token
        });
        let Ok(page) = ytm_innertube_post(client, "browse", auth_opt, cont_body).await else {
            break;
        };
        let before = tracks.len();
        collect_ytm_tracks(&page, &mut tracks);
        if tracks.len() == before {
            break;
        }
        next_cont = extract_ytm_continuation(&page);
    }

    // Deduplicate by videoId while preserving order
    let mut seen = HashSet::new();
    tracks.retain(|t| {
        let key = t.source_id.as_deref().unwrap_or(&t.id).to_string();
        seen.insert(key)
    });
    Ok((meta, tracks))
}

async fn fetch_public_or_auth_ytm_playlist(
    client: &reqwest::Client,
    auth_opt: Option<(&str, &str)>,
    raw_list_id: &str,
) -> Result<ImportedPlaylist, String> {
    let clean_id = raw_list_id.strip_prefix("VL").unwrap_or(raw_list_id);
    let (meta, mut tracks) = fetch_ytm_playlist_with_meta(client, auth_opt, clean_id).await?;

    // Fallback for regular YouTube playlists that don't surface under music.youtube.com WEB_REMIX
    if tracks.is_empty() {
        if let Ok(yt_tracks) = fetch_www_youtube_playlist(client, clean_id).await {
            tracks = yt_tracks;
        }
    }

    if tracks.is_empty() {
        return Err(String::from(
            "No tracks found in that YouTube playlist. Make sure it is public or unlisted.",
        ));
    }

    let (title, subtitle, cover_url) = meta.unwrap_or_else(|| {
        (
            String::from("YouTube Playlist"),
            Some(String::from("Imported YouTube playlist")),
            tracks.first().and_then(|t| t.cover_url.clone()),
        )
    });
    let final_cover = cover_url.or_else(|| tracks.first().and_then(|t| t.cover_url.clone()));

    Ok(ImportedPlaylist {
        id: clean_id.to_string(),
        kind: String::from("playlist"),
        title,
        subtitle: subtitle.or_else(|| Some(format!("Imported YouTube · {} tracks", tracks.len()))),
        cover_url: final_cover,
        tracks,
    })
}

async fn fetch_www_youtube_playlist(
    client: &reqwest::Client,
    list_id: &str,
) -> Result<Vec<TrackInfo>, String> {
    let browse_id = if list_id.starts_with("VL") {
        list_id.to_string()
    } else {
        format!("VL{list_id}")
    };
    let body = json!({
        "context": {
            "client": {
                "clientName": "WEB",
                "clientVersion": "2.20241126.01.00",
                "hl": "en",
                "gl": "US"
            }
        },
        "browseId": browse_id
    });
    let resp = client
        .post("https://www.youtube.com/youtubei/v1/browse?prettyPrint=false")
        .header("User-Agent", BROWSER_UA)
        .header("Origin", "https://www.youtube.com")
        .header("Referer", "https://www.youtube.com/")
        .json(&body)
        .timeout(Duration::from_secs(14))
        .send()
        .await
        .map_err(|e| format!("YouTube playlist fetch failed: {e}"))?;
    if !resp.status().is_success() {
        return Err(format!("YouTube HTTP {}", resp.status()));
    }
    let root: Value = resp
        .json()
        .await
        .map_err(|e| format!("YouTube playlist JSON parse failed: {e}"))?;
    let mut tracks = Vec::new();
    collect_ytm_tracks(&root, &mut tracks);
    let mut seen = HashSet::new();
    tracks.retain(|t| seen.insert(t.id.clone()));
    Ok(tracks)
}

async fn fetch_ytm_single_video_import(
    client: &reqwest::Client,
    auth_opt: Option<(&str, &str)>,
    video_id: &str,
) -> Result<ImportedPlaylist, String> {
    let body = json!({
        "context": ytm_context(),
        "videoId": video_id
    });
    let root = ytm_innertube_post(client, "next", auth_opt, body).await?;
    let mut tracks = Vec::new();
    collect_ytm_tracks(&root, &mut tracks);
    let picked = tracks
        .into_iter()
        .find(|t| t.source_id.as_deref() == Some(video_id))
        .ok_or_else(|| String::from("Could not resolve track details for that YouTube link."))?;
    let title = picked.title.clone();
    let cover_url = picked.cover_url.clone();
    let subtitle = Some(format!("Imported track · {}", picked.artist));
    Ok(ImportedPlaylist {
        id: video_id.to_string(),
        kind: String::from("track"),
        title,
        subtitle,
        cover_url,
        tracks: vec![picked],
    })
}

async fn fetch_full_spotify_playlist_for_import(
    client: &reqwest::Client,
    session: &SpotifySession,
    playlist_id: &str,
) -> Result<ImportedPlaylist, String> {
    let meta_url = format!(
        "https://api.spotify.com/v1/playlists/{}?fields=name,description,images,owner(display_name)",
        url_encode(playlist_id)
    );
    let meta = spotify_get_json(client, session, &meta_url).await?;
    let title = meta
        .get("name")
        .and_then(|v| v.as_str())
        .unwrap_or("Spotify Playlist")
        .to_string();
    let owner = meta
        .pointer("/owner/display_name")
        .and_then(|v| v.as_str())
        .map(|s| format!("By {s}"));
    let cover_url = meta
        .get("images")
        .and_then(|i| i.as_array())
        .and_then(|arr| arr.first())
        .and_then(|img| img.get("url"))
        .and_then(|u| u.as_str())
        .map(|s| s.to_string());
    let tracks = fetch_spotify_playlist_tracks(client, session, playlist_id).await?;
    if tracks.is_empty() {
        return Err(String::from("Empty Spotify playlist."));
    }
    Ok(ImportedPlaylist {
        id: playlist_id.to_string(),
        kind: String::from("playlist"),
        title,
        subtitle: owner.or_else(|| Some(format!("Spotify · {} tracks", tracks.len()))),
        cover_url,
        tracks,
    })
}

pub fn parse_ytm_library_playlists(root: &Value) -> Vec<PlaylistSummary> {
    fn walk(v: &Value, out: &mut Vec<PlaylistSummary>, seen: &mut HashSet<String>) {
        match v {
            Value::Object(map) => {
                if let Some(two) = map.get("musicTwoRowItemRenderer") {
                    if let Some(pl) = parse_ytm_two_row_playlist(two) {
                        if seen.insert(pl.id.clone()) {
                            out.push(pl);
                        }
                    }
                }
                if let Some(resp) = map.get("musicResponsiveListItemRenderer") {
                    if let Some(pl) = parse_ytm_list_playlist(resp) {
                        if seen.insert(pl.id.clone()) {
                            out.push(pl);
                        }
                    }
                }
                for val in map.values() {
                    walk(val, out, seen);
                }
            }
            Value::Array(arr) => {
                for val in arr {
                    walk(val, out, seen);
                }
            }
            _ => {}
        }
    }
    let mut out = Vec::new();
    let mut seen = HashSet::new();
    walk(root, &mut out, &mut seen);
    out
}

fn parse_ytm_two_row_playlist(r: &Value) -> Option<PlaylistSummary> {
    let browse_id = r
        .get("navigationEndpoint")
        .and_then(|n| n.get("browseEndpoint"))
        .and_then(|b| b.get("browseId"))
        .and_then(|s| s.as_str())?;
    let page_type = r
        .get("navigationEndpoint")
        .and_then(|n| n.get("browseEndpoint"))
        .and_then(|b| b.get("browseEndpointContextSupportedConfigs"))
        .and_then(|c| c.get("browseEndpointContextMusicConfig"))
        .and_then(|m| m.get("pageType"))
        .and_then(|p| p.as_str())
        .unwrap_or("");
    if !page_type.is_empty()
        && page_type != "MUSIC_PAGE_TYPE_PLAYLIST"
        && !browse_id.starts_with("VL")
        && !browse_id.starts_with("FEmusic_")
    {
        return None;
    }
    let title = r.get("title").and_then(extract_runs_text)?;
    if title.eq_ignore_ascii_case("New playlist") {
        return None;
    }
    let subtitle = r.get("subtitle").and_then(extract_runs_text);
    let cover_url = extract_best_thumbnail(r.get("thumbnailRenderer"));
    Some(PlaylistSummary {
        id: browse_id.to_string(),
        provider: String::from("ytm"),
        title,
        subtitle,
        cover_url,
        track_count: 0,
        is_liked_songs: browse_id == "VLLM" || browse_id == "FEmusic_liked_videos",
    })
}

fn parse_ytm_list_playlist(r: &Value) -> Option<PlaylistSummary> {
    let browse_id = r
        .get("navigationEndpoint")
        .and_then(|n| n.get("browseEndpoint"))
        .and_then(|b| b.get("browseId"))
        .and_then(|s| s.as_str())?;
    if !browse_id.starts_with("VL") && !browse_id.starts_with("PL") && !browse_id.starts_with("FEmusic_") {
        return None;
    }
    let cols = r.get("flexColumns").and_then(|c| c.as_array())?;
    let title = cols
        .first()
        .and_then(|c| c.get("musicResponsiveListItemFlexColumnRenderer"))
        .and_then(|x| x.get("text"))
        .and_then(extract_runs_text)?;
    let subtitle = cols
        .get(1)
        .and_then(|c| c.get("musicResponsiveListItemFlexColumnRenderer"))
        .and_then(|x| x.get("text"))
        .and_then(extract_runs_text);
    let cover_url = extract_best_thumbnail(r.get("thumbnail"));
    Some(PlaylistSummary {
        id: browse_id.to_string(),
        provider: String::from("ytm"),
        title,
        subtitle,
        cover_url,
        track_count: 0,
        is_liked_songs: browse_id == "VLLM" || browse_id == "FEmusic_liked_videos",
    })
}

fn normalize_song_key(title: &str, artist: &str) -> String {
    let clean = |s: &str| -> String {
        s.to_ascii_lowercase()
            .chars()
            .filter(|c| c.is_ascii_alphanumeric() || *c == ' ')
            .collect::<String>()
            .split_whitespace()
            .collect::<Vec<_>>()
            .join(" ")
    };
    format!("{}|{}", clean(title), clean(artist))
}

fn shuffle_with_rng<T>(items: &mut [T]) {
    if items.len() < 2 {
        return;
    }
    let rnd = generate_random_bytes(items.len() * 4);
    for i in (1..items.len()).rev() {
        let off = (i * 4) % rnd.len().max(4);
        let val = u32::from_le_bytes([
            rnd[off % rnd.len()],
            rnd[(off + 1) % rnd.len()],
            rnd[(off + 2) % rnd.len()],
            rnd[(off + 3) % rnd.len()],
        ]) as usize;
        let j = val % (i + 1);
        items.swap(i, j);
    }
}

fn collect_ytm_next_radio_tracks(root: &Value, allow_omv_fallback: bool) -> Vec<TrackInfo> {
    fn walk(v: &Value, atv_out: &mut Vec<TrackInfo>, fallback_out: &mut Vec<TrackInfo>, allow_omv: bool) {
        match v {
            Value::Object(map) => {
                if let Some(panel) = map.get("playlistPanelVideoRenderer") {
                    let video_type = panel
                        .pointer("/navigationEndpoint/watchEndpoint/watchEndpointMusicSupportedConfigs/watchEndpointMusicConfig/musicVideoType")
                        .and_then(|s| s.as_str());
                    let is_atv = video_type.map_or(true, |vt| vt == "MUSIC_VIDEO_TYPE_ATV");
                    let is_omv = allow_omv && video_type == Some("MUSIC_VIDEO_TYPE_OMV");
                    if is_atv || is_omv {
                        if let Some(video_id) = panel.get("videoId").and_then(|s| s.as_str()) {
                            if !video_id.is_empty() {
                                if let Some(title) = panel.get("title").and_then(extract_runs_text) {
                                    let artist = panel
                                        .get("longBylineText")
                                        .or_else(|| panel.get("shortBylineText"))
                                        .and_then(|b| b.get("runs"))
                                        .and_then(|r| r.as_array())
                                        .and_then(|arr| arr.first())
                                        .and_then(|x| x.get("text"))
                                        .and_then(|s| s.as_str())
                                        .unwrap_or("YouTube Music")
                                        .trim()
                                        .to_string();
                                    let duration_ms = panel
                                        .get("lengthText")
                                        .and_then(extract_runs_text)
                                        .and_then(|s| parse_mm_ss_ms(&s))
                                        .unwrap_or(0);
                                    let cover_url = extract_best_thumbnail(panel.get("thumbnail"));
                                    let tr = TrackInfo {
                                        id: format!("taste_{video_id}"),
                                        path: String::new(),
                                        title,
                                        artist,
                                        album: String::from("For Your Taste"),
                                        duration_ms,
                                        cover_data_url: None,
                                        cover_url,
                                        source: String::from("ytm"),
                                        source_id: Some(video_id.to_string()),
                                        is_demo: false,
                                        cached: false,
                                    };
                                    if is_atv {
                                        atv_out.push(tr);
                                    } else {
                                        fallback_out.push(tr);
                                    }
                                }
                            }
                        }
                    }
                }
                for val in map.values() {
                    walk(val, atv_out, fallback_out, allow_omv);
                }
            }
            Value::Array(arr) => {
                for val in arr {
                    walk(val, atv_out, fallback_out, allow_omv);
                }
            }
            _ => {}
        }
    }
    let mut atv_out = Vec::new();
    let mut fallback_out = Vec::new();
    walk(root, &mut atv_out, &mut fallback_out, allow_omv_fallback);
    if atv_out.is_empty() && allow_omv_fallback {
        atv_out.extend(fallback_out);
    }
    atv_out
}

pub fn parse_ytm_next_radio_tracks(root: &Value) -> Vec<TrackInfo> {
    collect_ytm_next_radio_tracks(root, false)
}

async fn fetch_ytm_radio_for_seed(
    client: &reqwest::Client,
    ytm: Option<&YtmSession>,
    video_id: &str,
) -> Vec<TrackInfo> {
    let mut tracks = Vec::new();
    for playlist_id in [format!("RDAMVM{video_id}"), format!("RD{video_id}")] {
        let body = json!({
            "context": ytm_context(),
            "videoId": video_id,
            "playlistId": playlist_id,
            "isAudioOnly": true,
            "enablePersistentPlaylistPanel": true
        });
        let mut root = if let Some(sess) = ytm {
            ytm_auth_post(client, "next", &sess.cookie_header, &sess.sapisid, body.clone())
                .await
                .ok()
        } else {
            None
        };
        if root.is_none() {
            let url = "https://music.youtube.com/youtubei/v1/next?prettyPrint=false";
            if let Ok(resp) = client
                .post(url)
                .header("User-Agent", BROWSER_UA)
                .header("Origin", YTM_ORIGIN)
                .header("Referer", "https://music.youtube.com/")
                .json(&body)
                .timeout(Duration::from_secs(10))
                .send()
                .await
            {
                if resp.status().is_success() {
                    root = resp.json::<Value>().await.ok();
                }
            }
        }
        if let Some(v) = root {
            tracks.extend(collect_ytm_next_radio_tracks(&v, true));
        }
        if tracks.len() >= 8 {
            break;
        }
    }
    tracks
}

async fn fetch_spotify_recommendations_for_seed(
    client: &reqwest::Client,
    session: &SpotifySession,
    seed_track: &TrackInfo,
    primary_artist: &str,
) -> (Vec<TrackInfo>, bool) {
    let mut out = Vec::new();
    let mut hit_429 = false;

    let mut sp_seed_id = if seed_track.source == "spotify" {
        seed_track.source_id.clone()
    } else {
        None
    };

    if sp_seed_id.is_none() {
        let query = if !primary_artist.is_empty()
            && !primary_artist.eq_ignore_ascii_case("Unknown Artist")
        {
            format!("{} {}", seed_track.title, primary_artist)
        } else {
            seed_track.title.clone()
        };
        match search_spotify_tracks(client, session, &query).await {
            Ok(mut found) => {
                if let Some(first) = found.first() {
                    sp_seed_id = first.source_id.clone();
                }
                if found.len() > 1 {
                    found.remove(0);
                    out.extend(found.into_iter().take(4));
                }
            }
            Err(e) => {
                if e.contains("429") {
                    return (out, true);
                }
            }
        }
    }

    if let Some(ref sid) = sp_seed_id {
        let rec_url = format!(
            "https://api.spotify.com/v1/recommendations?seed_tracks={}&limit=10",
            url_encode(sid)
        );
        match spotify_get_json(client, session, &rec_url).await {
            Ok(v) => {
                if let Some(arr) = v.get("tracks").and_then(|t| t.as_array()) {
                    let mut recs: Vec<TrackInfo> = arr
                        .iter()
                        .filter_map(parse_spotify_track_json)
                        .collect();
                    if !recs.is_empty() {
                        recs.append(&mut out);
                        out = recs;
                    }
                }
            }
            Err(e) => {
                if e.contains("429") {
                    hit_429 = true;
                }
            }
        }

        // Fallback for tokens where /v1/recommendations is restricted:
        // pull the seed artist's genres + top tracks & genre vibe matches.
        if !hit_429 && out.len() < 4 {
            let track_url = format!("https://api.spotify.com/v1/tracks/{}", url_encode(sid));
            if let Ok(tjson) = spotify_get_json(client, session, &track_url).await {
                if let Some(artist_id) = tjson
                    .pointer("/artists/0/id")
                    .and_then(|x| x.as_str())
                {
                    let artist_url = format!("https://api.spotify.com/v1/artists/{}", url_encode(artist_id));
                    if let Ok(ajson) = spotify_get_json(client, session, &artist_url).await {
                        if let Some(genre) = ajson
                            .get("genres")
                            .and_then(|g| g.as_array())
                            .and_then(|arr| arr.first())
                            .and_then(|v| v.as_str())
                        {
                            let gq = format!("genre:\"{genre}\"");
                            if let Ok(mut gtracks) = search_spotify_tracks(client, session, &gq).await {
                                shuffle_with_rng(&mut gtracks);
                                out.extend(gtracks.into_iter().take(6));
                            }
                        }
                    }
                    let top_url = format!(
                        "https://api.spotify.com/v1/artists/{}/top-tracks?market=from_token",
                        url_encode(artist_id)
                    );
                    if let Ok(top_json) = spotify_get_json(client, session, &top_url).await {
                        if let Some(arr) = top_json.get("tracks").and_then(|t| t.as_array()) {
                            let mut tops: Vec<TrackInfo> = arr
                                .iter()
                                .filter_map(parse_spotify_track_json)
                                .collect();
                            shuffle_with_rng(&mut tops);
                            out.extend(tops.into_iter().take(4));
                        }
                    }
                }
            }
        }
    }

    out.retain(|t| !is_non_official_audio_track(t));

    if !hit_429
        && out.len() < 4
        && !primary_artist.is_empty()
        && !primary_artist.eq_ignore_ascii_case("Unknown Artist")
    {
        match search_spotify_tracks(client, session, primary_artist).await {
            Ok(mut hits) => {
                hits.retain(|t| !is_non_official_audio_track(t));
                shuffle_with_rng(&mut hits);
                hits.truncate(6);
                out.extend(hits);
            }
            Err(e) => {
                if e.contains("429") {
                    hit_429 = true;
                }
            }
        }
    }

    (out, hit_429)
}

pub fn is_non_official_audio_track(track: &TrackInfo) -> bool {
    let tl = track.title.trim().to_ascii_lowercase();
    let al = track.album.trim().to_ascii_lowercase();
    let ar = track.artist.trim().to_ascii_lowercase();

    if tl.is_empty() || ar == "youtube" || ar == "youtube music" || ar.ends_with("vevo") {
        return true;
    }

    const VIDEO_MARKERS: &[&str] = &[
        "official video",
        "official music video",
        "music video",
        "official mv",
        "(mv)",
        "[mv]",
        "m/v",
        "lyric video",
        "lyrics video",
        "official lyric",
        "official visualizer",
        "(visualizer)",
        "[visualizer]",
        "(visualiser)",
        "[visualiser]",
        "video edit",
        "vertical video",
        "behind the scenes",
        "making of",
    ];

    const LIVE_TITLE_MARKERS: &[&str] = &[
        "live at ",
        "live from ",
        "live in ",
        "live on ",
        "live version",
        "live performance",
        "live session",
        "live recording",
        "(live)",
        "[live]",
        "(live ",
        "[live ",
        "- live",
        "– live",
        "— live",
        "/ live",
        "| live",
        "tiny desk",
        "live lounge",
        "mtv unplugged",
        "unplugged",
        "colors show",
        "a colors show",
        "vevo ctrl",
    ];

    const DERIVATIVE_MARKERS: &[&str] = &[
        "karaoke",
        "instrumental version",
        "slowed",
        "reverb",
        "sped up",
        "speed up",
        "nightcore",
        "8d audio",
        "bass boosted",
        "(cover)",
        "[cover]",
        "cover by",
    ];

    const LIVE_ALBUM_MARKERS: &[&str] = &[
        "live at ",
        "live from ",
        "live in ",
        "live on ",
        "(live)",
        "[live]",
        "- live",
        "– live",
        "— live",
        "mtv unplugged",
        "live lounge",
        "tiny desk",
        "in concert",
    ];

    if VIDEO_MARKERS.iter().any(|m| tl.contains(m))
        || LIVE_TITLE_MARKERS.iter().any(|m| tl.contains(m))
        || DERIVATIVE_MARKERS.iter().any(|m| tl.contains(m))
        || LIVE_ALBUM_MARKERS.iter().any(|m| al.contains(m))
    {
        return true;
    }

    false
}

pub fn merge_autoplay_recommendations(
    seed_track: &TrackInfo,
    ytm_recs: Vec<TrackInfo>,
    sp_recs: Vec<TrackInfo>,
    exclude_ids: &[String],
    exclude_keys: &[String],
    limit: usize,
) -> Vec<TrackInfo> {
    let mut seen_ids: HashSet<String> = HashSet::new();
    let mut seen_keys: HashSet<String> = HashSet::new();

    seen_ids.insert(seed_track.id.clone());
    if let Some(ref sid) = seed_track.source_id {
        seen_ids.insert(sid.clone());
    }
    seen_keys.insert(normalize_song_key(&seed_track.title, &seed_track.artist));

    for id in exclude_ids {
        if !id.is_empty() {
            seen_ids.insert(id.clone());
        }
    }
    for key in exclude_keys {
        if !key.is_empty() {
            seen_keys.insert(key.clone());
        }
    }

    let filter_valid = |tracks: Vec<TrackInfo>| -> Vec<TrackInfo> {
        let mut local_keys = HashSet::new();
        tracks
            .into_iter()
            .filter(|t| {
                if t.title.trim().is_empty()
                    || is_station_or_non_song(&t.title, "", &t.artist, t.source_id.as_deref())
                    || is_non_official_audio_track(t)
                {
                    return false;
                }
                let sid = t.source_id.as_deref().unwrap_or(&t.id);
                let key = normalize_song_key(&t.title, &t.artist);
                !seen_ids.contains(&t.id)
                    && !seen_ids.contains(sid)
                    && !seen_keys.contains(&key)
                    && local_keys.insert(key)
            })
            .collect()
    };

    let ytm_clean = filter_valid(ytm_recs);
    let sp_clean = filter_valid(sp_recs);
    let max_len = ytm_clean.len().max(sp_clean.len());
    let mut out = Vec::with_capacity(limit);

    let mut try_push = |track: TrackInfo| -> bool {
        if out.len() >= limit {
            return true;
        }
        let sid = track.source_id.as_deref().unwrap_or(&track.id).to_string();
        let key = normalize_song_key(&track.title, &track.artist);
        if seen_ids.contains(&track.id) || seen_ids.contains(&sid) || seen_keys.contains(&key) {
            return false;
        }
        seen_ids.insert(track.id.clone());
        seen_ids.insert(sid);
        seen_keys.insert(key);
        out.push(track);
        out.len() >= limit
    };

    for i in 0..max_len {
        if let Some(y) = ytm_clean.get(i) {
            if try_push(y.clone()) {
                break;
            }
        }
        if let Some(s) = sp_clean.get(i) {
            if try_push(s.clone()) {
                break;
            }
        }
    }

    out
}

async fn generate_taste_recommendations(
    client: &reqwest::Client,
    ytm: Option<&YtmSession>,
    library_tracks: &[TrackInfo],
) -> Vec<TrackInfo> {
    let mut existing_keys: HashSet<String> = HashSet::new();
    let mut existing_ids: HashSet<String> = HashSet::new();
    let mut seed_candidates: Vec<TrackInfo> = Vec::new();

    for t in library_tracks {
        existing_ids.insert(t.id.clone());
        if let Some(ref sid) = t.source_id {
            existing_ids.insert(sid.clone());
        }
        existing_keys.insert(normalize_song_key(&t.title, &t.artist));
        if !t.title.trim().is_empty() && !t.artist.trim().is_empty() {
            seed_candidates.push(t.clone());
        }
    }

    if seed_candidates.is_empty() {
        return Vec::new();
    }

    shuffle_with_rng(&mut seed_candidates);
    let chosen: Vec<TrackInfo> = seed_candidates.into_iter().take(4).collect();

    let mut discovered: Vec<TrackInfo> = Vec::new();
    let radio_futures = chosen.into_iter().map(|seed| async move {
        let mut batch = Vec::new();
        let vid = if matches!(seed.source.as_str(), "ytm" | "youtube") {
            seed.source_id.clone()
        } else {
            let q = format!("{} - {}", seed.artist, seed.title);
            search_ytm_innertube(client, &q)
                .await
                .ok()
                .and_then(|list| list.into_iter().next())
                .and_then(|m| m.source_id)
        };
        if let Some(v) = vid {
            batch.extend(fetch_ytm_radio_for_seed(client, ytm, &v).await);
        }
        let primary_artist = seed
            .artist
            .split([',', '&'])
            .next()
            .unwrap_or(&seed.artist)
            .trim()
            .to_string();
        if !primary_artist.is_empty() && !primary_artist.eq_ignore_ascii_case("YouTube Music") {
            if let Ok(mut artist_hits) = search_ytm_innertube(client, &primary_artist).await {
                artist_hits.truncate(6);
                batch.extend(artist_hits);
            }
        }
        batch
    });

    let batches: Vec<Vec<TrackInfo>> = stream::iter(radio_futures)
        .buffer_unordered(4)
        .collect()
        .await;
    for b in batches {
        discovered.extend(b);
    }

    let mut seen_out = HashSet::new();
    let mut fresh: Vec<TrackInfo> = discovered
        .into_iter()
        .filter(|t| {
            let sid = t.source_id.as_deref().unwrap_or(&t.id);
            let key = normalize_song_key(&t.title, &t.artist);
            !existing_ids.contains(sid)
                && !existing_keys.contains(&key)
                && seen_out.insert(key)
        })
        .collect();

    shuffle_with_rng(&mut fresh);
    fresh.truncate(36);
    fresh
}

fn collect_ytm_tracks(v: &Value, out: &mut Vec<TrackInfo>) {
    match v {
        Value::Object(map) => {
            if let Some(renderer) = map.get("musicResponsiveListItemRenderer") {
                if let Some(t) = parse_ytm_list_track(renderer) {
                    out.push(t);
                }
            }
            if let Some(two_row) = map.get("musicTwoRowItemRenderer") {
                if let Some(t) = parse_ytm_two_row_track(two_row) {
                    out.push(t);
                }
            }
            if let Some(panel) = map.get("playlistPanelVideoRenderer") {
                if let Some(t) = parse_yt_panel_or_video_renderer(panel) {
                    out.push(t);
                }
            }
            if let Some(pv) = map.get("playlistVideoRenderer") {
                if let Some(t) = parse_yt_panel_or_video_renderer(pv) {
                    out.push(t);
                }
            }
            for val in map.values() {
                collect_ytm_tracks(val, out);
            }
        }
        Value::Array(arr) => {
            for val in arr {
                collect_ytm_tracks(val, out);
            }
        }
        _ => {}
    }
}

fn parse_yt_panel_or_video_renderer(r: &Value) -> Option<TrackInfo> {
    let video_id = r.get("videoId").and_then(|s| s.as_str())?.trim();
    if video_id.is_empty() {
        return None;
    }
    let title = r.get("title").and_then(extract_runs_text)?;
    let artist = r
        .get("shortBylineText")
        .or_else(|| r.get("longBylineText"))
        .and_then(extract_runs_text)
        .unwrap_or_else(|| String::from("YouTube"));
    let duration_ms = r
        .get("lengthText")
        .and_then(extract_runs_text)
        .and_then(|s| parse_mm_ss_ms(&s))
        .unwrap_or(0);
    let cover_url = extract_best_thumbnail(r.get("thumbnail"));
    Some(TrackInfo {
        id: format!("ytm_{video_id}"),
        path: String::new(),
        title,
        artist,
        album: String::from("YouTube"),
        duration_ms,
        cover_data_url: None,
        cover_url,
        source: String::from("ytm"),
        source_id: Some(video_id.to_string()),
        is_demo: false,
        cached: false,
    })
}

fn append_imported_playlists(
    list: &[ImportedPlaylist],
    provider: &str,
    out_playlists: &mut Vec<PlaylistSummary>,
    out_picks: &mut Vec<TrackInfo>,
) {
    for imp in list {
        out_playlists.push(PlaylistSummary {
            id: format!("imported:{}", imp.id),
            provider: provider.to_string(),
            title: imp.title.clone(),
            subtitle: imp.subtitle.clone(),
            cover_url: imp.cover_url.clone(),
            track_count: imp.tracks.len() as u32,
            is_liked_songs: false,
        });
        for t in imp.tracks.iter().take(6) {
            out_picks.push(t.clone());
        }
    }
}

fn extract_ytm_continuation(v: &Value) -> Option<String> {
    match v {
        Value::Object(map) => {
            if let Some(token) = map
                .get("nextContinuationData")
                .and_then(|c| c.get("continuation"))
                .and_then(|s| s.as_str())
                .filter(|s| !s.is_empty())
            {
                return Some(token.to_string());
            }
            if let Some(token) = map
                .get("continuationCommand")
                .and_then(|c| c.get("token"))
                .and_then(|s| s.as_str())
                .filter(|s| !s.is_empty())
            {
                return Some(token.to_string());
            }
            for val in map.values() {
                if let Some(found) = extract_ytm_continuation(val) {
                    return Some(found);
                }
            }
            None
        }
        Value::Array(arr) => arr.iter().find_map(extract_ytm_continuation),
        _ => None,
    }
}

fn extract_ytm_playlist_header(root: &Value) -> Option<(String, Option<String>, Option<String>)> {
    fn find_header(v: &Value) -> Option<(String, Option<String>, Option<String>)> {
        match v {
            Value::Object(map) => {
                for key in [
                    "musicResponsiveHeaderRenderer",
                    "musicDetailHeaderRenderer",
                    "playlistHeaderRenderer",
                ] {
                    if let Some(h) = map.get(key) {
                        if let Some(title) = h.get("title").and_then(extract_runs_text) {
                            let sub = h
                                .get("subtitle")
                                .or_else(|| h.get("secondSubtitle"))
                                .or_else(|| h.get("ownerText"))
                                .and_then(extract_runs_text);
                            let cover = extract_best_thumbnail(
                                h.get("thumbnail").or_else(|| h.get("playlistHeaderBanner")),
                            );
                            return Some((title, sub, cover));
                        }
                    }
                }
                for val in map.values() {
                    if let Some(found) = find_header(val) {
                        return Some(found);
                    }
                }
                None
            }
            Value::Array(arr) => arr.iter().find_map(find_header),
            _ => None,
        }
    }
    find_header(root)
}

async fn resolve_redirect_url(client: &reqwest::Client, url: &str) -> Option<String> {
    let resp = client
        .get(url)
        .header("User-Agent", BROWSER_UA)
        .timeout(Duration::from_secs(10))
        .send()
        .await
        .ok()?;
    Some(resp.url().to_string())
}

fn extract_query_param(url: &str, target: &str) -> Option<String> {
    let query = url.split('?').nth(1)?.split('#').next()?;
    for pair in query.split('&') {
        let mut kv = pair.splitn(2, '=');
        let k = kv.next()?.trim();
        let v = kv.next().unwrap_or("").trim();
        if k.eq_ignore_ascii_case(target) && !v.is_empty() {
            return Some(url_decode(v));
        }
    }
    None
}

pub fn parse_youtube_resource_url(raw: &str) -> Result<(String, String), String> {
    let trimmed = raw.trim();
    if trimmed.is_empty() {
        return Err(String::from("Enter a YouTube or YouTube Music playlist URL."));
    }
    if let Some(list_id) = extract_query_param(trimmed, "list") {
        if !list_id.is_empty() {
            return Ok((String::from("playlist"), list_id));
        }
    }
    if let Some(vid) = extract_query_param(trimmed, "v") {
        if !vid.is_empty() {
            return Ok((String::from("track"), vid));
        }
    }
    if let Some(idx) = trimmed.find("youtu.be/") {
        let rest = &trimmed[idx + "youtu.be/".len()..];
        let vid = rest.split(['?', '#', '/']).next().unwrap_or("").trim();
        if !vid.is_empty() {
            return Ok((String::from("track"), vid.to_string()));
        }
    }
    // Raw YouTube playlist ID pasted directly (e.g. PL..., OLAK..., VLPL...)
    if (trimmed.starts_with("PL") || trimmed.starts_with("OLAK") || trimmed.starts_with("VL"))
        && !trimmed.contains('/')
        && !trimmed.contains(' ')
    {
        return Ok((String::from("playlist"), trimmed.to_string()));
    }
    Err(String::from(
        "Could not recognize YouTube URL. Expected a playlist link like https://music.youtube.com/playlist?list=...",
    ))
}

fn is_station_or_non_song(title: &str, subtitle: &str, artist: &str, playlist_id: Option<&str>) -> bool {
    if let Some(pid) = playlist_id {
        if pid.starts_with("RD")
            || pid.starts_with("VL")
            || pid.starts_with("OLAK")
            || pid.starts_with("PL")
        {
            return true;
        }
    }
    let tl = title.trim().to_ascii_lowercase();
    let sl = subtitle.trim().to_ascii_lowercase();
    let al = artist.trim().to_ascii_lowercase();
    if tl.is_empty() || al == "youtube music" {
        return true;
    }
    if tl.contains("youtube station")
        || tl.contains(": the station")
        || tl.contains("station (live)")
        || tl.contains("romantic station")
        || tl.contains("supermix")
        || tl.contains("replay mix")
        || tl.contains("discover mix")
        || tl.contains("new release mix")
        || tl.contains("archive mix")
        || tl.contains("playlist")
        || tl.contains("radio")
        || tl.contains("mixtape")
        || tl.contains("full album")
        || tl.contains("24/7")
        || tl.contains("loop tour")
    {
        return true;
    }
    sl.contains("station")
        || sl.contains("playlist")
        || sl.contains("album")
        || sl.contains("podcast")
        || sl.contains("episode")
        || sl.starts_with("radio")
}

fn parse_ytm_two_row_track(r: &Value) -> Option<TrackInfo> {
    let watch = r
        .get("navigationEndpoint")
        .and_then(|n| n.get("watchEndpoint"))?;
    let video_id = watch.get("videoId").and_then(|s| s.as_str())?;
    if video_id.is_empty() {
        return None;
    }
    let playlist_id = watch.get("playlistId").and_then(|s| s.as_str());
    let video_type = watch
        .pointer("/watchEndpointMusicSupportedConfigs/watchEndpointMusicConfig/musicVideoType")
        .and_then(|s| s.as_str());
    if let Some(vt) = video_type {
        if !matches!(
            vt,
            "MUSIC_VIDEO_TYPE_ATV" | "MUSIC_VIDEO_TYPE_OMV" | "MUSIC_VIDEO_TYPE_UGC"
        ) {
            return None;
        }
    }

    let title = r.get("title").and_then(extract_runs_text)?;
    let subtitle = r
        .get("subtitle")
        .and_then(extract_runs_text)
        .unwrap_or_else(|| String::from("YouTube Music"));
    let artist = subtitle
        .split(['•', '·'])
        .map(str::trim)
        .find(|s| {
            !s.is_empty()
                && !s.eq_ignore_ascii_case("Song")
                && !s.eq_ignore_ascii_case("Video")
        })
        .unwrap_or("YouTube Music")
        .to_string();

    if is_station_or_non_song(&title, &subtitle, &artist, playlist_id) {
        return None;
    }

    let cover_url = extract_best_thumbnail(r.get("thumbnailRenderer"));
    Some(TrackInfo {
        id: format!("ytm_{video_id}"),
        path: String::new(),
        title,
        artist,
        album: String::from("YouTube Music"),
        duration_ms: 0,
        cover_data_url: None,
        cover_url,
        source: String::from("ytm"),
        source_id: Some(video_id.to_string()),
        is_demo: false,
        cached: false,
    })
}

fn parse_ytm_list_track(r: &Value) -> Option<TrackInfo> {
    let video_id = r
        .get("playlistItemData")
        .and_then(|p| p.get("videoId"))
        .and_then(|s| s.as_str())
        .or_else(|| {
            r.get("overlay")
                .and_then(|o| o.get("musicItemThumbnailOverlayRenderer"))
                .and_then(|m| m.get("content"))
                .and_then(|c| c.get("musicPlayButtonRenderer"))
                .and_then(|b| b.get("playNavigationEndpoint"))
                .and_then(|n| n.get("watchEndpoint"))
                .and_then(|w| w.get("videoId"))
                .and_then(|s| s.as_str())
        })?;
    if video_id.is_empty() {
        return None;
    }

    let cols = r.get("flexColumns").and_then(|c| c.as_array())?;
    let title = cols
        .first()
        .and_then(|c| c.get("musicResponsiveListItemFlexColumnRenderer"))
        .and_then(|x| x.get("text"))
        .and_then(extract_runs_text)?;

    let mut artist = String::from("Unknown Artist");
    let mut album = String::from("YouTube Music");
    let mut duration_ms = 0_u64;

    if let Some(runs) = cols
        .get(1)
        .and_then(|c| c.get("musicResponsiveListItemFlexColumnRenderer"))
        .and_then(|x| x.get("text"))
        .and_then(|t| t.get("runs"))
        .and_then(|r| r.as_array())
    {
        let parts: Vec<&str> = runs
            .iter()
            .filter_map(|run| run.get("text").and_then(|s| s.as_str()))
            .map(str::trim)
            .filter(|s| !s.is_empty() && *s != "•" && *s != "·" && *s != "&" && *s != ",")
            .collect();
        if let Some(first_a) = parts.first() {
            artist = (*first_a).to_string();
        }
        for p in parts.iter().skip(1) {
            if let Some(ms) = parse_mm_ss_ms(p) {
                duration_ms = ms;
            } else if album == "YouTube Music" && !p.contains("plays") && !p.contains("views") {
                album = (*p).to_string();
            }
        }
    }

    if duration_ms == 0 {
        if let Some(fixed) = r.get("fixedColumns").and_then(|f| f.as_array()) {
            for col in fixed {
                if let Some(txt) = col
                    .get("musicResponsiveListItemFixedColumnRenderer")
                    .and_then(|x| x.get("text"))
                    .and_then(extract_runs_text)
                {
                    if let Some(ms) = parse_mm_ss_ms(&txt) {
                        duration_ms = ms;
                    }
                }
            }
        }
    }

    if is_station_or_non_song(&title, "", &artist, None) {
        return None;
    }

    let cover_url = extract_best_thumbnail(r.get("thumbnail"));
    Some(TrackInfo {
        id: format!("ytm_{video_id}"),
        path: String::new(),
        title,
        artist,
        album,
        duration_ms,
        cover_data_url: None,
        cover_url,
        source: String::from("ytm"),
        source_id: Some(video_id.to_string()),
        is_demo: false,
        cached: false,
    })
}

fn extract_runs_text(v: &Value) -> Option<String> {
    if let Some(simple) = v.get("simpleText").and_then(|s| s.as_str()) {
        let t = simple.trim();
        if !t.is_empty() {
            return Some(t.to_string());
        }
    }
    let runs = v.get("runs")?.as_array()?;
    let joined: String = runs
        .iter()
        .filter_map(|r| r.get("text").and_then(|s| s.as_str()))
        .collect();
    let t = joined.trim();
    if t.is_empty() {
        None
    } else {
        Some(t.to_string())
    }
}

fn extract_best_thumbnail(v: Option<&Value>) -> Option<String> {
    let val = v?;
    fn find_thumbs(node: &Value) -> Option<&Vec<Value>> {
        match node {
            Value::Object(map) => {
                if let Some(Value::Array(arr)) = map.get("thumbnails") {
                    return Some(arr);
                }
                for child in map.values() {
                    if let Some(found) = find_thumbs(child) {
                        return Some(found);
                    }
                }
                None
            }
            Value::Array(arr) => arr.iter().find_map(find_thumbs),
            _ => None,
        }
    }
    find_thumbs(val)?
        .last()
        .and_then(|t| t.get("url"))
        .and_then(|u| u.as_str())
        .map(upgrade_artwork_url)
}

fn parse_mm_ss_ms(raw: &str) -> Option<u64> {
    let parts: Vec<&str> = raw.trim().split(':').collect();
    match parts.as_slice() {
        [m, s] => {
            let min: u64 = m.parse().ok()?;
            let sec: u64 = s.parse().ok()?;
            Some((min * 60 + sec) * 1000)
        }
        [h, m, s] => {
            let hr: u64 = h.parse().ok()?;
            let min: u64 = m.parse().ok()?;
            let sec: u64 = s.parse().ok()?;
            Some((hr * 3600 + min * 60 + sec) * 1000)
        }
        _ => None,
    }
}

// ---------------------------------------------------------------------------
// Encrypted Disk Store (Windows DPAPI + fallback) & Crypto Primitives
// ---------------------------------------------------------------------------

fn load_stored_accounts(path: &PathBuf) -> Option<StoredAccounts> {
    let text = std::fs::read_to_string(path).ok()?;
    let trimmed = text.trim();
    if let Some(b64) = trimmed.strip_prefix("DPAPI:") {
        let encrypted = STANDARD.decode(b64).ok()?;
        let plain = dpapi_unprotect(&encrypted)?;
        return serde_json::from_slice(&plain).ok();
    }
    if let Some(b64) = trimmed.strip_prefix("PLAIN:") {
        let plain = STANDARD.decode(b64).ok()?;
        return serde_json::from_slice(&plain).ok();
    }
    serde_json::from_str(trimmed).ok()
}

fn save_stored_accounts(path: &PathBuf, stored: &StoredAccounts) -> Result<(), String> {
    if let Some(parent) = path.parent() {
        std::fs::create_dir_all(parent)
            .map_err(|e| format!("Failed creating accounts directory: {e}"))?;
    }
    let json = serde_json::to_vec_pretty(stored)
        .map_err(|e| format!("Failed serializing accounts: {e}"))?;

    let payload = if let Some(cipher) = dpapi_protect(&json) {
        format!("DPAPI:{}", STANDARD.encode(cipher))
    } else {
        format!("PLAIN:{}", STANDARD.encode(json))
    };

    std::fs::write(path, payload).map_err(|e| format!("Failed writing accounts store: {e}"))
}

#[cfg(target_os = "windows")]
mod win_dpapi {
    use std::ffi::c_void;
    use std::ptr;

    #[repr(C)]
    struct DataBlob {
        cb_data: u32,
        pb_data: *mut u8,
    }

    #[link(name = "crypt32")]
    extern "system" {
        fn CryptProtectData(
            p_data_in: *const DataBlob,
            sz_data_descr: *const u16,
            p_optional_entropy: *const DataBlob,
            pv_reserved: *mut c_void,
            p_prompt_struct: *mut c_void,
            dw_flags: u32,
            p_data_out: *mut DataBlob,
        ) -> i32;

        fn CryptUnprotectData(
            p_data_in: *const DataBlob,
            ppsz_data_descr: *mut *mut u16,
            p_optional_entropy: *const DataBlob,
            pv_reserved: *mut c_void,
            p_prompt_struct: *mut c_void,
            dw_flags: u32,
            p_data_out: *mut DataBlob,
        ) -> i32;
    }

    #[link(name = "kernel32")]
    extern "system" {
        fn LocalFree(h_mem: *mut c_void) -> *mut c_void;
    }

    #[link(name = "bcrypt")]
    extern "system" {
        fn BCryptGenRandom(
            h_algorithm: *mut c_void,
            pb_buffer: *mut u8,
            cb_buffer: u32,
            dw_flags: u32,
        ) -> i32;
    }

    const BCRYPT_USE_SYSTEM_PREFERRED_RNG: u32 = 0x0000_0002;
    const CRYPTPROTECT_UI_FORBIDDEN: u32 = 0x01;

    pub fn protect(plain: &[u8]) -> Option<Vec<u8>> {
        let in_blob = DataBlob {
            cb_data: plain.len() as u32,
            pb_data: plain.as_ptr() as *mut u8,
        };
        let mut out_blob = DataBlob {
            cb_data: 0,
            pb_data: ptr::null_mut(),
        };
        // SAFETY: Valid input byte slice and output DataBlob; output buffer freed via LocalFree.
        let ok = unsafe {
            CryptProtectData(
                &in_blob,
                ptr::null(),
                ptr::null(),
                ptr::null_mut(),
                ptr::null_mut(),
                CRYPTPROTECT_UI_FORBIDDEN,
                &mut out_blob,
            )
        };
        if ok == 0 || out_blob.pb_data.is_null() {
            return None;
        }
        let slice = unsafe { std::slice::from_raw_parts(out_blob.pb_data, out_blob.cb_data as usize) };
        let result = slice.to_vec();
        unsafe {
            LocalFree(out_blob.pb_data as *mut c_void);
        }
        Some(result)
    }

    pub fn unprotect(cipher: &[u8]) -> Option<Vec<u8>> {
        let in_blob = DataBlob {
            cb_data: cipher.len() as u32,
            pb_data: cipher.as_ptr() as *mut u8,
        };
        let mut out_blob = DataBlob {
            cb_data: 0,
            pb_data: ptr::null_mut(),
        };
        // SAFETY: Valid cipher slice and output DataBlob; output buffer freed via LocalFree.
        let ok = unsafe {
            CryptUnprotectData(
                &in_blob,
                ptr::null_mut(),
                ptr::null(),
                ptr::null_mut(),
                ptr::null_mut(),
                CRYPTPROTECT_UI_FORBIDDEN,
                &mut out_blob,
            )
        };
        if ok == 0 || out_blob.pb_data.is_null() {
            return None;
        }
        let slice = unsafe { std::slice::from_raw_parts(out_blob.pb_data, out_blob.cb_data as usize) };
        let result = slice.to_vec();
        unsafe {
            LocalFree(out_blob.pb_data as *mut c_void);
        }
        Some(result)
    }

    pub fn random_bytes(len: usize) -> Option<Vec<u8>> {
        let mut buf = vec![0u8; len];
        // SAFETY: Filling caller-owned buffer using Windows system-preferred CSPRNG.
        let status = unsafe {
            BCryptGenRandom(
                ptr::null_mut(),
                buf.as_mut_ptr(),
                len as u32,
                BCRYPT_USE_SYSTEM_PREFERRED_RNG,
            )
        };
        if status == 0 {
            Some(buf)
        } else {
            None
        }
    }
}

fn dpapi_protect(plain: &[u8]) -> Option<Vec<u8>> {
    if let Some(bridge) = crate::platform_bridge() {
        if let Some(cipher) = bridge.protect_secret(plain.to_vec()) {
            return Some(cipher);
        }
    }
    #[cfg(target_os = "windows")]
    {
        win_dpapi::protect(plain)
    }
    #[cfg(not(target_os = "windows"))]
    {
        let _ = plain;
        None
    }
}

fn dpapi_unprotect(cipher: &[u8]) -> Option<Vec<u8>> {
    if let Some(bridge) = crate::platform_bridge() {
        if let Some(plain) = bridge.unprotect_secret(cipher.to_vec()) {
            return Some(plain);
        }
    }
    #[cfg(target_os = "windows")]
    {
        win_dpapi::unprotect(cipher)
    }
    #[cfg(not(target_os = "windows"))]
    {
        let _ = cipher;
        None
    }
}

fn generate_random_bytes(len: usize) -> Vec<u8> {
    #[cfg(target_os = "windows")]
    if let Some(b) = win_dpapi::random_bytes(len) {
        return b;
    }

    #[cfg(not(target_os = "windows"))]
    if let Ok(mut f) = std::fs::File::open("/dev/urandom") {
        let mut buf = vec![0u8; len];
        if f.read_exact(&mut buf).is_ok() {
            return buf;
        }
    }

    // Fallback entropy mixer using SHA-256
    let mut out = Vec::with_capacity(len);
    let mut seed = now_ms().to_le_bytes().to_vec();
    seed.extend_from_slice(&std::process::id().to_le_bytes());
    let mut counter = 0_u64;
    while out.len() < len {
        counter += 1;
        let mut block = seed.clone();
        block.extend_from_slice(&counter.to_le_bytes());
        let h = sha256_digest(&block);
        let take = (len - out.len()).min(h.len());
        out.extend_from_slice(&h[..take]);
    }
    out
}

pub fn url_encode(raw: &str) -> String {
    let mut out = String::with_capacity(raw.len());
    for b in raw.bytes() {
        match b {
            b'A'..=b'Z' | b'a'..=b'z' | b'0'..=b'9' | b'-' | b'_' | b'.' | b'~' => {
                out.push(b as char);
            }
            _ => {
                out.push_str(&format!("%{b:02X}"));
            }
        }
    }
    out
}

pub fn url_decode(raw: &str) -> String {
    let bytes = raw.as_bytes();
    let mut out = Vec::with_capacity(bytes.len());
    let mut i = 0;
    while i < bytes.len() {
        if bytes[i] == b'%' && i + 2 < bytes.len() {
            if let Ok(hex_str) = std::str::from_utf8(&bytes[i + 1..i + 3]) {
                if let Ok(val) = u8::from_str_radix(hex_str, 16) {
                    out.push(val);
                    i += 3;
                    continue;
                }
            }
        } else if bytes[i] == b'+' {
            out.push(b' ');
            i += 1;
            continue;
        }
        out.push(bytes[i]);
        i += 1;
    }
    String::from_utf8_lossy(&out).into_owned()
}

/// Pure-Rust FIPS 180-4 SHA-1 digest returned as lowercase hex (used for YTM SAPISIDHASH).
pub fn sha1_hex(data: &[u8]) -> String {
    let mut h0: u32 = 0x67452301;
    let mut h1: u32 = 0xEFCDAB89;
    let mut h2: u32 = 0x98BADCFE;
    let mut h3: u32 = 0x10325476;
    let mut h4: u32 = 0xC3D2E1F0;

    let bit_len = (data.len() as u64) * 8;
    let mut msg = data.to_vec();
    msg.push(0x80);
    while msg.len() % 64 != 56 {
        msg.push(0);
    }
    msg.extend_from_slice(&bit_len.to_be_bytes());

    for chunk in msg.chunks_exact(64) {
        let mut w = [0u32; 80];
        for i in 0..16 {
            w[i] = u32::from_be_bytes([
                chunk[i * 4],
                chunk[i * 4 + 1],
                chunk[i * 4 + 2],
                chunk[i * 4 + 3],
            ]);
        }
        for i in 16..80 {
            w[i] = (w[i - 3] ^ w[i - 8] ^ w[i - 14] ^ w[i - 16]).rotate_left(1);
        }

        let (mut a, mut b, mut c, mut d, mut e) = (h0, h1, h2, h3, h4);
        for (i, &wi) in w.iter().enumerate() {
            let (f, k) = match i {
                0..=19 => ((b & c) | ((!b) & d), 0x5A827999_u32),
                20..=39 => (b ^ c ^ d, 0x6ED9EBA1_u32),
                40..=59 => ((b & c) | (b & d) | (c & d), 0x8F1BBCDC_u32),
                _ => (b ^ c ^ d, 0xCA62C1D6_u32),
            };
            let temp = a
                .rotate_left(5)
                .wrapping_add(f)
                .wrapping_add(e)
                .wrapping_add(k)
                .wrapping_add(wi);
            e = d;
            d = c;
            c = b.rotate_left(30);
            b = a;
            a = temp;
        }
        h0 = h0.wrapping_add(a);
        h1 = h1.wrapping_add(b);
        h2 = h2.wrapping_add(c);
        h3 = h3.wrapping_add(d);
        h4 = h4.wrapping_add(e);
    }

    format!("{h0:08x}{h1:08x}{h2:08x}{h3:08x}{h4:08x}")
}

/// Pure-Rust FIPS 180-4 SHA-256 digest (used for Spotify OAuth PKCE S256).
pub fn sha256_digest(data: &[u8]) -> [u8; 32] {
    const K: [u32; 64] = [
        0x428a2f98, 0x71374491, 0xb5c0fbcf, 0xe9b5dba5, 0x3956c25b, 0x59f111f1, 0x923f82a4, 0xab1c5ed5,
        0xd807aa98, 0x12835b01, 0x243185be, 0x550c7dc3, 0x72be5d74, 0x80deb1fe, 0x9bdc06a7, 0xc19bf174,
        0xe49b69c1, 0xefbe4786, 0x0fc19dc6, 0x240ca1cc, 0x2de92c6f, 0x4a7484aa, 0x5cb0a9dc, 0x76f988da,
        0x983e5152, 0xa831c66d, 0xb00327c8, 0xbf597fc7, 0xc6e00bf3, 0xd5a79147, 0x06ca6351, 0x14292967,
        0x27b70a85, 0x2e1b2138, 0x4d2c6dfc, 0x53380d13, 0x650a7354, 0x766a0abb, 0x81c2c92e, 0x92722c85,
        0xa2bfe8a1, 0xa81a664b, 0xc24b8b70, 0xc76c51a3, 0xd192e819, 0xd6990624, 0xf40e3585, 0x106aa070,
        0x19a4c116, 0x1e376c08, 0x2748774c, 0x34b0bcb5, 0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f, 0x682e6ff3,
        0x748f82ee, 0x78a5636f, 0x84c87814, 0x8cc70208, 0x90befffa, 0xa4506ceb, 0xbef9a3f7, 0xc67178f2,
    ];

    let mut h: [u32; 8] = [
        0x6a09e667, 0xbb67ae85, 0x3c6ef372, 0xa54ff53a, 0x510e527f, 0x9b05688c, 0x1f83d9ab, 0x5be0cd19,
    ];

    let bit_len = (data.len() as u64) * 8;
    let mut msg = data.to_vec();
    msg.push(0x80);
    while msg.len() % 64 != 56 {
        msg.push(0);
    }
    msg.extend_from_slice(&bit_len.to_be_bytes());

    for chunk in msg.chunks_exact(64) {
        let mut w = [0u32; 64];
        for i in 0..16 {
            w[i] = u32::from_be_bytes([
                chunk[i * 4],
                chunk[i * 4 + 1],
                chunk[i * 4 + 2],
                chunk[i * 4 + 3],
            ]);
        }
        for i in 16..64 {
            let s0 = w[i - 15].rotate_right(7) ^ w[i - 15].rotate_right(18) ^ (w[i - 15] >> 3);
            let s1 = w[i - 2].rotate_right(17) ^ w[i - 2].rotate_right(19) ^ (w[i - 2] >> 10);
            w[i] = w[i - 16]
                .wrapping_add(s0)
                .wrapping_add(w[i - 7])
                .wrapping_add(s1);
        }

        let [mut a, mut b, mut c, mut d, mut e, mut f, mut g, mut hh] = h;
        for i in 0..64 {
            let s1 = e.rotate_right(6) ^ e.rotate_right(11) ^ e.rotate_right(25);
            let ch = (e & f) ^ ((!e) & g);
            let temp1 = hh
                .wrapping_add(s1)
                .wrapping_add(ch)
                .wrapping_add(K[i])
                .wrapping_add(w[i]);
            let s0 = a.rotate_right(2) ^ a.rotate_right(13) ^ a.rotate_right(22);
            let maj = (a & b) ^ (a & c) ^ (b & c);
            let temp2 = s0.wrapping_add(maj);

            hh = g;
            g = f;
            f = e;
            e = d.wrapping_add(temp1);
            d = c;
            c = b;
            b = a;
            a = temp1.wrapping_add(temp2);
        }

        let vals = [a, b, c, d, e, f, g, hh];
        for (slot, val) in h.iter_mut().zip(vals.iter()) {
            *slot = slot.wrapping_add(*val);
        }
    }

    let mut out = [0u8; 32];
    for (i, word) in h.iter().enumerate() {
        out[i * 4..i * 4 + 4].copy_from_slice(&word.to_be_bytes());
    }
    out
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn sha1_matches_fips_vector() {
        assert_eq!(sha1_hex(b"abc"), "a9993e364706816aba3e25717850c26c9cd0d89d");
    }

    #[test]
    fn sha256_matches_fips_vector_for_pkce() {
        let digest = sha256_digest(b"abc");
        let hex: String = digest.iter().map(|b| format!("{b:02x}")).collect();
        assert_eq!(
            hex,
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
        );
    }

    #[test]
    fn extracts_sapisid_and_builds_sapisidhash() {
        let header = normalize_cookie_input("Cookie: SID=abc; __Secure-3PAPISID=secret123; SAPISID=old").unwrap();
        let sapisid = extract_sapisid(&header).unwrap();
        assert_eq!(sapisid, "secret123");
        let auth = build_sapisidhash(&sapisid, 1700000000);
        assert!(auth.starts_with("SAPISIDHASH 1700000000_"));
        assert_eq!(auth.len(), "SAPISIDHASH 1700000000_".len() + 40);
    }

    #[test]
    fn parses_json_cookie_export() {
        let raw = r#"[{"name":"SAPISID","value":"xyz789"},{"name":"SID","value":"sid1"}]"#;
        let header = normalize_cookie_input(raw).unwrap();
        assert!(header.contains("SAPISID=xyz789"));
        assert_eq!(extract_sapisid(&header).as_deref(), Some("xyz789"));
    }

    #[test]
    fn dpapi_roundtrip_encrypts_store() {
        let dir = std::env::temp_dir().join("sonido_accounts_test");
        let _ = std::fs::remove_dir_all(&dir);
        let path = dir.join("accounts.dat");
        let stored = StoredAccounts {
            spotify_client_id: String::from("cid_123"),
            spotify: None,
            youtube_music: Some(YtmSession {
                cookie_header: String::from("SAPISID=secret"),
                sapisid: String::from("secret"),
                display_name: Some(String::from("Kushal")),
                handle: Some(String::from("@kushal")),
                avatar_url: None,
            }),
            imported_spotify_playlists: Vec::new(),
            imported_ytm_playlists: Vec::new(),
        };
        save_stored_accounts(&path, &stored).unwrap();
        let loaded = load_stored_accounts(&path).unwrap();
        assert_eq!(loaded.spotify_client_id, "cid_123");
        assert_eq!(
            loaded.youtube_music.unwrap().display_name.as_deref(),
            Some("Kushal")
        );
        let _ = std::fs::remove_dir_all(&dir);
    }

    #[test]
    fn parses_spotify_playlist_and_track_json() {
        let pl = json!({
            "items": [{
                "id": "37i9dQZF1DXcBWIGoYBM5M",
                "name": "Today's Top Hits",
                "owner": { "display_name": "Spotify" },
                "images": [{ "url": "https://img.example/cover.jpg" }],
                "tracks": { "total": 50 }
            }]
        });
        let parsed_pls = parse_spotify_playlists_json(&pl);
        assert_eq!(parsed_pls.len(), 1);
        assert_eq!(parsed_pls[0].provider, "spotify");
        assert_eq!(parsed_pls[0].track_count, 50);

        let trk = json!({
            "id": "4iV5W9uYEdYUVa79Axb7Rh",
            "name": "Starboy",
            "duration_ms": 230453,
            "artists": [{ "name": "The Weeknd" }, { "name": "Daft Punk" }],
            "album": {
                "name": "Starboy",
                "images": [{ "url": "https://img.example/starboy.jpg" }]
            }
        });
        let parsed_t = parse_spotify_track_json(&trk).unwrap();
        assert_eq!(parsed_t.source, "spotify");
        assert_eq!(parsed_t.artist, "The Weeknd, Daft Punk");
        assert_eq!(parsed_t.duration_ms, 230453);
    }

    #[test]
    fn parses_ytm_account_menu_and_playlists() {
        let menu = json!({
            "actions": [{
                "openPopupAction": {
                    "popup": {
                        "multiPageMenuRenderer": {
                            "header": {
                                "activeAccountHeaderRenderer": {
                                    "accountName": { "runs": [{ "text": "Kushal" }] },
                                    "channelHandle": { "runs": [{ "text": "@kushal" }] },
                                    "accountPhoto": { "thumbnails": [{ "url": "https://yt.example/avatar.jpg" }] }
                                }
                            }
                        }
                    }
                }
            }]
        });
        let (name, handle, avatar) = parse_ytm_account_menu(&menu).unwrap();
        assert_eq!(name.as_deref(), Some("Kushal"));
        assert_eq!(handle.as_deref(), Some("@kushal"));
        assert_eq!(avatar.as_deref(), Some("https://yt.example/avatar.jpg"));

        let pls = json!({
            "contents": {
                "gridRenderer": {
                    "items": [{
                        "musicTwoRowItemRenderer": {
                            "title": { "runs": [{ "text": "Late Night" }] },
                            "subtitle": { "runs": [{ "text": "Playlist • 24 songs" }] },
                            "navigationEndpoint": {
                                "browseEndpoint": {
                                    "browseId": "VLPL12345",
                                    "browseEndpointContextSupportedConfigs": {
                                        "browseEndpointContextMusicConfig": { "pageType": "MUSIC_PAGE_TYPE_PLAYLIST" }
                                    }
                                }
                            }
                        }
                    }]
                }
            }
        });
        let out = parse_ytm_library_playlists(&pls);
        assert_eq!(out.len(), 1);
        assert_eq!(out[0].id, "VLPL12345");
        assert_eq!(out[0].title, "Late Night");
    }

    #[test]
    fn parses_spotify_urls_and_embed_html() {
        let (k1, i1) = parse_spotify_resource_url(
            "https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M?si=abc",
        )
        .unwrap();
        assert_eq!(k1, "playlist");
        assert_eq!(i1, "37i9dQZF1DXcBWIGoYBM5M");

        let (k2, i2) = parse_spotify_resource_url("spotify:album:1ATL5GLyefJaxhQzSPVrLX").unwrap();
        assert_eq!(k2, "album");
        assert_eq!(i2, "1ATL5GLyefJaxhQzSPVrLX");

        let html = r#"<html><body><script id="__NEXT_DATA__" type="application/json">{"props":{"pageProps":{"state":{"data":{"entity":{"name":"My Chill Mix","subtitle":"Kushal","coverArt":{"sources":[{"url":"https://img.example/pl.jpg"}]},"trackList":[{"title":"Snowman","subtitle":"Sia","duration":165900,"uri":"spotify:track:7uoFMmxLN0GPXQ0jWMFduZ"}]}}}}}}</script></body></html>"#;
        let parsed = parse_spotify_embed_html("playlist", "abc123", html).unwrap();
        assert_eq!(parsed.title, "My Chill Mix");
        assert_eq!(parsed.tracks.len(), 1);
        assert_eq!(parsed.tracks[0].title, "Snowman");
        assert_eq!(parsed.tracks[0].artist, "Sia");
        assert_eq!(parsed.tracks[0].duration_ms, 165900);
    }

    #[test]
    fn extracts_sp_dc_and_parses_web_session_html() {
        assert_eq!(
            extract_sp_dc("AQC1234567890abcdef").as_deref(),
            Some("AQC1234567890abcdef")
        );
        assert_eq!(
            extract_sp_dc("Cookie: sp_t=abc; sp_dc=AQC_secret_val; sp_key=k1").as_deref(),
            Some("AQC_secret_val")
        );
        assert_eq!(
            extract_sp_dc(r#"[{"name":"sp_dc","value":"AQC_json_val"}]"#).as_deref(),
            Some("AQC_json_val")
        );

        let html = r#"<html><script id="session" type="application/json">{"accessToken":"BQWebToken","accessTokenExpirationTimestampMs":1999999999000,"clientId":"web_cid","isAnonymous":false}</script></html>"#;
        let (tok, cid, exp) = parse_spotify_web_session_html(html).unwrap();
        assert_eq!(tok, "BQWebToken");
        assert_eq!(cid.as_deref(), Some("web_cid"));
        assert_eq!(exp, 1999999999000);

        let anon_html = r#"<html><script id="session" type="application/json">{"accessToken":"BQAnon","isAnonymous":true}</script></html>"#;
        assert!(parse_spotify_web_session_html(anon_html).is_err());
    }

    #[test]
    fn parses_ytm_next_radio_tracks() {
        let radio = json!({
            "contents": {
                "singleColumnMusicWatchNextResultsRenderer": {
                    "tabbedRenderer": {
                        "watchNextTabbedResultsRenderer": {
                            "tabs": [{
                                "tabRenderer": {
                                    "content": {
                                        "musicQueueRenderer": {
                                            "content": {
                                                "playlistPanelRenderer": {
                                                    "contents": [{
                                                        "playlistPanelVideoRenderer": {
                                                            "videoId": "abc123XYZ00",
                                                            "title": { "runs": [{ "text": "After Hours" }] },
                                                            "longBylineText": { "runs": [{ "text": "The Weeknd" }] },
                                                            "lengthText": { "runs": [{ "text": "6:01" }] },
                                                            "thumbnail": { "thumbnails": [{ "url": "https://img.example/ah.jpg" }] }
                                                        }
                                                    }]
                                                }
                                            }
                                        }
                                    }
                                }
                            }]
                        }
                    }
                }
            }
        });
        let tracks = parse_ytm_next_radio_tracks(&radio);
        assert_eq!(tracks.len(), 1);
        assert_eq!(tracks[0].title, "After Hours");
        assert_eq!(tracks[0].artist, "The Weeknd");
        assert_eq!(tracks[0].duration_ms, 361_000);
        assert_eq!(tracks[0].source_id.as_deref(), Some("abc123XYZ00"));
    }

    #[test]
    fn merges_autoplay_recommendations_and_deduplicates_across_providers() {
        let make = |id: &str, sid: &str, title: &str, artist: &str, source: &str| TrackInfo {
            id: id.to_string(),
            path: String::new(),
            title: title.to_string(),
            artist: artist.to_string(),
            album: String::from("Album"),
            duration_ms: 180_000,
            cover_data_url: None,
            cover_url: None,
            source: source.to_string(),
            source_id: Some(sid.to_string()),
            is_demo: false,
            cached: false,
        };

        let seed = make("seed_1", "vid_seed", "Night Dancer", "imase", "ytm");
        let ytm_recs = vec![
            make("taste_seed", "vid_seed", "Night Dancer", "imase", "ytm"), // excluded seed
            make("ytm_station", "RDAMVM111", "imase YouTube Station", "YouTube Music", "ytm"), // filtered station
            make("ytm_live", "vid_live", "Espresso - Live at Coachella 2026", "Sabrina Carpenter", "ytm"), // filtered live
            make("ytm_ov", "vid_ov", "deja vu (Official Video)", "Olivia Rodrigo", "ytm"), // filtered official video
            make("ytm_a", "vid_a", "Odoriko", "Vaundy", "ytm"),
            make("ytm_b", "vid_b", "Shinunoga E-Wa", "Fujii Kaze", "ytm"),
        ];
        let sp_recs = vec![
            make("sp_dup_a", "sp_a", "Odoriko", "Vaundy", "spotify"), // duplicate by title|artist
            make("sp_live", "sp_live", "Love Story (Live from Paris)", "Taylor Swift", "spotify"), // filtered live
            make("sp_c", "sp_c", "KICK BACK", "Kenshi Yonezu", "spotify"),
            make("sp_d", "sp_d", "Overdose", "natori", "spotify"),
        ];

        let merged = merge_autoplay_recommendations(
            &seed,
            ytm_recs,
            sp_recs,
            &[String::from("ytm_b")],
            &[],
            5,
        );
        let titles: Vec<&str> = merged.iter().map(|t| t.title.as_str()).collect();
        assert_eq!(titles, vec!["Odoriko", "KICK BACK", "Overdose"]);
        assert_eq!(merged[0].source, "ytm");
        assert_eq!(merged[1].source, "spotify");
        assert_eq!(merged[2].source, "spotify");
        assert!(!is_non_official_audio_track(&make("ok_1", "1", "Live Forever", "Oasis", "spotify")));
        assert!(!is_non_official_audio_track(&make("ok_2", "2", "Video Games", "Lana Del Rey", "spotify")));
    }

    #[test]
    fn parse_ytm_next_radio_skips_music_videos_and_ugc() {
        let radio = json!({
            "contents": {
                "playlistPanelRenderer": {
                    "contents": [
                        {
                            "playlistPanelVideoRenderer": {
                                "videoId": "omv123",
                                "title": { "runs": [{ "text": "deja vu" }] },
                                "longBylineText": { "runs": [{ "text": "Olivia Rodrigo" }] },
                                "navigationEndpoint": {
                                    "watchEndpoint": {
                                        "videoId": "omv123",
                                        "watchEndpointMusicSupportedConfigs": {
                                            "watchEndpointMusicConfig": {
                                                "musicVideoType": "MUSIC_VIDEO_TYPE_OMV"
                                            }
                                        }
                                    }
                                }
                            }
                        },
                        {
                            "playlistPanelVideoRenderer": {
                                "videoId": "atv123",
                                "title": { "runs": [{ "text": "deja vu" }] },
                                "longBylineText": { "runs": [{ "text": "Olivia Rodrigo" }] },
                                "navigationEndpoint": {
                                    "watchEndpoint": {
                                        "videoId": "atv123",
                                        "watchEndpointMusicSupportedConfigs": {
                                            "watchEndpointMusicConfig": {
                                                "musicVideoType": "MUSIC_VIDEO_TYPE_ATV"
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    ]
                }
            }
        });
        let tracks = parse_ytm_next_radio_tracks(&radio);
        assert_eq!(tracks.len(), 1);
        assert_eq!(tracks[0].source_id.as_deref(), Some("atv123"));
    }
}
