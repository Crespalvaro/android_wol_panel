import base64
import json
import unittest
from unittest.mock import patch

import server


class DecodeApiResponseTests(unittest.TestCase):
    def test_decodes_base64_json_response(self):
        expected = {"ok": True, "devices": [{"name": "PC", "status": "online"}]}
        encoded = base64.b64encode(json.dumps(expected).encode()).decode()
        self.assertEqual(server.decode_api_response(encoded), expected)

    def test_rejects_invalid_base64_or_json(self):
        with self.assertRaises(server.BridgeError):
            server.decode_api_response("not-json!")

    def test_rejects_unexpected_shape(self):
        encoded = base64.b64encode(b'{"devices": []}').decode()
        with self.assertRaises(server.BridgeError):
            server.decode_api_response(encoded)

    def test_error_status_mapping(self):
        self.assertEqual(server.error_status({"error": "unknown_device"}), 404)
        self.assertEqual(server.error_status({"error": "ambiguous_device"}), 409)
        self.assertEqual(server.error_status({"error": "forbidden"}), 403)
        self.assertEqual(server.error_status({"error": "wake_failed"}), 502)

    @patch("server.subprocess.run")
    def test_android_call_uses_content_provider(self, run):
        payload = {"ok": True, "devices": []}
        encoded = base64.b64encode(json.dumps(payload).encode()).decode()
        run.return_value.stdout = f"Result: Bundle[{{response={encoded}}}]"
        run.return_value.stderr = ""
        run.return_value.returncode = 0
        self.assertEqual(server.android_call("get_devices"), payload)
        args = run.call_args.args[0]
        self.assertEqual(args[:3], [server.CONTENT_COMMAND, "call", "--uri"])
        self.assertIn("content://com.sasas991.wolpanel.termux", args)

    @patch("server.subprocess.run")
    def test_wake_passes_device_name_as_argument(self, run):
        payload = {"ok": True, "accepted": True, "device": "Living Room PC"}
        encoded = base64.b64encode(json.dumps(payload).encode()).decode()
        run.return_value.stdout = f"Result: Bundle[{{response={encoded}}}]"
        run.return_value.stderr = ""
        run.return_value.returncode = 0
        self.assertEqual(server.android_call("wake_device", "Living Room PC"), payload)
        args = run.call_args.args[0]
        self.assertEqual(args[-2:], ["--arg", "Living Room PC"])


if __name__ == "__main__":
    unittest.main()
