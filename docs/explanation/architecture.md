# Architecture

Callstone is a self-contained Android app in two parts.

| Part         | Language           | Place             | Role                              |
| ------------ | ------------------ | ----------------- | --------------------------------- |
| Interface    | Svelte, TypeScript | `src/`            | What the user sees                |
| Radio engine | Kotlin             | `android/engine/` | Connections, packets and messages |

[Capacitor](https://capacitorjs.com/) packages the interface in the APK and shows it in a WebView, so the app opens offline.

## The engine runs in Kotlin

An APRS client receives packets, acknowledges messages and sends beacons while the screen is off. Android restricts a WebView in the background, so this work belongs to native code. The interface shows state and sends requests.

`android/engine` is a plain Kotlin module. Its tests run on a computer.

## The bridge

`EnginePlugin.kt` and `src/lib/engine.ts` are the two sides of the bridge between interface and engine. In a desktop browser, `engine.ts` simulates the engine.

## Data

The app stores its data on the phone. `android:allowBackup` is off, which keeps this data out of cloud backups.
