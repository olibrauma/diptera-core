# Device definition files

The devices listed under Device in the telemetry settings are defined as JSON
files in `assets/devices/`. One file is one device, and **adding a file adds a
device.**

Diptera Core ships only This device (`engine/src/main/assets/devices/this_device.json`),
which sends as the phone itself, with the sensors the user chooses. Apps built on
Diptera Core put other definitions, such as ones that emulate products, in their
own `src/main/assets/devices/`. For examples, see This device and the fictional devices
used only in tests (`engine/src/test/devices/`).

Mistakes throw an exception when the file is read. Unknown keys and values are
not ignored. Definitions are read when the app starts, so **a broken definition
keeps the app from starting.** An app that adds devices should check in unit
tests, before shipping, that `DeviceCatalog.parse` reads every definition and
what each device outputs.

Definitions go into the APK, so write where the spec came from and the reasons
for each decision in `docs/devices/<id>.md`.

## Top level

| Key | Required | Contents |
| --- | --- | --- |
| `id` | ○ | Same as the file name. **It is used for saving, so never change it once set.** |
| `order` | ○ | Position in the list. Smaller comes first. **The first device is the default** |
| `choosable` | | If `true`, the categories to send can be chosen on screen. Turning off location also stops the categories that come from a position fix. Defaults to `false`, which sends every category in the definition |
| `name` | ○ | Name shown on screen ([Strings](#strings)). This device is shown by the device's model name instead ("Pixel 8a"), since it sends as the device itself |
| `group` | | Heading the device is listed under when choosing ([Strings](#strings)), such as `{"en": "Emulation", "ja": "エミュレーション"}` for a definition that reproduces a product. How to position a definition is up to the app that adds it. Definitions without one come first, with no heading |
| `formats` | ○ | Formats it can send: `json` `cbor` `msgpack` `binary`. **The first is the default** |
| `protocols` | ○ | Protocols it can use: `udp` `tcp` `http`. **The first is the default** |
| `endpoints` | | Destinations other than the plain Unified Endpoint. Only `http` can be given. Example: `{"http": "example.invalid:8080/path"}` |
| `jsonParser` | | Parser to suggest when sending JSON over UDP or TCP. Defaults to `@json` |
| `hints` | ○ | Descriptions shown on the screen's rows. Keys are categories or `extra` ids ([Strings](#strings)). Write exactly the ones that appear in `fields` |
| `fields` | ○ | JSON fields. **They are output in the order written** |
| `binary` | | Binary layout. Required when, and only when, `formats` includes `binary` |

## `fields` entries

A field with no value is left out, key and all.

| Key | Contents |
| --- | --- |
| `key` | Key name in the body |
| `kind` | Sensor category: `location` `altitude` `speed` `bearing` `fix_time` `accuracy` `battery` `signal` `temperature` `acceleration` `light`. The categories a device has are derived from `kind` |
| `extra` | A field that is not a measured value: `time` (send time) `report_type` (report type). Write exactly one of `kind` and `extra` |
| `whenPresent` | Values that must be present. If any is missing, the field is left out |
| `value` | Value to read ([Values](#values)). Write exactly one of `value` and `const` |
| `const` | Fixed value |
| `fallback` | Value to read when `value` is missing |
| `whenCharging` | Output this value while charging. **It is output even without `value`**, so to leave the field out when there is no battery value, also write `whenPresent` |
| `convert` | Conversion: `abs` (absolute value) `round` (round to an integer) `milli_g` (m/s² to mG) |
| `min` `max` | Clamp to this range. Write both |
| `time` | UNIX time as text: `{"pattern": "HHmmss", "zone": "UTC", "hundredths": true}`. `pattern` is a `SimpleDateFormat` pattern. `hundredths` appends two digits of hundredths of a second |
| `sign` | Sign as text: `["N", "S"]` gives `N` for 0 or more and `S` for negative |

`convert`, `time` and `sign` cannot be combined.

## Values

| Name | Contents |
| --- | --- |
| `lat` `lon` | Latitude, longitude (degrees) |
| `alt` `speed` `bearing` | Altitude (m), speed (m/s), bearing (degrees) |
| `accuracy` | Accuracy radius (m) |
| `fix_time` | Fix time (UNIX time, milliseconds) |
| `battery_percent` | Battery (0 to 100) |
| `battery_step` | Battery (steps 1 to 3) |
| `rs` | Signal (0 to 4) |
| `temp` | Temperature (°C, the battery temperature stands in) |
| `x` `y` `z` | Acceleration (m/s²) |
| `lux` | Illuminance (lx) |
| `report_type` | Report type (0 for periodic) |
| `sent_at` | Send time (UNIX time, milliseconds) |

## `binary` entries

The bytes and the format string to paste into the group's binary parser are made
from the same definition. Entries are written like `fields`, plus the two keys
below (`extra` cannot be used).

| Key | Contents |
| --- | --- |
| `type` | Required. Type in the format string: `int:8` `uint:16:little-endian` `float:64:little-endian` `char:12` and so on. Number sizes are 8, 16, 32 and 64 (`float` is 32 or 64). Big-endian unless stated |
| `default` | Value to use when there is none. Without it, numbers are 0 and text is all zero bytes |

## Strings

`name`, `group` and `hints` are written per language. When there is no string for the
screen's language, English is used, so `en` is required.

```json
{"en": "bat 1 to 3 (-1 while charging)", "ja": "bat 1〜3 (-1 は充電中)"}
```

Put a half-width space between Latin characters and Japanese. Write Soracom in
English and SORACOM in Japanese.

## Changes that need code

A definition file can only combine the categories, values and conversions that
exist. These need code changes:

- Adding a category (one line in `SensorKind` also sets its group on screen; a
  compile error in the `when` in `Labels.kt` points to the display name)
- Reading a new value from the phone (`SensorSnapshot`, `ValueSource`)
- Adding a conversion (`parseShaper` in `DeviceCatalog.kt`)
- Adding a format or protocol (`engine.transport`)
