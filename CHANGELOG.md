# Changelog

## 0.5.0 (2027-01-01)

- Breaking: usage events are gone. `Codesphere.track`, `analyticsEnabled` and `analyticsEnabledByDefault` are
  removed, and `prompts.showDonation()` takes no source. The SDK reports only visits (start and length),
  notification reads and taps, promotion views and closes, and the device details in the Data safety table.
  Events still waiting on the phone from an older version are dropped.
- `EmailField()` and `PasswordField()`: login fields with an icon, a clear button, show or hide password and
  autofill. `SignupFields` has the same look, with an icon per field and a clear button.
- The soft update dialog shows the app's own icon on a coloured header and has a longer default text.
  Apps that pass `softBody` keep theirs.
- Breaking: `MoreAppsRow()` and `MoreAppsList()` are removed; use `MoreAppsGrid()`. `MoreAppsTexts` keeps only
  `title`, since the grid has no Get or Open button.
- A tap on a push that starts the app is counted before the launch request is built, so the open arrives
  with that launch instead of the next one.

## 0.4.0 (2026-12-24)

- Review prompt: automatic in every app that uses `UpdateGate`, until the user opens the store.
- Donation page: full screen with a close button, a self-moving slider and tap-to-copy bKash and Nagad
  numbers. Off until `Codesphere.enableDonation(DonationConfig { ... })`.
- `Codesphere.prompts`: `showDonation(source)`, `openReview(context)`, `markReviewed()`, `current`, `close()`.
- SDK screens are in Bangla by default and no longer follow the phone's language. An app with English
  provides `LocalCodesphereLanguage` in its theme, and every SDK screen uses it.
- A promotion is no longer offered in a session that already asked for a review or a donation.
- Apps with their own review or donation prompt: remove it when you update, or users see both.

## 0.3.0 (2026-12-23)

- `MoreAppsGrid()`: more apps as icons four in a row, each with its name below on up to two lines; a tap
  on the icon or the name opens the app. `MoreAppsRow()` and `MoreAppsList()` are unchanged.

## 0.2.0 (unreleased)

Release-readiness pass before the first Maven Central release. Breaking changes; see Migration below.

### Distribution

- Published to Maven Central as `store.codespherestudio:codesphere-core`, `codesphere-push` and
  `codesphere-ui` (vanniktech maven-publish 0.37.0, in-memory GPG signing, sources jar, full POM).
  JitPack and `jitpack.yml` are gone. A `Release` workflow publishes on `v*` tags after tests, lint and
  the ABI check.
- Push moved to the new `codesphere-push` artifact. `core` has no Firebase dependency and no
  notification permission.
- Built with AGP 9.5.3 (built-in Kotlin), Kotlin 2.5.0, Gradle 9.9.4. Apps need only minSdk 24,
  compileSdk 35, Kotlin 2.2, AGP 8.6 and Java 17: the SDK compiles with Kotlin language and API version
  2.2, sets `aarMetadata.minCompileSdk = 35`, and depends on the lowest library versions it needs
  (the Compose BOM is an `implementation` platform, so it never forces versions on the app).

### Stable public API

- Binary compatibility is checked in CI against the dumps in `core/api`, `push/api` and `ui/api`.
  This uses the Kotlin Gradle plugin's own ABI validation (`checkKotlinAbi` / `updateKotlinAbi`). The
  standalone binary-compatibility-validator plugin creates no tasks with AGP's built-in Kotlin, and the
  KGP version does not yet see AGP's built-in compilation either, so the root build script hands it
  the release classes. Replace that block once KGP supports built-in Kotlin directly.
- Public models are plain classes with internal constructors and hand-written `equals`, `hashCode`
  and `toString` rather than data classes. A data class exposes `copy` and `componentN`, so adding a
  field would break every app compiled against the old SDK. The Poko compiler plugin would generate the
  same thing, but its releases follow Kotlin compiler versions, which would tie SDK tool upgrades to
  a third-party plugin.
- Wire (JSON) classes are internal. Server enums decode leniently: an unknown error code becomes
  `ErrorCode.UNKNOWN` (status and raw code kept), an unknown update status becomes `UpdatePolicy.None`,
  and other unknown values take a safe default.
- Config objects use builders with a Kotlin DSL (`CodesphereConfig(key) { ... }`, `PushConfig { ... }`),
  so options can be added without breaking binaries.
- `InternalCodesphereApi` opt-in marks the bridge between `core` and `push`; apps must not use it.

### Reliability

- No disk or Keystore I/O on the main thread: HTTP runs on `Dispatchers.IO`, state and payload writes
  are asynchronous and coalesced, the token, install id, analytics switch and queue load in the
  background and are then served from memory.
- The SDK never crashes the host: a coroutine exception handler covers its scope, failed writes are
  logged, every main-thread entry point is guarded. Calls before `init` are no-ops with one warning,
  suspend calls return `ErrorCode.NOT_INITIALIZED`.
- `init` is a no-op outside the app's main process.
- The launch payload decodes each section on its own: a malformed promotion, user or list item is
  dropped with a log line and the rest of the payload still works.
- The token is deleted only when the Keystore key is permanently gone or the data is corrupt; a
  transient Keystore error keeps it and tries again on the next access.
- Only `auth_required` signs the user out; an unknown 401 code no longer wipes the token.
- 429 waits `Retry-After` plus jitter, 503 honours `Retry-After`, and an unknown 5xx code is retried.
- `app_archived` pauses calls for about an hour (± 20 %) and is checked again on the next cold start,
  instead of a full day saved on disk.

### Remote control and privacy

- Kill switch from the launch answer `config.sdk { min_version, push, analytics, promotions }`. Below
  `min_version` only launch, update and `Codesphere.api` stay on. The flags persist with the cached
  payload. Every request still sends `X-Sdk-Version`.
- `collectDeviceId` and `analyticsEnabledByDefault` switches. README has a Play Data safety table.
- Debug bodies are hidden when the app is not debuggable. Error `code` values in answers are no longer
  masked (masking applies to request bodies only).

### Security

- Push opens count only with Firebase's `google.message_id` and `from` extras or the SDK's
  per-install secret on its own notifications.
- Deep links use a scheme allowlist (`linkSchemes`; http and https always allowed), start only implicit
  in-package `VIEW` intents, refuse non-exported targets, and open web links in the browser only with
  `openWebLinksInBrowser`.

### Migration from 0.1.0

- Coordinates: `com.github.shamimhossenbadol.codesphere-android-sdk:core|ui` →
  `store.codespherestudio:codesphere-core|codesphere-ui`; add `codesphere-push` for push. Remove the
  JitPack repository.
- `CodesphereConfig(apiKey = k, debug = d, push = ...)` → `CodesphereConfig(k) { debug = d }`, then
  `Codesphere.enablePush(PushConfig { smallIcon = ... })` after `init`.
- The push service is no longer merged into your manifest: declare `CodespherePushService` or forward
  from your own service (README, Push).
- `PushConfig.onOpen` → `CodesphereConfig.onOpenLink`. Custom schemes must be listed in `linkSchemes`;
  set `openWebLinksInBrowser = true` to keep opening web links in the browser.
- `Codesphere.push` is an extension in `com.codesphere.sdk.push` (import `com.codesphere.sdk.push.push`).
- Notifications moved from `com.codesphere.sdk.push` to `com.codesphere.sdk.notifications`.
- `payload.config.auth` → `payload.auth`; `payload.config.update` and `topics` are internal (use
  `Codesphere.update`). `payload.moreApps` is now a `List<MoreApp>`.
- `Codesphere.installId` is now `suspend fun installId()`.
- Build update previews with `UpdatePolicy.preview(force, latestVersion)`; model constructors are internal.
- `copy` and `componentN` are gone from models; build new values with your own types.
- `ErrorCode.wire`, `ErrorCode.isRetryable` and `ErrorCode.from` are internal; use `error.rawCode`.
  `RetryPolicy` no longer takes a `random` parameter.
- Add an `else` branch to every `when` over SDK enums and sealed types.


## 0.1.0 (2026-12-09)

First release.

### Cleanup

- Comments and KDoc removed from the source; usage lives in the README. Positional destructuring uses the `[a, b]` form.

### Fixes and polish

- Fixed: a push arriving while the app was open could close the app when the app had no notification
  icon set (Android refuses icon 0). The SDK now falls back to its own bell icon, and showing a push can
  never crash the app: any error is logged and that notification is skipped.
- Every SDK view restyled to the Aurora rules: solid colours from the host's `MaterialTheme` (no
  gradients, no glows), clean cards with a hairline border and one soft shadow, single-colour line
  icons, a solid icon "gem", 12dp primary button that scales to 0.98 on press, quiet text secondary
  action. Motion is short and soft (140 / 240 / 420 ms, ease-soft, 50 ms stagger, fade + 8dp rise);
  dialogs fade the scrim and scale 0.97 to 1; no looping animations; skipped when animations are off.
  New `CodesphereMotion.EaseSoft`, `soft()`, `FAST_MILLIS` / `BASE_MILLIS` / `SLOW_MILLIS`.
- Soft update dialog and force-update screen: icon gem, "Update available" pill, title, body, one
  primary button. New `UpdateTexts.badge`; `CodesphereDialog` takes `contentPadding`.
- Promotion dialog: image edge to edge on top with a solid placeholder and a one-shot settle as it
  loads, floating close button on a translucent black circle, "Featured" pill; an icon gem when there
  is no image. New `PromotionTexts.badge` and `close`.
- Notification list, More apps and sign-up fields tidied: solid unread dot, hairline dividers, empty
  and error states with an icon, bordered app icons, tonal Get / Open pill, 12dp fields.
- Fixed: a promotion button linked to an app route (`myapp://screen` or `/path`) did nothing. A
  relative redirect is now kept as the app route (not resolved against the server), and targets open
  like notification deep links: `PushConfig.onOpen` first, then an activity of this app, then the
  browser for web links only. Store links still open the Play Store. A warning is logged when nothing
  can open the link.

### Debug logging

- `CodesphereConfig(debug = BuildConfig.DEBUG)`: every request and answer in Logcat (`tag:Codesphere`) as
  matching `#id` blocks (method, URL, headers, pretty JSON body, status, time, `request_id`), retries
  and network failures on their own line, errors as warnings, and a startup summary line.
- API key, bearer token, passwords, reset codes and tokens are masked; nothing is built when debug is off.
- Logcat lines are split at line breaks so long bodies are not cut. No new dependency.

### Milestone 6: ready-made UI (`ui`)

- `PromotionDialog()`: the launch promotion in the animated `CodesphereDialog`, image fading in, reports
  shown / Not now / close / click by itself.
- `NotificationList()`: paged list (loads more while scrolling), pull to refresh, unread dot that fades
  out on read, relative times, thumbnails, "Mark all as read", empty and error states with retry,
  staggered arrival; a tap opens the deep link or calls `onItemClick`.
- `MoreAppsRow()` (horizontal icons) and `MoreAppsList()` (rows with Get / Open); nothing drawn when empty.
- `SignupFields(fields, values, onValueChange, problems, serverErrors)`: every console field type (text,
  number, phone, date picker, choice menu, switch) with English / Bangla error texts.
- Built-in image loading (disk + memory cache, downsampled) without an extra library.
- Texts for every piece overridable (`PromotionTexts`, `NotificationTexts`, `MoreAppsTexts`).
- Sample uses all of them.

### Milestone 5: promotions and more apps

- `Codesphere.promotions`: `current` (only from a fresh launch answer, never the offline cache),
  `markShown` (once per launch), `dismiss` ("Not now": never offered to this phone again, also
  remembered locally), `close`, `open(context, promotion)`; reports ride on the next launch.
- `Codesphere.moreApps`: `apps` from the cached, versioned list; `open(context, app)` opens the app when
  installed and visible, else its store page.
- Click links (`/p/{id}/c`, `/d/{id}/c`) are followed by the SDK, which counts the click and opens the
  target directly (the Play Store app for store links); offline it falls back to the store page or browser.
- Sample: promotion dialog and More apps list.

### Milestone 4: push and notifications

- `Codesphere.push`: FCM token sent with every launch and, between launches, a new token or a permission
  change once through `PUT /device/push`; topics follow `config.topics` (made again for a new token);
  `general` channel (English/Bangla name, the app's own channel kept); `requestPermission(activity)` for
  Android 13+; `notificationsEnabled`, `token`, `needsPermission`, `isAvailable`.
- Pushes that arrive while the app is open are shown by the SDK (image when it loads in time); taps on
  any Codesphere push are reported as `notifications_opened` once, and the deep link opens in the app
  (or the browser for web links), or in `PushConfig.onOpen`.
- `CodespherePushService` merged into the app; `push.onNewToken` / `push.handle(message)` for apps with
  their own service. Without Firebase in the app, push stays off and everything else works.
- `Codesphere.notifications`: `page(before)` for the in-app list, `unread` count, `markRead`,
  `markAllRead`, `open(activity, item)`; reads are reported with the next launch, never as extra calls.
- Queue: engagement (reads, taps, promotion views) rides under the same `batch_id` as events, within the
  server's caps, survives a 413, and is still sent when analytics is off.
- New dependencies: Firebase Messaging 26.0.2, AndroidX Activity 1.13.0.
- Sample: push state, permission button and the in-app list; Firebase only when `sample/google-services.json` exists.

### Milestone 3: accounts

- `Codesphere.auth`: `signUp`, `logIn` (with the `NeedsProfile` step for a first sign-in to this app),
  `updateProfile`, `requestPasswordReset`, `resetPassword`, `changePassword`, `logOut`, `deleteAccount`;
  `user` and `config` flows; `isSignedIn`.
- Token encrypted with an Android Keystore AES-256-GCM key (fallback to app-private storage on a broken
  Keystore), loaded off the main thread, never cached in the launch payload; signed out automatically on
  `auth_required` or `session: invalid`.
- `SignupForm` / `FieldProblem`: sign-up field checks with the console's rules; `ApiError.profileErrors`.
- Sign-up and login carry the device details and refresh the launch state from their answer.
- Sample: account demo with the current secure password field.

### Milestone 2: analytics queue

- `Codesphere.track(name, props)` with the console's rules checked on the phone; `Codesphere.analyticsEnabled` opt-out.
- Disk queue (debounced writes, flushed on background): ≤ 100 events and 20 sessions per launch, 1000 kept,
  7-day age limit; stable `batch_id` until a 2xx; 413 splits the batch and sends again.
- Automatic foreground sessions: 30 s resume window, 30 s heartbeat so a killed process still reports.
- Lifecycle work moved off the main thread (one ordered background lane).
- Fix: device fields in `/bootstrap` are trimmed to the console's limits and blanks left out (an over-long
  manufacturer, locale or timezone used to fail the whole launch with 422).

### Milestone 1: core client, launch, update policy

- `Codesphere.init`, `CodesphereConfig` (API key, base URL, optional OkHttp client, retry policy, logger).
- `Codesphere.api`: authenticated client for any endpoint with typed `ApiResult` / `ApiError` / `ErrorCode`,
  envelope parsing, safe retries with backoff and `Retry-After`, 256 KB body cap, clock correction.
- Launch: cached payload at once, `/bootstrap` on the first foreground and after 30+ minutes in the
  background, retries while in the foreground, `app_archived` stop, `more_apps` version cache.
- `Codesphere.update`: `None` / `Soft` / `Force`, ignoring a stale policy once the build is current.
- `ui`: `UpdateGate`, `SoftUpdateDialog`, `ForceUpdateScreen`, `CodesphereDialog`, `CodesphereMotion`;
  English and Bangla texts.
- Sample app.
