"""HAR entries built from mitmproxy test flows."""
import json
import os
import sys
import unittest

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
sys.path.insert(0, os.path.join(ROOT, "engine"))

from mitmproxy.test import tflow  # noqa: E402
from mitmproxy.websocket import WebSocketMessage  # noqa: E402
from wsproto.frame_protocol import Opcode  # noqa: E402

import entries  # noqa: E402
import redact  # noqa: E402


class EntryTest(unittest.TestCase):
    def setUp(self):
        self.servers = entries.ServerTracker()

    def test_basic_response(self):
        f = tflow.tflow(resp=True)
        e = entries.build_entry(f, self.servers)
        self.assertEqual(e["request"]["method"], "GET")
        self.assertEqual(e["response"]["status"], 200)
        self.assertIn("startedDateTime", e)
        json.dumps(e)  # must be serializable
        row = entries.summary(e)
        self.assertEqual(row["status"], 200)

    def test_connect_time_only_on_first_flow(self):
        f1 = tflow.tflow(resp=True)
        f2 = tflow.tflow(resp=True)
        f2.server_conn = f1.server_conn
        e1 = entries.build_entry(f1, self.servers)
        e2 = entries.build_entry(f2, self.servers)
        self.assertGreaterEqual(e1["timings"]["connect"], 0)
        self.assertEqual(e2["timings"]["connect"], -1)

    def test_failed_flow(self):
        f = tflow.tflow(err=True)
        e = entries.build_entry(f, self.servers)
        self.assertEqual(e["response"]["status"], 0)
        self.assertTrue(e["response"]["_error"])
        self.assertEqual(entries.summary(e)["error"], e["response"]["_error"])
        # HAR 1.2 required fields, also without a response (Chrome DevTools import).
        self.assertEqual(e["response"]["content"], {"size": 0, "mimeType": "x-unknown"})

    def test_large_body_left_out(self):
        f = tflow.tflow(resp=True)
        f.response.set_content(b"x" * 5000)
        f.response.headers["content-type"] = "text/plain"
        e = entries.build_entry(f, self.servers, max_body=1000)
        self.assertEqual(e["response"]["content"]["text"], "")
        self.assertIn("not saved", e["response"]["content"]["comment"])

    def test_streamed_body_marked(self):
        f = tflow.tflow(resp=True)
        f.response.stream = True
        f.response.raw_content = None
        e = entries.build_entry(f, self.servers)
        self.assertIn("streamed", e["response"]["content"]["comment"])

    def test_binary_request_body_is_base64(self):
        f = tflow.tflow(resp=True)
        f.request.method = "POST"
        f.request.headers["content-type"] = "application/x-protobuf"
        f.request.content = bytes(range(256))
        e = entries.build_entry(f, self.servers)
        self.assertEqual(e["request"]["postData"]["_encoding"], "base64")

    def test_json_request_body_masked(self):
        f = tflow.tflow(resp=True)
        f.request.method = "POST"
        f.request.headers["content-type"] = "application/json"
        f.request.content = b'{"username":"tester","password":"Hunter2-Test!","stake":5}'
        e, n = redact.redact_entry(entries.build_entry(f, self.servers))
        text = e["request"]["postData"]["text"]
        self.assertNotIn("Hunter2", text)
        self.assertIn('"stake":5', text)
        self.assertGreaterEqual(n, 2)

    def test_websocket_messages_and_cap(self):
        f = tflow.twebsocketflow()
        f.websocket.messages = [
            WebSocketMessage(Opcode.TEXT, i % 2 == 0, ('{"token":"wsTok_1122","n":%d}' % i).encode())
            for i in range(10)
        ]
        e = entries.build_entry(f, self.servers, max_ws_messages=4)
        self.assertEqual(len(e["_webSocketMessages"]), 4)
        self.assertEqual(e["_webSocketMessagesTruncated"], 10)
        masked, n = redact.redact_entry(e)
        self.assertNotIn("wsTok_1122", json.dumps(masked))
        self.assertEqual(n, 4)
        self.assertEqual(entries.summary(masked)["ws"], 4)

    def test_long_ws_message_masked_before_cut(self):
        # M2: the addon masks first, then cuts. A cut JSON message would no longer parse.
        f = tflow.twebsocketflow()
        msg = '{"fields":[{"name":"password","value":"wsTok_1122"}],"data":"' + "a" * 70000 + '"}'
        f.websocket.messages = [WebSocketMessage(Opcode.TEXT, True, msg.encode())]
        e = entries.build_entry(f, self.servers)
        self.assertEqual(len(e["_webSocketMessages"][0]["data"]), len(msg))  # build_entry does not cut
        masked, n = redact.redact_entry(e)
        entries.limit_ws_data(masked, max_ws_bytes=64 * 1024)
        m = masked["_webSocketMessages"][0]
        self.assertEqual(n, 1)
        self.assertEqual(len(m["data"]), 64 * 1024)
        self.assertGreater(m["_truncated"], 64 * 1024)
        self.assertNotIn("wsTok_1122", json.dumps(masked))

    def test_binary_ws_message_left_out(self):
        f = tflow.twebsocketflow()
        f.websocket.messages = [WebSocketMessage(Opcode.BINARY, True, b'\x00{"token":"wsTok_1122"}')]
        masked, n = redact.redact_entry(entries.build_entry(f, self.servers))
        self.assertEqual(masked["_webSocketMessages"][0]["data"], "")
        self.assertIn("omitted", masked["_webSocketMessages"][0]["comment"])
        self.assertEqual(n, 1)

    def test_multipart_with_photo_masked(self):
        # H1: multipart with a password and a photo was saved complete as base64.
        f = tflow.tflow(resp=True)
        f.request.method = "POST"
        f.request.headers["content-type"] = "multipart/form-data; boundary=b"
        f.request.content = (b'--b\r\nContent-Disposition: form-data; name="password"\r\n\r\nHunter2-Test!\r\n'
                             b'--b\r\nContent-Disposition: form-data; name="f"; filename="a.png"\r\n\r\n'
                             b'\x89PNG\x00\x00\x01PHOTO-BYTES\r\n--b--')
        e = entries.build_entry(f, self.servers)
        self.assertEqual(e["request"]["postData"]["_encoding"], "base64")  # unmasked mode: unchanged
        masked, n = redact.redact_entry(e)
        pd = masked["request"]["postData"]
        self.assertNotIn("_encoding", pd)
        self.assertNotIn("Hunter2", pd["text"])
        self.assertNotIn("PHOTO-BYTES", pd["text"])
        self.assertIn('filename="a.png"', pd["text"])
        self.assertEqual(n, 2)

    def test_protobuf_request_left_out(self):
        f = tflow.tflow(resp=True)
        f.request.method = "POST"
        f.request.headers["content-type"] = "application/x-protobuf"
        f.request.content = bytes(range(256))
        f.response.headers["content-type"] = "application/octet-stream"
        f.response.content = bytes(range(256))
        masked, n = redact.redact_entry(entries.build_entry(f, self.servers))
        self.assertEqual(masked["request"]["postData"]["text"], "")
        self.assertIn("256 bytes", masked["request"]["postData"]["comment"])
        self.assertEqual(masked["response"]["content"]["text"], "")
        self.assertEqual(n, 2)


if __name__ == "__main__":
    unittest.main()
