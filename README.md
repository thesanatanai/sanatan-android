<div align="center">

<img src="app/src/main/res/drawable-nodpi/logo.png" alt="Sanatan AI logo" width="140" />

# Sanatan AI for Android

**The Soul of Intelligence**

![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.2-7F52FF?logo=kotlin&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white)
![Languages](https://img.shields.io/badge/Languages-English%20%7C%20%E0%A4%B9%E0%A4%BF%E0%A4%A8%E0%A5%8D%E0%A4%A6%E0%A5%80-F97316)

[Overview](#overview) · [Features](#features) · [Getting started](#getting-started) · [Configuration](#configuration) · [Releases](#releases) · [Architecture](#architecture) · [Design](#design)

</div>

---

## Overview

This is the native Android app for [Sanatan AI](https://github.com/thesanatanai/sanatanai), an AI assistant rooted in Sanatan wisdom. It is written in Kotlin with Jetpack Compose and is **not** a web view: it signs people in and streams chat replies by talking to the [Sanatan AI API](https://github.com/thesanatanai/sanatanai-api) directly, using the bearer-token mode that the API provides for apps.

| | |
| --- | --- |
| Package | `com.sanatanai.android` |
| Min / target SDK | 26 (Android 8.0) / 36 |
| UI | Jetpack Compose, Material 3, English and Hindi |
| Network | OkHttp, with Server-Sent Events for streamed replies |
| Build | Gradle (Kotlin DSL), AGP 8.11, Kotlin 2.2, JDK 17 |

## Features

- **Sign in** with an email code (OTP) or with Google. Sessions are renewed with the API's rotating refresh token. The refresh token is stored encrypted with a key held in the Android Keystore, and the access token lives only in memory.
- **Chat** with streamed replies and a Stop button, *Deep Think*, prompt enhancement, voice input (the phone's speech recogniser, in English or Hindi) and up to three attachments of 4 MB each (images, PDF, text).
- **Chat history** grouped by day, with rename and delete.
- **Rich replies**: Markdown (headings, lists, tables, quotes, code with a copy button), **Mermaid diagrams** drawn on the device (tap one to zoom), and Sanatan AI's own blocks: shlokas (`<gita>`), canvases, timelines, badges, meters and tap-to-send follow-up buttons.
- **Settings**: name, language (saved on your account), theme, AI memories, and sign out of this device or all devices.

**Not included yet:** LaTeX rendering (shown as plain text), full syntax colouring in code blocks, the Panchang calendar and Gita viewer pages of the website, and in-app account deletion (the API has no endpoint for it yet, see [Google Play](#google-play)).

## Getting started

You need JDK 17 and Android Studio, or the Android SDK with platform 36.

```bash
git clone https://github.com/thesanatanai/sanatan-android.git
cd sanatan-android

./gradlew :app:testDebugUnitTest   # JVM unit tests, no device needed
./gradlew :app:installDebug        # install on a running emulator or phone
```

A debug build talks to `http://10.0.2.2:8080` by default, which is an API running on your own machine as seen from the Android emulator. Point it elsewhere with `SANATAN_API_URL` (see [Configuration](#configuration)).

### Tests

The unit tests cover the parts that are easy to get subtly wrong: the Markdown and custom-tag parser (including half-written text while a reply is streaming), partial JSON, the SSE reader, history grouping, and the session rules (single-flight token refresh, `refresh_race` handling, and never signing out on a network error).

### Checking it on a device

Run through this once on an emulator or phone before a release:

1. First launch shows the language picker and terms; *Agree & Continue* stays disabled until the box is ticked.
2. Email sign-in: request a code, a wrong code shows the server's message, the right code opens the chat. Force-stop and reopen: you stay signed in.
3. Airplane mode at launch shows *Can't reach Sanatan AI* with a working *Try again*, and does not sign you out.
4. Send a message and watch the reply stream in. Ask for a shloka, a timeline, a table and a code sample to see each block type. Press **Stop** mid-reply and check the partial text is kept after reopening the chat.
5. Rotate the phone during a reply: the stream keeps going and the list stays at the newest message.
6. Attach an image and a PDF; try a 5 MB file (refused) and a fourth file (refused).
7. Hindi: switch language in Settings; every screen and the keyboard voice input follow it.
8. Sign out on all devices, then sign in again: no previous chats or memories show.

## Configuration

Three settings are baked into the app at build time. Pass them as `-P` flags, put them in `~/.gradle/gradle.properties`, or export them as environment variables.

| Setting | Needed | Meaning |
| --- | --- | --- |
| `SANATAN_API_URL` | release builds | Base URL of the Sanatan AI API, for example `https://api.example.com`. Debug builds default to `http://10.0.2.2:8080`. |
| `GOOGLE_WEB_CLIENT_ID` | optional | The **web** OAuth client ID that your API checks Google tokens against (its `GOOGLE_CLIENT_ID`). Leave it empty to hide the Google button. |
| `SANATAN_SITE_URL` | optional | Website used for the Terms and Privacy links. Defaults to `https://sanatan.shivam.click`. |

### Google sign-in

Besides the web client ID above, Google needs an **Android** OAuth client in the same Cloud project, with package name `com.sanatanai.android` and the SHA-1 fingerprint of the key that signs the build. Add one per key: your debug key (`./gradlew signingReport`), your upload key, and the Play App Signing key shown in the Play Console.

## Releases

### Build a release locally

Create an upload keystore once and keep it safe:

```bash
keytool -genkeypair -v -keystore upload-keystore.jks -alias upload \
  -keyalg RSA -keysize 2048 -validity 10000
```

Then export the settings and signing details and run Gradle:

```bash
export SANATAN_API_URL=https://api.example.com
export GOOGLE_WEB_CLIENT_ID=xxxx.apps.googleusercontent.com
export ANDROID_KEYSTORE_PATH=/absolute/path/to/upload-keystore.jks
export ANDROID_KEYSTORE_PASSWORD=...
export ANDROID_KEY_ALIAS=upload
export APP_VERSION_CODE=1 APP_VERSION_NAME=1.0.0

./gradlew :app:assembleRelease :app:bundleRelease
```

| Output | Use |
| --- | --- |
| `app/build/outputs/apk/release/app-release.apk` | install or share directly |
| `app/build/outputs/bundle/release/app-release.aab` | upload to Google Play |
| `app/build/outputs/mapping/release/mapping.txt` | upload with the AAB so crash reports can be read |

A release build fails fast if `SANATAN_API_URL` is missing, and without `ANDROID_KEYSTORE_PATH` the release APK is unsigned and will not install.

### Publish from GitHub Actions

The **Android APK** workflow (`.github/workflows/android.yml`) builds a signed release APK and publishes it as a GitHub Release. It is started by hand from **Actions > Android APK > Run workflow**, where you can type a version (empty means `<base>.<run number>`) and choose whether it is a pre-release.

Each release is tagged `android-apk-v<version>` and holds `sanatan-ai-<version>.apk` plus `SHA256SUMS.txt`, with release notes generated from the commits. The workflow checks the APK signature before publishing, and running a version that already exists replaces its files instead of failing.

**One-time setup.** Create these under *Settings > Secrets and variables > Actions*:

| Kind | Name | Value |
| --- | --- | --- |
| Secret | `ANDROID_KEYSTORE_BASE64` | `base64 -w0 upload-keystore.jks` |
| Secret | `ANDROID_KEYSTORE_PASSWORD` | the keystore password |
| Secret | `ANDROID_KEY_ALIAS` | `upload` |
| Secret | `ANDROID_KEY_PASSWORD` | optional, defaults to the keystore password |
| Variable | `ANDROID_VERSION_CODE_OFFSET` | optional, see below |

`scripts/setup-github.sh <owner>/<repo>` can do the keystore and secrets part for you (it needs the `gh` CLI, `keytool` and `base64`).

The API address, Google client ID and site URL are set in the **Build signed release APK** step of the workflow file itself. If you fork this project, edit those three values there. Also allow the workflow to create releases under *Settings > Actions > General > Workflow permissions > Read and write permissions*.

**Versions.** The first two numbers come from `version.txt` (for example `1.0`); edit that file to start a new minor or major line. The last number is the workflow run number, which always rises. The Android version code, which Google Play requires to increase with every upload, is the run number too. If the app was already published with higher codes, set `ANDROID_VERSION_CODE_OFFSET` to a number that lifts the run number above them.

### Google Play

- Google Play requires apps that let people create an account to also let them **delete the account and its data from inside the app**, and to give a web page for it. The API does not offer an account-deletion endpoint yet, so add one first and then an entry in Settings.
- The Data safety form should list: email address, name, chat messages and attached files (sent to the API and to Google's Gemini models), and the optional AI memories.
- Losing the upload key means asking Play to reset it, so back it up.

## Architecture

```
app/src/main/java/com/sanatanai/android/
  core/    Markdown and custom-tag parser, partial JSON, SSE reader. Plain Kotlin, no Android classes.
  data/    API client, session manager, encrypted token store, preferences.
  ui/      Compose screens: welcome, sign-in, chat, settings, and the reply renderer.
```

Keeping `core/` free of Android classes is what lets the parsers be tested on the JVM without a device.

## Design

The interface is deliberately quiet: hairline borders, one radius scale, solid colours, and gradients only on the saffron-to-sindoor buttons, the send button, a faint wash on shloka cards, and the dawn-glow background.

- **Type**: [Manrope](https://fonts.google.com/specimen/Manrope) for the interface, and The Seasons for the wordmark, greetings, page titles, headings in replies and shlokas. Both are bundled in `res/font`. When the app language is Hindi, the same roles switch to Noto Sans Devanagari (interface) and Noto Serif Devanagari (display), because Manrope and The Seasons have no Devanagari. Shlokas always use Noto Serif Devanagari.
- **Mermaid**: `assets/mermaid/` holds Mermaid 11.4.1 and a small page that draws one diagram. It runs in a WebView that cannot reach the network or other files. A diagram that fails to draw is shown as code instead.

## Credits

See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) for the licences of Mermaid and the bundled fonts.
