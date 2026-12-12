# Connection config

English | [日本語](connection-config.ja.md)

[Settings] > [Connection config] shows the configuration the app uses to
connect the selected vSIM. It is the only settings screen that works without a
connection.

| Section | Item | Notes |
|---|---|---|
| Server | Endpoint | The server's `host:port` |
| Server | Public key | The server's public key, in base64 |
| Server | AllowedIPs | Destinations routed through the vSIM connection |
| Client | IP address | This device's address, as `address/prefix length` |
| Client | Public key | This device's public key, to register in the console |
| Export | QR code | The whole configuration as a QR code |

A vSIM added from a QR code has every item filled in. A vSIM created from a key
pair needs the endpoint, the server public key, and the IP address entered by hand,
from the console; until then, the connection shows [Connection config
incomplete].

## AllowedIPs

AllowedIPs lists the destinations whose traffic goes through the vSIM connection;
traffic to other destinations does not. With [Automatic] on, the app uses the
value read from the metadata service, or `100.127.0.0/16` when the metadata
service is off. Turn it off to edit the list by hand: [Add destination] takes a
CIDR such as `100.127.0.0/16`, and each change reconnects.

If the list differs from the server's value, the screen says [AllowedIPs do not
match the server's value]. Turning on [Automatic] makes them match.

## Recreating the key

[Recreate the key] under [Client] creates a new key pair. The app shows the new
public key to copy.

> [!WARNING]
> The phone cannot connect until the new public key is registered in the console.

## Exporting as a QR code

[Export the connection config as a QR code] shows the configuration as a QR code,
for adding the vSIM again or on another device. If it does not scan, tap the QR
code: it turns black on white, and the screen goes to full brightness. Tap it again
to return to normal.

> [!WARNING]
> The QR code contains the private key. Show it only where no one else can see it,
> and hide it when done.
