# Publishing RingReminder to app stores

This is the checklist and store-by-store requirements for shipping RingReminder. It covers
what each store needs, what to upload, and the per-permission declarations the reviews ask for.

RingReminder is unusual in two ways that shape everything below:

1. **`minSdk = 36` (Android 16) and the app only works on the POCO F9 Ultra rear ring.** On
   every other device it installs but the ring does nothing. Stores will show it as
   "compatible with few devices". That is expected — keep the device limitation clear in the
   listing so people are not disappointed.
2. **No `INTERNET` permission.** The app cannot send anything anywhere. This is the strongest
   point of the privacy story; lead with it.

---

## 0. One-time assets you must prepare (all stores)

- [ ] **Signing (upload) key** — a real release keystore (not the debug one). Keep it and its
      passwords safe; losing it means you can never update the app under the same identity on
      Play. Put the path/passwords in `keystore.properties` (git-ignored) or the
      `RING_STORE_FILE / RING_STORE_PASSWORD / RING_KEY_ALIAS / RING_KEY_PASSWORD` env vars;
      `app/build.gradle.kts` reads them.
- [ ] **Privacy policy URL** — host `PRIVACY.md` somewhere public (GitHub Pages, your site).
      Play, Amazon and Xiaomi all require a reachable URL. Fill in the contact line first.
- [ ] **App icon 512×512** (PNG, no alpha for Play). Derived from the existing launcher icon.
- [ ] **Feature graphic 1024×500** (Play, Xiaomi, Amazon).
- [ ] **Screenshots** — at least 2–4 phone screenshots per store. `fastlane/metadata/.../images/phoneScreenshots/`
      holds rendered ones as a starting point; replace with real on-device shots before launch.
- [ ] **Short + full description** — see `fastlane/metadata/android/en-US/`. Translations can
      reuse the 47 UI languages already in the app, but each store only needs a few.
- [ ] **Content rating** — "Everyone / PEGI 3". It is a utility with no objectionable content.
- [ ] **Version** — `versionCode` must increase every upload. Currently 11 / `0.9.1`.

---

## 1. Google Play

The hardest review because of the sensitive permissions. Budget time for the declaration forms.

**Developer account (do this first — it gates everything else)**
- [ ] Register a Play Console account: **US$25 one-time fee**, age 18+, identity verification
      (government ID and a card in your legal name).
- [ ] **Personal accounts created after 13 Nov 2023 must run a closed test with at least 12
      testers opted in continuously for 14 days** before they can apply for production access.
      Internal and open testing tracks do not count. Recruit 15–20 testers (friends, POCO F9
      Ultra forums/groups) so drop-outs don't reset the clock, then apply for production access
      and answer the questionnaire about the test.
- [ ] An **organization** account is exempt from that test but needs a D-U-N-S number; for a
      single free hobby app the personal account + closed test is the normal path.

**Format & technical**
- [ ] Upload an **Android App Bundle (`.aab`)**, not an APK: `./gradlew bundleRelease`
      → `app/build/outputs/bundle/release/app-release.aab`.
- [ ] Enrol in **Play App Signing** (Google holds the app signing key; you keep the upload key).
- [ ] `targetSdk = 36` meets Play's "within one year of the latest API" rule.
- [ ] `dependenciesInfo { includeInApk = false; includeInBundle = false }` is already set.
- [ ] 64-bit: satisfied — the app has no native code.

**Store listing & policy**
- [ ] Privacy policy URL (required — notification + phone access makes this mandatory).
- [ ] **Data safety form**: declare **no data collected and no data shared**. Mention the app
      has no internet access. This should pass cleanly.
- [ ] Content rating questionnaire → Everyone.
- [ ] Target audience: not directed at children.

**Permission declarations (each needs a justification in the Console):**

- [ ] **Notification access (`BIND_NOTIFICATION_LISTENER_SERVICE`)** — Play's "Notification
      access" policy. Justification: _"Core function. The app lights the phone's rear LED ring
      for the apps and notification types the user selects, and must read which app/category a
      notification is to do so. Notification content is not stored or transmitted; the app has
      no internet permission."_
- [ ] **`QUERY_ALL_PACKAGES`** — "Device and app history / package visibility" declaration.
      **Expect this to be the hardest item on Play.** Google's approved use cases for
      `QUERY_ALL_PACKAGES` do **not** include a generic app picker, and Google explicitly
      steers pickers to a `<queries>` element instead. So treat `<queries>` as the
      **likely-required path for the Play build**, not merely a fallback: declare a `<queries>`
      block listing common messengers plus the resolved dialer (the app already resolves the
      default/system dialer via `TelecomManager`), and keep `QUERY_ALL_PACKAGES` only for the
      F-Droid / sideload / Xiaomi builds where the full "any app" picker is allowed. If you do
      submit with `QUERY_ALL_PACKAGES` to Play, be ready for a rejection and have the `<queries>`
      variant ready to resubmit. Link: Play package-visibility policy.
- [ ] **`READ_PHONE_STATE`** — justification: _"Detect an incoming call ringing for the user so
      the ring strobes during the call. Phone number is not read; outgoing calls are ignored."_
- [ ] **`FOREGROUND_SERVICE_SPECIAL_USE`** — the Console asks for the subtype description. Use
      the text already in the manifest `PROPERTY_SPECIAL_USE_FGS_SUBTYPE`. Be ready to explain
      why none of the standard FGS types fit (it is neither media, location, data sync, etc. —
      it is a hardware-LED reminder tied to active notifications).
- [ ] **`REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`** — Play restricts this to apps whose core
      function is broken by Doze. It is a **risk**; it only improves timing accuracy with the
      screen off. **Recommendation: consider removing it for the Play build** to avoid review
      friction, since reminders still work without it. Keep it for F-Droid/sideload.

**Likely friction:** reflection into hidden system interfaces is not a listed policy violation,
but keep the explanation (device-specific LED control, no security boundary crossed, no user
data accessed) ready in case a reviewer asks.

---

## 2. F-Droid (and IzzyOnDroid as the easier first step)

F-Droid only accepts **100% free/open-source** apps and **builds from source** on its own
server with **its own signing key**.

**Good news — already satisfied**
- [ ] All runtime dependencies are FOSS (AndroidX/Compose, Kotlin, coroutines, DataStore all
      Apache-2.0; AndroidHiddenApiBypass Apache-2.0). No Google Play Services, no proprietary
      libs, no trackers. `THIRD-PARTY-NOTICES.md` documents provenance.
- [ ] No internet permission, no analytics — F-Droid will find nothing to flag as a tracker.
- [ ] MIT licensed (`LICENSE`).

**Must do / decide**
- [ ] **Compile SDK 37.** The build uses `compileSdkVersion("android-37.0")` — the released
      Android 17 platform (SDK package `platforms;android-37.0`, no preview codename), required by
      AndroidHiddenApiBypass 6.2. AGP 8.13 does not list API 37 as officially supported, hence
      `android.suppressUnsupportedCompileSdk` in `gradle.properties`. The F-Droid buildserver must
      have that platform installed (the build recipe can request it). If it causes trouble, start
      with **IzzyOnDroid** (see below), which takes your own release APK and does not rebuild.
- [ ] **Signature clash.** F-Droid signs with its key, so an F-Droid install cannot update a
      Play/sideload install and vice-versa. Either accept that, or give the F-Droid build a
      distinct `applicationIdSuffix` (e.g. `.fdroid`) via a product flavor, or pursue
      reproducible builds so signatures match.
- [ ] **Metadata** lives in the separate `fdroiddata` repo as a `.yml`, but the app should ship
      **fastlane metadata** (`fastlane/metadata/android/<locale>/`) — already scaffolded here —
      which F-Droid and IzzyOnDroid read for descriptions, changelogs and screenshots.
- [ ] **Release tags.** F-Droid builds a git tag. Tag each release `v0.9.1` etc. with the
      matching `versionCode`.
- [x] **Standard repositories only.** `settings.gradle.kts` uses just `google()`,
      `mavenCentral()` and `gradlePluginPortal()` (the earlier Maven Central mirror was removed).
- [ ] Possible **anti-feature note**: `QUERY_ALL_PACKAGES` may be surfaced to users as an
      info note; that is acceptable, not a rejection.

**IzzyOnDroid (recommended first open-source channel):** add the fastlane metadata, publish a
**GitHub Release with the signed APK** attached, and request inclusion. It builds nothing, so
the buildserver SDK question does not apply, and it is a common stepping stone to F-Droid proper. Apps
in IzzyOnDroid also work well with the **Obtainium** updater.

---

## 3. Xiaomi GetApps — the most on-target store

POCO is Xiaomi, so this is the natural home for a POCO-only app.

There is no separate "POCO store" for apps: POCO phones ship with GetApps (the old POCO Store
app was a shop for devices and has been discontinued). Publishing to GetApps covers POCO users.

- [ ] **Cost: free.** Developer registration and free-app distribution cost nothing.
- [ ] Create a **Xiaomi account**, then register as an **individual developer** at
      https://global.developer.mi.com/ — identity verification with a government ID (a photo of
      you holding the ID may be requested). Approval usually takes 1–7 days. Xiaomi made developer
      verification mandatory from September 2026.
- [ ] **Create Application** → enter the package name `dev.ringreminder` → fill in the listing →
      upload the **signed APK** → submit for review.
- [ ] Listing assets (see `store/xiaomi-getapps/`):
      - icon **512×512 PNG**;
      - **3–8 screenshots**, PNG/JPG, recommended **1080×2400** or 1080×1920, each under 2 MB —
        Xiaomi asks for real phone screenshots with the status bar (signal, time) intact;
      - app name, one-line description (≤ 80 characters), full description, category
        (Tools / Personalization), age rating (everyone), privacy policy URL.
- [ ] The device limitation is a non-issue here — the store's audience is Xiaomi/POCO phones.

---

## 4. Amazon Appstore

- [ ] Signed **APK**. Amazon can add its own DRM — opt out (it is a free utility).
- [ ] Privacy policy URL, screenshots, short/long description, content rating.
- [ ] **Caveat:** `minSdk 36` excludes all Fire tablets and nearly all current Amazon-device
      users, and the ring only exists on the POCO F9 Ultra. Value is low; publish only if you
      want maximum reach. No code change needed.

---

## 5. Other channels (optional)

- **GitHub Releases + Obtainium** — zero gatekeepers. Attach the signed APK to a tagged
  release; Obtainium users install and auto-update directly. Good for early testers.
- **Android developer verification (affects all channels outside Play).** From 30 Sep 2026
  certified Android devices in Brazil, Indonesia, Singapore and Thailand only install apps from
  registered, verified developers; the rest of the world follows in 2027. Unregistered apps still
  install via a one-time "advanced flow" or ADB. Before 2027, register in the **Android Developer
  Console** (a free limited-distribution account exists for hobbyists) and register
  `dev.ringreminder` with your signing key.
- **Samsung Galaxy Store / Huawei AppGallery** — those devices do not have the POCO ring, so
  there is no real audience. Skip unless you want presence.
- **Accrescent** — privacy-focused store; requires its own onboarding and app-signing scheme.
  A good fit philosophically (no-internet app) but more setup; consider later.

---

## 6. Repository hygiene before an open-source reviewer looks (F-Droid/IzzyOnDroid)

- [x] README rewritten for RingReminder; upstream research notes moved to `docs/upstream/`.
- [x] CI installs `platforms;android-37.0`, runs the tests and builds debug + unsigned release.
- [x] Privacy contact points to the GitHub issues page.
- [x] `LICENSE` carries the RingReminder copyright line next to the upstream ones.

---

## Build commands

```bash
# Play: app bundle
./gradlew bundleRelease
# Other stores / sideload / IzzyOnDroid: signed APK
./gradlew assembleRelease
# Tests + the locale screenshots
./gradlew testDebugUnitTest
```

With `keystore.properties` (or the `RING_*` env vars) present, both release outputs come out
signed with your key. Without it, they are unsigned and you sign them yourself (as the manual
`apksigner` flow does).
