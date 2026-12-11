# WoL Panel Web UI — Implementation Plan

**Target branch:** `feature/ethernet-network-binding`  
**Repository:** `Crespalvaro/android_wol_panel`

## Progress

- [x] Milestone 1 — Android Binder API through a UID-validated ContentProvider (implementation committed; device runtime verification pending).
- [x] Milestone 2 — Termux HTTP bridge using Android's `content call` command (unit tests added; device runtime verification pending).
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
  | /system/bin/content call (Binder IPC)
  | caller UID verified as com.termux
  v
WoL Panel Android ContentProvider (exported, UID-gated)
  |-- DeviceStore: registered device configuration
  |-- Pinger: online/offline status
  |-- WakeOnLan: sends the magic packet
  |-- EthernetNetwork: selects the Ethernet network for WoL/probes
```

Responsibilities:

- **Android app:** owns device records and performs status checks and WoL using the existing implementation. Its exported provider exposes only two operations and checks the Binder caller UID against the installed Termux app UID.
- **Termux server:** provides the browser-facing HTTP API and forwards requests to the Android provider using the Android `content` command. It does not store device records or send WoL packets itself.
- **Web UI:** displays the device list/status and sends a wake request for the selected device. It does not need its own device configuration store.

The implementation uses Python's standard library only. Do not add a database, web framework, container, or dependency manager.

## 3. API contract

### 3.1 Browser-facing Termux HTTP API

| Method | Path | Purpose |
|---|---|---|
| `GET` | `/api/devices` | Return registered devices and their current status |
| `POST` | `/api/devices/{name}/wake` | Request WoL for the device identified by its registered name |

### 3.2 Android Binder API

The provider authority is `com.sasas991.wolpanel.termux`.

| Provider method | Argument | Purpose |
|---|---|---|
| `get_devices` | none | Return registered device names and online/offline status |
| `wake_device` | exact device name | Request WoL for a registered device |

The provider validates `Binder.getCallingUid()` against the installed `com.termux` package UID before processing either operation. The wake operation accepts only the device name. MAC address, broadcast address, UDP port, and other configuration remain inside the Android app. The provider resolves the exact, case-sensitive name from `DeviceStore` and invokes the existing `WakeOnLan.send()`.

The device-list operation uses the existing `Pinger` implementation, preserving Ethernet-bound probes. Unknown names return `unknown_device`; duplicate names return `ambiguous_device`. A successful wake response means the magic packet was dispatched, not that the target has completed booting.

The provider returns Base64-encoded JSON in a Bundle field named `response`, avoiding parsing Android's human-readable Bundle formatting as JSON. The Android app does not open a TCP port and does not need a foreground service for this IPC.

## 4. Repository layout

```text
app/src/main/java/com/sasas991/wolpanel/
  TermuxBridgeProvider.kt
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

### Milestone 1 — Android Binder API — Implemented

- Expose an Android ContentProvider at `content://com.sasas991.wolpanel.termux`.
- Validate the Binder caller UID against the installed Termux app UID.
- Implement `get_devices` using `DeviceStore` and the existing Ethernet-aware `Pinger`.
- Implement `wake_device` using the existing `WakeOnLan.send()`.
- Return Base64-encoded JSON for reliable `content call` transport.
- No TCP listener, foreground service, device database, or duplicate WoL implementation.

### Milestone 2 — Termux HTTP bridge — Implemented

- Create `termux/server.py` using Python's standard library.
- Implement `GET /api/devices` and `POST /api/devices/{name}/wake`.
- Forward requests through `/system/bin/content call`.
- Serve static files from `termux/www/`.
- Default to loopback on port 8766; require HTTP Basic authentication before binding to a non-local interface.
- Add unit tests for provider response decoding, error mapping, and command arguments.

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
- Verify browser → Termux HTTP → Android Binder provider → existing WoL path.
- Keep existing Termux services and their ports/configuration untouched.

## 6. Out of scope

- Integrating anything into FreeHire.
- A database or duplicate device store in Termux or the browser.
- A new WoL implementation in Python or JavaScript.
- Editing device configuration from the web UI.
- User accounts, cloud access, or a general-purpose automation system.
- Replacing the Android app's status detection or Ethernet network selection.
