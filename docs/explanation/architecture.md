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

The interface asks for the changes once a second while it is on the screen.

## Listening with the screen off

`RadioService.kt` is a foreground service with a notification. Its type is `specialUse`, because Android stops `dataSync` services after
6 hours. It opens a new connection when the phone moves to another network.

## Finding a server

`rotate.aprs2.net` stands for many servers run by volunteers. Some are down at times, and some refuse a callsign such as N0CALL.
`AprsIs.kt` leaves a server as soon as it refuses or stays silent, and tries every address before it makes the waits longer.

`Log.kt` keeps the last 500 events of the connections in memory, without the passcode. The user reads and copies them from the settings.

## Settings

`src/lib/settings.ts` lists every setting with its type, limits and default. The settings page, its search and the checks on saved values
come from this list. `Radio.kt` stores the settings and reads those that concern the engine.

## Data

The app stores its data on the phone: stations and tracks in a SQLite database, for the number of days the user chooses. Traffic goes to
the APRS-IS server and to [OpenFreeMap](https://openfreemap.org), which provides the maps. `android:allowBackup` is off, which keeps this data out of cloud backups.
