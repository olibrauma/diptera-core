# SIM management

English | [日本語](sim.ja.md)

The [vSIM] section of [Settings] manages the selected vSIM through the
metadata service: [Connection config], [Subscriber], and [Session]. Reading
needs [Read] in the [setup status](setup-status.md); changing needs [Write].
Long press a value to copy it.

## The Eject screen

Tap the <!-- icon: eject_fill -->Eject button at the top left of the home screen to open the Eject screen. The Eject
screen is named after pulling the SIM tray out of a phone: while it is open, the vSIM is disconnected, and it connects again when
the screen closes.

The Eject screen shows the vSIM by its name, or by its public key until the name is read, with its SIM ID. To remove it
from the app, use the <!-- icon: delete -->Remove button on its row. To use it again, scan its
QR code.

> [!NOTE]
> Removing a vSIM deletes only its connection config saved on this phone, keys
> included. The SIM in your Soracom account is not terminated, and its status does
> not change.

<!-- slot: vsim-switching -->
<!-- /slot: vsim-switching -->

## Subscriber

| Section | Item | What you can do |
|---|---|---|
| Line | Operator ID, SIM ID | View |
| Line | Details | View the speed class, plan, status, and other details |
| Manage | Name | Rename the SIM |
| Manage | Tags | Add, edit, and delete tags. The key `name` is reserved for the name |
| Manage | Group | View the group and its settings, change the group, or leave it |
| Manage | Termination | Set the expiry and the action on expiry, termination protection, and termination |

### Group

[Group] shows the group ID and the group settings as the metadata service
returns them. [Change group] moves the SIM to another group by its ID;
[Remove from group] takes it out.

> [!WARNING]
> If the SIM leaves the group, or moves to a group whose metadata service is off,
> the phone can no longer manage it. Undoing that requires the console.

### Termination

- [Expiry] sets a date and time, and the [Action on expiry]: do nothing, delete
  session, deactivate, suspend, or terminate.
- [Termination protection] keeps the SIM from being terminated while it is on. It
  cannot be turned on while the action on expiry is terminate.
- [Terminate this SIM] is available only with termination protection off.

> [!WARNING]
> A terminated SIM can never be used again.

## Session

[Session] shows whether the SIM is online, the current session, and recent
sessions. Session information includes the session ID, creation time, VPG ID,
region, the vSIM's IP address, gateways, and DNS. Older sessions may not appear. [Disconnect session] briefly interrupts
the connection.

> [!WARNING]
> Disconnecting a session makes Soracom establish a new one, and the WireGuard
> connection information may change with it: when the SIM starts or stops using a
> VPG, or when a problem occurs on Soracom's side. If it changes, the phone cannot
> connect until you check the new values in the console and update the
> [connection config](connection-config.md) to match.

## Confirmations

Operations that change the SIM ask for confirmation first, labeled by how hard
they are to undo:

| Label | Examples |
|---|---|
| Confirm | Deleting an AllowedIPs destination |
| Caution | Changing the group, disconnecting the session, removing a vSIM from the app |
| Warning | Leaving the group, recreating the key |
| Danger | Terminating the SIM |

## Metadata service

[Settings] > [Security & legal] > [Licenses] links to the metadata service
list, which shows every operation the metadata service exposes for the SIM, with
the descriptions from the Soracom API reference, and can run them. Some operations
do not apply to virtual SIMs and are grouped under [Other].
