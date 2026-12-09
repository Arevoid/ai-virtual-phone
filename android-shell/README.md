# Float Android APK

Android 8.0+ application loading the self-hosted Next.js site at https://float10.netlify.app.
This is an online WebView application: server API routes still run on Netlify. Website
features update after a successful Netlify deployment; the APK contains the native shell.

## Mobile behavior

- Android back first closes a fullscreen video or the keyboard, then dismisses the current
  dialog, then invokes the visible page's own back action. On the phone desktop, the first
  back shows a hint; a second back within two seconds moves the app into the background.
- Fullscreen system bars can be temporarily revealed by swiping. The window draws into
  display cutouts, with transparent bars and no native safe-area padding. CSS keeps content
  clear of cutouts/gestures while the wallpaper extends to every edge. Only the software
  keyboard resizes the native WebView.
- The launcher name is `float`, with the website's original Float balloon icon in an
  Android adaptive icon so launcher masks do not clip the artwork.
- Shared runtime and CSS are copied into the APK at build time, so back/fullscreen fixes
  also work with the currently deployed website before its next deployment.
- File selection supports multiple files; camera/microphone permissions are granted only
  to the configured HTTPS origin. Existing push services remain available.

## In-app updates

Cold starts check for a new signed release. Manual checks are available in Settings →
About and declarations. A new version is offered for download, with progress and cancel.
The app verifies SHA-256, package ID, version code and the installed signing certificate
before opening Android's system installer. The user must confirm installation; the first
update can require allowing installs from this app. There is no silent install.

The update feed is the public `latest.json` asset on the `android-latest` GitHub release.
It points to an APK on an individual `android-VERSION_CODE` release. The updater sends no
site cookies, API keys or chat data to GitHub. Network failures never block ordinary use.

The GitHub Actions workflow builds on every push to `main`. It checks/lints the Android
project, builds a release with the persistent signing key, publishes the APK, and only then
replaces the update feed. Pull requests only build a separate test APK. Without signing
secrets, the workflow emits a warning and produces a test APK without publishing updates.

## One-time signing configuration

Keep the original signing key: losing or changing it prevents updates to installed copies.
Add these four encrypted repository Actions secrets, using the key that signed the first APK:

| Secret | Value |
| --- | --- |
| `SHELL_KEYSTORE_BASE64` | Base64 encoding of the existing keystore |
| `SHELL_KEYSTORE_PASSWORD` | Keystore password |
| `SHELL_KEY_ALIAS` | Key alias |
| `SHELL_KEY_PASSWORD` | Key password |

Never commit these values or the keystore. Keep an independent private backup.

## Build locally

Install JDK 17, Android SDK 34/build-tools 34.0.0, and Gradle 8.7. Set `ANDROID_HOME`.
From the repository root:

```sh
gradle -p android-shell assembleDebug lintDebug
```

For a signed release, set the four signing environment variables above, except replace
`SHELL_KEYSTORE_BASE64` with `SHELL_KEYSTORE_FILE` pointing to the absolute keystore path:

```sh
gradle -p android-shell assembleRelease lintRelease
```

`SHELL_SITE_URL` can override the default HTTPS origin for a local build. CI defaults to
the Netlify domain; a manual workflow run can explicitly override `site_url`.
`SHELL_UPDATE_REPOSITORY` defaults to `Arevoid/ai-virtual-phone`.
`SHELL_VERSION_CODE` must increase for updates, and `SHELL_VERSION_NAME` is the displayed
version. CI sets these automatically.

Outputs:

- `android-shell/app/build/outputs/apk/release/app-release.apk` — production application.
- `android-shell/app/build/outputs/apk/debug/app-debug.apk` — test application with a
  `.debug` package suffix and independent data; it cannot install production updates.

## Data and domain migration

The APK, desktop browser and mobile browser have separate storage. A change of website
origin also creates separate storage. Export a complete backup from the previous app or
origin, and import it into the new one. Installing a newer APK with the same application
ID and signing key preserves its WebView data. Uninstalling the app deletes its local data.

## Verification limits

Build/lint and DOM navigation checks do not replace device testing. Before distributing
widely, verify keyboard/back behavior, cutout/gesture insets, microphone/camera, file
selection, downloads/backups and an actual signed update on an Android device. Blob/data
URL export is inherited from the previous shell and must be checked on-device.
