# Sonido Mobile *(Beta)*

> [!NOTE]
> **Sonido Mobile is currently in active Beta.** Please **do not open pull requests (PRs) or issues** yet while core UI and Cinema Stage features are still being finished.

The official Android mobile companion of **[Sonido](https://github.com/v01dSync/Sonido)**, built with **Kotlin (Jetpack Compose + Media3)** and a shared **Rust audio, DSP, streaming & lyrics core (`sonido-core`)** bridged via **UniFFI**.

## Download (Beta Releases)

Prebuilt universal Android APKs (`arm64-v8a` + `x86_64`) are published on the **[GitHub Releases](https://github.com/v01dSync/Sonido-Mobile/releases)** page:
- **Recommended:** `Sonido-Mobile-<tag>-universal-release*.apk` (R8-minified & stripped Rust `.so` release build)
- **Debug:** `Sonido-Mobile-<tag>-universal-debug.apk`

## Features

- **Dual Adaptive UI Modes (`Settings → UI Style`)**
  - **Liquid Glass *(Default)***: Real-time GPU `RenderEffect` refraction & optical lens distortion on Android 12+ (with translucent frosted fallback on older Android), fluid sliding navigation lens pill, stadium floating mini-player, full-bleed edge-to-edge Now Playing artwork, 3-wave harmonic contour scrubber, and blurred album-art Lyrics canvas.
  - **Solid Expressive**: Borderless olive-obsidian Material 3 Expressive tonal cards with vibrant chartreuse-lime (`#BFE854`) and cover-derived palettes, full-bleed cover art melting into tonal backgrounds, vertical-bar pill scrubber, and tonal squircle transport buttons.
  - **Dark & Light Themes**: Dark Mode enabled by default across all screens.
- **Music Sources, Link Import, DNS Resilience & Offline Vault**
  - **YouTube Music & Spotify**: Account sign-in/sync (with automatic DoH `1.1.1.1` / `8.8.8.8` loopback bridge for restricted DNS environments), instant guest trending discovery feed on cold start, live debounced search, playlists, and **Auto-Add (`∞`)** endless vibe + connected-account queue (pre-queueing similar vibe & account taste picks before the last song ends).
  - **HD Album Artwork**: Automatic upscaling to `1200×1200` / `maxres` cover art across Now Playing hero art, collections, and cards with resilient fallback.
  - **Playlist & Track Link Import (`Library → Import` & `Settings`)**: Paste public or shared **YouTube**, **YouTube Music**, or **Spotify** playlist, album, or track links directly into your library (with full paginated track loading, optional one-click auto-download on import, and playlist removal).
  - **Full-Playlist Downloads & Offline Synced Lyrics**: Download individual tracks, entire playlists, Liked Songs, or Up Next via a bounded concurrent queue with live progress/cancel controls and offline playlist snapshots. Downloads automatically fetch and preserve **word-synced** lyrics (falling back to **line-synced**) with **`WORD` / `LINE`** offline indicators.
  - **Progressive Streaming & Smart Cache**: Seamless audio playback with Media3 foreground service (`SonidoPlaybackService`), repeat-listen auto-caching thresholds (`1`–`5` plays), configurable storage caps (`500 MB`–`5 GB`), and local audio scanning (`FLAC`, `MP3`, `M4A`, `OGG`, `WAV`).
- **64-bit Parametric AutoEQ & Graphic EQ**
  - Built-in presets (`Flat`, `Harman`, `Warm`, `Vocal`, `V-Shape`), AutoEQ Parametric `.txt` profile import, 49-point Bezier frequency response curve graph, Bass Shelf, Tilt, and Auto-Preamp headroom protection.
- **Synced Lyrics & Cinema Stage**
  - Multi-provider lyrics resolution (`Auto`, `Apple TTML / BetterLyrics`, `LastWave`, `LyricsPlus`, `NetEase`, `LRCLIB`, `YouTube Music`).
  - Smooth 60fps interpolated active word-by-word sweep with soft white bloom, gentle active-word float & sway, depth-of-field blur on inactive lines, animated `• • •` interlude dots, seamless transparent edge fade, timing offset controls (`±0.25s`), tap-to-seek, pinned bottom playback scrubber, and **Romanize** mode.
  - **Cover-Page Inline Lyrics Peek**: Tap the Now Playing cover art in either Liquid Glass or Solid Expressive mode to preview live synced lyrics directly on the cover.
  - **Cinema Stage**: 4 full-screen visualizers (`Constellation`, `Editorial`, `Messages` with iOS-style bubbles & Maps/Radar cards, and revamped `Code IDE` with slanted floating editor, depth-of-field blur, Light ↔ Dark auto-flip, filename pill, wavy error underlines & diagnostic badges, and Python/TypeScript/Rust syntax modes), detached two-capsule dock with Cinema Stage settings popover (`Album Blur`, `Lockscreen Clock`, `IDE Mode`, `Code Language`, `Sync Offset`), clean romanized-only rendering with CJK/Japanese wrapping fixes, and one-tap Now Playing navigation from the bottom track capsule.
- **Swipe Gestures**: Swipe up from Now Playing to open the **Up Next** queue drawer; swipe down to dismiss.
- **In-App Updates (`Settings → App & Updates`)**
  - Manual **Check for Updates** button plus optional throttled launch check (every 12h) and pre-release toggle against GitHub Releases.
  - Downloads matching universal APKs with live progress, verifies SHA-256 against `SHA256SUMS.txt`, handles Android 8+ install permission cleanly, and opens the system installer.

## Architecture

```text
Sonido-Mobile/
├── sonido-core/                # Shared Rust library (audio, Symphonia, FFT, AutoEQ DSP, lyrics, sources, UniFFI)
│   ├── src/
│   ├── Cargo.toml
│   └── build-android.ps1       # Local Windows script building arm64-v8a + x86_64 .so & Kotlin bindings
├── android/                    # Kotlin + Jetpack Compose Android application
│   └── app/src/main/java/com/sonido/mobile/
│       ├── audio/              # Media3 MediaSessionService + AudioTrack PCM pump
│       ├── auth/               # YTM & Spotify WebView / PKCE OAuth login
│       ├── data/               # SonidoRepository, PlaybackOrder, CodeLyricsBuilder
│       ├── platform/           # AndroidPlatformBridge (KeyStore AES-GCM), LocalMediaScanner
│       └── ui/                 # Theme tokens, Liquid Glass / Solid Expressive screens & components
```

## Supported Android ABIs

Every build bundles native libraries for both:
- **`arm64-v8a`** — modern Android phones & tablets
- **`x86_64`** — Desktop Android emulators

## Local Build (Windows PowerShell)

1. Install Rust (`aarch64-linux-android` & `x86_64-linux-android` targets), Android SDK + NDK, JDK 25 (or 17+), and Gradle `9.9.2`.
2. Build Rust `.so` libraries and regenerate UniFFI Kotlin bindings:
   ```powershell
   .\sonido-core\build-android.ps1 -Release
   ```
3. Assemble universal Android APKs:
   ```powershell
   gradle -p android assembleDebug assembleRelease --no-daemon
   ```
   Outputs: `android/app/build/outputs/apk/debug/app-debug.apk` and `android/app/build/outputs/apk/release/app-release-unsigned.apk` (sign with `apksigner` to produce `app-release-signed.apk`).

## Automated Releases (Tags & CI)

GitHub Actions ([build-apk.yml](.github/workflows/build-apk.yml)) automatically runs `cargo test`, builds universal `arm64-v8a` + `x86_64` Debug & Release APKs, generates `SHA256SUMS.txt`, extracts the full **Features** list from this `README.md`, and publishes directly to **GitHub Releases**:

- **Automatic Releases on Push (`main` / `master`):**
  Every push from your IDE's Source Control automatically reads `versionName` from `android/app/build.gradle.kts` (`0.1.1`) and creates clean sequential tags (`v0.1.1`, `v0.1.2`, `v0.1.3`, ...) in **Releases** — no manual tagging needed.
- **Custom Releases:**
  Push a tag directly (`git tag v0.2.0 && git push origin v0.2.0`) or run **Build & Publish Android APK** via `workflow_dispatch` with a `release_tag` (e.g., `v0.2.0`).
