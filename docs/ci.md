# CI: build and publish the APK

The workflow lives in `.github/workflows/build-apk.yml`.

## Branch flow

- Feature work goes into `develop` (pull requests target `develop`).
- When several features are ready, `develop` is merged into `main`.
- A push to `main` runs the full pipeline and publishes the APK.

## What runs when

| Event | Unit tests | APK built | Published |
| --- | --- | --- | --- |
| `pull_request` to `main` or `develop` | yes | yes (debug only, no signing secrets) | no |
| `push` to `main` | yes | yes (release if signing secrets are set, else debug) | yes: workflow artifact and GitHub Release `build-<run_number>` |
| `workflow_dispatch` | yes | yes (debug only, no signing secrets) | no |

Pushes to `develop` do not trigger the workflow. Pull requests cover that branch.

Each run sets `versionCode` to the run number and `versionName` to `1.0.<run_number>`.
Local builds keep `versionCode = 1` and `versionName = "1.0"`.

## Optional secrets

Set these under **Settings > Secrets and variables > Actions**.

- `GOOGLE_OAUTH_CLIENT_ID`: the Android OAuth client ID for Google Sheets and Drive sign-in.
  If it is not set, the build still works, and sign-in reports that it is not configured.
- `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`:
  release signing. When all four are set on a push, CI builds a signed `app-release.apk`.
  Otherwise it builds `app-debug.apk`.
  The signing secrets are only passed to `push` events, never to pull request builds.

Debug APKs from CI are signed with the throwaway debug key that each runner generates.
Two CI debug builds cannot install over each other, because they have different keys.
For APKs that upgrade cleanly, configure the release signing secrets.

## Creating the keystore

Run this once on your machine and keep the keystore file safe. Losing it means users cannot upgrade the app.

```sh
keytool -genkeypair -v \
  -keystore release.keystore \
  -alias moneymatter \
  -keyalg RSA -keysize 2048 -validity 10000
```

Encode it as base64 for the secret:

```sh
base64 -w 0 release.keystore > release.keystore.b64   # macOS: base64 -i release.keystore -o release.keystore.b64
```

Then create the secrets:

- `ANDROID_KEYSTORE_BASE64`: the contents of `release.keystore.b64`
- `ANDROID_KEYSTORE_PASSWORD`: the store password you entered
- `ANDROID_KEY_ALIAS`: `moneymatter` (or the alias you chose)
- `ANDROID_KEY_PASSWORD`: the key password you entered

Do not commit the keystore or the `.b64` file. Delete the `.b64` file after you copy it into the secret.

## Running locally

Local builds need no secrets or properties:

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

To mirror CI version numbers or pass the OAuth client ID, use Gradle properties:

```sh
./gradlew :app:assembleDebug -PversionCode=42 -PversionName=1.0.42 -PGOOGLE_OAUTH_CLIENT_ID=<id>
```

Release signing locally uses the same names, as Gradle properties or environment variables:
`ANDROID_KEYSTORE_PATH`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`.
