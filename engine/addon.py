"""SafeHAR engine: a mitmdump addon.

It writes one masked HAR entry per finished flow to <session>/entries.jsonl (one JSON object per line)
and tells the desktop app about each entry over a local TCP connection (JSON lines).
It keeps no flows in memory. The app owns the phone (adb) and writes the final .har file.

Run by the app:
  mitmdump -q --listen-host 127.0.0.1 -p <proxy port> --set confdir=<dir> -s engine/addon.py \
      --set tr_session=<dir> --set tr_events=<app port> [--set tr_mask=false] ...
  with the environment variable TR_TOKEN set to the token the app expects first.
Without tr_events (tests, command line) it prints one line per entry to stdout.

Standard library + mitmproxy only: it must run inside the portable mitmdump.
"""
import asyncio
import json
import os
import socket
import sys
import threading

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

from mitmproxy import ctx, http, tls, version  # noqa: E402

import entries  # noqa: E402
import redact  # noqa: E402

PROTOCOL = 1


def _host_of(data):
    sni = getattr(data.conn, "sni", None) if hasattr(data, "conn") else None
    if not sni and hasattr(data, "client_hello"):
        sni = data.client_hello.sni
    if sni:
        return sni
    addr = data.context.server.address
    return addr[0] if addr else ""


class EventLink:
    """JSON lines to the app; commands back. Closing the app closes the link, which stops the engine."""

    def __init__(self, port, token, on_command, on_closed):
        self._sock = socket.create_connection(("127.0.0.1", port), timeout=5)
        self._sock.settimeout(None)
        self._lock = threading.Lock()
        self._on_command = on_command
        self._on_closed = on_closed
        self.send({"t": "hello", "token": token, "protocol": PROTOCOL})
        threading.Thread(target=self._read, name="tr-commands", daemon=True).start()

    def send(self, obj):
        data = (json.dumps(obj, ensure_ascii=False, separators=(",", ":")) + "\n").encode("utf-8")
        with self._lock:
            try:
                self._sock.sendall(data)
            except OSError:
                pass

    def _read(self):
        f = self._sock.makefile("r", encoding="utf-8")
        try:
            for line in f:
                line = line.strip()
                if line:
                    try:
                        self._on_command(json.loads(line))
                    except ValueError:
                        pass
        except OSError:
            pass
        self._on_closed()

    def close(self):
        try:
            self._sock.close()
        except OSError:
            pass


class SafeHAR:
    def __init__(self):
        self.link = None
        self.out = None
        self.servers = entries.ServerTracker()
        self.rules = None
        self.count = 0
        self.passthrough = set()
        self.learned = set()
        self.loop = None
        self.stopping = False
        self.open_ws = {}  # flow.id -> flow: WebSockets not closed yet

    def load(self, loader):
        loader.add_option("tr_session", str, "", "Folder for entries.jsonl of this recording.")
        loader.add_option("tr_events", int, 0, "Port of the app's event socket on 127.0.0.1 (0 = print to stdout).")
        loader.add_option("tr_mask", bool, True, "Hide private data in every saved entry.")
        loader.add_option("tr_rules", str, "", "JSON file with masking rules {headers, keys, values}.")
        loader.add_option("tr_max_body", int, 2 * 1024 * 1024, "Largest body (bytes) kept in the recording.")
        loader.add_option("tr_passthrough", str, "", "Comma-separated host suffixes that are not decrypted.")
        loader.add_option("tr_learn_passthrough", bool, True,
                          "After the phone rejects the proxy certificate for a host, stop decrypting that host.")

    def configure(self, updated):
        if "tr_rules" in updated:
            self.rules = redact.normalize_rules(self._read_rules(ctx.options.tr_rules))
        if "tr_passthrough" in updated:
            self.passthrough = {h.strip().lower().lstrip(".") for h in ctx.options.tr_passthrough.split(",") if h.strip()}

    @staticmethod
    def _read_rules(path):
        if not path:
            return None
        with open(path, encoding="utf-8") as f:
            return json.load(f)

    # ---------- lifecycle ----------

    def running(self):
        self.loop = asyncio.get_running_loop()
        session = ctx.options.tr_session or os.path.join(os.getcwd(), "session")
        os.makedirs(session, exist_ok=True)
        # Owner-only (0600): the working file holds the same data as the HAR, unmasked when masking is off.
        fd = os.open(os.path.join(session, "entries.jsonl"), os.O_WRONLY | os.O_CREAT | os.O_APPEND, 0o600)
        self.out = os.fdopen(fd, "ab")
        if ctx.options.tr_events:
            self.link = EventLink(ctx.options.tr_events, os.environ.get("TR_TOKEN", ""),
                                  self._command, self._link_closed)
        confdir = os.path.expanduser(ctx.options.confdir)
        self._emit({
            "t": "ready",
            "mitmproxy": version.VERSION,
            "listen": "{}:{}".format(ctx.options.listen_host or "*", ctx.options.listen_port),
            "ca": os.path.join(confdir, "mitmproxy-ca-cert.cer"),
            "entries": os.path.join(session, "entries.jsonl"),
            "mask": ctx.options.tr_mask,
        })

    def done(self):
        # WebSockets still open when the recording stops: save what they sent so far, or it is lost.
        for flow in list(self.open_ws.values()):
            self._save(flow, still_open=True)
        self.open_ws.clear()
        if self.out:
            self.out.flush()
            os.fsync(self.out.fileno())
            self.out.close()
            self.out = None
        self._emit({"t": "done", "count": self.count})
        if self.link:
            self.link.close()

    def _command(self, cmd):
        if cmd.get("cmd") == "stop":
            self._shutdown()

    def _link_closed(self):
        # The app is gone: stop, so the proxy never runs without it.
        self._shutdown()

    def _shutdown(self):
        if self.stopping or self.loop is None:
            return
        self.stopping = True
        self.loop.call_soon_threadsafe(ctx.master.shutdown)

    def _emit(self, obj):
        if self.link:
            self.link.send(obj)
        else:
            print(json.dumps(obj, ensure_ascii=False), flush=True)

    # ---------- flows ----------

    def response(self, flow: http.HTTPFlow):
        if flow.websocket is None:
            self._save(flow)

    def error(self, flow: http.HTTPFlow):
        self.response(flow)

    def websocket_start(self, flow: http.HTTPFlow):
        self.open_ws[flow.id] = flow

    def websocket_end(self, flow: http.HTTPFlow):
        if self.open_ws.pop(flow.id, None) is None and self.stopping:
            return  # already saved by done()
        self._save(flow)

    def _save(self, flow, still_open=False):
        if self.out is None:
            return
        entry = entries.build_entry(flow, self.servers, max_body=ctx.options.tr_max_body)
        if still_open:
            note = "WebSocket still open when the recording stopped: messages up to that moment."
            entry["comment"] = (entry.get("comment", "") + " " + note).strip()
        masked = 0
        if ctx.options.tr_mask:
            entry, masked = redact.redact_entry(entry, self.rules)
        entries.limit_ws_data(entry)  # after masking: a cut JSON message would no longer parse
        line = (json.dumps(entry, ensure_ascii=False, separators=(",", ":")) + "\n").encode("utf-8")
        off = self.out.tell()
        self.out.write(line)
        self.out.flush()
        self.count += 1
        row = entries.summary(entry)
        row.update({
            "t": "entry",
            "id": self.count,
            "off": off,
            "len": len(line),
            "ts": flow.request.timestamp_start,
            "masked": masked,
            "host": flow.request.pretty_host,
        })
        self._emit(row)

    # ---------- TLS ----------

    def _is_passthrough(self, host):
        h = host.lower()
        if h in self.learned:
            return True
        return any(h == s or h.endswith("." + s) for s in self.passthrough)

    def tls_clienthello(self, data: tls.ClientHelloData):
        host = _host_of(data)
        if host and self._is_passthrough(host):
            data.ignore_connection = True

    def tls_failed_client(self, data: tls.TlsData):
        host = _host_of(data)
        learn = bool(host) and ctx.options.tr_learn_passthrough and host.lower() not in self.learned
        if learn:
            self.learned.add(host.lower())
        self._emit({"t": "tls", "side": "phone", "host": host, "reason": data.conn.error or "",
                    "passthrough": host.lower() in self.learned})

    def tls_failed_server(self, data: tls.TlsData):
        self._emit({"t": "tls", "side": "server", "host": _host_of(data), "reason": data.conn.error or ""})


addons = [SafeHAR()]
