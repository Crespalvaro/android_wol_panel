import json
import unittest

import server


class DecodeApiResponseTests(unittest.TestCase):
    def test_decodes_json_response(self):
        expected = {"ok": True, "devices": [{"name": "PC", "status": "online"}]}
        actual = server.decode_api_response(json.dumps(expected).encode())
        self.assertEqual(actual, expected)

    def test_rejects_invalid_json(self):
        with self.assertRaises(server.BridgeError):
            server.decode_api_response(b"not-json")

    def test_rejects_unexpected_shape(self):
        with self.assertRaises(server.BridgeError):
            server.decode_api_response(b'{"devices": []}')

    def test_error_status_mapping(self):
        self.assertEqual(server.error_status({"error": "unknown_device"}), 404)
        self.assertEqual(server.error_status({"error": "ambiguous_device"}), 409)
        self.assertEqual(server.error_status({"error": "wake_failed"}), 502)


if __name__ == "__main__":
    unittest.main()
