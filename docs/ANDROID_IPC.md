# Android ↔ Termux HTTP API

The WoL Panel app exposes a narrow Binder API through an exported Android
ContentProvider. Termux invokes it with Android's `content call` command.
The provider validates the Binder caller UID against the installed
`com.termux` package before reading devices or sending a WoL packet.

No TCP listener is opened by the Android app. The Termux Python server is the
only HTTP server and remains bound to loopback by default.

## Binder methods

### List devices

Termux calls provider method `get_devices`. The provider loads devices from
the existing `DeviceStore` and probes them with the existing `Pinger`.
Probes retain the app's Ethernet network selection.

### Wake a device

Termux calls provider method `wake_device` with the exact device name as its
argument. The provider resolves it against `DeviceStore` and invokes the
existing `WakeOnLan.send()` with the stored MAC, broadcast address, and UDP
port. Duplicate names return `ambiguous_device`; unknown names return
`unknown_device`. A successful response means the magic packet was
dispatched, not that the target has completed booting.

The provider returns Base64-encoded JSON in a Bundle field named `response`.
This avoids parsing Android's human-readable Bundle formatting as JSON.

## Browser-facing Termux API

- `GET /api/devices`
- `POST /api/devices/{URL-encoded-device-name}/wake`

The browser-facing contract is unchanged. Termux uses only Python's standard
library; there is no separate device store or duplicate WoL implementation.

## Termux diagnostics

From the repository's `termux/` directory:

```sh
python -c "import server; print(server.android_call('get_devices'))"
```

Open WoL Panel once and make sure Termux is installed under package name
`com.termux`. If the caller is denied, check that the installed app is the
official Termux package and that the provider authority in the APK matches
`content://com.sasas991.wolpanel.termux`.
