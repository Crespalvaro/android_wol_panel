#!/usr/bin/env python3
"""Minimal HTTP bridge between the browser and the WoL Panel Android app."""

from __future__ import annotations

import base64
import hmac
import json
import mimetypes
import os
import sys
import socket
import urllib.parse
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import urlsplit

ANDROID_SOCKET = "\\0com.sasas991.wolpanel.termux"
WWW_DIR = Path(__file__).resolve().parent / "www"
DEFAULT_HOST = "127.0.0.1"
DEFAULT_PORT = 8766
ANDROID_TIMEOUT_SECONDS = 30


class BridgeError(Exception):
    """An Android local-API or response-decoding failure."""


def decode_api_response(body: bytes) -> dict:
    try:
        result = json.loads(body.decode("utf-8"))
    except (UnicodeDecodeError, json.JSONDecodeError) as exc:
        raise BridgeError(f"Invalid Android API response: {exc}") from exc
    if not isinstance(result, dict) or not isinstance(result.get("ok"), bool):
        raise BridgeError("Android API returned an unexpected response")
    return result


def android_call(method: str, arg: str | None = None) -> dict:
    if method == "get_devices":
        path = "/devices"
        http_method = "GET"
    elif method == "wake_device" and arg is not None:
        path = "/devices/" + urllib.parse.quote(arg, safe="") + "/wake"
        http_method = "POST"
    else:
        raise BridgeError("Unsupported Android API operation")

    request = (
        f"{http_method} {path} HTTP/1.1\\r\\n"
        "Host: localhost\\r\\n"
        "Connection: close\\r\\n"
        "Content-Length: 0\\r\\n"
        "\\r\\n"
    ).encode("ascii")
    try:
        with socket.socket(socket.AF_UNIX, socket.SOCK_STREAM) as connection:
            connection.settimeout(ANDROID_TIMEOUT_SECONDS)
            connection.connect(ANDROID_SOCKET)
            connection.sendall(request)
            chunks = []
            while True:
                chunk = connection.recv(4096)
                if not chunk:
                    break
                chunks.append(chunk)
    except (OSError, TimeoutError) as exc:
        raise BridgeError(f"Could not reach Android WoL API socket: {exc}") from exc

    raw = b"".join(chunks)
    headers, separator, body = raw.partition(b"\\r\\n\\r\\n")
    if not separator:
        raise BridgeError("Android API returned an incomplete HTTP response")
    try:
        status_line = headers.split(b"\\r\\n", 1)[0].decode("ascii")
        status = int(status_line.split(" ", 2)[1])
    except (UnicodeDecodeError, IndexError, ValueError) as exc:
        raise BridgeError("Android API returned an invalid HTTP status line") from exc
    payload = decode_api_response(body)
    if status >= 500 and payload.get("ok"):
        raise BridgeError(f"Android API returned HTTP {status}")
    return payload

def error_status(payload: dict) -> int:
    code = payload.get("error")
    if code == "unknown_device":
        return 404
    if code == "ambiguous_device":
        return 409
    if code == "forbidden":
        return 403
    if code in {"invalid_device_name", "unknown_method"}:
        return 400
    return 502


class WolRequestHandler(BaseHTTPRequestHandler):
    server_version = "WolPanelBridge/1.0"

    def log_message(self, fmt: str, *args) -> None:
        sys.stderr.write("%s - %s\n" % (self.address_string(), fmt % args))

    def _authorized(self) -> bool:
        token = self.server.auth_token  # type: ignore[attr-defined]
        if not token:
            return True
        expected = "Basic " + base64.b64encode(f"wol:{token}".encode()).decode()
        supplied = self.headers.get("Authorization", "")
        if supplied and hmac.compare_digest(supplied, expected):
            return True
        self.send_response(401)
        self.send_header("WWW-Authenticate", 'Basic realm="WoL Panel"')
        self.send_header("Content-Length", "0")
        self.end_headers()
        return False

    def _send_json(self, status: int, payload: dict) -> None:
        body = json.dumps(payload, ensure_ascii=False).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self) -> None:
        if not self._authorized():
            return
        path = urlsplit(self.path).path
        if path == "/api/devices":
            try:
                payload = android_call("get_devices")
            except BridgeError as exc:
                self._send_json(502, {"error": "android_api_failed", "message": str(exc)})
                return
            if not payload["ok"]:
                self._send_json(error_status(payload), payload)
                return
            self._send_json(200, {"devices": payload.get("devices", [])})
            return
        self._serve_static(path)

    def do_POST(self) -> None:
        if not self._authorized():
            return
        path = urlsplit(self.path).path
        prefix, suffix = "/api/devices/", "/wake"
        if not (path.startswith(prefix) and path.endswith(suffix)):
            self._send_json(404, {"error": "not_found", "message": "Endpoint not found"})
            return
        encoded_name = path[len(prefix):-len(suffix)]
        if not encoded_name or "/" in encoded_name:
            self._send_json(400, {"error": "invalid_device_name", "message": "A device name is required"})
            return
        name = urllib.parse.unquote(encoded_name)
        if not name.strip():
            self._send_json(400, {"error": "invalid_device_name", "message": "A device name is required"})
            return
        try:
            payload = android_call("wake_device", name)
        except BridgeError as exc:
            self._send_json(502, {"error": "android_api_failed", "message": str(exc)})
            return
        if not payload["ok"]:
            self._send_json(error_status(payload), payload)
            return
        self._send_json(202, {"accepted": True, "device": payload.get("device", name)})

    def _serve_static(self, request_path: str) -> None:
        relative = "index.html" if request_path in {"/", ""} else request_path.lstrip("/")
        candidate = (WWW_DIR / relative).resolve()
        try:
            candidate.relative_to(WWW_DIR.resolve())
        except ValueError:
            self._send_json(403, {"error": "forbidden", "message": "Invalid path"})
            return
        if not candidate.is_file():
            self._send_json(404, {"error": "not_found", "message": "File not found"})
            return
        content = candidate.read_bytes()
        content_type = mimetypes.guess_type(candidate.name)[0] or "application/octet-stream"
        if content_type.startswith("text/") or content_type in {"application/javascript", "application/json"}:
            content_type += "; charset=utf-8"
        self.send_response(200)
        self.send_header("Content-Type", content_type)
        self.send_header("Content-Length", str(len(content)))
        self.send_header("Cache-Control", "no-cache")
        self.end_headers()
        self.wfile.write(content)


def main() -> None:
    host = os.environ.get("WOL_SERVER_HOST", DEFAULT_HOST)
    try:
        port = int(os.environ.get("WOL_SERVER_PORT", str(DEFAULT_PORT)))
    except ValueError as exc:
        raise SystemExit("WOL_SERVER_PORT must be an integer") from exc
    if not 1 <= port <= 65535:
        raise SystemExit("WOL_SERVER_PORT must be between 1 and 65535")
    token = os.environ.get("WOL_SERVER_TOKEN", "")
    if host not in {"127.0.0.1", "localhost", "::1"} and not token:
        raise SystemExit(
            "Refusing to listen on a non-local interface without WOL_SERVER_TOKEN. "
            "Set a strong token to enable LAN access."
        )
    httpd = ThreadingHTTPServer((host, port), WolRequestHandler)
    httpd.auth_token = token  # type: ignore[attr-defined]
    print(f"WoL Panel bridge listening on http://{host}:{port}", flush=True)
    print("Android IPC: Termux-authenticated local socket", flush=True)
    if token:
        print("HTTP Basic authentication enabled (username: wol).", flush=True)
    try:
        httpd.serve_forever()
    except KeyboardInterrupt:
        print("\nStopping WoL Panel bridge.", flush=True)
    finally:
        httpd.server_close()


if __name__ == "__main__":
    main()
