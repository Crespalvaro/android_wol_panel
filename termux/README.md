# Termux WoL Panel bridge

This directory contains the standalone HTTP bridge and web UI for the WoL Panel Android app. It is independent of FreeHire, PiGallery2, and other Termux services.

## Requirements

- Termux installed on the Android phone under package name `com.termux`.
- The WoL Panel app installed.
- Python 3 in Termux.

No pip packages are required.

## Run

From the repository checkout in Termux:

    python server.py

By default, the server listens on 127.0.0.1:8766 and invokes the Android app through its exported ContentProvider using Binder IPC. The provider verifies the caller UID against the installed Termux app before exposing device status or dispatching a WoL packet. No Android-side TCP port or foreground service is needed.

The browser-facing Termux server can be made reachable from other devices on the LAN by setting a strong password token and binding to all interfaces:

    export WOL_SERVER_HOST=0.0.0.0
    export WOL_SERVER_PORT=8766
    export WOL_SERVER_TOKEN='replace-with-a-long-random-secret'
    python server.py

When a token is configured, HTTP Basic authentication is enabled with username wol and the token as the password. The server refuses to bind to a non-local interface without a token.

## HTTP API

- GET /api/devices — returns the registered Android devices and their current status.
- POST /api/devices/{URL-encoded-device-name}/wake — asks Android to send a WoL packet for that registered device.

A successful wake request returns HTTP 202: the magic packet was dispatched, not proof that the target has completed booting.

## Android IPC diagnostics

Open WoL Panel once to ensure the app is installed and its ContentProvider is registered. Then, from the repository's `termux/` directory, run:

    python -c "import server; print(server.android_call('get_devices'))"

The Android provider uses the app's existing `DeviceStore`, `Pinger`, and `WakeOnLan` implementations. It does not store a second device list or implement WoL itself.

## Notes

- The Termux server does not store device records, probe hosts, or send WoL packets itself.
- Android IPC failures are returned as HTTP 502.
- The default Termux port is 8766, separate from the existing services.
- Keep the token out of Git and shell history where possible. For persistent deployment, load it from a private Termux environment/configuration file rather than committing it.
