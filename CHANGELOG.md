# Changelog

## Unreleased (0.1.0)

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
