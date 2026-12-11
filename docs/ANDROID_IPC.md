# Android ↔ Termux IPC contract

**Provider authority:** `com.sasas991.wolpanel.termux`  
**Caller:** Termux (`com.termux`) only

The Android app exposes a small `ContentProvider.call()` interface. Termux invokes it with Android's `content call` command. The provider returns one Base64-encoded UTF-8 JSON document in the Bundle field named `payload`. Base64 avoids ambiguity from Android's human-readable Bundle formatting.

## Operations

### List registered devices

```sh
content call --uri content://com.sasas991.wolpanel.termux --method get_devices
```

Decoded JSON:

```json
{
  "ok": true,
  "devices": [
    { "name": "Desktop PC", "status": "online" },
    { "name": "Home Server", "status": "offline" }
  ]
}
```

Status values are `online` and `offline`. The provider probes each registered device using the app's existing `Pinger` implementation. Probes run concurrently and retain its Ethernet-network selection.

### Wake a registered device by name

```sh
content call --uri content://com.sasas991.wolpanel.termux --method wake_device --arg "Desktop PC"
```

Decoded success response:

```json
{
  "ok": true,
  "accepted": true,
  "device": "Desktop PC"
}
```

The provider resolves the exact, case-sensitive name from `DeviceStore` and invokes the existing `WakeOnLan.send()` with the stored MAC, broadcast address, and UDP port. Duplicate names are rejected as ambiguous.

A successful response means the magic packet was sent; it does not mean the target has finished waking. The next device-list request reports its observed status.

## Errors

Errors use this shape:

```json
{
  "ok": false,
  "error": "unknown_device",
  "message": "No registered device named 'Missing PC'"
}
```

Possible error codes include `unknown_method`, `invalid_device_name`, `unknown_device`, `ambiguous_device`, `device_list_failed`, and `wake_failed`.

Calls from packages other than `com.termux` are rejected with a `SecurityException`. The provider must be exported so Termux can call it; the package check is therefore enforced inside the provider.

## Termux response parsing

The `content call` output includes a Bundle field similar to:

```text
Result: Bundle[{payload=eyJvayI6dHJ1ZS...}]
```

The server should extract the Base64 value from `payload`, Base64-decode it, then parse the resulting JSON. Treat a missing payload or a non-zero command exit as an IPC failure.
