# Connect a radio

Callstone reaches the radio through a TNC that speaks KISS over TCP. This guide uses [Direwolf](https://github.com/wb2osz/direwolf), which
turns a computer with a sound card into a TNC.

1. Connect the radio to the sound card of the computer, and tune it to the APRS frequency of your country.
2. In `direwolf.conf` set your sound card, your callsign and the port, then start Direwolf:

   ```text
   MYCALL N0CALL
   KISSPORT 8001
   ```

3. Connect the phone to the same network as the computer.
4. In Callstone open **Connections**. Under **Radio**, enter the address of the computer as **TNC address**. A port other than 8001 goes in the
   settings, under **Radio**.
5. Turn on **Receive**. The stations that the radio hears appear on the map and in the list.

To send too, set up the push-to-talk of the radio in Direwolf, then turn on **Transmission** under **Radio**. Your callsign needs no SSID, or
one from 0 to 15. The digipeaters to ask for are in the settings, under **Radio**, **Advanced**.

KISS over TCP has no password: whoever reaches the port can use your radio. Keep it on a network that you trust.
