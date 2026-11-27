# 🏍️ MotoLog

Offline-first **Kotlin Multiplatform (KMP)** motorcycle telemetry, GPS ride tracker, garage maintenance logbook, and turn-by-turn navigation app built for handlebar mounts and gloved hands.

[![Platform](https://img.shields.io/badge/Platform-Android%20%7C%20iOS%20(Shared)-3DDC84?style=for-the-badge&logo=android&logoColor=white)](app/build.gradle.kts)
[![Kotlin](https://img.shields.io/badge/Kotlin%20Multiplatform-2.4.20-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)](shared)
[![UI](https://img.shields.io/badge/UI-Jetpack%20Compose%20%2B%20MapLibre-2563eb?style=for-the-badge)](#architecture--modules)
[![Releases](https://img.shields.io/badge/Public%20APKs-MotoLog--Android-15803d?style=for-the-badge)](https://github.com/Imagiyy/MotoLog-Android/releases)

```mermaid
flowchart LR
    GPS["Fused GPS (1 Hz) +<br/>Barometer Sensor"] --> KMP["KMP Domain Engine (:shared)<br/>Filter · Auto-Pause · Fuel · Nav"]
    KMP --> DB["Room DB v10 + DataStore<br/>(100% On-Device)"]
    KMP --> UI["Jetpack Compose UI (:app)<br/>RACING_TFT Cockpit & MapLibre"]
    KMP --> Voice["Bluetooth Helmet TTS<br/>& Foreground Controls"]
```

---

## ⚡ Quickstart

Prerequisites: **Android Studio Ladybug (2024.2)+**, **JDK 17+**, Android SDK (`minSdk = 26`, `targetSdk = 36`, `compileSdk = 37`).

```bash
git clone https://github.com/Imagiyy/MotoLog.git
cd MotoLog

./gradlew test                        # Run Android (:app) & KMP (:shared) tests
./gradlew :shared:testAndroidHostTest # Run shared domain tests on JVM host
./gradlew assembleDebug               # Build debug APK (app/build/outputs/apk/debug/)
./gradlew build test lint lintDebug   # Full build, tests & lint verification
```

Replay GPX routes into a connected Android emulator: `python3 scripts/simulate_ride.py --help`

---

## ✨ Key Highlights

- **Shared KMP Domain (`shared/`):** Pure-Kotlin GPS filtering (`<= 25 m` gate, spike/drift clamping, auto-pause), per-km/mile splits, barometric elevation, odometer/fuel math, and maintenance scheduling compiled for Android & iOS (`MotoLogShared`).
- **Unified `RACING_TFT` Cockpit:** Portrait/landscape instrument cluster with 10-segment LED shift lights, tachometer arc, gear/elevation indicators, and HSV/HEX cockpit theme studio (`>= 56dp` gloved touch targets + lockscreen Pause/Stop controls).
- **Turn-by-Turn Navigation:** Works with GraphHopper Cloud or keyless local/OSRM + Photon routing, rerouting, MapLibre vector route summaries, and Bluetooth helmet TTS voice cues.
- **Garage & On-Device Ownership:** Multi-bike tracking, fuel economy cycles, XXE-safe GPX 1.1 import/export, formula-safe CSV export, and SHA-256 checksummed ZIP backup/restore with journal recovery.

<details>
<summary>🏗️ Architecture tree, tech stack, test summary &amp; permissions</summary>

### Module Tree & Tech Stack
- **Tooling & Core:** AGP `9.4.0` · Kotlin `2.4.20` · KSP `2.3.12` · Gradle `9.7.1` · Compose BOM `2026.09.00` · Hilt `2.60.1` · Room `2.8.5` (`v10`, 9 entities) · MapLibre Compose `0.17.0`

```text
MotoLog/
├── shared/                   # KMP domain engines, models, diagnostics & iOS targets
├── app/                      # Compose UI, Hilt DI, Room DB v10, TrackingService & TTS
├── docs/play-store/          # Store listing, data safety & permissions compliance docs
└── scripts/simulate_ride.py  # ADB emulator GPX playback script
```

### Verified Test Suite (`0 failures, 0 lint errors`)
- **`:app:testDebugUnitTest`:** 181 tests (22 suites) — Room `v1–v10` migrations, GPX/CSV security, ZIP restore journaling, routing & ViewModels.
- **`:shared:testAndroidHostTest`:** 148 tests (22 suites) — GPS filters, auto-pause, fuel economy, maintenance & route progress.

### Privacy & Permissions
- Requests **Location** and **Foreground Service (Location)** solely during active tracking plus **Notifications** for live controls. Never requests background location or collects analytics.

</details>

---

## 📄 License & Contact

Maintained privately by **[@Imagiyy](https://github.com/Imagiyy)** — **All Rights Reserved © 2026**.  
Public release APKs are published at [**Imagiyy/MotoLog-Android**](https://github.com/Imagiyy/MotoLog-Android).

- **Direct Contact:** [zuwiabrar@gmail.com](mailto:zuwiabrar@gmail.com)
