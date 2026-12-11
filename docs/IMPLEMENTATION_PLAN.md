# WoL Panel Web UI — Implementation Plan

**Target branch:** `feature/ethernet-network-binding`  
**Repository:** `Crespalvaro/android_wol_panel`

## Progress

- [x] Milestone 1 — Android IPC interface (implementation committed; device build/runtime verification remains part of end-to-end validation).
- [x] Milestone 2 — Termux HTTP bridge (implementation and unit tests committed; live Android IPC verification remains part of end-to-end validation).
- [ ] Milestone 3 — Web UI.
- [ ] Milestone 4 — Termux deployment and integration.

## 1. Goal

Add a small web interface for the existing WoL Panel Android app.

The Android app remains the source of truth for registered devices, their network configuration, and their online status. The web UI must not maintain a second device database or implement Wake-on-LAN itself.

All new Termux server and web UI code will live in a new top-level `termux/` directory in this repository. The Termux deployment is independent of FreeHire and the other services already running on the phone.

## 2. Intended architecture

```text
Browser
  |
  | HTTP: GET devices / POST wake by device name
  v
Termux server (Python, standard library)
  |
  | Android IPC (explicit requests to the WoL Panel app)
  v
WoL Panel Android app
  |-- DeviceStore: registered device configuration
  |-- Pinger: online/offline status
  |-- WakeOnLan: sends the magic packet
  |-- EthernetNetwork: selects the Ethernet network for WoL/probes
```

Responsibilities:

- **Android app:** owns device records and performs status checks and WoL using the existing implementation.
- **Termux server:** provides the browser-facing HTTP API and translates those requests into Android IPC calls. It does not store device records or send WoL packets itself.
- **Web UI:** displays the device list/status and sends a wake request for the selected device. It does not need its own device configuration store.

The initial implementation should use Python's standard library only. Do not add a database, web framework, container, or dependency manager.

## 3. API contract

### 3.1 Browser-facing Termux HTTP API

| Method | Path | Purpose |
|---|---|---|
| `GET` | `/api/devices` | Return registered devices and their current status |
| `POST` | `/api/devices/{name}/wake` | Request WoL for the device identified by its registered name |

Example device-list response:

```json
{
  "devices": [
    {
      "name": "Desktop PC",
      "status": "online"
    },
    {
      "name": "Home Server",
      "status": "offline"
    }
  ]
}
```

Example wake response:

```json
{
  "accepted": true,
  "device": "Desktop PC"
}
```

Requirements:

- Device names are treated as identifiers for this minimal API; URL path segments must be decoded safely.
- Return clear HTTP errors for unknown devices, invalid requests, and Android IPC failures.
- A successful wake response means the command was accepted/dispatched. It does **not** claim that the target computer has completed booting.
- Serve the web UI and API from the same origin to avoid unnecessary CORS configuration.

### 3.2 Android-facing operations

The Android app must expose two operations to the Termux process:

1. **Get devices:** return each registered device's name and current online/offline status.
2. **Wake device:** accept a device name, resolve it against the app's registered devices, and invoke the existing WoL implementation for that device.

The wake operation must accept only the device name. MAC address, broadcast address, UDP port, and other device configuration remain inside the Android app.

The implementation should use an explicit Android IPC component rather than adding a second WoL implementation. The IPC contract must support returning structured data for the device-list operation as well as acknowledging wake requests. Validate the chosen request/response mechanism with a small end-to-end spike before building the HTTP layer.

Status should be obtained using the app's existing TCP probe logic and Ethernet-aware network selection. Do not duplicate that logic in Python.

## 4. Repository layout

Add a new top-level directory:

```text
termux/
  README.md             # Termux installation, configuration and operation
  server.py             # Small HTTP server and Android IPC bridge
  config.example.json   # Example non-secret configuration
  www/
    index.html          # Self-contained web UI
  scripts/
    start.sh            # Start the standalone service
    stop.sh             # Stop the standalone service
```

Keep the first version intentionally small. Add files only when implementation demonstrates a concrete need. Runtime state, logs, PID files, and secrets must stay outside the tracked source files (or be ignored by Git).

## 5. Milestones

### Milestone 1 — Android IPC interface <badge>Complete</badge>

**Scope**

- Add an Android component that Termux can invoke explicitly.
- Implement the device-list operation using the existing `DeviceStore` and status-probe code.
- Implement the wake operation using a device name, resolving the matching registered device inside the app.
- Call the existing `WakeOnLan.send()`; preserve the current Ethernet-bound socket behavior.
- Define structured success/error responses for both operations.
- Restrict access to the IPC interface to the intended local bridge as far as the Android platform permits; do not embed a reusable secret in source code.

**Acceptance criteria**

- Termux can request the device list and receive device names plus online/offline status.
- Termux can request WoL by device name without supplying network configuration.
- Unknown device names produce a clear error and do not send a packet.
- The existing Android UI, device persistence, Ethernet binding, and WoL behavior remain unchanged.

### Milestone 2 — Termux HTTP bridge <badge>Complete</badge>

**Scope**

- Create `termux/server.py` using Python's standard library.
- Implement `GET /api/devices` and `POST /api/devices/{name}/wake`.
- Translate each HTTP request into the corresponding Android IPC operation.
- Serve static files from `termux/www/`.
- Add minimal configuration for bind address and port. Use a dedicated port that does not conflict with the existing Termux services.
- Keep the server independent of FreeHire, PiGallery2, and the existing Python HTTP server.
- Default to loopback; require HTTP Basic authentication (configured through `WOL_SERVER_TOKEN`) before binding to a non-local interface.

**Acceptance criteria**

- The API returns the Android app's current device list and statuses.
- A wake request containing only a device name reaches the Android app.
- Android IPC errors and unknown devices are translated into useful HTTP responses.
- No device database or WoL packet-sending code exists in the Termux server.
- LAN binding is refused unless a password token is configured; the token is not stored in the repository.

### Milestone 3 — Web UI

**Scope**

- Create a simple responsive `termux/www/index.html`.
- Load devices from `GET /api/devices`.
- Display each device's name and status.
- Display exactly one Wake button for each device.
- The button calls `POST /api/devices/{name}/wake`.
- Refresh device status periodically and provide a manual refresh affordance.
- Show a clear pending/success/error state for each wake action and prevent accidental repeated clicks while a request is pending.

**Acceptance criteria**

- The page shows the devices registered in the Android app, not a separately maintained list.
- Status shown in the page comes from the Android app through the Termux API.
- Each device has one wake action.
- The page works when served by the Termux server and requires no frontend build tooling or external assets.

### Milestone 4 — Termux deployment and integration

**Scope**

- Add the Termux README with setup, configuration, start/stop, and troubleshooting instructions.
- Add simple start/stop scripts suitable for the existing Termux environment.
- Keep logs and runtime files separate from the source tree where practical.
- Verify the full browser → Termux HTTP → Android IPC → existing WoL path.

**Acceptance criteria**

- The new service can be started and stopped independently.
- Existing Termux services and their ports/configuration are untouched.
- The browser can retrieve device statuses and wake a selected device.
- A wake request is reported as dispatched, while actual device availability is confirmed by subsequent status refreshes.

## 6. Out of scope for the first version

- Integrating anything into FreeHire.
- A database or duplicate device store in Termux or the browser.
- A new WoL implementation in Python or JavaScript.
- Editing device configuration from the web UI.
- User accounts, multi-user access, remote cloud access, or a general-purpose automation system.
- Replacing the existing Android app's status detection or Ethernet network selection.

## 7. Implementation order

Complete and verify the milestones in order:

1. Android IPC contract and device-list/wake operations.
2. Termux HTTP bridge and API tests.
3. Static web UI.
4. Termux deployment documentation and end-to-end verification.

Do not start the UI against mocked or duplicated device data once the Android interface is available. The integration should use the real registered devices and status returned by the Android app.
