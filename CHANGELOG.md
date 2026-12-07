# Changelog

## Unreleased (0.1.0)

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
