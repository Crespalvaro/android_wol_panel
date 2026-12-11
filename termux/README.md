# Termux WoL Panel bridge

This directory contains the browser-facing HTTP bridge, lifecycle manager, boot entry point, and web UI for the WoL Panel Android app. It is independent of FreeHire, PiGallery2, and other Termux services.

## Requirements

- WoL Panel installed on the phone.
- Termux and Termux:Boot installed.
- Python 3 in Termux.

No pip packages are required.

## Install the lifecycle and boot scripts

From the repository checkout in Termux:

    mkdir -p ~/bin ~/.termux/boot
    cp termux/wol-panel-service ~/bin/wol-panel-service
    cp termux/boot/start-wol-panel ~/.termux/boot/start-wol-panel
    sed -i 's/\r$//' ~/bin/wol-panel-service ~/.termux/boot/start-wol-panel
    chmod 700 ~/bin/wol-panel-service ~/.termux/boot/start-wol-panel

The lifecycle manager expects the checkout at
`~/WakeOnLan/android_wol_panel/termux`. If yours is elsewhere, set
`WOL_PANEL_APP_DIR` to the absolute path of the repository's `termux/`
directory in your shell or in the boot script.

## Manage the bridge

    wol-panel-service start
    wol-panel-service status
    wol-panel-service logs
    wol-panel-service stop
    wol-panel-service restart

The manager runs the Python server in the background with `nohup`, stores
its PID in `~/.wol-panel-runtime/wol-panel.pid`, and writes server logs to
`~/.wol-panel-runtime/logs/wol-panel.log`. Boot output is written to
`~/.wol-panel-runtime/logs/boot.log`. It validates the PID against the
process working directory and command line, recovers a missing/stale PID
file, and stops only the matching WoL Panel server process.

## Automatic startup

Termux:Boot runs `~/.termux/boot/start-wol-panel` after the phone boots.
Install Termux:Boot, open it once, and ensure Android allows Termux and
Termux:Boot to run in the background. The boot entry waits 10 seconds and
delegates startup to the same lifecycle manager used manually.

The Termux bridge starts automatically after boot. The Android app's
embedded API is a separate foreground service started when WoL Panel is
opened; after a phone reboot, open WoL Panel to start that API service before
using the web UI.

## Network defaults

By default, the Termux server listens on **all network interfaces** at port
8766, making the web UI accessible from other devices on the local network.
Authentication is disabled by default, so devices on the trusted LAN can open
the UI directly at `http://<phone-lan-ip>:8766/`.

The bridge forwards API requests over HTTP to the Android app's embedded
server at `127.0.0.1:8767`. The Android server is not exposed directly on
Wi-Fi or Ethernet.

### Optional authentication

To enable HTTP Basic authentication, set a password token before starting
the server:

    export WOL_SERVER_TOKEN='replace-with-a-long-random-secret'
    wol-panel-service restart

The username is `wol` and the token is the password. If no token is set,
authentication remains disabled.

To restrict access to the phone itself, override the default bind address:

    export WOL_SERVER_HOST=127.0.0.1
    wol-panel-service restart

You can also override the port with `WOL_SERVER_PORT` (default: `8766`).
These environment variables are inherited by manually started instances.
For boot startup, put any desired exports in
`~/.termux/boot/start-wol-panel`.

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
uses the same loopback address. See `docs/ANDROID_IPC.md` for the API and
security boundary.

## Notes

- The Termux server does not store device records, probe hosts, or send WoL packets itself.
- Android API connection failures are returned as HTTP 502.
- Termux port 8766 is separate from the existing services.
