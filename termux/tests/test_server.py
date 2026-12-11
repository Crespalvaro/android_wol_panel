import json
import unittest
from unittest.mock import MagicMock, patch

import server


class DecodeApiResponseTests(unittest.TestCase):
    def test_decodes_json_response(self):
        expected = {"ok": True, "devices": [{"name": "PC", "status": "online"}]}
        self.assertEqual(server.decode_api_response(json.dumps(expected).encode()), expected)

    def test_rejects_invalid_json(self):
        with self.assertRaises(server.BridgeError):
            server.decode_api_response(b"not-json")

    def test_rejects_unexpected_shape(self):
        with self.assertRaises(server.BridgeError):
            server.decode_api_response(b'{"devices": []}')

    def test_error_status_mapping(self):
        self.assertEqual(server.error_status({"error": "unknown_device"}), 404)
        self.assertEqual(server.error_status({"error": "ambiguous_device"}), 409)
        self.assertEqual(server.error_status({"error": "invalid_device_name"}), 400)
        self.assertEqual(server.error_status({"error": "wake_failed"}), 502)


class AndroidHttpBridgeTests(unittest.TestCase):
    @patch("server.http.client.HTTPConnection")
    def test_get_devices_calls_embedded_http_server(self, connection_type):
        connection = MagicMock()
        connection_type.return_value = connection
        response = MagicMock()
        response.status = 200
        response.read.return_value = b'{"ok":true,"devices":[]}'
        connection.getresponse.return_value = response

        self.assertEqual(server.android_call("get_devices"), {"ok": True, "devices": []})
        connection_type.assert_called_once_with("127.0.0.1", 8767, timeout=30)
        connection.request.assert_called_once_with("GET", "/devices", headers={"Connection": "close"})
        connection.close.assert_called_once()

    @patch("server.http.client.HTTPConnection")
    def test_wake_encodes_device_name_in_http_path(self, connection_type):
        connection = MagicMock()
        connection_type.return_value = connection
        response = MagicMock()
        response.status = 202
        response.read.return_value = b'{"ok":true,"accepted":true,"device":"Living Room PC"}'
        connection.getresponse.return_value = response

        result = server.android_call("wake_device", "Living Room PC")
        self.assertTrue(result["accepted"])
        connection.request.assert_called_once_with(
            "POST", "/devices/Living%20Room%20PC/wake",
            headers={"Connection": "close"}
        )

    def test_rejects_unknown_operation(self):
        with self.assertRaises(server.BridgeError):
            server.android_call("remove_device")


if __name__ == "__main__":
    unittest.main()
