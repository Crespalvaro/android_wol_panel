# Android ↔ Termux HTTP API

WoL Panel runs an embedded HTTP server inside an Android foreground service.
It listens only on `127.0.0.1:8767`, so Termux can reach it over the phone's
loopback interface while it is not exposed directly on Wi-Fi or Ethernet.

The Termux Python server is a separate browser-facing HTTP bridge on
`127.0.0.1:8766`. It forwards requests to the Android server using ordinary
HTTP over TCP loopback. No ContentProvider, Binder IPC, Unix socket, or Android
shell command is involved.

## Android endpoints

### Health

```http
GET http://127.0.0.1:8767/health
```

Returns `{"ok":true,"service":"wol-panel"}`.

### List devices

```http
GET http://127.0.0.1:8767/devices
```

The service loads devices from the existing `DeviceStore` and probes them
with the existing `Pinger`. Probes retain the app's Ethernet network
selection.

### Wake a device

```http
POST http://127.0.0.1:8767/devices/{URL-encoded-device-name}/wake
```

The endpoint accepts only the device name. The app resolves it against
`DeviceStore` and invokes the existing `WakeOnLan.send()` with the stored
MAC, broadcast address, and UDP port. Duplicate names return HTTP 409;
unknown names return HTTP 404. A successful response means the magic packet
was dispatched, not that the target has completed booting.

## Lifecycle

Opening WoL Panel starts the embedded HTTP server foreground service.
Android displays an ongoing notification while it runs. The notification's
**Stop API** action stops the service. Reopen WoL Panel to start it again.

## Security boundary

The Android server binds specifically to IPv4 loopback (`127.0.0.1`), not
`0.0.0.0`, Wi-Fi, or Ethernet. This prevents direct access from other
machines on the network. Loopback TCP does not provide Android caller-UID
authentication: other apps running on the same phone may also be able to
connect. The API is intentionally narrow (read device names/status and
request WoL); do not treat loopback binding as per-app authentication.

The Termux browser-facing server defaults to loopback on port 8766. If it is
exposed to the LAN, configure its HTTP Basic authentication token as described
in `termux/README.md`.

## Termux diagnostics

From the repository's `termux/` directory, with WoL Panel open:

```sh
python -c "import server; print(server.android_call('get_devices'))"
```

The Android server uses the existing `DeviceStore`, `Pinger`, and
`WakeOnLan` implementations. Termux has no second device store and does not
implement WoL itself.
