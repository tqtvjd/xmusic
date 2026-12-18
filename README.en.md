<div align="center">
  <img src="docs/assets/logo.svg" alt="XMusic Logo" width="96" height="96">
  <h1>XMusic</h1>
  <p>An open-source Android shell music player built with Kotlin Multiplatform &amp; Compose Multiplatform</p>

  <p>
    <a href="https://github.com/tqtvjd/xmusic/releases/latest">
      <img src="https://img.shields.io/github/v/release/tqtvjd/xmusic?label=Release&color=FA2D48" alt="Latest Release">
    </a>
    <img src="https://img.shields.io/badge/Android-8.0%2B%20(API%2026)-3DDC84?logo=android&logoColor=white" alt="Android 8.0+">
    <img src="https://img.shields.io/badge/ABI-arm64--v8a-555555" alt="arm64-v8a">
    <a href="LICENSE">
      <img src="https://img.shields.io/github/license/tqtvjd/xmusic?color=blue" alt="Apache-2.0 License">
    </a>
  </p>

  <p>
    <a href="README.md">简体中文</a> | English
  </p>

  <p>
    <a href="#download--install">Download</a> ·
    <a href="#screenshots">Screenshots</a> ·
    <a href="#features">Features</a> ·
    <a href="#importing-audio-sources">Audio Sources</a> ·
    <a href="#disclaimer">Disclaimer</a>
  </p>

  <p>
    <a href="https://t.me/+H_MtWF-zyYRmOWI1"><img src="docs/assets/telegram.svg" alt="" width="20" height="20" align="absmiddle"> <strong>Join the XMusic Telegram Group</strong></a>
    <br>
    Chat about building and using XMusic, share tips, report issues, or suggest new ideas.
  </p>
</div>

---

XMusic adopts a decoupled architecture separating metadata adapters from a sandboxed JS audio-source script runtime. You can search tracks and playlists across platforms and browse charts and curated playlists. For playback, import your own custom scripts compatible with the `globalThis.lx` v2 specification. **XMusic does not bundle, host, or distribute any audio source scripts, direct stream URLs, or copyrighted music resources.**

## Tribute to LX Music

XMusic's resolution architecture is inspired by [LX Music](https://github.com/lyswhut/lx-music-mobile), decoupling metadata discovery from playback URL resolution and supporting the `globalThis.lx` custom source interface. Special thanks to the LX Music author and community for open-sourcing these ideas and practices.

---

## Download & Install

- **Latest Release**: Download the signed `xmusic-v*-arm64-v8a.apk` from [GitHub Releases](https://github.com/tqtvjd/xmusic/releases/latest).
- **Requirements**: Android 8.0+ (API 26), `arm64-v8a` ABI.
- **In-App Updates**: Supports multi-route download mirrors alongside direct GitHub access, with automatic RSA signature verification of the release manifest before downloading.

---

## Screenshots

Captured on a real device (PLW110) with the Coral Red theme and 2-column playlist grid.

| Playlists | Leaderboards | Search |
| :---: | :---: | :---: |
| <img src="docs/screenshots/discover.jpg" alt="2-column playlists and mini player" width="220"> | <img src="docs/screenshots/charts.jpg" alt="Leaderboards" width="220"> | <img src="docs/screenshots/search.jpg" alt="Aggregated search with quality badges" width="220"> |

| Library | Settings | Player |
| :---: | :---: | :---: |
| <img src="docs/screenshots/profile.jpg" alt="Library" width="220"> | <img src="docs/screenshots/settings.jpg" alt="Settings" width="220"> | <img src="docs/screenshots/player.jpg" alt="Vinyl artwork and synced lyrics" width="220"> |

---

## Features

- **Aggregated Track & Playlist Search**: Search both tracks and playlists across multiple platforms with automatic pagination, quality badges, or single-platform filtering.
- **Immersive Playback & Lyrics**: Tap-to-seek synced lyrics, lyric time offset & alignment controls, dual-line vinyl & ambient wave effects, smart skip for duration-mismatched streams, and sleep timer (with finish-current-track option).
- **Background Playback & Home Widgets**: Powered by Android Media3 (`MediaSessionService`) with media notifications and both **4×1 compact** and **4×2 expanded** home-screen playback widgets.
- **Material 3 Personalization**: Dynamic Color on Android 12+, selectable theme presets, customizable playlist grid columns, and Edge-to-Edge layout.
- **Cloud & Local Backup**: Back up and restore via **WebDAV**, or use **Local Import/Export** supporting full XMusic backups (`.json`) and LX Music playlist backups (`.lxmc`).
- **Sandboxed Script Runtime**: Runs user-imported JS scripts inside `quickjs-kt` with a strict `globalThis.lx` whitelist API, no local filesystem access, and enforced timeouts (5s init / 15s network request). See [LX Compatibility Spec](docs/LX_SPEC_COMPAT.md).

---

## Importing Audio Sources

1. Open **Library → Settings → Custom Audio Sources**.
2. Import your own custom JS script compatible with the `globalThis.lx` v2 protocol.
3. Enable the script to resolve playback URLs in Search, Playlists, and Leaderboards.

> **Important**: This repository does **not** provide, host, or bundle any audio source scripts or stream URLs.

---

## Module Architecture

Strict unidirectional dependencies with platform-agnostic `commonMain`, ready for future Desktop / iOS targets:

```text
feature:search / feature:player / feature:source / feature:discover
        │
        ▼
core:source  /  core:player  /  core:designsystem
        │
        ▼
core:script  /  core:network
        │
        ▼
   core:model  (Pure Kotlin domain models, zero UI/platform/network deps)
```

---

## Build Instructions

### Prerequisites
- **JDK**: OpenJDK 17
- **Android SDK**: `minSdk = 26`, `compileSdk = 35`, `targetSdk = 35`
- **Toolchain**: Gradle 8.11.1 / AGP 8.8.0 / Kotlin 2.1.20 / Compose Multiplatform 1.7.3

### Commands
```bash
# 1. Enable local Git hooks (UI prototype check)
git config core.hooksPath .githooks

# 2. Run unit tests
./gradlew testDebugUnitTest

# 3. Build Debug APK (on Windows, you can also run scripts/build-debug.bat)
./gradlew :composeApp:assembleDebug
```

On Windows, use `.\gradlew.bat` instead of `./gradlew`.

---

## Disclaimer

1. **Educational Purpose Only**: XMusic is an open-source technical project for learning KMP, Compose Multiplatform, and media playback architecture.
2. **No Copyrighted Content**: This project does not include, store, or distribute any copyrighted audio files, direct stream URLs, or circumvention tools. Metadata adapters interact with external platforms whose content belongs to their respective owners.
3. **User Responsibility**: Users are solely responsible for any third-party JS source scripts they import and any resulting network requests or content access.
4. **Copyrighted Data**: Any cached audio or copyrighted data produced during use is not owned by this project; please delete it within 24 hours.
5. **Non-commercial**: Free and ad-free. Commercial use or use in violation of local laws is prohibited.
6. **Takedown**: If you believe any content in this repository infringes your rights, please contact us to have it reviewed and removed promptly.

See [docs/COMPLIANCE.md](docs/COMPLIANCE.md) for more details.

---

## Contributing & License

- See [CONTRIBUTING.md](CONTRIBUTING.md) and [CODE_OF_CONDUCT.md](CODE_OF_CONDUCT.md).
- Licensed under the [Apache License 2.0](LICENSE). See [NOTICE](NOTICE) for attribution details.
