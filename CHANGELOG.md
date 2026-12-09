# Changelog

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
