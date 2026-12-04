# RingReminder

**Free, ad-free, open-source app that turns the rear LED ring of the POCO F9 Ultra into a
notification reminder.** Instead of HyperOS's stock three flashes, the ring repeats a light
pattern for the apps and notification types you choose — until you actually read the notification.

<p>
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.png" width="240" alt="Home screen">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3.png" width="240" alt="Patterns">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/4.png" width="240" alt="Home, dark theme">
</p>

> **Device-specific.** RingReminder only does anything on the **POCO F9 Ultra** (the ring around
> the rear subwoofer). It installs on other Android 16+ phones, but there is no ring to light.
> Not affiliated with Xiaomi or POCO.

## Features

- Repeats a pattern until the notification is read, with an adjustable pause between repeats.
- Pattern types: **blink**, **strobe**, **steps** (an up/down ramp, up to 10 steps, optional mirror)
  and the built-in **HyperOS fades** (Fade, Fade fast). Custom patterns in a pattern library.
- Per-app and **per-notification-type** rules — e.g. a group chat, a direct message and a missed
  call can each get their own light. Tap any entry in *Recent notifications* to create a rule.
- **Incoming calls** strobe for the whole time the phone rings (only calls to you, not outgoing);
  **missed calls** get their own pattern. Works for SIM calls, WhatsApp and Signal.
- A live on-screen ring that mirrors the real one.
- Light/dark theme, three launcher icons, **47 interface languages** (incl. right-to-left).
- "Only when face down" option and exact timing with the screen off.

## Privacy

RingReminder has **no internet permission** — it cannot send anything anywhere. No ads, no
analytics, no accounts. Notification text is read only to recognise a missed-call wording and is
never stored. Details: [PRIVACY.md](PRIVACY.md).

## Install

1. Download the latest `RingReminder-x.y.z.apk` from **[Releases](../../releases)** and open it on
   the phone (allow installing from your browser/file manager when asked).
2. In the app, under **Setup & permissions**: grant **Notification access**, **Phone calls**
   (for the incoming-call strobe), the **status notification**, set **Battery → No restrictions**
   and turn on **HyperOS Autostart** for RingReminder.
3. Keep the **rear light effect enabled** in HyperOS Settings.
4. Run the **Ring test** once and confirm the real ring blinked — reminders start after that.
5. In **Apps**, choose which apps light the ring (Phone is added automatically).

Updates install over the previous version and keep your settings (same signing key).

## How it works

A `NotificationListenerService` tracks active notifications and classifies them (message,
incoming call, missed call; per channel). A foreground service then plays the chosen pattern on
the ring. The ring is driven through HyperOS's own light service
(`INotificationManager.getColorLightManager()`), reached with
[AndroidHiddenApiBypass](https://github.com/LSPosed/AndroidHiddenApiBypass) — **no root, no
Shizuku, no USB debugging**. See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

## Build

Requirements: JDK 21 (Robolectric tests need it; the app itself targets Java 17), Android SDK Platform 37 (`platforms;android-37.0`), Build-Tools 35.0.0.

```bash
./gradlew testDebugUnitTest      # unit + screenshot tests
./gradlew assembleDebug          # app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease        # release APK (signed if keystore.properties exists)
./gradlew bundleRelease          # release AAB
```

Release signing reads `keystore.properties` in the project root (git-ignored):

```properties
storeFile=/path/to/release.keystore
storePassword=...
keyAlias=...
keyPassword=...
```

or the `RING_STORE_FILE`, `RING_STORE_PASSWORD`, `RING_KEY_ALIAS`, `RING_KEY_PASSWORD`
environment variables. Without them the release output is unsigned.

## Translations

UI strings live in `i18n/<lang>.txt` (`key = value`, plurals as `key#one`, `key#few`, …).
Edit a file, then regenerate the Android resources and check placeholders/plurals:

```bash
python3 i18n/build_strings.py
```

Translations were not reviewed by native speakers — corrections via issues or pull requests are
very welcome.

## Publishing

Store requirements and the release checklist are in [docs/PUBLISHING.md](docs/PUBLISHING.md).

## Credits & license

MIT — see [LICENSE](LICENSE). RingReminder started as a modification of
[Persistent Rings](https://github.com/malinarc/PersistentRings) (MIT); light-service research
credits and dependency notices are in [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md).
Historical research notes from the upstream project are kept in [docs/upstream](docs/upstream).

---

### Po polsku

RingReminder to darmowa aplikacja bez reklam i bez dostępu do internetu, która zamienia tylny
pierścień LED w **POCO F9 Ultra** w przypomnienie o powiadomieniach: pierścień powtarza wybrany
wzorzec, dopóki nie przeczytasz powiadomienia. Pobierz APK z zakładki **Releases**, nadaj w
aplikacji uprawnienia z sekcji *Konfiguracja i uprawnienia* i wykonaj raz *Test pierścienia*.
