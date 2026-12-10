# Getting started

English | [日本語](getting-started.ja.md)

This page takes you from a new vSIM to a working connection. You need a Soracom
account and the app installed on the phone.

## 1. Prepare the vSIM in the console

1. In the Soracom User Console, create an Arc virtual SIM (vSIM).
2. Open the vSIM's connection configuration and display it as a QR code.
3. Add the SIM to a group. In the group's settings, turn on the Soracom Air
   metadata service and Soracom Harvest Data.

The group settings are not needed to connect, but without them the app cannot list
sent data or manage the SIM. [Setup status](setup-status.md) shows what is missing.

## 2. Add the vSIM to the app

1. Open the app. With no vSIM, the home screen shows [Add a vSIM from a QR code].
2. Tap [<!-- icon: qr_code_scanner -->Scan] and point the camera at the QR code from the console.

The first scan can take a moment while the QR code scanner gets ready. If the app
reports [Update Google Play services], update it from Google Play and try again.

Tap the <!-- icon: eject_fill -->Eject button at the top left of the home screen to open the Eject screen. The Eject
screen lists the added vSIM and has [<!-- icon: add -->Add vSIM].
<!-- slot: vsim-count -->
The app holds one vSIM at a time. To use another, remove the current one in the
Eject screen, then add the new one.
<!-- /slot: vsim-count -->

### Without a QR code

If you cannot display a QR code, create the key pair on the phone instead:

1. In the Eject screen, tap the <!-- icon: keyboard_arrow_down -->trailing button at the end of [Add vSIM], then [Create from a key pair].
2. Open [Settings] > [Connection config]. Enter the server endpoint, the server
   public key, and this device's IP address, as shown in the console.
3. Register the client public key shown on the same screen in the console. Long
   press the key to copy it.

See [Connection config](connection-config.md) for each item.

## 3. Allow the VPN

The app connects through Android's VPN. Only the app's own traffic goes through
it; other apps are not affected. The first time, the app explains this and Android
asks for permission. Tap [Continue], then allow it.

If you decline, the home screen shows [Allow VPN]. Tap it to ask again.

## 4. Check the connection

When the vSIM is connected, the home screen is ready to record. Tap the
<!-- icon: settings -->Settings button at the top right to open [Settings]. The setup status is at the top of [Settings]. [All set] means
the vSIM is connected and the group is ready; otherwise, see
[Setup status](setup-status.md).

<!-- slot: vsim-storage -->
## Keep the connection config

> [!WARNING]
> vSIMs are not saved on the phone. When the app is closed, the vSIM is gone and
> must be added again.

A vSIM added from a QR code can be added again by scanning the
same QR code. For a vSIM created from a key pair, export its connection config as a
QR code with [Settings] > [Connection config] > [Export] before closing the app.
The QR code contains the private key; keep it out of sight of others.
<!-- /slot: vsim-storage -->

Next: [Telemetry](telemetry.md) to choose what to send, then
[Recording and sent data](recording.md).
