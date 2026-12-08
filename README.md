# Diptera Core

English | [日本語](README.ja.md)

**A free and open-source IoT test client for Android, with Soracom support.**

Diptera Core turns an Android phone into an IoT device for testing. It
measures location, battery level and temperature, signal strength, acceleration,
and light, and sends them at the interval you set, through a
[Soracom Arc](https://soracom.io/arc/) virtual SIM (vSIM).

Website: [diptera.olibrauma.com/core](https://diptera.olibrauma.com/core/)

User guide: [docs/guide](docs/guide/README.md)

## Features

- **Connect with one scan.** Scan the QR code of an Arc vSIM. With no QR code,
  generate a key pair on the phone and register it.
- **Send it your way.** JSON, CBOR or MessagePack, over UDP, TCP or HTTP, to
  Soracom Unified Endpoint.
- **See what arrived.** The home screen lists the data that reached Soracom
  Harvest Data.
- **Manage the SIM from the phone.** Name, tags, group and sessions, through
  the Soracom Air metadata service.
- **Add device definitions.** Drop in a JSON file to send in another device's
  format ([docs/device-definitions.md](docs/device-definitions.md)).
  Diptera Core ships one definition: this device, with the sensors you choose.

Diptera Core sends only while the app is open.

## Requirements

- Android 8.0 or later, with Google Play services (for the QR scanner)
- A Soracom account with an [Arc](https://soracom.io/arc/) vSIM
- To see sent data and change SIM settings in the app, a group with the
  [Soracom Air Metadata Service](https://docs.soracom.io/en/services/air/metadata-service)
  and [Soracom Harvest Data](https://soracom.io/harvest/) turned on

Data goes to [Soracom Unified Endpoint](https://docs.soracom.io/en/services/unified-endpoint),
which passes it on to Soracom Harvest Data, other Soracom services or your own
server. Soracom usage fees are billed under your agreement with Soracom.

> [!NOTE]
> Diptera Core is developed by Olibrauma, an independent software vendor (ISV).
> It is not provided, approved, or endorsed by the providers of the services it
> supports. Soracom is a trademark of Soracom, Inc.

## Diptera

[Diptera](https://diptera.olibrauma.com/), on Google Play, is an IoT test client
built on Diptera Core. Its Pro upgrade adds up to five saved vSIMs, background
sending, and emulation of three reference devices. Pro is a one-time purchase,
with a 7-day free trial.

## Modules

| Module | Contents |
|---|---|
| `:engine` | Metadata service, tunnel, sensors, sending and storage interfaces |
| `:ui` | Compose screens, navigation, ViewModels and strings |
| `:app` | The Diptera Core app (free features only) |

## Build

```sh
./gradlew assembleDebug
./gradlew testDebugUnitTest
```

## License

GNU GPL version 3 ([LICENSE](LICENSE)), with an additional permission to combine
with Google Play services and ML Kit ([LICENSE-EXCEPTION.md](LICENSE-EXCEPTION.md)).
For the name and icon, see [TRADEMARKS.md](TRADEMARKS.md). To report a security issue, see
[SECURITY.md](SECURITY.md). For contributing, see
[CONTRIBUTING.md](CONTRIBUTING.md).
