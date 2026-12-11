# Android ↔ Termux HTTP API

The WoL Panel app hosts a small HTTP API from a foreground service. The service
starts when the app is opened and remains available after its activity is closed.
On Android 13 and newer, the app requests notification permission so the ongoing
service notification and its **Stop API** action are visible.

The HTTP protocol is carried over an Android abstract UNIX-domain socket named
`com.sasas991.wolpanel.termux`. This is local IPC, not a TCP listener: no port is
opened on Wi-Fi, Ethernet, or loopback. The service checks the connecting process
UID against the installed Termux app UID before processing any request.

## Endpoints

### Health

```http
GET /health
```

Returns `{"ok":true,"service":"wol-panel"}`.

### List devices

```http
GET /devices
```

Example:

```json
{
  "ok": true,
  "devices": [
    { "name": "Desktop PC", "status": "online" },
    { "name": "Home Server", "status": "offline" }
  ]
}
```

The service loads devices from the existing `DeviceStore` and probes them with
the existing `Pinger`. Probes retain the app's Ethernet network selection.

### Wake a device

```http
POST /devices/{URL-encoded-device-name}/wake
```

Example:

```http
POST /devices/Desktop%20PC/wake
```

Success returns HTTP 202:

```json
{
  "ok": true,
  "accepted": true,
  "device": "Desktop PC"
}
```

Only the device name is accepted. The app resolves it against `DeviceStore`
and invokes the existing `WakeOnLan.send()` with the stored MAC, broadcast
address, and UDP port. Duplicate names return HTTP 409; unknown names return
HTTP 404. A successful response means the magic packet was dispatched, not
that the target has completed booting.

## Lifecycle

Opening WoL Panel starts the local API foreground service. Android displays an
ongoing notification while it runs. The notification's **Stop API** action stops
the service. Reopen WoL Panel to start it again.

The service uses the `specialUse` foreground-service type because this local
IPC server is not a data-sync, media, location, or connected-device service.
The Android service is not exported. The abstract socket additionally checks
the peer UID so only the Termux app can call it.
