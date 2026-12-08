# Telemetry

English | [日本語](telemetry.ja.md)

**Settings** > **Telemetry** decides what each record contains, how often it is
sent, and how. Changes take effect from the next record.

## Device

**Device** decides the shape of the data and which formats and protocols are
available. The first entry, shown with the phone's model name, sends as the phone
itself, with the sensors you choose. Tap the info button <!-- icon: info_outline --> next to a device to see a sample of the data it sends.

<!-- slot: devices -->
<!-- /slot: devices -->

## Measurement

### Sensors

**Sensors** lists what each record contains, in three sections:

| Section | Items |
|---|---|
| Device | Battery |
| Environment | Signal, temperature, acceleration, light |
| Positioning | Location, altitude, speed, bearing, fix time, fix accuracy |

Each item shows its key and the range of its values. A few notes:

- **Location** needs location access. With Location turned off on the phone,
  positioning items cannot be selected. If location access is denied when you
  start recording, the app sends without location; if location is all there is to
  send, it does not start.
- **Altitude** and **bearing** may be missing from a fix (for example, bearing
  while stationary).
- **Temperature** is the battery temperature, not the air around the phone.
- **Battery** is sent as -1 while charging. **Signal** is 0 to 4, and -1 when out
  of service.
- Every record also contains the time it was sent. A device may add fixed fields
  that cannot be removed.

### Interval

The time between records, from 10 seconds to 86,400 seconds (24 hours). Enter the
number of seconds; the app shows it in hours, minutes, and seconds.

<!-- slot: exact-interval -->
<!-- /slot: exact-interval -->

## Sending

| Setting | Choices |
|---|---|
| **Format** | JSON, CBOR, or MessagePack (some devices also offer Binary) |
| **Protocol** | UDP, TCP, or HTTP |
| **Endpoint** | Decided by the protocol: Soracom Unified Endpoint (`uni.soracom.io`) |

When a device offers only one format or protocol, it is shown but cannot be
changed.

### Binary parser

Soracom decodes non-JSON data with the group's binary parser. Set it to match the
format and protocol:

| Format and protocol | Binary parser |
|---|---|
| JSON over HTTP | Not needed (turn it off) |
| JSON over UDP or TCP | `@json` |
| CBOR | `@cbor` |
| MessagePack | `@msgpack` |
| Binary | The device's format string, shown in the app |

When the group's setting does not match, the app shows **Set up the binary parser**
below **Sending**, with the string to set. Tap **Copy format** and paste it in the
group settings in the console. If the metadata service is off, the app cannot read
the setting and says so instead.
