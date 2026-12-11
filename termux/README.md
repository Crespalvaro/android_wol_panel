# Termux WoL Panel bridge

This directory contains the standalone HTTP bridge and web UI for the WoL Panel Android app. It is independent of FreeHire, PiGallery2, and other Termux services.

## Requirements

- Termux installed on the Android phone.
- The WoL Panel app installed and opened at least once. Opening it starts its local API foreground service.
- Python 3 in Termux.

No pip packages are required.

## Run

From the repository checkout in Termux:

    python server.py

By default, the server listens on 127.0.0.1:8766 and forwards requests to the Android app at 127.0.0.1:8767. The Android app's API is loopback-only; it is not directly exposed to the LAN.

To make the browser-facing Termux server reachable from other devices on the LAN, set a strong password token and bind to all interfaces:

    export WOL_SERVER_HOST=0.0.0.0
    export WOL_SERVER_PORT=8766
    export WOL_SERVER_TOKEN='replace-with-a-long-random-secret'
    python server.py

When a token is configured, HTTP Basic authentication is enabled with username wol and the token as the password. The server refuses to bind to a non-local interface without a token.

The Android API address can be overridden with WOL_ANDROID_API, but normally remains http://127.0.0.1:8767.

## HTTP API

- GET /api/devices — returns the registered Android devices and their current status.
- POST /api/devices/{URL-encoded-device-name}/wake — asks Android to send a WoL packet for that registered device.

A successful wake request returns HTTP 202: the magic packet was dispatched, not proof that the target has completed booting.

## Android API lifecycle

Open WoL Panel on the phone to start its local API foreground service. The ongoing Android notification shows that the API is active. Select **Stop API** in that notification to stop it. Reopen the app to start it again.

The Android API listens only on 127.0.0.1:8767 and provides GET /health, GET /devices, and POST /devices/{name}/wake. It uses the app's existing DeviceStore, Pinger, and WakeOnLan implementations.

## Notes

- The Termux server does not store device records, probe hosts, or send WoL packets itself.
- Android API connection failures are returned as HTTP 502.
- The default Termux port is 8766, separate from the existing services.
- Keep the token out of Git and shell history where possible. For persistent deployment, load it from a private Termux environment/configuration file rather than committing it.
