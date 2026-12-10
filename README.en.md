# XMusic

English | [简体中文](README.md)

An open-source shell music player built with **Kotlin Multiplatform (KMP)** and **Compose Multiplatform (CMP)**. It adopts a decoupled architecture separating metadata adapters from a sandboxed JS audio-source script runtime. XMusic does **not** bundle any copyrighted audio streams or built-in source scripts; users import their own custom scripts compatible with the `globalThis.lx` v2 specification.

<!-- TODO: Add screenshots (Discover / Search / Player / Source Manager) -->

---

## Features

- **Sandboxed Script Runtime**: Executes user-imported custom LX JS scripts via `quickjs-kt` with a strict `globalThis.lx` whitelist API, no local filesystem access, and enforced timeouts (5s init / 15s network request).
- **Discovery & Aggregated Search**: Supports multi-platform metadata search, playlist discovery (tags & sorting), leaderboards, and LRC lyric parsing with tap-to-seek.
- **Background Playback**: Powered by Android Media3 (`MediaSessionService`) with media notifications, queue state management, and automatic quality fallback.
- **Library & WebDAV Sync**: Favorites with categories, listening history, and WebDAV backup/sync.
- **Material 3 Design**: Dynamic Color on Android 12+ and Edge-to-Edge layout.

---

## Module Architecture

Strict unidirectional dependencies with platform-agnostic `commonMain`:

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

# 3. Build Debug APK
./gradlew :composeApp:assembleDebug
```

On Windows, use `.\gradlew.bat` instead of `./gradlew`.

---

## Importing Audio Sources

1. Open the app and navigate to the **Source Manager** screen.
2. Import your own custom JS script compatible with the `globalThis.lx` v2 protocol.
3. Enable the script to resolve playback URLs in Search, Playlists, and Leaderboards.

> **Note**: This repository does **not** provide, host, or bundle any audio source scripts.

---

## Disclaimer

1. **Educational Purpose Only**: XMusic is an open-source technical project for learning KMP, Compose Multiplatform, and media playback architecture.
2. **No Copyrighted Content**: This project does not include, store, or distribute any copyrighted audio files, direct stream URLs, or circumvention tools. Metadata adapters interact with external platforms whose content belongs to their respective owners.
3. **User Responsibility**: Users are solely responsible for any third-party JS source scripts they import and any resulting network requests or content access.
4. **Copyrighted Data**: Any cached audio or copyrighted data produced during use is not owned by this project; please delete it within 24 hours.
5. **Non-commercial**: Free and ad-free. Commercial use or use in violation of local laws is prohibited.
6. **Takedown**: If you believe any content in this repository infringes your rights, please contact us to have it reviewed and removed promptly.

---

## Contributing & License

- See [CONTRIBUTING.md](CONTRIBUTING.md) and [CODE_OF_CONDUCT.md](CODE_OF_CONDUCT.md).
- Licensed under the [Apache License 2.0](LICENSE). See [NOTICE](NOTICE) for attribution details.
