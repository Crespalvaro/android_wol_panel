# Android ↔ Termux HTTP API

The WoL Panel app hosts a small HTTP API from a foreground service. The service
starts when the app is opened and remains available after its activity is closed.
A persistent notification indicates that it is running; use **Stop API** in the
notification to stop it.

**Bind address:** `127.0.0.1`  
**Port:** `8767`  
**Base URL:** `http://127.0.0.1:8767`

The API binds only to loopback. It is not exposed directly to Wi-Fi or Ethernet
LAN clients. Termux connects over the phone's loopback interface.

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

The service is declared as a `connectedDevice` foreground service because it
provides an active local-network interface for interacting with other devices.
It uses no third-party HTTP server dependency.
