# Troubleshooting

English | [日本語](troubleshooting.ja.md)

Start with the [setup status](setup-status.md) at the top of **Settings**: it shows
the first thing to fix. Pull down on any screen to check again.

## Connection

| Message | Cause and what to do |
|---|---|
| **VPN not allowed** / **Connecting requires the VPN permission** | Tap **Allow VPN** on the home screen and allow it. Another VPN app that is always on can block it. |
| **No response (no handshake from the other side)** | The server has not answered. Check that the public key registered in the console matches this device's, and that the phone has a network connection. |
| **Connection config incomplete** | Enter the missing items in [Connection config](connection-config.md). |
| **Disconnected outside the app** | Another app took over the VPN, or it was turned off in Android's settings. Pull down on the home screen to reconnect. |
| **Could not connect the tunnel** / **The tunnel is unstable** | Check the phone's network, then pull down to reconnect. |

## Adding a vSIM

| Message | Cause and what to do |
|---|---|
| **Scan the QR code of a vSIM** | The QR code is not a vSIM connection configuration. Display the vSIM's QR code in the console. |
| **Couldn't read the QR code** | Brighten the screen showing it, and hold the phone steady. |
| **The QR code scanner is getting ready** | The scanner is being downloaded on first use. Wait a moment and try again. |
| **Update Google Play services** | Update Google Play services from Google Play. |
| **You've reached the vSIM limit** | Remove a vSIM from the vSIM menu, then add the new one. |

## Sending

| Message | Cause and what to do |
|---|---|
| **Nothing to send** | No sensor is selected. Select some in **Settings** > **Telemetry** > **Sensors**. |
| **Sending without location** | Location access was denied, so the app sends the other sensors. Allow location access in Android's settings to include it. |
| **Sending needs location access** | Location is the only thing selected, and location access was denied. |
| **Set up the binary parser** | The group's binary parser does not match the format. See [Telemetry](telemetry.md#binary-parser). |

Data arrives but the home screen does not list it: check **Read** and **Store** in
the setup status.

## SIM operations

These messages restate errors from the metadata service:

| Message | What to do |
|---|---|
| The SIM is not in a group | Add the SIM to a group in the console. |
| The metadata service of this group is turned off | Turn it on in the group settings in the console. |
| The metadata service of this group is read-only | Turn off read-only in the group settings in the console. |
| Group ID not found | Check the group ID in the console. |
| Termination protection is on | Turn off termination protection in the console. |
| A virtual SIM does not support this operation | The operation applies only to physical SIMs. |
| An error occurred on the server | Check what you entered and try again later. |
