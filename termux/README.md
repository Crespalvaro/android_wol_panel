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

By default, the Termux server listens on **all network interfaces** at port
8766, making the web UI accessible from other devices on the local network.
Authentication is disabled by default, so devices on the trusted LAN can open
the UI directly at `http://<phone-lan-ip>:8766/`.

The bridge forwards API requests over HTTP to the Android app's embedded
server at `127.0.0.1:8767`. Open WoL Panel first; its foreground service
starts the embedded server and shows an ongoing notification with a
**Stop API** action.

### Optional authentication

To enable HTTP Basic authentication, set a password token before starting
the server:

    export WOL_SERVER_TOKEN='replace-with-a-long-random-secret'
    python server.py

The username is `wol` and the token is the password. If no token is set,
authentication remains disabled.

To restrict access to the phone itself, override the default bind address:

    export WOL_SERVER_HOST=127.0.0.1
    python server.py

You can also override the port with `WOL_SERVER_PORT` (default: `8766`).
This service is intended for a trusted local network. Do not expose its
unauthenticated HTTP port to the public internet.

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
