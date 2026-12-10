# Setup status

English | [日本語](setup-status.ja.md)

The top of [Settings] shows whether everything the app uses is ready. Collapsed,
it shows one line: [All set], [Setup incomplete], or [Checking setup], with the
number of checks passed, such as 4/5. Tap it to see each check. The <!-- icon: settings -->Settings button on
the home screen shows a badge while something needs attention.

The checks depend on each other from top to bottom. When one fails, the ones below
it show [Not available]; fix the first failing one, then pull down to check again.

| Check | Passes when | If it fails |
|---|---|---|
| [Link] | The vSIM is connected. | Check the connection config. Without a vSIM, add one as [Getting started](getting-started.md) describes. While waiting for the server's handshake, server values cannot be read yet. |
| [Group] | The SIM is in a group. | Add the SIM to a group in the console. |
| [Read] | The group's metadata service is on. | Turn on the metadata service in the group settings. |
| [Write] | The metadata service is not read-only. | Turn off read-only for the metadata service in the group settings. |
| [Store] | Harvest Data is on for the group. | Turn on Harvest Data, which stores the data, in the group settings. |

What each check enables:

| Check | Enables |
|---|---|
| [Read] | The sent data list, SIM details, sessions, and group settings |
| [Write] | Changing the name, tags, group, expiry, and termination from the app |
| [Store] | Keeping sent data so that the home screen can list it |

[Store] shows [Cannot be checked] when the metadata service is off and the group
settings cannot be read. Data may still be stored; turning on [Read] makes it
checkable.

The bars next to [Link] show the phone's signal strength.
