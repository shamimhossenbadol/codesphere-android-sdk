# Codesphere SDK guide

Everything an app needs to use the Codesphere SDK: what it provides, how to add it, how each feature
works, and every public method. **Adding the SDK to an app? Read this file first and follow
[Add it to an app](#add-it-to-an-app) in order.**

1. [What the SDK provides](#what-the-sdk-provides)
2. [Rules](#rules)
3. [Add it to an app](#add-it-to-an-app)
4. [Which features to turn on](#which-features-to-turn-on)
5. [Moving an app that already has its own prompts](#moving-an-app-that-already-has-its-own-prompts)
6. [How each feature works](#how-each-feature-works)
7. [Method reference](#method-reference)
8. [When it contacts the server](#when-it-contacts-the-server)
9. [Problems and debugging](#problems-and-debugging)
10. [Play Data safety](#play-data-safety)
11. [Check before release](#check-before-release)

## What the SDK provides

| Feature | What the app gets | Artifact |
| --- | --- | --- |
| Install counts | Installs, new, returning and reinstalled users, daily app opens, app version, phone model, country | `core` |
| App updates | Optional or required update message, controlled from the console | `core`, screens in `ui` |
| Push notifications | Token, topics, permission, showing the message, opening its link | `push` |
| Notification list | In-app list, unread count, mark as read | `core`, screen in `ui` |
| Promotions | One promotion per app open, with shown, clicked and dismissed counts | `core`, dialog in `ui` |
| More apps | List of your other apps, works offline | `core`, grid, row and list in `ui` |
| Review prompt | Asks for a Play Store review by itself, until the user opens the store | `core`, screen in `ui` |
| Donation page | Full-screen page with a slider and payment numbers, only in apps that turn it on | `core`, screen in `ui` |
| Bangla and English | Every SDK screen is in Bangla, or in English when the app says so | `core`, texts in `ui` |
| Analytics | Actions you choose to record with `track`, and visit times, sent with the app-open request | `core` |
| Accounts (optional) | Sign-up, login, profile, password reset, delete account | `core`, form fields in `ui` |
| Your own API | `Codesphere.api`: headers, login token, errors and safe retries for any endpoint | `core` |
| Works offline | The last answer from the console is saved on the phone | `core` |

### What it does not do

- It does not record taps or screens by itself. Only actions the app passes to `Codesphere.track` are sent, plus visit times and two events of its own: `donation_opened` and `review_opened`.
- It never sends a request per action. Actions wait on the phone and go with the next app open, up to 100 at a time.

## Rules

1. **Read what the app has first.** Remove its own version of anything the SDK does, so users never see two.
2. **Every app has its own key,** and the key stays out of Git.
3. **Use the same version of all three artifacts,** the newest released one.
4. **Use the SDK screens as they are.** They take their colours and fonts from the app's `MaterialTheme`. Do not copy or restyle them, so SDK updates reach every app.
5. **Do not build your own** update, review, donation, promotion or more-apps screen.
6. **Turn donation on only in apps without ads.**
7. **Set a language only in an app that has English.** Bangla is the default.
8. **Keep `UpdateGate` inside the app's theme,** around the whole app, once.
9. **Track only actions you will use,** with `Codesphere.track`. Never put names, emails, phone numbers or typed text in it.
10. **Do not call the server on every tap, page or timer.** Ask only when the user needs something new, and keep the answer on the phone.
11. **Set `debug = BuildConfig.DEBUG`,** never `true`.
12. **End every `when` over an SDK type with `else`.** New versions may add values.

## Add it to an app

### 1. Console

Add the app in the console (Apps) and copy its key. For push, also add the app to the console's Firebase
project and download its `google-services.json` into `app/`.

### 2. Key

```properties
# local.properties (not in Git)
codesphere.key=YOUR_APP_KEY
```

### 3. Gradle

The app needs `minSdk` 24, `compileSdk` 35, Kotlin 2.2, Android Gradle Plugin 8.6 and Java 17, or newer.
`google()` and `mavenCentral()` must be in the repositories of `settings.gradle.kts`.

```kotlin
// app/build.gradle.kts
import java.util.Properties

val local = Properties().apply {
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}
val codesphereKey: String = local.getProperty("codesphere.key", "").trim()

android {
    defaultConfig {
        buildConfigField("String", "CODESPHERE_KEY", "\"$codesphereKey\"")
    }
    buildFeatures { buildConfig = true }
}

tasks.matching { it.name == "preReleaseBuild" }.configureEach {
    val isKeyMissing = codesphereKey.isEmpty()
    doFirst {
        if (isKeyMissing) throw GradleException("codesphere.key is missing in local.properties")
    }
}

dependencies {
    implementation("store.codespherestudio:codesphere-core:0.4.0")
    implementation("store.codespherestudio:codesphere-ui:0.4.0")   // ready-made screens
    implementation("store.codespherestudio:codesphere-push:0.4.0") // only with Firebase
}
```

Push also needs the `com.google.gms.google-services` plugin. The SDK brings its own R8 rules.

### 4. Application class

```kotlin
import com.codesphere.sdk.Codesphere
import com.codesphere.sdk.CodesphereConfig
import com.codesphere.sdk.prompt.DonationConfig
import com.codesphere.sdk.push.PushConfig
import com.codesphere.sdk.push.enablePush

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Codesphere.enableDonation(DonationConfig {      // leave out in an app with ads
            bkash = "01XXXXXXXXX"
            nagad = "01XXXXXXXXX"
        })
        Codesphere.init(this, CodesphereConfig(BuildConfig.CODESPHERE_KEY) {
            debug = BuildConfig.DEBUG
            openWebLinksInBrowser = true
        })
        Codesphere.enablePush(PushConfig { smallIcon = R.drawable.ic_notification }) // after init
    }
}
```

The class must be in the manifest: `<application android:name=".App">`.

### 5. Main screen

```kotlin
import com.codesphere.sdk.ui.PromotionDialog
import com.codesphere.sdk.ui.UpdateGate

setContent {
    AppTheme {
        UpdateGate {              // update screens, review prompt and donation page
            AppContent()
            PromotionDialog()     // promotions from the console
        }
    }
}
```

### 6. Push service

```xml
<service android:name="com.codesphere.sdk.push.CodespherePushService" android:exported="false">
    <intent-filter>
        <action android:name="com.google.firebase.MESSAGING_EVENT" />
    </intent-filter>
</service>
<meta-data
    android:name="com.google.firebase.messaging.default_notification_icon"
    android:resource="@drawable/ic_notification" />
```

An app with its own `FirebaseMessagingService` forwards to the SDK instead, see [Push](#push).

### 7. The app's own buttons

| Button | Code |
| --- | --- |
| Donate | `Codesphere.prompts.showDonation("menu")` |
| Rate the app | `Codesphere.prompts.openReview(context)` |
| More apps | `MoreAppsGrid()` |
| Notifications | `NotificationList()` on its own screen, `Codesphere.notifications.unread` for the badge |

## Which features to turn on

| App | What to do |
| --- | --- |
| Without ads | Call `enableDonation` |
| With ads | Do not call `enableDonation`. The review prompt still works |
| Bangla only | Nothing |
| Bangla and English | Give the SDK the chosen language in the theme, see [Language](#language) |
| English only | Provide `"english"` in the theme |
| Without Firebase | Leave out the `push` artifact and step 6 |
| Without Compose | Use `core` only and draw your own screens from its flows. The review prompt and donation page need `ui` |
| With accounts | Turn them on in the console, then see [Accounts](#accounts) |

## Moving an app that already has its own prompts

1. Remove its in-app update code, review dialog, donation page, promotion dialog and more-apps list, with their texts, images and settings.
2. If the app remembered that the user already rated it, call `Codesphere.prompts.markReviewed()` for them once, so they are not asked again.
3. Point its donate and rate buttons to the methods in [step 7](#7-the-apps-own-buttons).
4. Remove the old push library and its receiver or service. Two message services in one app do not work.
5. Remove the old analytics library if `Codesphere.track` replaces it, and update the Data safety form.
6. Keep the user's data: downloads, bookmarks and settings must survive the update.

## How each feature works

### Start and offline use

The SDK never crashes the host app: every entry point catches and logs its own errors. Calling any API
before `init` does nothing and logs a warning once; suspend calls return
`ApiResult.Err(ErrorCode.NOT_INITIALIZED)`. `init` does nothing in a secondary process (for example
`:remote` services), so only the main process talks to the console. No file or Keystore work happens
on the calling thread.

The SDK then:

- shows the **cached launch payload at once**, so the app works offline;
- calls `/bootstrap` when the app comes to the foreground (not when a background service wakes the
  process, so opens are counted honestly) and again after 30+ minutes in the background;
- retries network errors, 500 and 503 with backoff (2 s → 5 min, jitter), waits `Retry-After` (with
  jitter) on 429 and on 503, and pauses calls for about an hour on `app_archived` (checked again on the
  next cold start);
- corrects a wrong phone clock from `meta.server_time`;
- keeps the install id and its files in `noBackupFilesDir`, so a restored phone never reuses them.

### Updates

The console decides; `UpdateGate` shows it.

- `force` → full-screen **Update required** with a softly breathing badge; back closes the app.
- `soft` → **A new version is ready** dialog; "Later" hides it for 72 h for that version.
- Bangla and English texts built in (see Language); pass `UpdateTexts(...)` to use your own.
- `SoftUpdateDialog`, `ForceUpdateScreen` and `CodesphereDialog` (the animated dialog base) are public,
  so you can use the same motion for your own dialogs.

The policy stops blocking by itself once the installed build reaches the latest version, even from an old
cached answer. Preview the screens with `UpdateGate(policy = UpdatePolicy.preview(force = true)) { }`.

### Review and donation

`UpdateGate` shows both, so an app adds no screen of its own.

- **Review:** on in every app. Asked on the 3rd app open and every 6th after it, until the user opens the store.
- **Donation:** a full-screen page with a close button, a slider of verses and hadith, and the payment
  numbers. Shown on every 6th app open, only after `enableDonation`.
- Review and donation never show at the same time, or by themselves in the same session.
- An open is one fresh start of the app. Nothing is asked over an update message, and no promotion is
  shown in a session that already asked something.
- Records `donation_opened` (with `source`, `automatic` for its own) and `review_opened`, sent with the next launch.
- Colours and fonts come from your `MaterialTheme`; the slider cards use `tertiaryContainer`.

### Language

SDK screens are in Bangla. A Bangla-only app has nothing to set.

An app that also has English puts its language in the theme, next to its colours. Every SDK screen reads
it from there, so donation, review, update and the rest always match the language the app is showing.

```kotlin
@Composable
fun AppTheme(language: Language, content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colors) {
        CompositionLocalProvider(
            LocalLanguage provides language,                  // yours
            LocalCodesphereLanguage provides language.name,   // the SDK's
            content = content,
        )
    }
}
```

- Bangla: `bn`, `ban`, `bangla`, `bengali` or `বাংলা`, in any case. Any other name shows English.
- An English-only app provides `"english"`.
- Keep `UpdateGate` inside the theme.

### Promotions and More apps

With `ui`, `PromotionDialog()` and `MoreAppsGrid()` do all of this. To draw your own:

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

### Analytics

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

### Push

Add Firebase to the app (the `com.google.gms.google-services` plugin and the app's
`google-services.json` from the console's Firebase project), then call `Codesphere.enablePush(...)`
right after `Codesphere.init`. The SDK then:

- sends the FCM token and the permission state with every launch, and a new token or a permission
  change between launches once (`PUT /device/push`);
- subscribes to the console's topics (`all`, `app_<slug>`) and follows changes;
- creates the `general` channel (create it yourself before `init` to choose its name and importance);
- shows Codesphere pushes that arrive while the app is open (the system shows them in the background);
- reports each tap once (`notifications_opened`, with the next launch) and opens the deep link with
  the rules in [Deep links](#deep-links). A tap counts only when it carries Firebase's `google.message_id` and `from` extras,
  or the per-install secret the SDK puts on its own notifications, so other apps cannot fake opens.

The message service is not registered for you, because an app has only one. Pick one:

1. No service of your own: declare the SDK's.

   ```xml
   <service android:name="com.codesphere.sdk.push.CodespherePushService" android:exported="false">
       <intent-filter>
           <action android:name="com.google.firebase.MESSAGING_EVENT" />
       </intent-filter>
   </service>
   ```

2. Your own `FirebaseMessagingService`: forward to the SDK.

   ```kotlin
   override fun onNewToken(token: String) = Codesphere.push.onNewToken(token)
   override fun onMessageReceived(message: RemoteMessage) {
       if (!Codesphere.push.handle(message)) handleMine(message) // false: not a Codesphere push
   }
   ```

```kotlin
// Android 13+: ask when it makes sense in your app (returns whether notifications can be shown).
if (Codesphere.push.needsPermission) Codesphere.push.requestPermission(activity)
```

Set the same icon for notifications the system shows:
`<meta-data android:name="com.google.firebase.messaging.default_notification_icon" android:resource="@drawable/ic_notification" />`.
Without Firebase or without `enablePush`, push stays off (logged) and the rest works.

### Notification list

`NotificationList()` is the ready-made screen. To draw your own:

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

### Accounts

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

`SignupFields` draws the console's sign-up fields:

```kotlin
var profile by remember { mutableStateOf(mapOf<String, Any?>()) }
SignupFields(
    fields = Codesphere.auth.config.value?.signupFields.orEmpty(),
    values = profile,
    onValueChange = { key, value -> profile = profile + (key to value) },
    problems = SignupForm.validate(fields, profile),  // after the first send attempt
    serverErrors = lastError?.profileErrors.orEmpty(),
)
```

### Deep links

Links from notifications and promotions open only if they are safe: your `onOpenLink` sees them first;
otherwise the scheme must be http, https or in `linkSchemes`. The SDK starts only an implicit
`VIEW` + `BROWSABLE` intent in your package, never a component by class name, and refuses a link that
matches a non-exported activity. http(s) links with no in-app match open in the browser only when
`openWebLinksInBrowser` is set. Store links open the Play Store.

### Your own API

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

### Remote switch

The launch answer may carry `config.sdk { min_version, push, analytics, promotions }`. The console can
turn push, analytics or promotions off for an app, and an SDK older than `min_version` keeps only the
launch call, the update policy and `Codesphere.api`. The flags are saved with the cached payload, so
they hold offline. A missing or unreadable block changes nothing.

## Method reference

Methods marked **suspend** run in a coroutine. Flows are `StateFlow`: read them in Compose with
`collectAsStateWithLifecycle()`. Before `init`, methods do nothing and calls return `NOT_INITIALIZED`.

### `Codesphere`

| Member | What it does |
| --- | --- |
| `init(context, config)` | Starts the SDK. Once, in `Application.onCreate()` |
| `enableDonation(config)` | Turns the donation page on. Works before `init` |
| `track(name, props)` | Records an action. Returns false if the name or a value is not allowed |
| `refresh()` | Asks the console now, for example on pull to refresh |
| `installId()` | **suspend.** This install's random id |
| `launch` | Flow of `LaunchState`: `Loading`, `Ready(payload, fromCache, lastError)`, `Failed(error)` |
| `update` | Flow of `UpdatePolicy`: `None`, `Soft`, `Force` (`latestVersion`, `storeUrl`) |
| `analyticsEnabled` | Read or set the user's analytics choice, saved on the phone |
| `isInitialized`, `VERSION` | Whether `init` worked, and the SDK version |
| `prompts`, `promotions`, `moreApps`, `notifications`, `auth`, `api`, `push` | The parts below |

### `CodesphereConfig(apiKey) { }`

| Option | Default | Meaning |
| --- | --- | --- |
| `baseUrl` | console URL | API root |
| `httpClient` | SDK client | your `OkHttpClient` to share a pool |
| `retry` | `RetryPolicy.Interactive` | retries of `Codesphere.api` calls |
| `logger` / `debug` | silent / off | see [Problems and debugging](#problems-and-debugging) |
| `collectDeviceId` | `true` | send the Android ID (`ANDROID_ID`) with the launch call |
| `analyticsEnabledByDefault` | `true` | start with analytics off until the user opts in |
| `linkSchemes` | empty | custom schemes deep links may use (http and https always allowed) |
| `openWebLinksInBrowser` | `false` | open http(s) links with no in-app match in the browser |
| `onOpenLink` | none | your router; return true when you handled the link |

### `Codesphere.prompts`

| Member | What it does |
| --- | --- |
| `showDonation(source)` | Opens the donation page. Returns false if donation is off or a prompt is already open |
| `openReview(context)` | Opens the app's store page and stops asking for a review |
| `markReviewed()` | Stops asking for a review, without opening the store |
| `close()` | Closes the open prompt |
| `current` | Flow: `REVIEW`, `DONATION` or null |
| `donation` | Flow of the `DonationConfig`, null when off. Use it to show or hide a donate button |

`DonationConfig { bkash; nagad }` needs at least one number. A blank one is not shown.

### `Codesphere.promotions` and `Codesphere.moreApps`

| Member | What it does |
| --- | --- |
| `promotions.current` | Flow of the `Promotion` to show, or null (`title`, `body`, `imageUrl`, `ctaText`, `ctaUrl`) |
| `promotions.markShown(promotion)` | Counts a view, once per app open |
| `promotions.open(context, promotion)` | **suspend.** Counts the click and opens it |
| `promotions.close(promotion)` | Closes it. It may come back later |
| `promotions.dismiss(promotion)` | "Not now": never offered again on this install |
| `moreApps.apps` | Flow of `MoreApp` (`name`, `iconUrl`, `packageName`, `installed`, `storeUrl`) |
| `moreApps.open(context, app)` | **suspend.** Opens the app if installed, else its store page |

### `Codesphere.notifications`

| Member | What it does |
| --- | --- |
| `unread` | Flow of the unread count |
| `page(before)` | **suspend.** 20 items, newest first. Pass the last page's `nextBefore` for more |
| `open(activity, item)` | Marks it read and opens its link |
| `markRead(id)`, `markRead(ids)`, `markAllRead()` | Marks as read |
| `isRead(item)` | Whether it is read, with reads not sent yet |

### `Codesphere.push`

| Member | What it does |
| --- | --- |
| `Codesphere.enablePush(PushConfig { })` | Turns push on, after `init`. Options: `smallIcon`, `color`, `showInForeground` (true) |
| `needsPermission` | True on Android 13+ until notifications are allowed |
| `requestPermission(activity)` | **suspend.** Asks, and returns whether notifications can be shown |
| `notificationsEnabled`, `token` | Flows of the permission state and the Firebase token |
| `isAvailable` | Whether Firebase works in this app |
| `onNewToken(token)`, `handle(message)` | Only for an app with its own message service |
| `handleIntent(activity, intent)` | Counts and opens a tapped notification from an intent. The SDK already does it when an activity resumes |

### `Codesphere.auth`

| Member | What it does |
| --- | --- |
| `user`, `isSignedIn` | Flow of the signed-in user or null, and a quick check |
| `config` | Flow of the console's settings: `mode` (`NONE`, `OPTIONAL`, `REQUIRED`) and `signupFields` |
| `signUp(email, password, profile)` | **suspend.** Returns `AuthResult` |
| `logIn(email, password, profile)` | **suspend.** Returns `AuthResult`. Pass `profile` after `NeedsProfile` |
| `updateProfile(profile)` | **suspend.** Changes the given fields |
| `requestPasswordReset(email)`, `resetPassword(email, code, newPassword)` | **suspend.** Reset with a code sent by email |
| `changePassword(currentPassword, newPassword)` | **suspend.** |
| `logOut()`, `deleteAccount(password)` | **suspend.** |

`AuthResult` is `SignedIn(user)`, `NeedsProfile(fields, missing)` or `Failed(error)`.
`SignupForm.validate(fields, values)` returns a `FieldProblem` for each wrong field.

### `Codesphere.api`

| Member | What it does |
| --- | --- |
| `get<T>(path, query)` | **suspend.** Returns `ApiResult<T>` |
| `post<T>`, `put<T>`, `patch<T>`, `delete<T>` `(path, body)` | **suspend.** Same, with a body |
| `body(value)` | Turns a `@Serializable` object into a body |
| `request(method, path, deserializer, query, body, retry, idempotent)` | **suspend.** Full control |

`ApiResult` is `Ok(data, meta)` or `Err(error)`, with `getOrNull`, `errorOrNull`, `getOrThrow`, `map`,
`onSuccess`, `onFailure` and `fold`. `ApiError` has `code`, `message`, `details`, `requestId` and
`retryAfterSeconds`. Data classes need the `org.jetbrains.kotlin.plugin.serialization` plugin.

### Screens (`ui`)

| Composable | What it shows |
| --- | --- |
| `UpdateGate(modifier, texts, snoozeHours = 72) { }` | The app, with update screens, review prompt and donation page over it |
| `PromotionDialog(texts)` | The current promotion |
| `MoreAppsGrid(modifier, texts, showTitle = true, contentPadding)` | Icons with names, four in a row |
| `MoreAppsRow(...)`, `MoreAppsList(...)` | A sideways row, or rows with Get and Open |
| `NotificationList(modifier, texts, contentPadding, onItemClick)` | Paged list, pull to refresh, mark all read. Give it the screen, not a scrolling parent |
| `SignupFields(fields, values, onValueChange, ...)` | The console's sign-up fields |
| `SoftUpdateDialog`, `ForceUpdateScreen`, `CodesphereDialog`, `CodesphereMotion` | The pieces and motion, for your own dialogs |
| `LocalCodesphereLanguage` | The language of every SDK screen, `"bangla"` by default |

`UpdateTexts`, `PromotionTexts`, `MoreAppsTexts` and `NotificationTexts` replace single texts. Leave them out
to use the built-in Bangla and English.

## When it contacts the server

| When | Requests |
| --- | --- |
| App opened fresh | 1 |
| App returns after 30 minutes or more away | 1 |
| App returns sooner | 0 |
| Push token or notification permission changes between app opens | 1, small |
| User taps a promotion or an app in More apps | 1, counts the click |
| User opens the notification list | 1 per page of 20 |
| User signs up, logs in or changes the account | 1 per action |
| Tapping and moving around the app | 0 |

Tracked actions, visit times, notification reads and taps, and promotion views wait on the phone and go with the next app open. A failed request is retried with growing waits, only while the app is open.

## Problems and debugging

| Problem | Reason |
| --- | --- |
| Nothing arrives in the console | The key is empty or wrong, or `init` is not called. Filter Logcat by `tag:Codesphere` |
| Review or donation never appears by itself | The app is not inside `UpdateGate`, `init` did not run, or it is not the 3rd or 6th fresh start |
| The donate button does nothing | `enableDonation` is not called, or the screen is not inside `UpdateGate` |
| SDK screens are in the wrong language | `UpdateGate` is outside the theme that provides `LocalCodesphereLanguage` |
| No promotion | None is active, the phone is offline, or this session already asked for a review or donation |
| No notifications | No permission, wrong `google-services.json`, or the service is not in the manifest |

With `debug` on, every request and answer goes to Logcat (filter `tag:Codesphere`), plus the SDK's
own steps (launch, retries, push, queue). Plain `android.util.Log`, no extra library; when off, nothing
is formatted or logged.

```
I Codesphere 0.4.0 debug · https://apps.codespherestudio.store/api/v1/ · install 6f1c… · app 42 · push on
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
  personal data (emails, profiles), so pass `BuildConfig.DEBUG`. In an app that is not debuggable the
  SDK hides all bodies even with `debug` on and logs only the request lines. Masking applies to request
  bodies; an error `code` in an answer is always shown.
- Give the server's `request_id` when reporting a problem: the console logs it with the request.
- A custom `logger` receives the same lines instead of Logcat.

## Play Data safety

What each artifact sends to the Codesphere console (your server), for the Play Console form:

| Data | Artifact | When | Switch |
| --- | --- | --- | --- |
| Install id (random, per install) | core | every request | none |
| Android ID | core | launch call | `collectDeviceId = false` |
| Device model, manufacturer, OS version, app version, locale, time zone | core | every request / launch call | none |
| App interactions (your `track` events, sessions) | core | with the launch call | `analyticsEnabledByDefault`, `Codesphere.analyticsEnabled` |
| Email, password, profile fields | core | only when the user signs up or in | user action |
| Notification and promotion reads, opens, clicks | core | with the launch call | none |
| FCM token, notification permission | push | launch call, on change | do not call `enablePush` |

Data goes over HTTPS only, nothing is sold or shared with third parties by the SDK, and the user can
delete the account (`Codesphere.auth.deleteAccount`). Firebase itself collects data as described in
Google's Firebase documentation; declare it if you add `codesphere-push`.

## Check before release

- [ ] The install appears in the console with the right version.
- [ ] A test notification arrives with the app open and closed, and its link opens.
- [ ] An optional and a required update both show correctly.
- [ ] More apps opens the Play Store.
- [ ] The app opens and works with the internet off.
- [ ] Tracked actions appear in the console after the next app open, and each one is needed.
- [ ] The review prompt appears on the 3rd fresh start, and the donation page on the 6th if it is turned on.
- [ ] SDK screens are in the app's language.
- [ ] The key is not in Git.
- [ ] The Play Data safety form is filled in from the table above.
