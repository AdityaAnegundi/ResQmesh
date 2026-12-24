# ResQMesh

Offline-first campus safety and emergency coordination Android application built in **100% Java 11** with **XML layouts**, **Material 3 Components**, **Google Nearby Connections**, **Room**, **WorkManager**, and **Firebase**.

---

## Implemented Features

### 1. Authentication & Responder Onboarding
- **Email/Password Auth & Verification (`LoginActivity`, `RegisterActivity`)**: Sign in, create an account, or send a password reset email via Firebase Authentication. Accounts must pass email verification (`isEmailVerified()`) before accessing the dashboard.
- **Responder Profile Storage**: Registration writes a profile document (`uid`, `name`, `email`, `createdAt`) to Cloud Firestore under `users/{uid}`.

### 2. Dashboard, Stealth & Sensor Triggers (`MainActivity`)
- **Command Dashboard**: Displays responder greeting, a live compact `SignalWaveformView` Mesh Signal card, a Nearby & GPS card (fetches high-accuracy coordinates via `FusedLocationProviderClient` with last-known location fallback), and bottom navigation (`Home`, `Nearby`, `History`, `SOS`).
- **Quick SOS Sheet**: Tapping the breathing 3D SOS orb opens a bottom sheet (`bottom_sheet_sos_trigger`) to pre-select an emergency category (`Medical`, `Accident`, `Fire`, `Harassment`, `Other`) and launch `SOSActivity`.
- **Stealth Ghost Mode**: Replaces the UI with a dimmed (`0.02f` brightness) black standby clock overlay (`ghostModeOverlay`). Triple-tapping anywhere on the decoy triggers haptic feedback and opens `SOSActivity`.
- **Shake-to-SOS**: Optional accelerometer trigger (`switchShakeSos`); detecting 3 shakes exceeding `2.4g` within `1.5s` (`220ms` debounce) opens the SOS bottom sheet, or launches `SOSActivity` directly when Ghost Mode is active.
- **System Diagnostics Sheet**: Displays live status for Firebase Auth, Room database record count, WorkManager sync state, GPS provider and permission status, accelerometer availability, battery/network telemetry, ICE Medical ID status, and protocol version (`RESQMESH-V2`).

### 3. Single-Tap Emergency SOS & Hardware Alert Suite (`SOSActivity`, `HardwareAlertController`)
- **Single-Tap SOS Dispatch (`SosCircleTriggerView`)**: Tap once to acquire a high-accuracy GPS fix (falling back to cached location or saving without coordinates if unavailable/denied), persist the `ACTIVE` record in Room (`ANDROID_APP` source), append configured ICE details, and enqueue cloud synchronization. Tap again while dispatching to cancel.
- **Morse SOS Torch Strobe**: Flashes standard Morse `SOS` (`... --- ...`) through `CameraManager.setTorchMode` on a dedicated `HandlerThread`.
- **Acoustic Emergency Siren**: Synthesizes a continuous alternating `920 Hz` / `660 Hz` alarm stream via `AudioTrack` (`USAGE_ALARM`).
- **Offline SMS Composer**: Formats a concise SMS payload containing the emergency category, 12-character SHA-256 signature prefix, blood group (if configured), and a Google Maps coordinate link, then opens the device's default SMS app via `Intent.ACTION_SENDTO` (`smsto:`) pre-addressed to the saved ICE contact (no `SEND_SMS` runtime permission required).

### 4. Offline P2P Mesh (`NearbyActivity`, `MeshTopologyView`)
- **Google Nearby Connections**: Uses `Strategy.P2P_CLUSTER` and `ConnectionType.NON_DISRUPTIVE` (`SERVICE_ID = "com.example.resqmesh"`) for peer advertising, discovery, and multi-peer connections.
- **Runtime Permissions & Radio Guards**: Requests API-level permissions across Android 11–17 (`BLUETOOTH`/`BLUETOOTH_ADMIN` up to API 30, `BLUETOOTH_ADVERTISE`/`BLUETOOTH_CONNECT`/`BLUETOOTH_SCAN` on API 31+, `ACCESS_FINE_LOCATION`/`ACCESS_COARSE_LOCATION` up to API 32, `NEARBY_WIFI_DEVICES` on API 33+, `ACCESS_LOCAL_NETWORK` on API 37+) and verifies Bluetooth, Wi-Fi, and Location services are enabled before radio operations.
- **Radio Settle & Retry Protection**: Stops discovery/advertising with a `400 ms` radio settle delay before `requestConnection` and performs an automatic `1500 ms` retry on `8007` (`STATUS_RADIO_ERROR`).
- **Authenticated SOS Exchange**: Displays the Nearby authentication code dialog on both devices. Connected peers can broadcast the latest `ACTIVE` SOS as an `EMERGENCY_SOS` JSON payload enriched with `RESQMESH-V2` metadata (`ttl: 3`, `hopCount: 0`, battery/network telemetry, SHA-256 signature, and ICE fields).
- **Packet Validation & Deduplication**: Incoming packets are checked for size (`<= 30,000` bytes), valid category, coordinate bounds, 7-day timestamp window, and same-account rejection. Valid packets are deduplicated via deterministic UUID (`senderUid|eventId|receiverUid`), stored locally as `NEARBY_RECEIVED`, queued for Firestore sync, and acknowledged with `SOS_ACK`.
- **Live Radar & Mesh Topology**: Switches between `SignalWaveformView` and `MeshTopologyView`, including a local **Run Mesh Relay Simulation** (`Local Device -> Relay Node B -> Security Hub`) visualizing 2-hop packet animation alongside the live connected peer count.

### 5. Safe Walk Escort & Duress PIN (`SafeWalkActivity`, `SafeWalkStore`)
- **Escort Countdown Ring (`SafeWalkRingView`)**: Supports `15s Demo`, `5 min`, `15 min`, and `30 min` presets. Reaching `00:00` vibrates and launches `SOSActivity` in timeout mode (`EXTRA_SAFE_WALK_TIMEOUT`).
- **Dual-PIN Protection**: Local `SharedPreferences` store with configurable 4-digit PINs (defaults: Safe PIN `1234`, Duress PIN `9999`). Entering the Safe PIN cancels the timer normally; entering the Duress PIN displays the identical `"Timer Cancelled — Safe"` decoy state while silently inserting an `ACTIVE` `"Harassment"` record (`DURESS_PIN_SILENT_TRIGGER`) into Room and scheduling WorkManager sync.

### 6. Safe-Zone Compass Navigation (`SafeZoneActivity`, `GeoNavEngine`)
- **Sensor-Fused Compass (`SafeZoneCompassView`)**: Combines accelerometer and magnetometer readings with a low-pass filter (`alpha = 0.15`) to point toward the selected Safe Zone (falls back to static bearing mode when no magnetometer is available).
- **Haversine Distance & Bearing**: Pure Java 11 great-circle distance and initial forward azimuth calculations (`GeoNavEngine`).
- **Safe Zone Store**: Pre-populated with three default campus zones (`Main Security Gate`, `Campus Medical Center`, `Admin Help Desk`) in `SharedPreferences`, with support for pinning the current GPS coordinates as a custom Safe Zone.

### 7. ICE Medical ID Vault (`MedicalProfileActivity`, `MedicalProfileStore`)
- Stores Full Name, Blood Group (`A+` through `AB-`), Allergies / Medical Conditions, and Emergency Contact Phone locally in `SharedPreferences` (`resqmesh_medical_vault`).
- Automatically surfaced in the Responder Profile dialog, System Diagnostics, SOS messages, Nearby SOS packets, Offline SMS payloads, and Forensic PDF reports.

### 8. History, Cryptographic Telemetry & Forensic PDF Export (`EmergencyHistoryActivity`, `PacketCryptoEngine`, `IncidentPdfExporter`)
- **Live History Log**: Observes Room `LiveData` for user emergencies, showing total/active/pending-sync metrics and a `SignalBarsView` bar chart.
- **Telemetry Packet Inspector**: Tapping **Inspect Telemetry Packet** opens `bottom_sheet_telemetry_packet` with formatted `RESQMESH-V2` JSON, live `SHA-256` signature verification (`Emergency` canonical digest of `id|type|lat|lng|timestamp`), and plain-text audit sharing.
- **Forensic PDF Export**: Renders an A4 report via Android's `PdfDocument` API (incident telemetry, Maps URL, ICE Medical profile, and SHA-256 integrity status) into `cache/reports/` and shares it through `FileProvider` (`${applicationId}.fileprovider`).

---

## Deep Bordeaux Editorial Palette

Defined in `app/src/main/res/values/colors.xml` and `app/src/main/res/values/themes.xml` (`Theme.Material3.Dark.NoActionBar` in both `values` and `values-night`):

| Token | Hex | Role |
|---|---|---|
| `bordeaux_top` / `bordeaux_mid` / `bordeaux_bottom` | `#2B0913` / `#20060E` / `#140308` | Vertical background gradient (`bg_bordeaux_canvas.xml`) |
| `bordeaux_bar` | `#1B060C` | Status bar, navigation bar, and bottom bar background |
| `bordeaux_surface` | `#340D19` | Elevated card surface (`24dp` radius) |
| `bordeaux_circle` | `#380F1B` | `44dp` circular icon buttons |
| `bordeaux_recessed` | `#1D060D` | Recessed inputs and secondary surfaces |
| `bordeaux_border` / `bordeaux_border_recessed` / `bordeaux_border_circle` | `#542031` / `#4A1C2B` / `#5A2436` | `1dp` rosewood strokes |
| `text_ivory` | `#FAF3F0` | Primary text, active nav circle, and SOS trigger fill |
| `text_taupe` / `text_hint_bordeaux` | `#C9A6B0` / `#8E6A75` | Secondary labels and input hints |
| `accent_coral` / `accent_coral_glow` | `#FF7A59` / `#55FF7A59` | Signal waveform, chart bars, and compass arrow |
| `accent_ruby` / `accent_ruby_tint` | `#FF3B4E` / `#3D101B` | Active SOS ring, emergency state, and alert pills |
| `accent_champagne` / `accent_champagne_tint` | `#E8C5A5` / `#2E1B16` | Secondary editorial highlights and degree ticks |
| `accent_success` / `accent_amber` | `#34D399` / `#FBBF24` | Connected / synced and pending / warning indicators |
| `ghost_black` / `ghost_text` | `#000000` / `#3A1E28` | Ghost Mode standby decoy overlay |

Custom views (`SignalWaveformView`, `SignalBarsView`, `SosCircleTriggerView`, `MeshTopologyView`, `SafeWalkRingView`, `SafeZoneCompassView`) are implemented purely with Android `Canvas` and `ValueAnimator`.

---

## Architecture

- **Tech Stack**: Java 11, Android Gradle Plugin `9.4.1`, Gradle `9.6.0`, `compileSdk 37`, `targetSdk 37`, `minSdk 30`.
- **Package Structure** (`app/src/main/java/com/example/resqmesh/`):
  - `LoginActivity`, `RegisterActivity`, `MainActivity` — Auth gate and primary dashboard.
  - `data/` — `AppDatabase`, `Emergency`, `EmergencyDao`, `EmergencyRepository`, `MedicalProfileActivity`, `MedicalProfileStore`.
  - `emergency/` — `SOSActivity`, `EmergencyHistoryActivity`, `EmergencySyncWorker`, `HardwareAlertController`, `SafeWalkActivity`, `SafeWalkStore`.
  - `geo/` — `GeoNavEngine`, `SafeZoneActivity`.
  - `nearby/` — `NearbyActivity`.
  - `security/` — `PacketCryptoEngine`, `IncidentPdfExporter`.
  - `ui/` — Custom `Canvas` / `ValueAnimator` views.
- **Offline-First Data Flow**:
  1. Emergencies from `SOSActivity`, `SafeWalkActivity` (duress trigger), or `NearbyActivity` (`NEARBY_RECEIVED`) are written immediately to the local Room database (`resqmesh_local_database`, `emergencies` table) with `syncStatus = false`.
  2. `EmergencyHistoryActivity` observes `EmergencyDao.observeEmergencies(userId)` via `LiveData`.
  3. Unique WorkManager job `resqmesh_emergency_sync_<uid>` (`EmergencySyncWorker`, `NetworkType.CONNECTED` constraint, exponential backoff) uploads unsynced records to Firestore `emergencies/{id}` and marks `syncStatus = 1`.

---

## Firebase Setup

The app uses `com.google.gms.google-services` (`4.5.0`) and `com.google.firebase:firebase-bom:35.1.0` (`firebase-auth`, `firebase-firestore`).

1. Create or open a Firebase project in the Firebase Console and register an Android app with package name `com.example.resqmesh`.
2. Enable **Authentication → Sign-in method → Email/Password** (required for login, registration, password reset, and email verification checks).
3. Enable **Cloud Firestore** (used by `RegisterActivity` for `users/{uid}` and `EmergencySyncWorker` for `emergencies/{id}`).
4. Download `google-services.json` and place it at `app/google-services.json` (an existing config for `com.example.resqmesh` is currently checked in; replace it if connecting to your own Firebase project).

---

## PowerShell Gradle Build Steps (Android Studio JBR)

`gradle/gradle-daemon-jvm.properties` targets JVM toolchain `25`, matching Android Studio's bundled JetBrains Runtime (`jbr`). Ensure `local.properties` defines `sdk.dir` for your local Android SDK.

From the repository root in **Windows PowerShell**:

```powershell
# Point JAVA_HOME to Android Studio's bundled JBR JDK
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
$env:Path = "$env:JAVA_HOME\bin;$env:Path"

# Verify Java version
java -version

# Run JVM unit tests (ResQMeshUnitTest, ExampleUnitTest)
.\gradlew.bat testDebugUnitTest

# Build the debug APK
.\gradlew.bat assembleDebug
```

The assembled debug APK is output under `app\build\outputs\apk\debug\`.
