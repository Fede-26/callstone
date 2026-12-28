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

`EnginePlugin.kt` and `src/lib/engine.ts` are the two sides of the bridge between interface and engine. In a desktop browser, `engine.browser.ts` simulates the engine.

The interface asks for the changes once a second while it is on the screen.

## Listening with the screen off

`RadioService.kt` is a foreground service with a notification. Its type is `specialUse`, because Android stops `dataSync` services after
6 hours. It opens a new connection when the phone moves to another network.

## Finding a server

`rotate.aprs2.net` stands for many servers run by volunteers. Some are down at times, and some refuse a callsign such as N0CALL.
`AprsIs.kt` leaves a server as soon as it refuses or stays silent, and tries every address before it makes the waits longer.

`Log.kt` keeps the last 500 events of the connections in memory, without the passcode. The user reads and copies them from the settings.

## Stations in the same place

`src/lib/crowd.ts` decides how the map shows stations that hide each other. From afar, symbols that touch become dots. From zoom 10 on, those
that still hide each other open in an arc, each with a line to their place. The places in the arc follow the names, so a new packet does not
move them.

## Internet and radio together

`Engine.kt` has a `Line` for APRS-IS and one for the TNC. Each has its own switch, its own state and its own `Link`, the connection that
retries by itself: `AprsIs.kt` or `Tnc.kt`. What arrives from both ends up in the same stations and conversations.

Messages and positions leave on every line that may transmit. An acknowledgement goes back the way its message came, or on the other line if
that one only receives. The radio transmits only after the user turns it on in the settings.

`Digipeater.kt` and `Gateway.kt` choose what to pass on for others, and `Engine.kt` sends it. Neither repeats everything: a radio channel is shared, and
each copy takes its time from the others. The rules are in the [reference](../reference/aprs-support.md#digipeater).

`Points.kt` repeats the points of the user, removes them at their end, and leaves a name to the station that takes it. `Radio.kt` saves them at each change, so
a removal still leaves after a restart of the app.

`Coverage.kt` finds the packets of the user that a gateway brings back from the radio. During a [test](../reference/aprs-support.md#gateway-test) `Engine.kt` opens
APRS-IS without the passcode, and restores it at the end.

`Tnc.kt` speaks KISS through a `Port`, which carries the bytes: `Tcp` in `Port.kt`, or `Usb.kt` and `Ble.kt` in the app, because they need Android. A quiet
channel is normal, so silence does not close the connection.

`Usb.kt` uses [usb-serial-for-android](https://github.com/mik3y/usb-serial-for-android). It raises DTR, which some TNCs wait for, and leaves
RTS low, because on many cables RTS keys the radio. It skips the AIOC, where DTR alone would transmit. While the port is open the processor
stays awake, to receive with the screen off.

`Ble.kt` searches for the KISS service each time it connects, and accepts only the address that the user chose. Without a choice it accepts only
a paired TNC, because the nearest one could belong to someone else. Android answers each Bluetooth
request with a callback, and `Ble.kt` waits for it, because a `Port` works in steps. A frame leaves in parts as large as the TNC allows, and each
part waits for its confirmation. The processor sleeps between two packets: Bluetooth wakes it up.

`SoundTnc.kt` is a TNC inside the phone, and it is a `Port` as well, so the rest of the engine sees no difference. `Afsk.kt` turns frames into
Bell 202 tones and back at any sample rate from 8000 Hz, without converting the sound first. Eight slicers read the same sound, each with
another balance between the two tones, because radios change it. `SoundTnc` waits for a free channel, keys the radio, and releases it after the
last sample or as soon as anything fails.

`Fx25.kt` adds check bytes around a frame, and repairs the blocks that arrive. The frame inside is an ordinary one, so receivers without FX.25 still read it.
When a block arrives intact its frame shows up twice, and the demodulator drops the second one.

`SoundCard.kt` gives the sound of Android to the modem, from a cable or from the microphone of the phone, as the user chooses. It stops if Android moves
from one to the other. With the microphone Callstone only receives. The
service then has the type `microphone`, with the same limits as `location`. The PTT is a serial line in `Usb.kt`, or the VOX of the radio.
With VOX, `SoundCard.kt` holds the exclusive audio focus while it listens. Android then stops other apps, and mutes notifications because the
same app also records. It takes the focus back every second if another app gets it.

A station has the time when the radio heard it. A packet from the Internet that a gateway repeats on the radio does not count.

## Transmitting

APRS-IS passes packets on only from a user with a valid passcode. `Passcode.kt` encrypts it with a key of the Android Keystore, and
the interface can write it but not read it. Without the passcode, or with its transmission off in the settings, `AprsIs.send` sends nothing.

`Messages.kt` repeats each message until its acknowledgement arrives, with longer and longer waits, and then gives up.

`Beacons.kt` decides when the position leaves:

| Mode    | Place             | When it is automatic                                                                 |
| ------- | ----------------- | ------------------------------------------------------------------------------------ |
| Fixed   | Chosen on the map | Every 30 minutes                                                                     |
| On foot | GPS               | Every 10 minutes after a movement of 100 metres, every 30 otherwise                  |
| By car  | GPS               | SmartBeaconing: every 1 to 20 minutes by speed, and after bends, at least 15 s apart |

The user can also send the position of each mode once. The plan goes on as before.

The user chooses how many digits of the position to hide, for each mode, before the first one leaves. The engine cuts the digits, so the
hidden ones never reach the network. A position with hidden digits has no course and no speed.

On foot and by car the service also has the type `location`, which lets it use the GPS with the screen off. Android grants it only while
the app is on the screen. If Android restarts the service later, the notification asks the user to open Callstone. The app asks the user
to exclude it from battery optimisation, because some phones stop even a foreground service.

## Settings

`src/lib/settings.ts` lists every setting with its type, limits and default. The settings page, its search and the checks on saved values
come from this list. `Radio.kt` stores the settings and reads those that concern the engine.

## Data

The app stores its data on the phone: stations and tracks in a SQLite database, for the number of days the user chooses. Traffic goes to
the APRS-IS server, to the TNC and to [OpenFreeMap](https://openfreemap.org), which provides the maps. `android:allowBackup` is off, which keeps this data out of cloud backups.
