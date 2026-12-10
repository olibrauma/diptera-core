# User guide

English | [日本語](README.ja.md)

This guide explains how to use the app: connecting a vSIM, choosing what to send,
recording, checking what arrived, and managing the SIM from the phone.

<!-- slot: developers -->
For building the app or adding device definitions, see the [README](../../README.md)
and [device-definitions.md](../device-definitions.md).
<!-- /slot: developers -->

## What the app does

The app turns an Android phone into an IoT device for testing. It measures location,
battery level and temperature, signal strength, acceleration, and light, and sends
them at the interval you set, through a Soracom Arc virtual SIM (vSIM), to Soracom
Unified Endpoint. The home screen lists the data that reached Soracom Harvest Data,
so you can check delivery without leaving the phone.

<!-- slot: about -->
The app sends only while it is open. When you leave it, sending pauses, and it
resumes when you return.
<!-- /slot: about -->

## Requirements

- Android 8.0 or later, with Google Play services for the QR code scanner
- A Soracom account with an Arc vSIM
- To list sent data and to change SIM settings from the app: a group with the
  Soracom Air metadata service and Soracom Harvest Data turned on

> [!WARNING]
> Soracom usage fees are billed under your agreement with Soracom.

## Contents

<!-- slot: pages-start -->
<!-- /slot: pages-start -->
1. [Getting started](getting-started.md): add a vSIM and connect
2. [Setup status](setup-status.md): what the five checks mean and how to complete them
3. [Telemetry](telemetry.md): device, sensors, interval, format, and protocol
4. [Recording and sent data](recording.md): start sending and check what arrived
5. [SIM management](sim.md): name, tags, group, sessions, and termination
6. [Connection config](connection-config.md): server, keys, AllowedIPs, and export
7. [Troubleshooting](troubleshooting.md): messages and what to do
<!-- slot: pages -->
<!-- /slot: pages -->
