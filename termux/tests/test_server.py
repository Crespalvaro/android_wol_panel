import base64
import json
import unittest

import server


class DecodeAndroidBundleTests(unittest.TestCase):
    def test_decodes_bundle_payload(self):
        expected = {"ok": True, "devices": [{"name": "PC", "status": "online"}]}
        encoded = base64.b64encode(json.dumps(expected).encode()).decode()
        actual = server.decode_android_bundle(f"Result: Bundle[{{payload={encoded}}}]")
        self.assertEqual(actual, expected)

    def test_rejects_missing_payload(self):
        with self.assertRaises(server.BridgeError):
            server.decode_android_bundle("Result: Bundle[{}]")

    def test_rejects_invalid_json(self):
        encoded = base64.b64encode(b"not-json").decode()
        with self.assertRaises(server.BridgeError):
            server.decode_android_bundle(f"Result: Bundle[{{payload={encoded}}}]")

    def test_error_status_mapping(self):
        self.assertEqual(server.error_status({"error": "unknown_device"}), 404)
        self.assertEqual(server.error_status({"error": "ambiguous_device"}), 400)
        self.assertEqual(server.error_status({"error": "wake_failed"}), 502)


if __name__ == "__main__":
    unittest.main()
