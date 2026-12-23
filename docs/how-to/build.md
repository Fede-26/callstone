# Build the app

## Work on the interface

Requirements: Node.js 24 and pnpm.

```bash
pnpm install
pnpm dev
```

The interface opens in a desktop browser, where `src/lib/engine.browser.ts` simulates the radio engine.

Before you open a pull request:

```bash
pnpm check && pnpm lint && pnpm test
```

## Build the APK

Requirements: JDK 21 and the Android SDK, with `ANDROID_HOME` set.

```bash
pnpm build:android
cd android
./gradlew :engine:test :app:lintDebug :app:assembleDebug
```

The APK is `android/app/build/outputs/apk/debug/app-debug.apk`.

The CI workflow runs the same commands on every pull request and keeps the APK for seven days as the artifact `callstone-debug`.
