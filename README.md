<div align="center">

<img src="docs/banner.png" alt="Sonido Mobile Banner" width="100%" style="border-radius: 16px;" />

<h1>Sonido Mobile</h1>

**Native Android music companion built with Rust, Kotlin, Jetpack Compose, and Media3 — featuring Liquid Glass and Solid Expressive UI modes.**

<p align="center">
  <img src="https://img.shields.io/badge/Rust-000000?style=for-the-badge&logo=rust&logoColor=white" alt="Rust" />
  <img src="https://img.shields.io/badge/Kotlin-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white" alt="Kotlin" />
  <img src="https://img.shields.io/badge/Jetpack_Compose-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white" alt="Jetpack Compose" />
  <img src="https://img.shields.io/badge/Android-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Platform Android" />
  <img src="https://img.shields.io/badge/Status-Beta%20%7C%20PRs%20%26%20Issues%20Closed-EAB308?style=for-the-badge" alt="Beta Status" />
  <a href="https://github.com/v01dSync/Sonido-Mobile/releases"><img src="https://img.shields.io/github/v/release/v01dSync/Sonido-Mobile?style=for-the-badge&color=brightgreen" alt="Latest Release" /></a>
</p>

</div>

---

> [!IMPORTANT]
> **Beta Notice:** Sonido Mobile is currently in active **Beta** development. Please **do not open Pull Requests or Issues** while core UI and Cinema Stage features are still being refined.

---

## Overview

Sonido Mobile is the official Android companion to **[Sonido](https://github.com/v01dSync/Sonido)**, built with **Kotlin (Jetpack Compose + Media3)** and a shared **Rust audio, DSP, streaming, and lyrics core (`sonido-core`)** bridged via **UniFFI**.

Designed for smooth everyday listening and audiophile tuning on Android (`arm64-v8a` &amp; `x86_64`), Sonido Mobile brings together **YouTube Music** and **Spotify** integration, unified playlist link importing, full-playlist offline downloads with automatically cached word-synced lyrics, a 64-bit AutoEQ parametric equalizer, dual adaptive **Liquid Glass** &amp; **Solid Expressive** themes, 4 fullscreen **Cinema Stage** visualizers, and signed in-app updates.

---

## Showcase

<table>
  <tr>
    <td width="33.3%" align="center">
      <img src="docs/screenshots/home.png" alt="Sonido Mobile Home Feed" width="100%" />
      <br /><sub><strong>Home &amp; Quick Picks</strong> — Curated feed, mood pills, and floating frosted mini-player dock</sub>
    </td>
    <td width="33.3%" align="center">
      <img src="docs/screenshots/now-playing.png" alt="Sonido Mobile Now Playing (Liquid Glass)" width="100%" />
      <br /><sub><strong>Now Playing (Liquid Glass)</strong> — Full-bleed HD artwork, inline lyrics peek, wave scrubber, and Auto-Add (∞)</sub>
    </td>
    <td width="33.3%" align="center">
      <img src="docs/screenshots/solid-now-playing.png" alt="Sonido Mobile Now Playing (Solid Expressive)" width="100%" />
      <br /><sub><strong>Solid Expressive Mode</strong> — Adaptive Material 3 tonal palette, squircle controls, and pill scrubber</sub>
    </td>
  </tr>
  <tr>
    <td width="33.3%" align="center">
      <img src="docs/screenshots/lyrics.png" alt="Sonido Mobile Word-Synced Lyrics" width="100%" />
      <br /><sub><strong>Word-Synced Lyrics</strong> — Smooth syllable sweep with soft bloom, romanization, and provider switcher</sub>
    </td>
    <td width="33.3%" align="center">
      <img src="docs/screenshots/cinema-messages.png" alt="Sonido Mobile Cinema Stage — Messages" width="100%" />
      <br /><sub><strong>Cinema Stage (Messages)</strong> — Synced chat bubbles, rich cards, and detached two-capsule dock</sub>
    </td>
    <td width="33.3%" align="center">
      <img src="docs/screenshots/cinema-code.png" alt="Sonido Mobile Cinema Stage — Code IDE" width="100%" />
      <br /><sub><strong>Cinema Stage (Code IDE)</strong> — Slanted floating editor with Light/Dark auto-flip, Python/TS/Rust &amp; diagnostics</sub>
    </td>
  </tr>
  <tr>
    <td colspan="3" align="center">
      <img src="docs/screenshots/cinema-constellation.png" alt="Sonido Mobile Cinema Stage — Constellation" width="34%" />
      <br /><sub><strong>Cinema Stage (Constellation)</strong> — Beat-reactive starfield graph tracing lyrics word by word</sub>
    </td>
  </tr>
</table>

---

## Features

<table>
  <tr>
    <td width="50%" valign="top">

#### Playback &amp; Offline Vault
- Progressive streaming with Media3 foreground service (`SonidoPlaybackService`) &amp; lockscreen controls
- Native local audio scanning &amp; playback (`FLAC`, `MP3`, `M4A`, `OGG`, `WAV`)
- Smart **Auto-Add (`∞`)** endless queue blending track vibe with connected-account recommendations
- **Full-Playlist Downloads** (plus Liked Songs &amp; Up Next) via a bounded concurrent queue with live progress, cancel &amp; offline playlist snapshots
- Automatic **offline synced lyrics** saved with downloads (**word-synced** prioritized, falling back to **line-synced**) with **`WORD` / `LINE`** badges
- Repeat-listen auto-caching thresholds (`1`–`5` plays) &amp; configurable storage cap (`500 MB`–`5 GB`)

</td>
    <td width="50%" valign="top">

#### Audio &amp; AutoEQ DSP
- 64-bit floating-point real-time DSP engine in Rust (`sonido-core`)
- Built-in presets (`Flat`, `Harman`, `Warm`, `Vocal`, `V-Shape`) &amp; AutoEQ Parametric `.txt` profile import
- 49-point Bezier frequency response curve graph
- Bass Shelf, Tilt, and automatic headroom preamp protection
- Real-time codec &amp; sample-rate badge on Now Playing
- 60 Hz FFT spectrum &amp; beat onset analysis driving visuals

</td>
  </tr>
  <tr>
    <td width="50%" valign="top">

#### Lyrics &amp; Cinema Stage
- Multi-provider lyrics resolution (`Auto`, `Apple TTML / BetterLyrics`, `LastWave`, `LyricsPlus`, `NetEase`, `LRCLIB`, `YouTube Music`)
- Smooth 60 fps interpolated word-by-word sweep with soft white bloom, gentle float &amp; sway, and depth-of-field blur
- One-tap **Romanize** mode with clean romanized-only display &amp; CJK/Japanese wrapping fixes
- Animated `• • •` interlude dots, timing offset (`±0.25s`), tap-to-seek, and **inline cover-art lyrics peek**
- 4 fullscreen **Cinema Stage** modes: `Constellation`, `Editorial`, `Messages` (iOS-style bubbles &amp; Maps/Radar cards), and revamped `Code IDE` (slanted floating editor, Light ↔ Dark auto-flip, Python/TS/Rust, wavy error underlines &amp; diagnostic pills)
- Detached two-capsule dock with **Cinema Stage** settings popover &amp; tap-to-open Now Playing

</td>
    <td width="50%" valign="top">

#### Library, Accounts &amp; Artwork
- **YouTube Music** &amp; **Spotify** account sign-in/sync with automatic DoH (`1.1.1.1` / `8.8.8.8`) loopback DNS bridge
- Unified **Link Import** (`Library → Import` &amp; `Settings`) for public or shared **YouTube**, **YouTube Music**, and **Spotify** playlists, albums, and tracks with pagination
- Instant guest trending discovery feed on cold start &amp; live debounced search
- Automatic **HD artwork upscaling** (`1200×1200` / `maxresdefault`) across Now Playing, collections, and cards with resilient fallback
- Swipe up from Now Playing for the **Up Next** queue drawer; swipe down to dismiss

</td>
  </tr>
  <tr>
    <td width="50%" valign="top">

#### Dual Adaptive UI
- **Liquid Glass *(Default)***: Real-time GPU `RenderEffect` refraction &amp; lens distortion on Android 12+ (with frosted fallback), fluid sliding nav pill, stadium mini-player, and 3-wave harmonic scrubber
- **Solid Expressive**: Borderless Material 3 Expressive tonal cards with chartreuse-lime (`#BFE854`) &amp; cover-derived palettes, squircle transport controls, and vertical-bar pill scrubber
- **Dark &amp; Light Themes** (Dark Mode enabled by default)

</td>
    <td width="50%" valign="top">

#### Updates &amp; Security
- In-app **GitHub Releases** updater (`Settings → App &amp; Updates`) with manual **Check for Updates** button
- Optional throttled launch check (every 12h) &amp; pre-release channel toggle
- Live APK download progress, **SHA-256 verification** against `SHA256SUMS.txt`, and Android 8+ install permission handling
- Android `KeyStore` AES-GCM credential protection via `AndroidPlatformBridge`

</td>
  </tr>
</table>

---

## Getting Started

### Installation

| ABI | Device Type | Download |
|:---|:---|:---|
| **`arm64-v8a` + `x86_64`** | Android phones, tablets &amp; emulators (Android 8.0+ / API 26+) | [GitHub Releases](https://github.com/v01dSync/Sonido-Mobile/releases) |

- **Recommended:** `Sonido-Mobile-<tag>-universal-release*.apk` (R8-minified &amp; stripped Rust `.so` build)
- **Debug:** `Sonido-Mobile-<tag>-universal-debug.apk`

### Quick Setup

1. Install the latest universal release APK from [Releases](https://github.com/v01dSync/Sonido-Mobile/releases).
2. *(Optional)* Open **Settings** to:
   - Switch **UI Style** between **Liquid Glass** and **Solid Expressive**.
   - Connect your **YouTube Music** or **Spotify** account (or import playlists directly from **Library → Import**).
   - Configure **Downloads &amp; Cache** limits, scan **Local Audio**, and check **App &amp; Updates**.
3. Open **AutoEQ** to apply presets or import Parametric `.txt` profiles, and tap the sparkle button on **Now Playing** to launch **Cinema Stage**.

---

## Building from Source

### Prerequisites
- **Rust:** Stable toolchain with `aarch64-linux-android` &amp; `x86_64-linux-android` targets
- **Android SDK &amp; NDK:** API 37 platform, Build-Tools `36.0.0`, NDK `27.2+`
- **JDK &amp; Gradle:** JDK 25 (or 17+) &amp; Gradle `9.9.2`

```powershell
# 1. Build Rust native libraries (arm64-v8a + x86_64) and regenerate UniFFI Kotlin bindings
.\sonido-core\build-android.ps1 -Release

# 2. Assemble Debug & Release APKs
gradle -p android assembleDebug assembleRelease --no-daemon
```

> [!TIP]
> Outputs are written to `android/app/build/outputs/apk/debug/app-debug.apk` and `android/app/build/outputs/apk/release/app-release-unsigned.apk` (sign with `apksigner` to produce `app-release-signed.apk`).

### Automated Releases (CI)

GitHub Actions ([build-apk.yml](.github/workflows/build-apk.yml)) runs `cargo test`, builds universal `arm64-v8a` + `x86_64` Debug &amp; Release APKs with version metadata synced from the tag, generates `SHA256SUMS.txt`, extracts the **Features** section above, and publishes straight to **GitHub Releases**:

- **Push to `main` / `master`:** Automatically creates sequential clean tags (`v0.1.1`, `v0.1.2`, `v0.1.3`, ...) from `android/app/build.gradle.kts` (`versionName`).
- **Manual / Custom Tag:** Push a tag (`git tag v0.2.0 && git push origin v0.2.0`) or run **Build &amp; Publish Android APK** via `workflow_dispatch`.

---

## Architecture

```text
Sonido-Mobile/
├── docs/                       # Showcase banner & cropped mobile screenshots
├── sonido-core/                # Shared Rust core (audio, Symphonia, FFT, AutoEQ DSP, lyrics, sources, UniFFI)
│   ├── src/
│   ├── Cargo.toml
│   └── build-android.ps1       # Local Windows script building arm64-v8a + x86_64 .so & Kotlin bindings
└── android/                    # Kotlin + Jetpack Compose Android application
    └── app/src/main/java/com/sonido/mobile/
        ├── audio/              # Media3 MediaSessionService + AudioTrack PCM pump
        ├── auth/               # YTM & Spotify WebView / PKCE OAuth login
        ├── data/               # SonidoRepository, PlaybackOrder, CodeLyricsBuilder
        ├── platform/           # AndroidPlatformBridge, LocalMediaScanner, AppUpdateManager
        └── ui/                 # Theme tokens, Liquid Glass / Solid Expressive screens & Cinema Stage
```

---

## Acknowledgements

Sonido Mobile is built on top of great open-source foundations:

- **[Jetpack Compose](https://developer.android.com/compose)** &amp; **[AndroidX Media3](https://developer.android.com/media/media3)** — Modern declarative UI &amp; media session playback
- **[UniFFI](https://mozilla.github.io/uniffi-rs/)** — Cross-language Rust ↔ Kotlin bindings
- **[Symphonia](https://github.com/pdeljanov/Symphonia)** — Pure-Rust audio decoding &amp; demuxing
- **[Coil](https://coil-kt.github.io/coil/)** — Asynchronous image loading &amp; caching
- **[backdrop](https://github.com/Kyant0/AndroidLiquidGlass)** &amp; **[liquid](https://github.com/fletchmckee/liquid)** — GPU Liquid Glass refraction &amp; lens effects
- **[LRCLIB](https://lrclib.net/)** — Synchronized lyrics database

---

## License &amp; Disclaimer

Licensed under the [Sonido Mobile Source-Available License v1.0](LICENSE) (**All Rights Reserved**).

Sonido Mobile is a non-commercial Android client developed for personal and educational use.

- **No Affiliation:** Not affiliated with, endorsed by, or associated with Google LLC, YouTube, YouTube Music, Spotify, or Apple Inc.
- **Content Delivery:** Sonido Mobile does not host or distribute media files on private servers; streams and metadata are resolved directly from public sources.
- **Trademarks:** All product names, logos, and trademarks belong to their respective owners.

---

<div align="center">

### Special Thanks

**[theogshinigami](https://github.com/theogshinigami)** — *UI &amp; Feature Auditor*

<sub>Built with Rust &bull; Kotlin &bull; Jetpack Compose &bull; Media3 &bull; UniFFI &bull; Beta (PRs &amp; Issues Closed)</sub>

</div>
