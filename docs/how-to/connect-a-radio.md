# Connect a radio

Callstone reaches the radio through a TNC that speaks KISS, over TCP, USB or Bluetooth, or with an audio cable and the modem in the app.

## Over TCP

This part uses [Direwolf](https://github.com/wb2osz/direwolf), which
turns a computer with a sound card into a TNC.

1. Connect the radio to the sound card of the computer, and tune it to the APRS frequency of your country.
2. In `direwolf.conf` set your sound card, your callsign and the port, then start Direwolf:

   ```text
   MYCALL N0CALL
   KISSPORT 8001
   ```

3. Connect the phone to the same network as the computer.
4. In Callstone open **Connections**. Under **Radio**, leave **Radio connection** on **Network** and enter the address of the computer as **TNC address**. A port other than 8001 goes in the
   settings, under **Radio**.
5. Turn on **Receive**. The stations that the radio hears appear on the map and in the list.

KISS over TCP has no password: whoever reaches the port can use your radio. Keep it on a network that you trust.

## Over USB

It is made for TNCs that look like a serial port, with a USB port of their own or with an FTDI, CP210x, CH34x or
Prolific chip. The phone must support USB host, also called OTG.

1. Set the TNC to KISS mode. With [pico_tnc](https://github.com/Fede-26/pico_tnc), connect GPIO 16 to GND. [esp32c3-tnc](https://github.com/Fede-26/esp32c3-tnc) needs nothing.
2. Connect the TNC to the phone with an OTG adapter.
3. In Callstone open **Connections**. Under **Radio**, set **Radio connection** to **USB**.
4. Turn on **Receive** and allow Callstone to use the device. Android asks again each time you plug the cable in.

If the TNC has a serial port of its own behind the USB chip, set its speed in the settings, under **Radio**, **Advanced**, **USB speed**.

An AIOC is a sound card, not a TNC. Use it as in the next part.

## Pass packets on for others

First turn on **Transmission** under **Radio** and check that others hear you. Leave the phone powered and near the radio.

- **Digipeater**: turn it on only where the other digipeaters do not hear well, such as in a valley. Where they do, it only fills the channel.
- **Gateway**: it needs **Receive** and **Transmission** on for APRS-IS too. With radio transmission off it still passes to APRS-IS what the radio hears.

A station that transmits by itself has its own rules in many countries. Check those of your licence.

The [reference](../reference/aprs-support.md#digipeater) lists what passes.

## Over Bluetooth

It is made for Bluetooth Low Energy TNCs, such as [esp32c3-tnc](https://github.com/Fede-26/esp32c3-tnc), with the
[KISS profile](https://github.com/hessu/aprs-specs/blob/master/BLE-KISS-API.md) that several TNCs and apps share. TNCs with classic Bluetooth do
not work.

1. Turn on the TNC, and Bluetooth on the phone.
2. In Callstone open **Connections**. Under **Radio**, set **Radio connection** to **Bluetooth**.
3. Tap **Choose the TNC** and allow Callstone to find nearby devices. Before Android 12, allow the exact position instead and turn on the location
   of the phone: Android needs both to search. Callstone does not read the position for this.
4. Choose your TNC in the list. **Search again** repeats the search, and **Disconnect** leaves the TNC in use.
5. If Android asks for a code, enter the one on the display of the TNC. It asks only the first time.

Callstone connects only to the TNC that you chose, and again when it comes back near. Most TNCs
accept one phone at a time.

## With an audio cable

This connection is experimental. The phone does the work of the TNC: 1200 baud AFSK, the packet radio of VHF. It uses a sound card on USB, such as
an AIOC, or a cable in the headset socket. It uses the cable only, never the microphone and the speaker of
the phone.

1. Open the squelch and turn off the battery saving of the radio.
2. Connect the cable. In Callstone open **Connections**. Under **Radio**, set **Radio connection** to **Audio cable**.
3. Turn on **Receive** and allow the microphone: Android asks for it for any sound that comes in.
4. Set the volume of the radio until **Sound from the radio** says **Good**.

To transmit, choose what keys the radio in **Push-to-talk**:

| Choice | Use                                                              |
| ------ | ---------------------------------------------------------------- |
| DTR    | DTR goes up and RTS stays low, as an AIOC needs                  |
| RTS    | RTS goes up and DTR stays low, as many serial cables need        |
| VOX    | The radio transmits when it hears sound. Turn on its VOX as well |

With VOX the radio transmits every sound of the phone. While Callstone listens, it silences notifications and stops the other apps that play
sound. Android does not let it stop calls, alarms and key sounds: turn on airplane mode, and a Do not disturb mode that silences alarms too.

If the start of the packets is lost, raise **Transmit delay** in the settings, under **Radio**.

Set **Transmit level** and the media volume of the phone while another station listens: too much sound is the usual reason why nobody decodes
you. **Sample rate** is automatic. Try another one if the sound card has problems with it.

**Error correction (FX.25)** makes your packets survive more noise. It also makes them longer. Stations without FX.25 still read them.

## With the microphone of the phone

Callstone can also hear the radio through the air, without a cable. It only receives. This connection is experimental.

1. Open the squelch of the radio, or set it low, and place the phone next to its speaker, in a quiet room.
2. In **Connections**, under **Radio**, set **Radio connection** to **Phone microphone**.
3. Turn on **Receive** and allow the microphone.
4. Set the volume of the radio until **Sound from the radio** says **Good**.

Unplug headsets: Android could use their microphone. The sound stays in the phone, and Callstone does not save it. A cable decodes more packets.

## Check what arrives

In **Connections** open **Packets** and choose **Radio**. Each packet that the radio decodes appears there as it arrived, repeated ones
too. Those that leave from Callstone are marked as sent.

## Check whether a gateway hears you

1. In **Connections**, under **Radio**, turn on **Transmission**, then **Gateway test**. It lets Callstone connect to APRS-IS for the test, even if APRS-IS is off.
2. Press **Test**. The radio transmits a short text without your position, and Callstone looks for it on APRS-IS.
3. Read the answer: the callsign of the gateway, or no answer after a minute.

With no answer, try again from a higher place. During the test APRS-IS only receives.

## Transmit

Set up the push-to-talk of the radio in Direwolf, on the TNC or in Callstone, then turn on **Transmission** under **Radio**. Your callsign needs no SSID, or
one from 0 to 15. The digipeaters to ask for are in the settings, under **Radio**, **Advanced**.
