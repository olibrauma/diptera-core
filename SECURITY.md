# Security policy

English | [日本語](SECURITY.ja.md)

## Reporting a vulnerability

Please do not report security issues in public issues.

Report them privately through GitHub:
[Report a vulnerability](../../security/advisories/new) on the Security tab of
this repository. Include the steps to reproduce, the version you tested and
what an attacker could do.

You will get a reply within 7 days. Once a fix is released, the report is
published as a security advisory, with credit if you want it.

## Supported versions

Fixes go into the latest release only.

## Scope

In scope:

- The code in this repository (`:engine`, `:ui`, `:app`)
- How the app stores and handles vSIM connection configs, including private keys
- How the app routes traffic through the tunnel and to the metadata service

Out of scope:

- The services the app connects to. Report those to their providers.
- Issues that need a rooted device, or physical access to an unlocked device
- Google Play services and other third-party libraries. Report those upstream,
  unless the way Diptera Core uses them causes the issue.
