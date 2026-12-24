# Callstone

An open-source APRS client for Android, for licensed amateur radio operators. Simple on purpose: few features, each one powerful, on screens that are easy to read.

[<img src="https://raw.githubusercontent.com/ImranR98/Obtainium/main/assets/graphics/badge_obtainium.png" height="54" alt="Get it on Obtainium">](https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/Fede-26/callstone)

<p>
  <img src="docs/images/map.jpg" width="24%" alt="Map with the stations, three of them in the same place on an arc">
  <img src="docs/images/stations.jpg" width="24%" alt="List of stations with distance, time and frequency">
  <img src="docs/images/conversation.jpg" width="24%" alt="Conversation with a delivered message">
  <img src="docs/images/connections.jpg" width="24%" alt="Switches for APRS-IS and for the radio">
</p>

The stations in the pictures are invented.

## The idea

- **Very simple.** The map, the stations, the messages and the connections are one tap away. Few features get in, and the rare options stay under **Advanced**.
- **Powerful where it counts.** The same few screens work with the Internet, a TNC, an audio cable or the microphone of the phone.
- **Clear to read.** Short texts in plain words, one thing per line, and no boxes around them. Stations in the same place open in an arc.

The theme was chosen on purpose to stand apart from the usual vibe-coded apps, even if this is one.

I developed a new set of icons for the APRS symbols, to match the theme. If you prefer the original APRS symbols, choose **Original** in the settings, under
**Appearance**, **APRS symbols**.

## What it does

- Shows the stations around you on a map and in a list, with distance, last packet and radio frequency.
- Exchanges messages and repeats them until the acknowledgement arrives.
- Sends your position, fixed or from the GPS, once or automatically, with the precision you choose. It works with the screen off too.
- Puts points on the map of everyone, such as water or a meeting place, for as long as you choose. You can move them and remove them.
- Tells you whether a gateway [hears your radio](docs/how-to/connect-a-radio.md#check-whether-a-gateway-hears-you).
- Can repeat packets as a fill-in [digipeater](docs/reference/aprs-support.md#digipeater), and pass them between the radio and APRS-IS as a [gateway](docs/reference/aprs-support.md#gateway).
- Uses APRS-IS over the Internet, a radio through a [KISS TNC over TCP, USB or Bluetooth, an audio cable or the microphone of the phone](docs/how-to/connect-a-radio.md), or both together.
- Keeps settings, messages and history on the phone. It talks directly to the APRS-IS server, the TNC and the map provider.
- Speaks English and Italian.

## Status

Early development. The radio connection has been tested with Direwolf over TCP. Over USB and Bluetooth, packets went from a phone to a second radio and back, with the [Pico](https://github.com/Fede-26/pico_tnc) and [ESP32-C3](https://github.com/Fede-26/esp32c3-tnc) TNCs and a radio on a dummy load. The microphone decodes the sound of a radio next to the phone. Nobody has tried an audio cable with a radio, or transmitted on the air.

## Install

Callstone needs Android 8 or later. With [Obtainium](https://github.com/ImranR98/Obtainium) on the phone, tap the badge at the top of this page: it adds Callstone and
brings the updates. Or download the APK from the [releases](https://github.com/Fede-26/callstone/releases).

## Documentation

The pages in [`docs/`](docs/README.md) are organised with [Diátaxis](https://diataxis.fr/).

### [How-to guides](docs/README.md#how-to-guides): do one thing

- [Build the app](docs/how-to/build.md)
- [Connect a radio](docs/how-to/connect-a-radio.md)
- [Add a language](docs/how-to/add-a-language.md)
- [Add a setting](docs/how-to/add-a-setting.md)

### [Reference](docs/README.md#reference): look up a fact

- [APRS support](docs/reference/aprs-support.md)

### [Explanation](docs/README.md#explanation): understand how and why

- [Architecture](docs/explanation/architecture.md)

## Before you transmit

You need an amateur radio licence to transmit. Your callsign, position and messages are public on APRS.

Callstone sends to APRS-IS only after you enter your passcode, and to the radio only after you turn on its transmission. Each has its own
switch in Connections. Callstone sends your position only when you tell it to, and after you choose its precision.

## Licence

GPL-3.0-or-later. See [`LICENSE`](LICENSE), and [`THIRD_PARTY.md`](THIRD_PARTY.md) for the work of others.

APRS is a registered trademark. Callstone is an independent project.
