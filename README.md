# Codesphere Android SDK

One library every Codesphere app adds in a few lines. It talks to the Codesphere Console so that no app
rewrites headers, retries, launch handling, update prompts, accounts, push or analytics again.

- **`core`**: no UI. The API client, launch payload, update policy, analytics, accounts, push and
  the in-app notification list, promotions and more apps.
- **`ui`** (optional): Jetpack Compose + Material 3 pieces built on `core`, themed by your `MaterialTheme`,
  with soft spring motion. Each piece can be replaced by your own design.

Latest release: **0.1.0**. See [CHANGELOG.md](CHANGELOG.md).
The API it wraps is documented in the console repo (`docs/API.md`); the SDK plan is `docs/SDK.md` there.

## Install

```kotlin
// settings.gradle.kts
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        maven("https://jitpack.io")
    }
}

// app/build.gradle.kts
dependencies {
    implementation("com.github.shamimhossenbadol.codesphere-android-sdk:core:0.1.0")
    implementation("com.github.shamimhossenbadol.codesphere-android-sdk:ui:0.1.0") // optional
}
```

Use the newest tag from [tags](https://github.com/shamimhossenbadol/codesphere-android-sdk/tags). Gradle stays on the version you write: bump it in each app to update (Android Studio flags newer versions; Dependabot or Renovate can open the pull request for you). Every request carries `X-Sdk-Version`, so the console can see which apps run an old SDK.

Requirements: minSdk 24, Java 17, Kotlin 2.x. No core library desugaring needed.

## Start

```kotlin
class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Codesphere.init(this, CodesphereConfig(apiKey = BuildConfig.CODESPHERE_KEY))
    }
}
```

Keep the key out of source control: put it in `local.properties` or a CI secret and expose it through
`buildConfigField`. That is all the setup. The SDK then:

- shows the **cached launch payload at once**, so the app works offline;
- calls `/bootstrap` when the app comes to the foreground (not when a background service wakes the
  process, so opens are counted honestly) and again after 30+ minutes in the background;
- retries network errors, 500 and 503 with backoff (2 s → 5 min, jitter), waits `Retry-After` on 429,
  and stops calling for a day on `app_archived`;
- corrects a wrong phone clock from `meta.server_time`;
- keeps the install id and its files in `noBackupFilesDir`, so a restored phone never reuses them.

## Launch state and update policy

```kotlin
Codesphere.launch.collect { state ->
    when (state) {
        LaunchState.Loading -> showSplash()
        is LaunchState.Ready -> render(state.payload)   // state.fromCache while offline or retrying
        is LaunchState.Failed -> showError(state.error) // only when there is no cache at all
    }
}

Codesphere.update // StateFlow<UpdatePolicy>: None | Soft(latestVersion, storeUrl) | Force(...)
Codesphere.refresh() // call /bootstrap now (after sign-in, pull to refresh)
```

The update policy stops blocking by itself once the installed build reaches `latest_version`, even
from an old cached payload.

## Analytics

```kotlin
Codesphere.track("book_open", mapOf("book_id" to 12, "source" to "home"))
Codesphere.analyticsEnabled = false // per-install opt-out, saved on the phone
```

- Events wait in a queue on disk and ride on the next launch call: no extra requests, nothing lost
  offline or when the app is killed.
- Foreground sessions are recorded automatically. Coming back within 30 s continues the same session,
  and a session cut short by the system is still reported (saved every 30 s).
- Every send carries a `batch_id`; a retried launch never records an event or session twice.
- Up to 100 events and 20 sessions per launch, 1000 events kept (oldest dropped), events older than
  7 days dropped. A 413 splits the batch and sends again.
- `track` checks the console's rules on the phone and returns false (with a log line) on a bad name
  or prop, instead of the server dropping it silently: snake_case name ≤ 60 chars; ≤ 20 snake_case
  props; values string ≤ 200 / number / boolean / enum; ≤ 2000 chars as JSON.
- Event times use the server-corrected clock, so a phone with a wrong date still reports true times.

## Accounts

One email + password works in every Codesphere app. Design your own screens; `Codesphere.auth`
holds the logic and the token.

```kotlin
when (val r = Codesphere.auth.logIn(email, password)) {
    is AuthResult.SignedIn -> goHome(r.user)
    is AuthResult.NeedsProfile -> showFields(r.fields)  // first sign-in to this app: then
                                                         // logIn(email, password, profile = values)
    is AuthResult.Failed -> when (r.error.code) {
        ErrorCode.AUTH_INVALID -> showWrongPassword()
        ErrorCode.CONFLICT -> showAlreadyRegistered()
        ErrorCode.VALIDATION_FAILED -> showFieldErrors(r.error.details, r.error.profileErrors)
        ErrorCode.RATE_LIMITED -> showTryAgainIn(r.error.retryAfterSeconds)
        else -> showGenericError()
    }
}

Codesphere.auth.signUp(email, password, profile = mapOf("name" to "Rahim", "district" to "Dhaka"))
Codesphere.auth.user            // StateFlow<LaunchUser?>: email, this app's profile, missing fields
Codesphere.auth.config          // StateFlow<AuthConfig?>: mode (none/optional/required), sign-up fields
Codesphere.auth.updateProfile(mapOf("district" to "Khulna"))
Codesphere.auth.requestPasswordReset(email)        // e-mails a 6-digit code
Codesphere.auth.resetPassword(email, code, newPassword)
Codesphere.auth.changePassword(current, new)
Codesphere.auth.logOut()                           // always signs out on the phone, even offline
Codesphere.auth.deleteAccount(password)
```

- The token is encrypted with an AES-256-GCM key kept in the Android Keystore, in no-backup storage.
  It is never written into the cached launch payload.
- Every call carries it, module calls included. When the server rejects it (`auth_required`, or
  `session: invalid` on launch) the SDK signs out by itself and `auth.user` turns `null`.
- Sign-up and login answer with the launch payload, so `Codesphere.launch` is fresh right after.
- `SignupForm.validate(fields, values)` checks sign-up fields with the console's exact rules
  (lengths, number ranges, real dates, phone pattern, choice options) and returns a `FieldProblem`
  per field, so forms can show errors before sending.
- Email and password length (8–128) are checked on the phone first; 429 is returned at once with
  `retryAfterSeconds` so the UI can say when to try again.

## Push and notifications

Add Firebase to the app (the `com.google.gms.google-services` plugin and the app's
`google-services.json` from the console's Firebase project). The SDK then:

- sends the FCM token and the permission state with every launch, and a new token or a permission
  change between launches once (`PUT /device/push`);
- subscribes to the console's topics (`all`, `app_<slug>`) and follows changes;
- creates the `general` channel (create it yourself before `init` to choose its name and importance);
- shows Codesphere pushes that arrive while the app is open (the system shows them in the background);
- reports each tap once (`notifications_opened`, with the next launch) and opens the deep link: in
  your app first (an activity with a matching `VIEW` intent filter), else the browser for web links.

```kotlin
// Android 13+: ask when it makes sense in your app (returns whether notifications can be shown).
if (Codesphere.push.needsPermission) Codesphere.push.requestPermission(activity)

Codesphere.init(this, CodesphereConfig(
    apiKey = BuildConfig.CODESPHERE_KEY,
    push = PushConfig(
        smallIcon = R.drawable.ic_notification,           // monochrome status-bar icon
        onOpen = { activity, link -> router.open(link) },  // optional: your own deep-link routing
    ),
))
```

Set the same icon for notifications the system shows:
`<meta-data android:name="com.google.firebase.messaging.default_notification_icon" android:resource="@drawable/ic_notification" />`.

Already have a `FirebaseMessagingService`? Only one receives messages: remove the SDK's with
`<service android:name="com.codesphere.sdk.push.CodespherePushService" tools:node="remove" />` and call
`Codesphere.push.onNewToken(token)` and `Codesphere.push.handle(message)` from yours (`handle` returns
false for pushes that are not Codesphere's). Without Firebase, push stays off (logged) and the rest works.

### In-app list

```kotlin
val unread by Codesphere.notifications.unread.collectAsStateWithLifecycle()

when (val r = Codesphere.notifications.page(before = null)) {  // newest 20; pass nextBefore for more
    is ApiResult.Ok -> show(r.data.items, r.data.nextBefore)
    is ApiResult.Err -> showError(r.error)
}
Codesphere.notifications.open(activity, item)  // marks it read, opens its deep link
Codesphere.notifications.markAllRead()
```

Reads are kept on the phone and sent with the next launch (no extra request); `unread` and the items
of later pages count them at once. They are sent even when analytics is off.

## Promotions and More apps

```kotlin
val promotion by Codesphere.promotions.current.collectAsStateWithLifecycle()
promotion?.let { p ->
    LaunchedEffect(p.id) { Codesphere.promotions.markShown(p) }        // counted once per launch
    MyDialog(
        onButton = { scope.launch { Codesphere.promotions.open(context, p) } }, // counts the click
        onNotNow = { Codesphere.promotions.dismiss(p) },                 // never offered again here
        onCancel = { Codesphere.promotions.close(p) },                   // may come back later
    )
}

val apps by Codesphere.moreApps.apps.collectAsStateWithLifecycle()    // cached, works offline
scope.launch { Codesphere.moreApps.open(context, app) }
```

- A promotion comes only from a fresh launch answer, never from the offline cache.
- Click links are followed by the SDK (the console counts the click) and the target opens directly:
  the Play Store app for store links, the browser for others.
- The More apps list is downloaded only when its version changes.

## Update UI (`ui`)

```kotlin
setContent {
    MyTheme {
        UpdateGate { App() }
    }
}
```

- `force` → full-screen **Update required** with a softly breathing badge; back closes the app.
- `soft` → **A new version is ready** dialog; "Later" hides it for 72 h for that version.
- English and Bangla texts built in; pass `UpdateTexts(...)` to use your own.
- `SoftUpdateDialog`, `ForceUpdateScreen` and `CodesphereDialog` (the animated dialog base) are public,
  so you can use the same motion for your own dialogs.

## Ready-made pieces (`ui`)

Each one is themed by your `MaterialTheme`, uses the same soft motion, has English and Bangla texts
(overridable), and can be replaced by your own design built on `core`.

```kotlin
setContent {
    MyTheme {
        UpdateGate {
            App()
            PromotionDialog()          // shows the launch promotion and reports it
        }
    }
}

NotificationList(onItemClick = null) // paged, pull to refresh, unread dots, mark all read
MoreAppsRow()                        // horizontal icons; MoreAppsList() for rows with Get / Open

var profile by remember { mutableStateOf(mapOf<String, Any?>()) }
SignupFields(
    fields = Codesphere.auth.config.value?.signupFields.orEmpty(),
    values = profile,
    onValueChange = { key, value -> profile = profile + (key to value) },
    problems = SignupForm.validate(fields, profile),  // after the first send attempt
    serverErrors = lastError?.profileErrors.orEmpty(),
)
Codesphere.auth.signUp(email, password, profile)
```

`NotificationList` is a lazy list: give it the screen (or a fixed height), not a scrolling parent.
Images (promotion art, icons, thumbnails) load with a disk and memory cache; no extra library.

## Debugging

```kotlin
Codesphere.init(this, CodesphereConfig(apiKey = BuildConfig.CODESPHERE_KEY, debug = BuildConfig.DEBUG))
```

With `debug` on, every request and answer goes to Logcat (filter `tag:Codesphere`), plus the SDK's
own steps (launch, retries, push, queue). Plain `android.util.Log`, no extra library; when off, nothing
is formatted or logged.

```
I Codesphere 0.1.0 debug · https://apps.codespherestudio.store/api/v1/ · install 6f1c… · app 42 · push on
D ┌─▶ #3 POST https://apps.codespherestudio.store/api/v1/auth/login
  │ X-App-Key: ••••3f9a
  │ Authorization: Bearer cs1_••••Qx2w
  │ {
  │   "email": "rahim@example.com",
  │   "password": "•••"
  │ }
  └─ 58 B
D ┌─◀ #3 200 OK POST /api/v1/auth/login · 412 ms · request_id 7c1e9a
  │ { "data": { "token": "cs1_••••Qx2w", … } }
  └─ 2.1 KB
W ┌─◀ #4 422 Unprocessable POST /api/v1/auth/signup · 120 ms · request_id 91aa
D ↻ #5 POST bootstrap · attempt 2 in 2000 ms (after network)
W ✕ #5 POST /api/v1/bootstrap · no answer after 15002 ms: SocketTimeoutException: timeout
```

- `#id` pairs a request with its answer and its retries; errors are warnings.
- The API key, bearer token, passwords, reset codes and tokens are always masked. Bodies still contain
  personal data (emails, profiles), so pass `BuildConfig.DEBUG`, never `true` in release.
- Give the server's `request_id` when reporting a problem: the console logs it with the request.
- A custom `logger` receives the same lines instead of Logcat.

## Calling any endpoint (modules included)

Modules such as Islamic PDF are server APIs under `/api/v1/m/<slug>`. Call them through `Codesphere.api`,
which adds the headers and the token, parses the envelope, maps errors and retries safely. A new module
needs only its data classes in the app, never an SDK release.

```kotlin
@Serializable data class Home(val sliders: List<Slider>, val categories: List<Category>)

when (val result = Codesphere.api.get<Home>("m/islamic-pdf/home")) {
    is ApiResult.Ok -> show(result.data)
    is ApiResult.Err -> when (result.error.code) {
        ErrorCode.NETWORK -> showOffline()
        ErrorCode.VALIDATION_FAILED -> showFieldErrors(result.error.details)
        else -> showGenericError(result.error.requestId)
    }
}

val body = Codesphere.api.body(NewComment(commentText = "…"))
Codesphere.api.post<Comment>("m/islamic-pdf/books/12/comments", body)
```

Rules the client follows from the console contract:

- unknown response fields are ignored; unknown enum values become the safe default;
- branch on `error.code`, never on the HTTP status; `error.message` is for logs;
- GET, PUT and DELETE retry network errors, 500 and 503. POST and PATCH retry only when the server
  surely did not receive the call (connection refused, DNS, 503), so nothing is created twice;
- bodies over 256 KB are refused on the phone (`PAYLOAD_TOO_LARGE`);
- paths are relative to the API root; absolute URLs and `..` are refused.

## Develop

```bash
./gradlew :core:testDebugUnitTest :core:lintRelease :ui:lintRelease :sample:assembleRelease
```

The `sample` app reads `codesphere.apiKey` and `codesphere.baseUrl` from `local.properties`
(default base URL `http://10.0.2.2:3000/api/v1/`, the console's `npm run dev` from an emulator).
It shows the live launch state and has buttons to preview the update dialog and screen.

Lint warnings fail the build. The public API uses Kotlin explicit API mode.

## Release

1. Set `VERSION_NAME` in `gradle.properties` and move the `Unreleased` notes in `CHANGELOG.md` under the new version.
2. Commit, then tag and push: `git tag 0.1.1 && git push origin main 0.1.1`.
3. Open https://jitpack.io/#shamimhossenbadol/codesphere-android-sdk and press **Get it** next to the tag to build it (or let the first app that asks trigger the build).

JitPack builds `core` and `ui` from the tag with `jitpack.yml`; the tag becomes the version.
