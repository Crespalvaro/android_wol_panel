# WoL Panel Web UI — Implementation Plan

**Target branch:** `feature/ethernet-network-binding`  
**Repository:** `Crespalvaro/android_wol_panel`

## Progress

- [x] Milestone 1 — Embedded Android HTTP server (implemented and verified on device).
- [x] Milestone 2 — Termux HTTP bridge to Android loopback HTTP API (implemented and manually verified end-to-end).
- [x] Milestone 3 — Web UI implementation committed; browser/device verification pending.
- [x] Milestone 4 — Termux deployment and integration scripts/documentation committed; on-device boot verification pending.

## 1. Goal

Add a small web interface for the existing WoL Panel Android app.

The Android app remains the source of truth for registered devices, their network configuration, and their online status. The web UI must not maintain a second device database or implement Wake-on-LAN itself.

All new Termux server and web UI code lives in a top-level `termux/` directory in this repository. The Termux deployment is independent of FreeHire and the other services already running on the phone.

## 2. Architecture

```text
Browser
  |
  | HTTP: GET devices / POST wake by device name
  v
Termux server (Python, standard library) :8766
  |
  | HTTP over 127.0.0.1
  v
Android embedded HTTP server :8767
  |-- DeviceStore: registered device configuration
  |-- Pinger: online/offline status
  |-- WakeOnLan: sends the magic packet
  |-- EthernetNetwork: selects Ethernet for WoL/probes
```

- **Android app:** starts an embedded HTTP server in a foreground service. It binds only to `127.0.0.1:8767`, and uses the existing `DeviceStore`, `Pinger`, and `WakeOnLan`.
- **Termux server:** provides the browser-facing HTTP API on port 8766 and forwards requests to Android over loopback HTTP. It does not store device records or send WoL packets itself.
- **Web UI:** displays device names/status and sends a wake request for the selected device. It does not maintain device configuration.

The implementation uses Python's standard library only. Do not add a database, web framework, container, or dependency manager.

## 3. API contract

### Browser-facing Termux HTTP API

| Method | Path | Purpose |
|---|---|---|
| `GET` | `/api/devices` | Return registered devices and status |
| `POST` | `/api/devices/{name}/wake` | Request WoL by registered device name |

### Android embedded HTTP API

| Method | Path | Purpose |
|---|---|---|
| `GET` | `/health` | Check Android API service |
| `GET` | `/devices` | Return device names and status |
| `POST` | `/devices/{URL-encoded-name}/wake` | Request WoL by exact device name |

Android listens on `127.0.0.1:8767` only. It is not directly reachable from other devices on the network. Loopback TCP does not authenticate the calling Android UID, so other apps on the same phone may also be able to connect; this is a local-only trust boundary, not per-app authentication.

A successful wake response means the magic packet was dispatched, not that the target has completed booting. Unknown names return 404; duplicate names return 409.

The Termux server defaults to `0.0.0.0:8766` for trusted-LAN access. Authentication is disabled by default and can be enabled with `WOL_SERVER_TOKEN`.

## 4. Repository layout

```text
app/src/main/java/com/sasas991/wolpanel/
  LocalApiService.kt
termux/
  README.md
  server.py
  tests/
    test_server.py
  www/
    index.html
```

## 5. Milestones

### Milestone 1 — Embedded Android HTTP server — Complete and device-verified

- Start an Android foreground service when the app opens.
- Host HTTP endpoints on `127.0.0.1:8767`.
- Implement `GET /devices` using `DeviceStore` and the existing Ethernet-aware `Pinger`.
- Implement `POST /devices/{name}/wake` using the existing `WakeOnLan.send()`.
- Expose a health endpoint and a Stop API notification action.
- Do not use a ContentProvider, Binder IPC, Unix socket, or Android-side TCP listener on external interfaces.

### Milestone 2 — Termux HTTP bridge — Complete and manually verified

- Create `termux/server.py` using Python's standard library.
- Implement `GET /api/devices` and `POST /api/devices/{name}/wake`.
- Forward requests to the Android embedded server over loopback HTTP.
- Serve static files from `termux/www/`.
- Default to `0.0.0.0:8766`; authentication is optional and disabled by default.
- Add unit tests for HTTP forwarding, response decoding, and error mapping.
- Manually verify device listing, successful wake, unknown-device handling, and Android API unavailability.

### Milestone 3 — Web UI — Implemented; runtime verification pending

- Create a responsive `termux/www/index.html`.
- Load devices from `GET /api/devices`.
- Display each device's name and online/offline status.
- Display exactly one Wake button for each device.
- Refresh status every 15 seconds and provide a manual refresh button.
- Show pending/success/error state per wake action.
- Use only the existing Termux API; do not add device state or WoL logic to the browser.

### Milestone 4 — Termux deployment and integration — Scripts/documentation committed

- Add `termux/wol-panel-service` with `start|stop|restart|status|logs` commands, PID validation/recovery, and separate runtime logs.
- Add `termux/boot/start-wol-panel` as a Termux:Boot entry point delegating to the lifecycle manager.
- Document installation into `~/bin` and `~/.termux/boot`.
- Keep existing Termux services and their ports/configuration untouched.
- On-device lifecycle and reboot verification remains pending.

The Termux bridge starts at boot. The Android embedded API is a separate foreground
service currently started when WoL Panel is opened; after a phone reboot, open
WoL Panel before using the web UI.

## 6. Out of scope

- Integrating anything into FreeHire.
- A database or duplicate device store in Termux or the browser.
- A new WoL implementation in Python or JavaScript.
- Editing device configuration from the web UI.
- User accounts, cloud access, or a general-purpose automation system.
- Replacing the Android app's status detection or Ethernet network selection.
