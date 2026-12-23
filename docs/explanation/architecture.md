# Architecture

Callstone is one Android app in two parts, without a server of its own.

| Part         | Language           | Place             | Role                              |
| ------------ | ------------------ | ----------------- | --------------------------------- |
| Interface    | Svelte, TypeScript | `src/`            | What the user sees                |
| Radio engine | Kotlin             | `android/engine/` | Connections, packets and messages |

[Capacitor](https://capacitorjs.com/) packages the interface in the APK and shows it in a WebView. The app therefore opens without a network.

## Why the engine is not in TypeScript

An APRS client must keep receiving, acknowledging messages and sending beacons while the screen is off. Android restricts a WebView in the background, so work that must continue cannot depend on it. The interface only shows state and sends requests.

## Why the engine is a separate module

`android/engine` does not depend on Android. Its tests run on a computer, without a phone or an emulator.

## The bridge

`EnginePlugin.kt` and `src/lib/engine.ts` are the two sides of the only path between the parts. In a desktop browser, `engine.ts` provides a substitute, so the interface can be developed without a phone.

## Data

There is no account, telemetry or automatic backup. `android:allowBackup` is off, so Android does not copy the app's data to a cloud account.
