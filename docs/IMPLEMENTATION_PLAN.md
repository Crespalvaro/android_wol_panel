# WoL Panel Web UI — Implementation Plan

**Target branch:** `feature/ethernet-network-binding`  
**Repository:** `Crespalvaro/android_wol_panel`

## Progress

- [x] Milestone 1 — Android HTTP API over Termux-authenticated local socket (implementation committed; device build/runtime verification remains).
- [x] Milestone 2 — Termux HTTP bridge (updated to use the local socket; runtime verification remains).
- [ ] Milestone 3 — Web UI.
- [ ] Milestone 4 — Termux deployment and integration.

## 1. Goal

Add a small web interface for the existing WoL Panel Android app.

The Android app remains the source of truth for registered devices, their network configuration, and their online status. The web UI must not maintain a second device database or implement Wake-on-LAN itself.

All new Termux server and web UI code lives in a top-level `termux/` directory in this repository. The Termux deployment is independent of FreeHire and the other services already running on the phone.

## 2. Intended architecture

```text
Browser
  |
  | HTTP: GET devices / POST wake by device name
  v
Termux server (Python, standard library)
  |
  | HTTP over Android abstract UNIX-domain socket
  | peer UID checked against com.termux
  v
WoL Panel Android foreground service
  |-- DeviceStore: registered device configuration
  |-- Pinger: online/offline status
  |-- WakeOnLan: sends the magic packet
  |-- EthernetNetwork: selects the Ethernet network for WoL/probes
```

Responsibilities:

- **Android app:** owns device records and performs status checks and WoL using the existing implementation. It hosts a non-exported foreground service and an abstract local socket restricted to the Termux app UID.
- **Termux server:** provides the browser-facing HTTP API and forwards requests to the Android API over the local socket. It does not store device records or send WoL packets itself.
- **Web UI:** displays the device list/status and sends a wake request for the selected device. It does not need its own device configuration store.

The implementation uses Python's standard library only. Do not add a database, web framework, container, or dependency manager.

## 3. API contract

### 3.1 Browser-facing Termux HTTP API

| Method | Path | Purpose |
|---|---|---|
| `GET` | `/api/devices` | Return registered devices and their current status |
| `POST` | `/api/devices/{name}/wake` | Request WoL for the device identified by its registered name |

### 3.2 Android-facing local HTTP API

The Android app starts a foreground service when its main activity opens. The service listens on the Android abstract local socket `com.sasas991.wolpanel.termux`; it does not open a TCP port.

| Method | Path | Purpose |
|---|---|---|
| `GET` | `/health` | Check whether the Android API is running |
| `GET` | `/devices` | Return registered device names and online/offline status |
| `POST` | `/devices/{URL-encoded-name}/wake` | Request WoL for a registered device |

The service checks the socket peer UID against the installed `com.termux` package UID. The wake endpoint accepts only the device name. MAC address, broadcast address, UDP port, and other configuration remain inside the Android app. The service resolves the exact, case-sensitive name from `DeviceStore` and invokes the existing `WakeOnLan.send()`.

The device-list operation uses the existing `Pinger` implementation, preserving Ethernet-bound probes. Unknown names return HTTP 404; duplicate names return HTTP 409. A successful wake response means the magic packet was dispatched, not that the target has completed booting.

The foreground service displays an ongoing notification with a Stop API action. Reopen the Android app to start the service again.

## 4. Repository layout

```text
termux/
  README.md
  server.py
  tests/
    test_server.py
  www/
    index.html
```

Keep the first version intentionally small. Runtime state, logs, PID files, and secrets stay outside tracked source files (or are ignored by Git).

## 5. Milestones

### Milestone 1 — Android local HTTP API — Implemented

- Replaced the exported ContentProvider with a non-exported foreground service.
- Serve HTTP over an Android abstract UNIX-domain socket.
- Restrict socket clients to the Termux app UID using peer credentials.
- Implement `GET /devices` using `DeviceStore` and the existing Ethernet-aware `Pinger`.
- Implement `POST /devices/{name}/wake` using the existing `WakeOnLan.send()`.
- Start the service when the app opens and expose a Stop API notification action.
- No shell commands, extra dependencies, device database, or duplicate WoL implementation.

### Milestone 2 — Termux HTTP bridge — Implemented

- Create `termux/server.py` using Python's standard library.
- Implement `GET /api/devices` and `POST /api/devices/{name}/wake`.
- Forward requests to the Android local socket.
- Serve static files from `termux/www/`.
- Default to loopback on port 8766; require HTTP Basic authentication before binding to a non-local interface.

### Milestone 3 — Web UI

- Create a simple responsive `termux/www/index.html`.
- Load devices from `GET /api/devices`.
- Display each device's name and status.
- Display exactly one Wake button for each device.
- Refresh status periodically and provide a manual refresh affordance.
- Show pending/success/error state per wake action.

### Milestone 4 — Termux deployment and integration

- Add setup, configuration, start/stop, and troubleshooting documentation.
- Add simple start/stop scripts suitable for the existing Termux environment.
- Verify browser → Termux HTTP → Android local HTTP → existing WoL path.
- Keep existing Termux services and their ports/configuration untouched.

## 6. Out of scope

- Integrating anything into FreeHire.
- A database or duplicate device store in Termux or the browser.
- A new WoL implementation in Python or JavaScript.
- Editing device configuration from the web UI.
- User accounts, cloud access, or a general-purpose automation system.
- Replacing the Android app's status detection or Ethernet network selection.
