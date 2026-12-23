# Callstone

An open-source APRS client for Android, for licensed amateur radio operators.

## Status

Early development. Callstone receives APRS-IS and shows the stations on a map and in a list. It exchanges messages and sends your
position, also with the screen off. It also works with a radio, through a KISS TNC over TCP such as Direwolf. Bluetooth and USB come next.

## Goals

- Live APRS-IS feed with a map, a station list and messages.
- Connection to KISS TNCs over TCP, Bluetooth and USB.
- Settings, messages and history stored on the phone. The app talks directly to the APRS-IS server, the TNCs and the map provider.
- English and Italian.

## Documentation

See [`docs/`](docs/README.md), organised with [Diátaxis](https://diataxis.fr/).

## Before you transmit

You need an amateur radio licence to transmit. Your callsign, position and messages are public on APRS.

Callstone transmits only after you enter your APRS-IS passcode. It sends your position only after you turn that on and choose its
precision. One switch in the settings stops every transmission.

## Licence

GPL-3.0-or-later. See [`LICENSE`](LICENSE), and [`THIRD_PARTY.md`](THIRD_PARTY.md) for the work of others.

APRS is a registered trademark. Callstone is an independent project.
