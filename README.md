# Codesphere Android SDK

One library every Codesphere app adds in a few lines. It talks to the Codesphere Console so that no app
rewrites headers, retries, launch handling, update prompts, accounts, push or analytics again.

**To use the SDK in an app, read [SETUP.md](SETUP.md).** It is the complete guide: what the SDK provides,
how to add it, how each feature works, and every method. This page is about working on the SDK itself.

| Artifact | What it holds |
| --- | --- |
| `store.codespherestudio:codesphere-core` | No UI, no Firebase. API client, launch payload, update policy, analytics, accounts, in-app notification list, promotions and more apps. |
| `store.codespherestudio:codesphere-push` | Optional. Firebase Cloud Messaging: token sync, topics, notifications, tap reporting, `POST_NOTIFICATIONS`. |
| `store.codespherestudio:codesphere-ui` | Optional. Jetpack Compose + Material 3 pieces built on `core`, themed by your `MaterialTheme`. |

Latest release: **0.4.0**. See [CHANGELOG.md](CHANGELOG.md) (0.1.0 apps: read its migration section).
The API it wraps is documented in the console repo (`docs/API.md`).

## Compatibility

Apps need `minSdk` 24, `compileSdk` 35, Kotlin 2.2, Android Gradle Plugin 8.6 and Java 17, or newer. The
SDK is compiled with Kotlin language and API version 2.2, and asks only for the library versions it needs,
so an app can use the same or newer ones.

The SDK adds error codes, enum values and sealed subtypes in minor releases, so apps end a `when` over SDK
types with `else`. Every request carries `X-Sdk-Version`, so the console can see which apps run an old SDK.

## Develop

```bash
./gradlew test lint checkKotlinAbi :sample:assembleRelease
```

The `sample` app reads `codesphere.apiKey` and `codesphere.baseUrl` from `local.properties`
(default base URL `http://10.0.2.2:3000/api/v1/`, the console's `npm run dev` from an emulator).

Lint warnings fail the build. The public API uses Kotlin explicit API mode, and `checkKotlinAbi`
compares it with the checked-in dumps in `core/api`, `push/api` and `ui/api`. After an intended API
change run `./gradlew updateKotlinAbi` and commit the dumps with the change; never remove or change a
public declaration in a minor release.

## Release

1. When a public method, a feature or a rule changes, change [SETUP.md](SETUP.md) with it. Set the version in its
   Gradle step and on this page.
2. Set `VERSION_NAME` in `gradle.properties` and move the `Unreleased` notes in `CHANGELOG.md` under it.
3. Commit, then tag and push: `git tag v0.2.1 && git push origin main v0.2.1`.
4. The `Release` workflow checks that the tag matches `VERSION_NAME`, runs tests, lint and the ABI
   check, signs and publishes the three artifacts to Maven Central, and creates the GitHub release.

The workflow needs these repository secrets: `MAVEN_CENTRAL_USERNAME`, `MAVEN_CENTRAL_PASSWORD` (a
Central Portal user token), `SIGNING_KEY` (ASCII-armoured private GPG key), `SIGNING_KEY_ID` and
`SIGNING_PASSWORD`.

## License

Apache License 2.0. See [LICENSE](LICENSE).
