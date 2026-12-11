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
It forwards API requests over HTTP to the Android app's embedded server at
127.0.0.1:8767. Open WoL Panel first; its foreground service starts the
embedded server and shows an ongoing notification with a **Stop API** action.

LAN access is protected by HTTP Basic authentication. If
`WOL_SERVER_TOKEN` is not set, the server generates a fresh, random password
each time it starts and prints it in the Termux session:

- Username: `wol`
- Password: generated password printed at startup

Open `http://<phone-lan-ip>:8766/` on another device and enter those
credentials. The generated password changes on every server restart. To use
your own stable password, set `WOL_SERVER_TOKEN` before starting the server:

    export WOL_SERVER_TOKEN='replace-with-a-long-random-secret'
    python server.py

To restrict access to the phone itself, override the default bind address:

    export WOL_SERVER_HOST=127.0.0.1
    python server.py

You can also override the port with `WOL_SERVER_PORT` (default: `8766`).
Do not expose this plain-HTTP service to the public internet; use it only on a
trusted local network.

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
- The generated password is not stored; it changes when the server restarts.
