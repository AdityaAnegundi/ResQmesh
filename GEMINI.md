# ResQMesh Engineering & Design Guidelines

## Strict Technical Rules
- **Language**: 100% **Java 11** (`sourceCompatibility = JavaVersion.VERSION_11`, `targetCompatibility = JavaVersion.VERSION_11`). **NO Kotlin** files or dependencies.
- **UI Toolkit**: Standard **XML layouts** + Android Views / Material Components (`com.google.android.material`). **NO Jetpack Compose**.
- **Core Logic Preservation**: Always preserve 100% of existing Firebase Auth, Firestore, Room (`AppDatabase`, `EmergencyDao`, `EmergencyRepository`), WorkManager (`EmergencySyncWorker`), FusedLocationProviderClient, and Google Nearby Connections logic (including all API `8007` `STATUS_RADIO_ERROR` settle/retry protections and runtime permission/radio checks).
- **Custom Views**: Pure Java 11 `Canvas` + `ValueAnimator` only, with zero third-party UI/animation libraries.

## Visual Design System: "DEEP BORDEAUX EDITORIAL"
- **Theme**: `Theme.Material3.Dark.NoActionBar` in both `values/themes.xml` and `values-night/themes.xml`, with `#1B060C` status/navigation bars and `android:windowLightStatusBar="false"`.
- **Color Palette**:
  - Background Canvas (Deep Bordeaux): vertical gradient `bg_bordeaux_canvas.xml` (`#2B0913` -> `#20060E` -> `#140308`)
  - Elevated Card Surface (Smoked Bordeaux): `#340D19` (`bordeaux_surface`) with `24dp` corner radius and `1dp` rosewood border `#542031` (`bordeaux_border`)
  - Recessed Input / Secondary Surface: `#1D060D` (`bordeaux_recessed`) with `1dp` border `#4A1C2B` (`bordeaux_border_recessed`)
  - Primary Text & Active Nav Circle: `#FAF3F0` (`text_ivory`)
  - Secondary / Muted Text: `#C9A6B0` (`text_taupe`)
  - Signal Waveform & Chart Bars Accent: `#FF7A59` (`accent_coral`) with subtle `#55FF7A59` glow
  - Active SOS / Danger Accent: `#FF3B4E` (`accent_ruby`) paired with `#FAF3F0` text/rings
  - Secondary Luxury Accent: `#E8C5A5` (`accent_champagne`)
  - Connected / Success: `#34D399` (`accent_success`)
- **Typography & Layout Rhythm**:
  - Generous whitespace, light/regular hero metric numbers (`36sp`–`48sp`), crisp bold section titles, circular `44dp` smoked-bordeaux icon buttons (`bg_circle_icon_btn`, `#380F1B`, `1dp` `#5A2436` stroke, `#FAF3F0` icon tint), and minimalist bottom nav with `#FAF3F0` active circle & `#20060E` icon tint.
- **SOS Interaction**:
  - Single-tap interaction only (no 2-second press-and-hold or slide-to-arm gestures).
