<div align="center">

<img src="app/src/main/res/drawable-nodpi/logo.png" alt="Sanatan AI logo" width="140" />

# Sanatan AI for Android

**The Soul of Intelligence**

![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.2-7F52FF?logo=kotlin&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white)
![Languages](https://img.shields.io/badge/Languages-English%20%7C%20%E0%A4%B9%E0%A4%BF%E0%A4%A8%E0%A5%8D%E0%A4%A6%E0%A5%80-F97316)
[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](LICENSE)

[Overview](#overview) · [Features](#features) · [Getting started](#getting-started) · [Configuration](#configuration) · [Automatic updates](#automatic-updates) · [Releases](#releases) · [Architecture](#architecture) · [Design](#design) · [License](#license)

</div>

---

## Overview

This is the native Android app for [Sanatan AI](https://github.com/thesanatanai/sanatanai), an AI assistant rooted in Sanatan wisdom. It is written in Kotlin with Jetpack Compose and is **not** a website in a web view (only the replies are drawn by a small bundled web page): it signs people in and streams chat replies by talking to the [Sanatan AI API](https://github.com/thesanatanai/sanatanai-api) directly, using the bearer-token mode that the API provides for apps.

| | |
| --- | --- |
| Package | `com.sanatanai.main` |
| Min / target SDK | 26 (Android 8.0) / 36 |
| UI | Jetpack Compose, Material 3, English and Hindi |
| Network | OkHttp, with Server-Sent Events for streamed replies |
| Build | Gradle (Kotlin DSL), AGP 8.11, Kotlin 2.2, JDK 17, Node.js 22 (for the reply page) |

## Features

- **Sign in** with an email code (OTP) or with Google. Sessions are renewed with the API's rotating refresh token. The refresh token is stored encrypted with a key held in the Android Keystore, and the access token lives only in memory.
- **Chat** with streamed replies and a Stop button, *Deep Think*, prompt enhancement, voice input (the phone's speech recogniser, in English or Hindi) and up to three attachments of 4 MB each (images, PDF, text, JSON), from files or the camera. Large images are scaled to 2048 px and sent as JPEG, so ordinary photos fit.
- **Read aloud** any reply, with a Hindi voice for Devanagari text, and **share a shloka** as an image from its card.
- **Chat history** grouped by day, with rename and delete.
- **Search in chat**: the magnifier in the top bar highlights every match, with a count, previous and next, and scrolls to the current one.
- **Export and import**: a chat's menu saves it, attachments included, as `<chat name>.sanatan` (zipped JSON), and *Import a chat* in the drawer adds such a file as a new chat. The same files work on the website.
- **Offline reading**: chat titles, times and your basic profile are stored, so saved chats open read-only without a connection; sending is off until the server answers again.
- **Local copy** of opened chats and of memories (SQLite). An opened chat appears at once and is then updated from the server; sending waits until that update succeeds. While connected, the first chat at launch comes from the server. Signing out wipes the copy.
- **Rich replies**, drawn by [Streamdown](https://streamdown.ai) as on the website: Markdown (headings, lists, tables, quotes, code with a copy button), **Mermaid diagrams** drawn on the device (tap one to zoom), **maths** (inline and display), code with **syntax colouring**, and Sanatan AI's own blocks: shlokas (`<gita>`), canvases, timelines, badges, meters and tap-to-send follow-up buttons.
- **Settings**: name, language (saved on your account), theme, AI memories, update preferences, and sign out of this device or all devices, or delete the account (the last two ask you to verify with Google or a code emailed to you).
- **Calendar and Gita**: two buttons at the bottom of the chat drawer open [Sanatan Calendar](https://calendar.shivam.click) and the [Bhagavad Gita viewer](https://shivamsharma999.github.io/gita) in the browser.
- **Opens site links**: links to the chat page, `https://sanatan.shivam.click/app`, open this app, and `/app/{id}` opens that chat, see [Opening site links](#opening-site-links).
- **Automatic updates**: the app keeps itself on the latest stable GitHub release (see [Automatic updates](#automatic-updates)).

**Not included yet:** the Panchang calendar and Gita viewer as native screens (they open in the browser).

## Getting started

You need JDK 17, Node.js 22 or newer (Gradle runs `npm` to build the reply page in `web/`), and Android Studio or the Android SDK with platform 36.

```bash
git clone https://github.com/thesanatanai/sanatan-android.git
cd sanatan-android

./gradlew :app:testDebugUnitTest   # JVM unit tests, no device needed
./gradlew :app:installDebug        # install on a running emulator or phone
```

A debug build talks to `http://10.0.2.2:8080` by default, which is an API running on your own machine as seen from the Android emulator. Point it elsewhere with `SANATAN_API_URL` (see [Configuration](#configuration)).

### Tests

The unit tests cover the parts that are easy to get subtly wrong: the plain text of a reply that search and read aloud use, partial JSON, the SSE reader, history grouping, which GitHub releases the updater is willing to install and how versions are compared, and the session rules (single-flight token refresh, `refresh_race` handling, and never signing out on a network error).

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
9. Open a second chat, go back to the first, and switch: it appears at once with *Updating chat* and Send disabled until the update arrives. Turn on airplane mode and switch again: the stored chat shows, Send stays disabled, and *Try again* works once you are back online.
10. Updates (release build only): install an older release APK, publish a newer **stable** release, then reopen the app. An update dialog appears; *Update now* downloads it and Android asks to install. Settings > Updates > *Check for updates* says you are up to date afterwards.

## Opening site links

`MainActivity` has an `autoVerify` intent filter for `https://sanatan.shivam.click`, limited to the chat page (`/app` and `/app/{id}`). A link to `/app/{id}` opens that chat (after sign-in, if you were signed out); if it is not one of your chats, the app says so and stays on your own. The landing, sign-in, terms and privacy pages are left out on purpose: the app has no screen for them, and it opens the terms and privacy pages in the browser, so they would otherwise open the app again.

For Android to open these links without asking, the site must serve `/.well-known/assetlinks.json` naming this package and the SHA-256 fingerprint of the key the app is signed with. The website does this from its `ANDROID_CERT_SHA256` environment variable (the release key's fingerprint is built in as a default; comma-separated, add the Play App Signing key if the app is on Google Play). Get the fingerprint with `keytool -list -v -keystore <your keystore>`.

Check it on a phone with `adb shell pm get-app-links com.sanatanai.main` (the domain should say `verified`) and `adb shell am start -a android.intent.action.VIEW -d https://sanatan.shivam.click/app`. Add a chat's id (`/app/{id}`) to check that the right chat opens.

The website's *Open in app* button does not depend on this verification: it names the package directly.

## Configuration

These settings are baked into the app at build time. Pass them as `-P` flags, put them in `~/.gradle/gradle.properties`, or export them as environment variables.

| Setting | Needed | Meaning |
| --- | --- | --- |
| `SANATAN_API_URL` | release builds | Base URL of the Sanatan AI API, for example `https://api.example.com`. Debug builds default to `http://10.0.2.2:8080`. |
| `GOOGLE_WEB_CLIENT_ID` | optional | The **web** OAuth client ID that your API checks Google tokens against (its `GOOGLE_CLIENT_ID`). Leave it empty to hide the Google button. |
| `SANATAN_SITE_URL` | optional | Website used for the Terms and Privacy links. Defaults to `https://sanatan.shivam.click`. |
| `SANATAN_UPDATE_REPO` | optional | The GitHub repository, as `owner/name`, whose latest stable release the app updates itself from. Defaults to `thesanatanai/sanatan-android`. |
| `SANATAN_SELF_UPDATE` | optional | `false` builds an app that never updates itself and does not ask for the right to install apps, as Google Play requires. Anything else, or unset, keeps the updater. |

### Google sign-in

Besides the web client ID above, Google needs an **Android** OAuth client in the same Cloud project, with package name `com.sanatanai.main` and the SHA-1 fingerprint of the key that signs the build. Add one per key: your debug key (`./gradlew signingReport`), your upload key, and the Play App Signing key shown in the Play Console.

## Analytics

The app uses Google Analytics for Firebase. It records the library's automatic events and which screen is open (`welcome`, `sign_in`, `chat`, `settings`). The app's own code sends no chat text, names or email addresses, and the advertising ID is switched off.

The settings come from `app/google-services.json`. If you fork this project, replace that file with your own from the Firebase console, or your builds will report to this project.

## Automatic updates

Release builds keep themselves up to date from this repository's GitHub Releases, without any store.

**How it works**

1. On launch (at most once every six hours) and whenever you tap *Settings > Updates > Check for updates*, the app asks GitHub for the repository's releases. **Only stable releases count**: drafts and pre-releases are ignored, and so is any tag that is not a version such as `android-apk-v1.0.57`.
2. If a higher version exists, the app downloads it in the background (the default, only on an unmetered network such as Wi-Fi) or asks you first. A switch in Settings turns the background download off.
3. The APK must match the SHA-256 that GitHub reports for it (or the one in `SHA256SUMS.txt`) and must be a package with this app's own id. Otherwise it is deleted and nothing is installed. The download link must also belong to this repository.
4. The APK is handed to Android's package installer. Android only accepts an update that is signed with the **same key** as the installed app, so a swapped or foreign file can never replace it.

**What to expect**

- Android does not let an ordinary app install itself silently. The first time, you are asked to allow *Install unknown apps* for Sanatan AI, and Android shows its own install confirmation. On Android 12 and newer, later updates made through the app can go through without that confirmation. The app always asks before installing, so an update never interrupts a chat on its own.
- The app compares version names, so a release has to carry a **higher** version than the installed one. Version codes already rise with every workflow run.
- Debug builds never update themselves, because they are signed with a different key.
- A forked repository updates from itself: the workflow passes `SANATAN_UPDATE_REPO=${{ github.repository }}` to the build.

> **Publishing a release that users receive.** The *Android APK* workflow publishes a **pre-release** by default, and the updater ignores pre-releases. Run it with *Publish as a pre-release* set to **false** (or edit the release on GitHub and untick *Set as a pre-release*) to roll an update out.

**Google Play.** Play does not allow an app to update itself outside Play. Build the Play bundle with `SANATAN_SELF_UPDATE=false`: the updater never runs, and the install permissions and the install receiver are removed from the manifest (`app/src/noSelfUpdate/AndroidManifest.xml`). The GitHub Actions workflow does this for the `.aab` it builds. The APK that is published for the updater always keeps it.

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

# APK to install or share directly (keeps the in-app updater)
./gradlew :app:assembleRelease

# Android App Bundle for Google Play (no in-app updater)
SANATAN_SELF_UPDATE=false ./gradlew :app:bundleRelease
```

| Output | Use |
| --- | --- |
| `app/build/outputs/apk/release/app-release.apk` | install or share directly |
| `app/build/outputs/bundle/release/app-release.aab` | upload to Google Play |
| `app/build/outputs/mapping/release/mapping.txt` | upload with the AAB so crash reports can be read |

Run them one after the other: both write to the same `build` folder, and the two builds differ (one has the updater, one does not), so copy the first output somewhere safe before running the second.

A release build fails fast if `SANATAN_API_URL` is missing, and without `ANDROID_KEYSTORE_PATH` the release APK is unsigned and will not install.

### Publish from GitHub Actions

The **Android APK** workflow (`.github/workflows/android.yml`) builds a signed release APK, and by default a signed Android App Bundle (`.aab`) for Google Play too, and publishes them as a GitHub Release. It is started by hand from **Actions > Android APK > Run workflow**, where you can type a version (empty means `<base>.<run number>`), choose whether it is a pre-release, and choose whether to also build the `.aab`.

Each release is tagged `android-apk-v<version>` and holds `sanatan-ai-<version>.apk`, `sanatan-ai-<version>.aab` (unless switched off) and a `SHA256SUMS.txt` that covers both, with release notes generated from the commits. The workflow checks the APK and AAB signatures before publishing, and running a version that already exists replaces its files instead of failing (a `.aab` left over from an earlier run stays until you delete it from the release).

The `.aab` is built in a second Gradle run with `SANATAN_SELF_UPDATE=false`, and the workflow fails if the finished bundle still asks for the install permission. Both files use the same version name and version code, and both are signed with the upload key from the secrets below. The in-app updater only looks at the `.apk`, so the `.aab` never reaches phones from GitHub.

**One-time setup.** Create these under *Settings > Secrets and variables > Actions*:

| Kind | Name | Value |
| --- | --- | --- |
| Secret | `ANDROID_KEYSTORE_BASE64` | `base64 -w0 upload-keystore.jks` |
| Secret | `ANDROID_KEYSTORE_PASSWORD` | the keystore password |
| Secret | `ANDROID_KEY_ALIAS` | `upload` |
| Secret | `ANDROID_KEY_PASSWORD` | optional, defaults to the keystore password |
| Variable | `ANDROID_VERSION_CODE_OFFSET` | optional, see below |

`scripts/setup-github.sh <owner>/<repo>` can do the keystore and secrets part for you (it needs the `gh` CLI, `keytool` and `base64`).

The API address, Google client ID and site URL are set in the **Build signed release APK** step of the workflow file itself. If you fork this project, edit those three values there. The same step sets `SANATAN_UPDATE_REPO` to the repository that runs the workflow, so a fork's app updates from the fork. Tick *Publish as a pre-release* off to make a release reach users, see [Automatic updates](#automatic-updates). Also allow the workflow to create releases under *Settings > Actions > General > Workflow permissions > Read and write permissions*.

**Versions.** The first two numbers come from `version.txt` (for example `1.0`); edit that file to start a new minor or major line. The last number is the workflow run number, which always rises. The Android version code, which Google Play requires to increase with every upload, is the run number too. If the app was already published with higher codes, set `ANDROID_VERSION_CODE_OFFSET` to a number that lifts the run number above them.

### Google Play

- Google Play requires apps with accounts to offer **account deletion** inside the app (Settings → Delete account) and on a web page. Give Play the address `https://sanatan.shivam.click/delete-account`. Both need the API and website versions that include account deletion to be deployed.
- The Data safety form should list: email address, name, chat messages and attached files (sent to the API and to Google's Gemini models), and the optional AI memories. It should also declare what Google Analytics collects: app interactions and device or other IDs.
- Losing the upload key means asking Play to reset it, so back it up.
- Upload the `.aab` from the release (or from a local `SANATAN_SELF_UPDATE=false` build), not the `.apk`. The workflow's bundle has no in-app updater, see [Automatic updates](#automatic-updates).
- Play re-signs the app with its own key, so a phone with the Play version cannot be updated by the GitHub `.apk` (and the other way round) without uninstalling first. Pick one channel per device.

## Architecture

```
app/src/main/java/com/sanatanai/main/
  core/    Plain text of replies, partial JSON, SSE reader. Plain Kotlin, no Android classes.
  data/    API client, session manager, encrypted token store, local chat database, preferences, in-app updater.
  ui/      Compose screens: welcome, sign-in, chat, settings, update dialog, and the reply's WebView.
web/       The page that draws replies: React and Streamdown, built by Vite into the APK's assets.
```

Keeping `core/` free of Android classes is what lets the SSE reader, the version comparison and the release-feed reader be tested on the JVM without a device.

## Design

The interface is deliberately quiet: hairline borders, one radius scale, solid colours, and gradients only on the saffron-to-sindoor buttons, the send button, a faint wash on shloka cards, and the dawn-glow background.

- **Type**: [Manrope](https://fonts.google.com/specimen/Manrope) for the interface, and The Seasons for the wordmark, greetings, page titles, headings in replies and shlokas. Both are bundled in `res/font`. When the app language is Hindi, the same roles switch to Noto Sans Devanagari (interface) and Noto Serif Devanagari (display), because Manrope and The Seasons have no Devanagari. Shlokas always use Noto Serif Devanagari.
- **Replies**: each reply is one WebView (`ui/markdown/MarkdownView.kt`) showing the page built from `web/`. The page asks the app for the reply's Markdown, theme colours and labels through a JavaScript bridge (`web/src/bridge.ts`) and renders it with Streamdown, so parsing is not done in Kotlin. It can only load files from inside the app. To restyle replies, edit `web/src/style.css`; `npm run typecheck` in `web/` checks the page.
- **Mermaid and maths**: diagrams are drawn inside the reply, with a full-screen zoomable view; one that fails to draw is shown as code. Maths is written `$...$` or `$$...$$` and drawn by KaTeX, as on the website.
- **Shlokas and timelines** are plain HTML elements in the reply (`<gita>` with `<h1>`, `<h2>` and `<meaning>`; `<timeline>` of `<event>` with `<time>`, `<h2>` and `<p>`), so nothing is picked apart with patterns. `web/src/blocks.ts` is a copy of the website's `src/utils/blocks.ts`.

The page needs a recent Android System WebView (Chrome 111 or newer).

## License

Released under the [MIT License](LICENSE). Copyright (c) 2026 Shivam Sharma.

Bundled third-party components keep their own licences, listed in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md): among them Streamdown, React, Mermaid, KaTeX, Shiki and the Manrope and Noto fonts. Check the licence of The Seasons font before redistributing it.
