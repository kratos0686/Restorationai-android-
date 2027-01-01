<div align="center">
<img width="1200" height="475" alt="GHBanner" src="https://ai.google.dev/static/site-assets/images/share-ais-513315318.png" />
</div>

# Run and deploy your AI Studio app

This contains everything you need to run your app locally.

View your app in AI Studio: https://ai.studio/apps/3feb4f6d-705c-45a1-839c-2d7dad33aa44

## Run Locally

**Prerequisites:**  [Android Studio](https://developer.android.com/studio)


1. Open Android Studio
2. Select **Open** and choose the directory containing this project
3. Allow Android Studio to fix any incompatibilities as it imports the project.
4. Create a file named `.env` in the project directory and set `GEMINI_API_KEY` in that file to your Gemini API key (see `.env.example` for an example). The key is only built into debug builds; release builds use the offline report generator.
5. Run the app on an emulator or physical device

Debug builds start with demo jobs and simulated telemetry. Build with `-PdemoMode=false` to start empty (release builds are empty by default).

Release signing: set `KEYSTORE_PATH`, `STORE_PASSWORD`, `KEY_PASSWORD` (and optionally `KEY_ALIAS`, default `upload`) in the environment.

## What the phone app is for

Field work only, linked to the web app (`kratos0686/Restorationaiv2.-2`), which is the main product. Four tabs: **Jobs**, **Camera**, **Environment**, **Assistant**. Dispatch, the company equipment list, billing, analytics and admin belong in the web app, not here. The phone never states work or conditions nobody logged: with no AI available, the daily note lists the logged data and nothing else.

## Build the debug APK from the command line

Needs a JDK 17+ and the Android SDK (installing Android Studio once gives you both).

```bash
# once: tell Gradle where the SDK is (Android Studio's default location on Linux)
echo "sdk.dir=$HOME/Android/Sdk" > local.properties

# tests + debug APK
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

The APK lands at `app/build/outputs/apk/debug/app-debug.apk`. Install it with
`adb install -r app/build/outputs/apk/debug/app-debug.apk`.

## Photos, meter scan and sync

- **Photos:** open a room on a job, expand **Photos**, tap **Take photo**. Photos are shrunk to 2048 px / 2 MB and kept on the phone.
- **Scan meter:** in **Add reading** or **Moisture reading**, tap **Scan meter** and photograph the meter display. The numbers are filled in for you to check; nothing saves until you tap Save. Reading happens on the phone (ML Kit) and works offline.
- **Sync:** off until a backend address is set. Build with `-PapiBaseUrl=https://your-server/api/` (or `API_BASE_URL=` in `.env`), then tap the cloud line under a job's title to link it to its web project id. Every save is queued and sent when there is a network. See `docs/android-sync-status.md` for what is still stubbed.

## Genkit backend (AI reports and field-log reading)

AI calls go through Genkit flows in `functions/`, deployed as Firebase callable functions. The deployed Gemini key stays in Secret Manager; debug builds may still contain the local debug key. If Firebase isn't configured, the app falls back to the debug key (debug builds) or the offline generator, as before.

Flows: `dailyNarrative` (daily narrative / compliance / billing / analytics reports) and `parseFieldLog` (dictated field log → room, temp/RH, MC reading, tasks).

**One-time setup** (Firebase project `gen-lang-client-0289292847`, see `.firebaserc`):

1. Firebase console → Authentication → Sign-in method → enable **Anonymous** (the functions only accept signed-in callers).
2. Project settings → Your apps → add an Android app with package `com.restorationai.android`. Copy its **App ID**, **Project ID** and **Web API key** into `.env` as `FIREBASE_APP_ID`, `FIREBASE_PROJECT_ID`, `FIREBASE_API_KEY`. No `google-services.json` needed.
3. Deploy (needs the Blaze plan for Cloud Functions + Secret Manager):

```bash
npm i -g firebase-tools && firebase login
cd functions && npm install
firebase functions:secrets:set GEMINI_API_KEY   # paste the key when prompted
npm run deploy
```

**Test flows locally** with the Genkit Developer UI: `cd functions && GEMINI_API_KEY=... npm run genkit:ui`, then open http://localhost:4000.
Traces from deployed flows show up in Firebase console → Genkit.

## Kotlin Multiplatform (desktop, web, iOS, server)

The Android field app is `:app`. Next to it, one Gradle build also holds the Kotlin Multiplatform modules brought over from `android-restoration-AI-`:

| Module | What it is |
| --- | --- |
| `core/` | Pure Kotlin shared by every target, `:app` included: `Psychrometrics` (GPP, dew point) and `EquipmentSizing` |
| `shared/` | Compose Multiplatform UI used by the desktop, web and iOS apps |
| `desktopApp/` | Desktop app (`./gradlew :desktopApp:run`) |
| `webApp/` | Web app (`./gradlew :webApp:wasmJsBrowserDevelopmentRun`, or `jsBrowserDevelopmentRun` for older browsers) |
| `server/` | Ktor server (`./gradlew :server:run`, then `GET /psychrometrics?tempF=72&rh=50`) |
| `iosApp/` | Xcode project for iOS; open it in Xcode on a Mac |

Tests: `./gradlew :core:jvmTest :core:testAndroidHostTest :server:test`. iOS targets only build on macOS.

## Firestore rules

`firestore.rules` (default-deny, verified sign-in, owner checks) and its spec in `docs/firestore/` came from the Dec 23 Firebase setup for project `gen-lang-client-0289292847`. `firebase.json` points at them, but `npm run deploy` in `functions/` still deploys only the functions. Deploying the rules is a separate `firebase deploy --only firestore:rules`.

`firestore/firestore.rules.test.ts` runs the real `firestore.rules` in the Firestore emulator against an offline `demo-` project, so nothing touches the live database: `cd firestore && npm ci && npm test` (needs Java 21+ and Node 22.6+, the first Node with `--experimental-strip-types`). CI runs the same command.
