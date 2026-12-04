# Architecture

All code is in `app/src/main/java/dev/persistentrings/` (the package name is historical; the
application id is `dev.ringreminder`).

## Data flow

```
Notifications ─► RingsListener ─► NotificationIndex.classify() ─► RingsRuntime
Phone ringing ─► TelephonyCallback ───────────────────────────────►    │
Settings (DataStore) ─► SettingsStore ────────────────────────────►    │
                                                                       ▼
                                   ReminderConditions (what should light, with which pattern)
                                                                       ▼
                                   BlinkEngine ─► HyperOsHardware ─► HyperOS light service
```

## Components

| File | Role |
|---|---|
| `RingsListener.kt` | `NotificationListenerService`. Snapshots active notifications (metadata only), runs the foreground service and its "ring active" status notification with a Turn-off action. |
| `NotificationIndex.kt` | `classify()` turns a notification into an event: message, incoming call (call category / full-screen intent), missed call (category, channel or missed-call wording). Ongoing and group-summary notifications are ignored. Dialer packages map to the `@phone` pseudo-app. |
| `RingsApp.kt` | `RingsRuntime`: combines settings, notifications, call state and the manual-test request into one stream, decides when the ring is active, holds the wake lock, mirrors the ring state for the on-screen simulator, keeps the *Recent notifications* log. |
| `ReminderConditions.kt` | Pure selection logic: which notifications are eligible and which pattern each one resolves to (channel rule → app/event assignment → event default). |
| `BlinkEngine.kt` | Plays patterns as timed light commands: blink, strobe, steps, native HyperOS scenes; continuous mode while a call is ringing. Always sends an explicit off. |
| `HyperOsHardware.kt` | The hardware bridge. Obtains `INotificationManager` via `ServiceManager`, calls `getColorLightManager()` and sends Binder transactions to `miui.lights.ILightsManager` (`setCustomLight`, `setColorfulLight`, `setColorCommon`). Transaction codes are read from the Stub classes at runtime via AndroidHiddenApiBypass. Includes the diagnostics shown in *Light service details*. |
| `RingSettings.kt` | Immutable settings model: patterns, per-app/per-event assignments, per-channel rules, theme, migrations (`mergeDialers`, `withFadePresets`). |
| `SettingsStore.kt` | Preferences DataStore persistence and text encodings of patterns/rules. |
| `RecentLog.kt` | *Recent notifications* entries and the reason a notification did or did not light the ring. |
| `MainActivity.kt`, `AppsScreen.kt`, `PatternsScreen.kt`, `Components.kt` | Compose UI (Home, Apps, Patterns tabs; ring simulator, pattern editor). |
| `MainViewModel.kt`, `InstalledAppsRepository.kt`, `AppCatalog.kt` | UI state, installed-app catalog (labels/icons), launcher-icon switching. |
| `Texts.kt`, `Languages.kt` | Resource mapping for model values, number/second formatting, per-app language picker. `Languages.kt` is generated. |
| `DeviceOrientationMonitor.kt`, `AndroidOrientationSource.kt` | "Only when face down" detection. |

## Translations

`i18n/<lang>.txt` → `python3 i18n/build_strings.py` → `res/values-*/strings.xml`,
`res/xml/locales_config.xml` and `Languages.kt`. The script validates keys, format placeholders
and the CLDR plural forms of each language. Serbian Latin is transliterated from Serbian Cyrillic,
Traditional Chinese is converted from Simplified with OpenCC, Latin-American Spanish is Spanish
plus `i18n/es-419.overrides`.

## Tests

`app/src/test/` holds JVM tests for classification, selection, engine timing, encodings,
migrations and orientation, plus Robolectric/Roborazzi screenshot tests in several locales
(`./gradlew testDebugUnitTest -Proborazzi.record=true` writes the PNGs to `app/`).
Store screenshots (1080×2400, EN/PL, light/dark) come from `shots/StoreShotTest.kt` and run only on
request, one JVM per class:
`./gradlew testDebugUnitTest --tests "dev.persistentrings.shots.Store*" -PstoreShots -Proborazzi.record=true`.
Ring behaviour itself can only be confirmed on the device (the in-app *Ring test*).
