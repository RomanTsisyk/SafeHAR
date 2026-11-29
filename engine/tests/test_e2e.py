"""End to end: real mitmdump + addon, a local test server, and a fake app on the event socket.

Plain HTTP only (no certificates needed); TLS is mitmproxy's own, well-tested part.
"""
import base64
import hashlib
import http.client
import json
import os
import shutil
import socket
import subprocess
import sys
import tempfile
import threading
import time
import unittest
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
# TR_MITMDUMP tests another build, e.g. the official standalone one bundled in the installer.
MITMDUMP = os.environ.get("TR_MITMDUMP") or os.path.join(ROOT, ".venv", "bin", "mitmdump")
ADDON = os.path.join(ROOT, "engine", "addon.py")

JWT = "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJ0ZXN0LXVzZXIifQ.c2lnbmF0dXJlLXRlc3Q"
SECRETS = ["Hunter2-Test!", JWT, "jane.tester@example.com", "wsTok_1122", "sess_abc123XYZ"]


def free_port():
    with socket.socket() as s:
        s.bind(("127.0.0.1", 0))
        return s.getsockname()[1]


def ws_frame(payload: bytes, opcode=1, mask=True):
    head = bytes([0x80 | opcode])
    n = len(payload)
    mbit = 0x80 if mask else 0
    if n < 126:
        head += bytes([mbit | n])
    elif n < 65536:
        head += bytes([mbit | 126]) + n.to_bytes(2, "big")
    else:
        head += bytes([mbit | 127]) + n.to_bytes(8, "big")
    if not mask:
        return head + payload
    key = os.urandom(4)
    return head + key + bytes(b ^ key[i % 4] for i, b in enumerate(payload))


def ws_read(sock):
    def exact(n):
        buf = b""
        while len(buf) < n:
            chunk = sock.recv(n - len(buf))
            if not chunk:
                raise EOFError
            buf += chunk
        return buf

    b1, b2 = exact(2)
    n = b2 & 0x7F
    if n == 126:
        n = int.from_bytes(exact(2), "big")
    elif n == 127:
        n = int.from_bytes(exact(8), "big")
    key = exact(4) if b2 & 0x80 else None
    data = exact(n)
    if key:
        data = bytes(b ^ key[i % 4] for i, b in enumerate(data))
    return b1 & 0x0F, data


class Handler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, *a):
        pass

    def _send(self, code, body, ctype="application/json", extra=()):
        data = body if isinstance(body, bytes) else body.encode()
        self.send_response(code)
        self.send_header("Content-Type", ctype)
        self.send_header("Content-Length", str(len(data)))
        for k, v in extra:
            self.send_header(k, v)
        self.end_headers()
        self.wfile.write(data)

    def do_GET(self):
        if self.path.startswith("/ws"):
            key = self.headers["Sec-WebSocket-Key"]
            accept = base64.b64encode(hashlib.sha1((key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").encode()).digest())
            self.send_response(101)
            self.send_header("Upgrade", "websocket")
            self.send_header("Connection", "Upgrade")
            self.send_header("Sec-WebSocket-Accept", accept.decode())
            self.end_headers()
            self.wfile.flush()
            op, data = ws_read(self.connection)
            self.connection.sendall(ws_frame(b'{"token":"wsTok_1122","odds":[2.5,3.1]}', mask=False))
            op, data = ws_read(self.connection)  # close from client
            self.connection.sendall(ws_frame(b"\x03\xe8", opcode=8, mask=False))
            self.close_connection = True
            return
        if self.path.startswith("/live"):
            # Stays open: the client never closes it, like a live odds feed during Stop.
            key = self.headers["Sec-WebSocket-Key"]
            accept = base64.b64encode(hashlib.sha1((key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").encode()).digest())
            self.send_response(101)
            self.send_header("Upgrade", "websocket")
            self.send_header("Connection", "Upgrade")
            self.send_header("Sec-WebSocket-Accept", accept.decode())
            self.end_headers()
            self.wfile.flush()
            ws_read(self.connection)
            self.connection.sendall(ws_frame(b'{"live":1}', mask=False))
            try:
                ws_read(self.connection)
            except (EOFError, OSError):
                pass
            self.close_connection = True
            return
        if self.path == "/big":
            return self._send(200, b"x" * (3 * 1024 * 1024), "text/plain")
        if self.path == "/fail":
            return self._send(503, '{"error":"maintenance"}')
        self._send(200, json.dumps({"user": {"email": "jane.tester@example.com"}, "token": JWT, "balance": 10.5}),
                   extra=[("Set-Cookie", "SESSION=sess_abc123XYZ; HttpOnly")])

    def do_POST(self):
        body = self.rfile.read(int(self.headers.get("Content-Length", 0)))
        self._send(200, json.dumps({"ok": True, "echo": len(body)}))


@unittest.skipUnless(os.path.exists(MITMDUMP), "needs .venv with mitmproxy")
class EngineTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.mkdtemp(prefix="tr-e2e-")
        self.web = ThreadingHTTPServer(("127.0.0.1", 0), Handler)
        threading.Thread(target=self.web.serve_forever, daemon=True).start()
        self.web_port = self.web.server_address[1]
        self.app = socket.socket()
        self.app.bind(("127.0.0.1", 0))
        self.app.listen(1)
        self.app.settimeout(30)
        self.proxy_port = free_port()
        env = dict(os.environ, TR_TOKEN="t0k3n")
        self.proc = subprocess.Popen(
            [MITMDUMP, "-q", "--listen-host", "127.0.0.1", "-p", str(self.proxy_port),
             "--set", "confdir=" + os.path.join(self.tmp, "conf"), "-s", ADDON,
             "--set", "tr_session=" + os.path.join(self.tmp, "session"),
             "--set", "tr_events=%d" % self.app.getsockname()[1],
             "--set", "tr_max_body=1048576"],
            env=env, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
        self.conn, _ = self.app.accept()
        self.reader = self.conn.makefile("r", encoding="utf-8")
        self.events = []

    def tearDown(self):
        if self.proc.poll() is None:
            self.proc.kill()
        self.proc.wait(10)
        if self.proc.stdout:
            self.proc.stdout.close()
        self.reader.close()
        self.conn.close()
        self.app.close()
        self.web.shutdown()
        self.web.server_close()
        shutil.rmtree(self.tmp, ignore_errors=True)

    def next_event(self, kind):
        while True:
            line = self.reader.readline()
            if not line:
                self.fail("event socket closed before %r; got %r" % (kind, [e["t"] for e in self.events]))
            ev = json.loads(line)
            self.events.append(ev)
            if ev["t"] == kind:
                return ev

    def http(self, method, path, body=None, headers=None):
        c = http.client.HTTPConnection("127.0.0.1", self.proxy_port, timeout=10)
        c.request(method, "http://127.0.0.1:%d%s" % (self.web_port, path), body=body, headers=headers or {})
        r = c.getresponse()
        data = r.read()
        c.close()
        return r.status, data

    def websocket(self):
        s = socket.create_connection(("127.0.0.1", self.proxy_port), timeout=10)
        key = base64.b64encode(os.urandom(16)).decode()
        s.sendall(("GET http://127.0.0.1:%d/ws HTTP/1.1\r\nHost: 127.0.0.1:%d\r\nUpgrade: websocket\r\n"
                   "Connection: Upgrade\r\nSec-WebSocket-Key: %s\r\nSec-WebSocket-Version: 13\r\n\r\n"
                   % (self.web_port, self.web_port, key)).encode())
        head = b""
        while b"\r\n\r\n" not in head:
            head += s.recv(1)
        self.assertIn(b" 101 ", head.split(b"\r\n")[0])
        s.sendall(ws_frame(b'{"subscribe":"football","authToken":"wsTok_1122"}'))
        op, data = ws_read(s)
        self.assertIn(b"odds", data)
        s.sendall(ws_frame(b"\x03\xe8", opcode=8))
        try:
            ws_read(s)
        except (EOFError, OSError):
            pass
        s.close()

    def test_record_mask_and_stop(self):
        hello = self.next_event("hello")
        self.assertEqual(hello["token"], "t0k3n")
        ready = self.next_event("ready")
        self.assertTrue(ready["mask"])

        self.assertEqual(self.http("GET", "/api/me?access_token=qtok_5566778899")[0], 200)
        self.assertEqual(self.http("POST", "/api/login", json.dumps({"email": "jane.tester@example.com",
                                                                     "password": "Hunter2-Test!"}),
                                   {"Content-Type": "application/json", "Authorization": "Bearer " + JWT})[0], 200)
        self.assertEqual(self.http("GET", "/fail")[0], 503)
        self.assertEqual(self.http("GET", "/big")[0], 200)
        self.websocket()

        got = [self.next_event("entry") for _ in range(5)]
        by_path = {e["url"].split("127.0.0.1:%d" % self.web_port)[1].split("?")[0]: e for e in got}
        self.assertEqual(set(by_path), {"/api/me", "/api/login", "/fail", "/big", "/ws"})
        self.assertEqual(by_path["/fail"]["status"], 503)
        self.assertEqual(by_path["/ws"]["ws"], 2)  # subscribe, odds (close frames are not messages)
        self.assertIn("REDACTED", by_path["/api/me"]["url"])
        self.assertGreater(by_path["/api/login"]["masked"], 0)

        path = os.path.join(self.tmp, "session", "entries.jsonl")
        with open(path, "rb") as f:
            raw = f.read()
        for ev in got:
            entry = json.loads(raw[ev["off"]:ev["off"] + ev["len"]])
            self.assertIn("request", entry)
        text = raw.decode("utf-8")
        for s in SECRETS + ["qtok_5566778899"]:
            self.assertNotIn(s, text)
        self.assertIn("maintenance", text)  # useful data stays
        big = json.loads(raw[by_path["/big"]["off"]:by_path["/big"]["off"] + by_path["/big"]["len"]])
        self.assertIn("not saved", big["response"]["content"]["comment"])

        self.conn.sendall(b'{"cmd":"stop"}\n')
        done = self.next_event("done")
        self.assertEqual(done["count"], 5)
        self.assertEqual(self.proc.wait(15), 0)

    def test_open_websocket_is_saved_at_stop(self):
        self.next_event("ready")
        s = socket.create_connection(("127.0.0.1", self.proxy_port), timeout=10)
        key = base64.b64encode(os.urandom(16)).decode()
        s.sendall(("GET http://127.0.0.1:%d/live HTTP/1.1\r\nHost: 127.0.0.1:%d\r\nUpgrade: websocket\r\n"
                   "Connection: Upgrade\r\nSec-WebSocket-Key: %s\r\nSec-WebSocket-Version: 13\r\n\r\n"
                   % (self.web_port, self.web_port, key)).encode())
        head = b""
        while b"\r\n\r\n" not in head:
            head += s.recv(1)
        s.sendall(ws_frame(b'{"subscribe":"live"}'))
        self.assertIn(b"live", ws_read(s)[1])
        self.conn.sendall(b'{"cmd":"stop"}\n')  # the socket is still open
        entry = self.next_event("entry")
        self.assertEqual(entry["ws"], 2)
        self.assertEqual(self.next_event("done")["count"], 1)
        with open(os.path.join(self.tmp, "session", "entries.jsonl"), encoding="utf-8") as f:
            saved = [json.loads(line) for line in f]
        self.assertEqual(len(saved), 1, "saved once, not again when the socket closes")
        self.assertIn("still open", saved[0]["comment"])
        s.close()
        self.assertEqual(self.proc.wait(15), 0)

    def test_engine_stops_when_app_disappears(self):
        self.next_event("ready")
        self.conn.shutdown(socket.SHUT_RDWR)
        self.conn.close()
        self.assertEqual(self.proc.wait(15), 0)


if __name__ == "__main__":
    unittest.main()
