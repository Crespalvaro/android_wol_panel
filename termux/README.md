# Termux WoL Panel bridge

This directory contains the browser-facing HTTP bridge and web UI for the WoL Panel Android app. It is independent of FreeHire, PiGallery2, and other Termux services.

## Requirements

- WoL Panel installed and opened on the phone.
- Termux installed on the same phone.
- Python 3 in Termux.

No pip packages are required.

## Run

From the repository checkout in Termux:

    cd ~/WakeOnLan/android_wol_panel/termux
    python server.py

By default, the Termux server listens on 127.0.0.1:8766. It forwards API
requests over HTTP to the Android app's embedded server at
127.0.0.1:8767. Open WoL Panel first; its foreground service starts the
embedded server and shows an ongoing notification with a **Stop API** action.

The browser-facing Termux server can be made reachable from other devices on
the LAN by setting a strong password token and binding to all interfaces:

    export WOL_SERVER_HOST=0.0.0.0
    export WOL_SERVER_PORT=8766
    export WOL_SERVER_TOKEN='replace-with-a-long-random-secret'
    python server.py

When a token is configured, HTTP Basic authentication is enabled with
username `wol` and the token as the password. The server refuses to bind to a
non-local interface without a token.

## HTTP API

- `GET /api/devices` — returns the registered Android devices and their current status.
- `POST /api/devices/{URL-encoded-device-name}/wake` — asks Android to send a WoL packet for that registered device.

A successful wake request returns HTTP 202: the magic packet was dispatched,
not proof that the target has completed booting.

## Android bridge diagnostics

Open WoL Panel, then run from the `termux/` directory:

    python -c "import server; print(server.android_call('get_devices'))"

The Android embedded server listens on `127.0.0.1:8767`; the Termux bridge
uses the same loopback address. The Android server is not exposed directly
on Wi-Fi or Ethernet. See `docs/ANDROID_IPC.md` for the API and security
boundary.

## Notes

- The Termux server does not store device records, probe hosts, or send WoL packets itself.
- Android API connection failures are returned as HTTP 502.
- Termux port 8766 is separate from the existing services.
- Keep the HTTP Basic token out of Git and shell history where possible.
