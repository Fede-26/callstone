# APRS support

What the radio engine reads and sends, in `android/engine`.

The base is the [APRS Protocol Reference 1.0.1](https://hamwaves.com/prs/doc/2000.aprs.1.01.pdf), with [reply-acks](http://www.aprs.org/aprs11/replyacks.txt).

## Reports

| Content             | Read as                                                            |
| ------------------- | ------------------------------------------------------------------ |
| Plain position      | Coordinates, symbol, course, speed, altitude, comment              |
| Compressed position | The same                                                           |
| Mic-E               | The same, with the standard status of the operator                 |
| Object, item        | Name, live or removed, position                                    |
| Message             | Addressee, text, number, acknowledgement carried by a reply        |
| Ack, reject         | Addressee, number                                                  |
| Bulletin            | Identifier, text                                                   |
| Status              | Text                                                               |
| Third-party packet  | The packet inside                                                  |
| Anything else       | Raw text, including telemetry, NMEA and weather without a position |

## Sent packets

| Content     | Format                                                                                               |
| ----------- | ---------------------------------------------------------------------------------------------------- |
| Destination | `APZCST`, from the experimental range of the [device list](https://github.com/aprsorg/aprs-deviceid) |
| Path        | `TCPIP*` on APRS-IS. On the radio the one in the settings, `WIDE1-1,WIDE2-1` at first                |
| Position    | Plain, with up to three hidden digits. Course and speed only when exact and moving                   |
| Symbol      | Any one, with a letter or a digit on those of the alternate table. Automatic follows the mode        |
| Message     | Up to 67 bytes of UTF-8, with a number of five digits                                                |
| Ack         | For each numbered message to the callsign of the user                                                |

## Digipeater

Off at first. It works with radio transmission on, never with the microphone.

- It repeats a packet if the next unused entry of the path is `WIDE1-1` or the callsign of the user, and writes that callsign in its place.
- It does not answer to `WIDE2-N`, which is for stations in high places.
- It repeats the same source, destination and data once in 30 seconds, whatever the path.

## Gateway

Off at first. It needs both connections, and a passcode with transmission to APRS-IS on. The rules are those for an [IGate](https://www.aprs-is.net/IGateDetails.aspx).

| Way              | What passes                                                                                                                           |
| ---------------- | ------------------------------------------------------------------------------------------------------------------------------------- |
| Radio to APRS-IS | Every packet, except queries, those of the user, those from the Internet and those with `NOGATE` or `RFONLY` in the path              |
| APRS-IS to radio | Messages, acknowledgements and rejects for a station nearby, and then the next position of who wrote. Only with radio transmission on |

- **Nearby**: the radio heard the station in the last hour, through two digipeaters at most.
- A message stays off the radio if in the last hour its addressee came from the Internet too, or if the radio heard its writer.
- **Limits on the radio**: 6 packets in a minute and 20 in five minutes. The rest is dropped.
- **Path**: `qAR` and the callsign of the user, or `qAO` if the radio only receives. On the radio the packets of others travel as third-party packets.

## Conventions

- **Hidden digits**: a sender can hide up to four digits of its position. The coordinates are then the centre of the area.
- **Time**: the engine uses the moment of reception and skips the time in the packet.
- **0° 0'**: raw text, because devices send it while they wait for a GPS fix.
- **Weather stations**: wind and measurements stay in the comment.
- **Power, antenna and range**: they stay in the comment in plain positions, and are skipped in compressed ones.
- **Frequency**: the interface finds it in the comment, in the status or in the name of an object, with tone and shift, as in the [frequency specification](http://www.aprs.org/info/freqspec.txt). It needs the unit, MHz, except in a name.
- **Text**: UTF-8, or Latin-1 where the bytes are not valid UTF-8.

## Frames

| Protocol | Limits                                                                         |
| -------- | ------------------------------------------------------------------------------ |
| APRS-IS  | TNC2 lines, including Mic-E bytes that are not printable                       |
| AX.25    | UI frames without layer 3, up to eight repeaters, SSID from 0 to 15            |
| KISS     | Data frames up to 2048 bytes, on any port. Commands from the TNC are skipped   |
| AFSK     | Bell 202 at 1200 baud, with an audio cable. Sample rates from 8000 to 48000 Hz |
