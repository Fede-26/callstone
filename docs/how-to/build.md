# Build the app

## Work on the interface

You need Node.js 24 and pnpm. An Android SDK is not necessary.

```bash
pnpm install
pnpm dev
```

The interface opens in a desktop browser. There is no radio engine there: a small substitute in `src/lib/engine.ts` answers in its place.

Before you open a pull request:

```bash
pnpm check && pnpm lint && pnpm test
```

## Build the APK

You also need JDK 21 and the Android SDK, with `ANDROID_HOME` set.

```bash
pnpm build:android
cd android
./gradlew :engine:test :app:lintDebug :app:assembleDebug
```

The APK is `android/app/build/outputs/apk/debug/app-debug.apk`.

Without a local SDK, open a pull request: the CI workflow runs the same commands and keeps the APK for seven days as the artifact `callstone-debug`.
