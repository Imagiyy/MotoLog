# MotoLog — Motorcycle Ride Tracker

[![Platform](https://img.shields.io/badge/Platform-Android%20%7C%20iOS%20(Shared)-3DDC84.svg?style=flat&logo=android)](https://www.android.com/)
[![Kotlin Multiplatform](https://img.shields.io/badge/Kotlin%20Multiplatform-2.4.20-7F52FF.svg?style=flat&logo=kotlin)](https://kotlinlang.org/docs/multiplatform.html)
[![Jetpack Compose](https://img.shields.io/badge/UI-Jetpack%20Compose-4285F4.svg?style=flat&logo=jetpackcompose)](https://developer.android.com/jetpack/compose)
[![Architecture](https://img.shields.io/badge/Architecture-KMP%20%2B%20Clean%20MVVM-FF6F00.svg?style=flat)]()

**MotoLog** (`v2.0.0`) is an on-device-first motorcycle ride tracker, garage logbook, and turn-by-turn navigation app built for handlebar mounts and jacket-pocket riding. Designed for quick glances and gloved hands, MotoLog keeps 100% of your ride math pure in Kotlin Multiplatform (`:shared`) and stores all ride history, bikes, and logs locally on your device.

---

## Key Highlights

- **Kotlin Multiplatform Domain Engine (`:shared`):** Pure Kotlin ride calculation, filtering, auto-pause, unit conversion, fuel economy, maintenance evaluation, route progress, voice cue scheduling, and ranking logic shared across Android and iOS targets.
- **Unified Racing TFT Cockpit (`RACING_TFT`):** Responsive portrait and landscape instrument cluster with 10-segment LED shift lights, sweeping segmented tachometer arc, gear indicator, high-contrast digital speedometer, trip/total odometers, live barometer elevation, compass/device status strip, and customizable dashboard colors (text, background, accent, and component surfaces).
- **Glove-Friendly Controls & Notification Actions:** `>= 56dp` touch targets, single-press **Stop** for deliberate one-tap ending without finicky hold timers, optional keep-screen-on, and lock-screen foreground notification actions (**Pause / Resume** and **Stop**).
- **Foreground GPS Engine (`TrackingService`):**
  - High-accuracy 1 Hz tracking via `FusedLocationProviderClient` with monotonic timestamps (`elapsedRealtimeNanos`).
  - Waits for a usable GPS fix (`<= 25 m` accuracy) before advancing ride distance/timing (`Waiting for GPS`).
  - Rejects poor-accuracy fixes (`> 25 m`), clamps stationary noise (`< 1.5 km/h` speed, `0 m` added distance), filters low-speed jitter below accuracy radius, and drops implied speed spikes (`> 250 km/h`) and acceleration spikes (`> 15 m/s²`).
  - Auto-pause (`< 3 km/h` for `8 s`) and auto-resume (`> 5 km/h`) alongside manual Pause/Resume.
  - Marks GPS signal blackouts without inventing false straight-line distances (`GPS Signal Lost`).
  - Persists points continuously in Room batches and offers crash/kill recovery on next launch.
- **Destination Search & Turn-by-Turn Navigation:**
  - Interactive map-pin selection and debounced place search backed by `PlaceRankingEngine` (weighted relevance, locality match, and distance decay).
  - Supports **GraphHopper Cloud** (API key) and **Keyless** routing/geocoding (`localhost` / custom HTTPS endpoint or OpenStreetMap OSRM + Photon fallback) with route avoidances (tolls, ferries, highways, unpaved).
  - Live route matching (`RouteProgressEngine`), off-route warning & cooldown-throttled automatic rerouting, Head-Up / North-Up / Free map camera modes, non-sensitive local diagnostics (`NavigationDiagnostics`), and Bluetooth helmet TTS voice cues (`HelmetVoiceAnnouncer`).
- **Modern Ride Summary & Ride Detail:**
  - Instant stopped-ride summary with stylized route preview and reverse-geocoded route naming (`Start → Finish` / loop fallback).
  - Detailed breakdown with speed-colored MapLibre route map (`km/h` or `mph`), moving vs. overall average speeds, per-km / per-mile splits, barometric elevation gain/loss (with GPS altitude fallback), rename, bike reassignment, and undoable delete.
- **Motorcycle Garage, Maintenance & Fuel Log:**
  - Multi-bike support with odometer calibration offsets, cumulative ride distances, periodic maintenance reminders (`MaintenanceCheckWorker` every 24 hours by distance and/or days), full-tank fuel economy (`km/L`, `L/100km`, `MPG`), and transactional mileage cycle resets (`MileageCycle`) with optional odometer baseline preservation.
- **Data Ownership & Security:**
  - All ride points, routes, bikes, and logs live locally in Room (`v10`, excluded from Android cloud auto-backup).
  - Streaming GPX 1.1 import/export with XXE/DTD disabling, point/buffer limits, and timezone-offset parsing; formula-injection-safe CSV exports; and SHA-256 checksummed ZIP backup/restore with transactional Room + DataStore journal recovery (`RestoreJournalDao`).

---

## Architecture & Modular Structure

```text
ride_tracker/
├── shared/                                  # Kotlin Multiplatform shared domain module
│   └── src/
│       ├── commonMain/kotlin/.../shared/domain/
│       │   ├── diagnostics/                 # Non-sensitive NavigationDiagnostics counters
│       │   ├── engine/                      # RideCalculator, SplitCalculator, AutoPause, Elevation,
│       │   │                                # FuelMileage, Maintenance, Odometer, PlaceRanking,
│       │   │                                # RouteProgress, NavigationVoice, SpeedAlert, SpeedColorScale
│       │   ├── map/                         # MapProvider & MapStyleProvider abstractions
│       │   ├── model/                       # GpsPoint, LocationPoint, RideStats, PlannedRoute, etc.
│       │   ├── repository/                  # Shared tracking session state contract
│       │   ├── time/                        # Clock abstraction backed by kotlinx-datetime
│       │   └── util/                        # PlatformFormatter (expect), RideNameGenerator
│       ├── androidMain/kotlin/              # Android actuals
│       ├── iosMain/kotlin/                  # iOS actuals
│       └── commonTest/kotlin/               # Shared unit tests & GPX fixtures
├── app/                                     # Android Jetpack Compose application module
│   └── src/
│       ├── main/java/com/abrar/motolog/
│       │   ├── data/
│       │   │   ├── io/                      # BackupManager, GpxImporter, GpxExporter, CsvExporter
│       │   │   ├── local/                   # Room DB v10 (9 entities, DAOs, migrations 1..10)
│       │   │   ├── location/                # FusedLocationSource
│       │   │   ├── map/                     # MapLibre provider & OpenFreeMap styling
│       │   │   ├── repository/              # Tracking, Ride, Garage, Routing, Geocoding, NavSession repos
│       │   │   ├── routing/                 # GraphHopper/OSRM/Photon adapters, HttpTransport, PolylineDecoder
│       │   │   ├── sensor/                  # AndroidBarometerSource
│       │   │   └── settings/                # DataStore SettingsRepository
│       │   ├── di/                          # Hilt DI modules
│       │   ├── domain/                      # App-level wrappers, repositories, RouteMapPreparer
│       │   ├── service/                     # TrackingService, NotificationHelper, MaintenanceCheckWorker,
│       │   │                                # HelmetVoiceAnnouncer
│       │   └── ui/                          # Compose UI: destination, garage, history, live,
│       │                                    # navigation, settings, startup, theme, util
│       └── test/java/                       # Android ViewModel, DB migration, IO, & routing unit tests
├── docs/play-store/                         # Play Console policy, data safety, declaration & release docs
└── scripts/simulate_ride.py                 # Emulator GPX playback helper via adb emu geo fix
```

### Technology Stack
- **Build & Tooling:** AGP `9.4.0`, Kotlin `2.4.20` (KMP + Compose compiler), KSP `2.3.12`, Gradle `9.7.1`, Java `17`
- **Shared KMP Dependencies:** `kotlinx-coroutines-core` (`1.10.1`), `kotlinx-datetime` (`0.6.2`), `kotlinx-serialization-json` (`1.8.0`)
- **Android UI:** Jetpack Compose (`BOM 2026.09.00`, Material 3) + Navigation Compose (`2.10.1`)
- **Dependency Injection:** Dagger Hilt (`2.60.1`)
- **Persistence:** Room (`2.8.5`, database schema `v10` across 9 entities exported to `app/schemas/`) + Jetpack DataStore Preferences (`1.2.1`)
- **Background & Location:** Google Play Services `FusedLocationProviderClient` (`21.3.0`), Android Foreground Service (`foregroundServiceType="location"`), WorkManager (`2.10.0`)
- **Mapping:** MapLibre Compose (`0.17.0`) / MapLibre Native FFI (`0.202609.2`) with OpenFreeMap vector tile styling
- **iOS Target:** `MotoLogShared` static framework (`iosArm64`, `iosSimulatorArm64`, `iosX64`)

---

## Build & Installation

### Prerequisites
- **Android Studio:** Ladybug (`2024.2`) or newer
- **JDK:** OpenJDK 17 or higher
- **Android SDK:** `minSdk = 26` (Android 8.0), `targetSdk = 36`, `compileSdk = 37`

### Clone, Build & Verify
```bash
# Clone the repository
git clone https://github.com/Imagiyy/MotoLog.git
cd MotoLog

# Run all Android & shared KMP unit tests
./gradlew test

# Run shared KMP common tests on JVM host
./gradlew :shared:testAndroidHostTest

# Compile iOS KLIBs (link/execution of iOS simulator tests requires macOS)
./gradlew :shared:compileKotlinIosSimulatorArm64

# Run full build, unit tests, and Android Lint checks
./gradlew build test lint lintDebug --console=plain

# Assemble Debug APK (outputs to app/build/outputs/apk/debug/app-debug.apk)
./gradlew assembleDebug

# Build Production Release App Bundle (.aab) — requires keystore.properties or release signing env vars
./gradlew bundleRelease
```

### Emulator Ride Simulation
Replay recorded or synthetic GPX tracks into a running Android emulator:
```bash
python3 scripts/simulate_ride.py --help
```

---

## Permissions & Privacy

- `ACCESS_FINE_LOCATION` & `ACCESS_COARSE_LOCATION`: Requested in context only when the rider taps **Start Ride** (never on app launch).
- `FOREGROUND_SERVICE` & `FOREGROUND_SERVICE_LOCATION`: Runs active ride tracking while the screen is off or minimized.
- `POST_NOTIFICATIONS`: Shows the persistent live stats and lock-screen Pause/Resume & Stop controls on Android 13+.
- `VIBRATE`: Provides non-blocking haptic alerts for speed thresholds and status transitions.
- `INTERNET` & `ACCESS_NETWORK_STATE`: Used only to fetch public OpenFreeMap vector map tiles and user-initiated routing/geocoding requests (cleartext traffic disabled via `usesCleartextTraffic="false"`).
- **Never Requested:** `ACCESS_BACKGROUND_LOCATION` and broad external-storage permissions are never requested; exports/backups use the Android Storage Access Framework (`ACTION_CREATE_DOCUMENT` / `ACTION_OPEN_DOCUMENT`) and `FileProvider`.
- **On-Device Storage:** All rides, GPS points, bikes, maintenance items, fuel logs, and saved destinations stay on-device and are excluded from Google Cloud auto-backup (`data_extraction_rules.xml`, `backup_rules.xml`).

---

## Testing

The last full verification (`./gradlew build test lint lintDebug --console=plain`) completed cleanly with **0 failures** and **0 lint errors**:
- **Android App Unit Tests (`:app:testDebugUnitTest`):** **181 tests** across 22 suites (0 skipped, 0 failed), covering Room v1–v10 migrations, crash recovery, GPX/CSV import & export security, ZIP backup integrity & retry recovery, routing/OSRM/Geocoding adapters, polyline safety, and ViewModel state/concurrency.
- **Shared Domain Tests (`:shared:testAndroidHostTest`):** **148 tests** across 22 suites (0 skipped, 0 failed), covering GPS filtering, jitter/drift suppression, spike rejection, auto-pause, per-km/per-mile splits, speed alerts, fuel economy, maintenance calculation, odometer math, place ranking, route progress, and voice cue evaluation.
- **iOS Native Simulator Tests (`iosSimulatorArm64Test`, `iosX64Test`):** Skipped on Linux hosts; requires macOS to execute.
