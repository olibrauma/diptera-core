# Recording and sent data

English | [日本語](recording.ja.md)

## Record

The <!-- icon: adjust -->Record button on the home screen starts and stops sending. Tap the <!-- icon: adjust -->Record button: the
app sends the first record as soon as the sensors have their first values, then
one at each interval, and the button shows the time until the next one, as in [Sends in
00:42]. Tap [<!-- icon: stop_circle -->Stop] on the button to stop. While the vSIM is not connected, nothing is sent;
the interval is kept, and sending continues once it reconnects.

If the app cannot start, it says why: [Nothing to send] when no sensor is
selected, or a request for location access when location is all there is to send.

<!-- slot: background -->
### When you leave the app

Sending continues only while the app is open. When you switch to another app or
turn off the screen, sending pauses; when you return, it resumes without tapping
the <!-- icon: adjust -->Record button again. The vSIM stays connected in the meantime.
<!-- /slot: background -->

## Sent data

Below the record button, the home screen lists the data that reached Harvest Data
for this vSIM, newest first, grouped by date. It loads more as you scroll; pull
down to refresh.

- Each row shows the time and the values as icons. Tap it to expand.
- Switch a record between [Show as icons] and [Show as JSON] to see the stored
  JSON.
- Long press to copy the time or the JSON.

The list needs [Read] and [Store] in the [setup status](setup-status.md).
Without them, the home screen shows what to set up instead. [Nothing sent yet]
means no data has been stored for this vSIM.

> [!NOTE]
> Data sent while Harvest Data is off is not stored, so it is not listed.

Data in other formats is
listed as the binary parser decoded it. See [Telemetry](telemetry.md#binary-parser).
