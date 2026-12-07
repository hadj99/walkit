# Building an installable APK

StrideMap builds an installable Android APK through GitHub Actions, so no local
Android SDK is required.

- **Workflow:** `.github/workflows/android-release.yml`
- **Output:** `stride-map.apk` attached to a GitHub **Release** (and as a
  workflow artifact for 14 days)
- **Min Android version:** 7.0 (API 24), target API 36

## Install on a phone

1. Open the latest release on the phone:
   `https://github.com/hadj99/walkit/releases/latest`
2. Download `stride-map.apk`.
3. Open the download; when prompted allow **Install unknown apps** for the
   browser / file manager.
4. Tap **Install**, then launch **StrideMap**.

The release is signed with a generated upload key. Later builds from this same
workflow use the same key material generation, so upgrades install in place.

## Offline / guest mode

The repository intentionally does **not** contain `google-services.json` or a
Maps API key. When `google-services.json` is missing, the build sets
`BuildConfig.FIREBASE_CONFIGURED = false` and the app:

- skips Firebase Auth entirely and starts in a **guest (offline)** session,
- stores the step goal, daily logs, saved routes and profile in
  `SharedPreferences` via `LocalStrideRepository`,
- shows a keyless **reach map** (metric rings, grid, tap to plan, long-press to
  move the start) instead of a blank Google map,
- reports a friendly message for AI destination suggestions, which need
  Firebase + Gemini.

## Enabling the full cloud experience

Add these in **Settings → Secrets and variables → Actions**:

| Secret | Purpose |
| --- | --- |
| `MAPS_API_KEY` | Google Maps SDK tiles + Routes API walking directions |
| `GOOGLE_WEB_CLIENT_ID` | Google OAuth *web* client ID for Google Sign-In when there is no `google-services.json` |

To use the app's real Firebase project instead, commit its
`google-services.json` at the repository root (it also supplies
`default_web_client_id` for sign-in and enables Firestore sync). With that file
present the build automatically switches from local storage to Firestore.

The Maps key must also allow the app's package name and signing-certificate
SHA-1 in Google Cloud, and sign-in must have the APK's signing certificate
registered in Firebase — otherwise tiles/sign-in fail even with the secrets set.

## Local build

```bash
printf 'MAPS_API_KEY=%s\n' "YOUR_GOOGLE_MAPS_API_KEY" > .env
./gradlew :app:assembleRelease      # app/build/outputs/apk/release/
```

`KEYSTORE_PATH`, `STORE_PASSWORD` and `KEY_PASSWORD` select the release signing
key (see `app/build.gradle.kts`).
