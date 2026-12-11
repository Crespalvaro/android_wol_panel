# Termux WoL Panel bridge

This directory contains the standalone HTTP bridge and web UI for the WoL Panel Android app. It is independent of FreeHire, PiGallery2, and other Termux services.

## Current status

The HTTP bridge is implemented. The browser UI and lifecycle scripts are added in later milestones.

## Requirements

- Termux installed on the Android phone.
- The WoL Panel fork installed, with the Termux IPC provider from milestone 1.
- Python 3 in Termux.

No pip packages are required.

## Run

From the repository checkout in Termux:

    python server.py

By default, the server listens on 127.0.0.1:8766. This is local-only and does not expose the wake endpoint to the LAN.

To make it reachable from other devices on the LAN, set a strong password token and bind to all interfaces:

    export WOL_SERVER_HOST=0.0.0.0
    export WOL_SERVER_PORT=8766
    export WOL_SERVER_TOKEN='replace-with-a-long-random-secret'
    python server.py

When a token is configured, HTTP Basic authentication is enabled with username wol and the token as the password. The browser will prompt for credentials. The server refuses to bind to a non-local interface without a token.

## HTTP API

- GET /api/devices — returns the registered Android devices and their current status.
- POST /api/devices/{URL-encoded-device-name}/wake — asks Android to send a WoL packet for that registered device.

A successful wake request returns HTTP 202: the magic packet was dispatched, not proof that the target has completed booting.

## Notes

- The server invokes Android's content call command. It does not store device records, probe hosts, or send WoL packets itself.
- Android IPC errors are returned as HTTP 502.
- The default port is 8766, separate from the existing services.
- Keep the token out of Git and shell history where possible. For persistent deployment, load it from a private Termux environment/configuration file rather than committing it.
