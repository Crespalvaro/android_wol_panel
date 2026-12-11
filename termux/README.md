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

By default, the server listens on 127.0.0.1:8766 and forwards requests to the Android app through an abstract UNIX-domain socket. The Android service verifies the peer UID against the installed Termux app, so other Android apps cannot call the WoL operations through this interface.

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

## Android API lifecycle and diagnostics

Open WoL Panel on the phone to start its local API foreground service. On Android 13 and newer, allow notifications so the ongoing notification and its **Stop API** action are visible. Select **Stop API** in that notification to stop it. Reopen the app to start it again.

Check the Android API from Termux with:

    cd termux
    python -c "import server; print(server.android_call('get_devices'))"

The Android service uses the app's existing DeviceStore, Pinger, and WakeOnLan implementations. Its HTTP API is transported over the abstract local socket `com.sasas991.wolpanel.termux` and accepts connections only from the Termux app UID.

## Notes

- The Termux server does not store device records, probe hosts, or send WoL packets itself.
- Android IPC connection failures are returned as HTTP 502.
- The default Termux port is 8766, separate from the existing services.
- Keep the token out of Git and shell history where possible. For persistent deployment, load it from a private Termux environment/configuration file rather than committing it.
