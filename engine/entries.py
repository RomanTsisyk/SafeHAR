"""Builds one HAR 1.2 entry per finished flow.

mitmproxy's own SaveHar.flow_entry makes the base entry (same format as `mitmdump --set hardump`).
This module only adds limits and fixes so a long recording stays small:
  - bodies over `max_body` bytes are left out (with a comment), streamed bodies are marked;
  - a binary request body is stored as base64 (`_encoding: "base64"`), not as broken text;
  - WebSocket messages are capped in number here and in size by limit_ws_data (call it after masking,
    so a cut JSON message is still masked as a whole).
It never keeps flows: the caller writes the entry to disk and drops it.
"""
import base64

from mitmproxy.addons.savehar import SaveHar
from mitmproxy.utils import strutils

_SAVEHAR = SaveHar()


class ServerTracker:
    """Remembers which upstream connections were already counted (connect/ssl time goes to the first flow only).

    Stores connection ids, not connection objects, so old connections can be freed.
    """

    def __init__(self):
        self._ids = set()

    def seen_set(self, flow):
        sc = flow.server_conn
        return {sc} if sc is not None and sc.id in self._ids else set()

    def mark(self, flow):
        if flow.server_conn is not None and flow.server_conn.timestamp_tcp_setup:
            self._ids.add(flow.server_conn.id)


def _is_binary(body):
    head = body[:4096]
    if b"\x00" in head:
        return True
    try:
        head.decode("utf-8")
    except UnicodeDecodeError as e:
        if e.start < len(head) - 4:  # not only a character cut at the 4 KB edge
            return True
    return strutils.is_mostly_bin(body)


def _omit(content, size, why):
    content["text"] = ""
    content.pop("encoding", None)
    content["comment"] = why.format(size=size)


def build_entry(flow, servers, max_body=2 * 1024 * 1024, max_ws_messages=5000):
    entry = _SAVEHAR.flow_entry(flow, servers.seen_set(flow))
    servers.mark(flow)
    req = entry["request"]

    # Request body: SaveHar adds postData only for POST/PUT/PATCH and always as text.
    raw = flow.request.raw_content
    if raw:
        mime = flow.request.headers.get("Content-Type", "")
        pd = req.get("postData") or {"mimeType": mime, "params": []}
        try:
            body = flow.request.content
        except ValueError:
            body = raw
        if len(body) > max_body:
            pd["text"] = ""
            pd["comment"] = "Request body not saved: {} bytes.".format(len(body))
        elif _is_binary(body):
            pd["text"] = base64.b64encode(body).decode("ascii")
            pd["_encoding"] = "base64"
        elif "text" not in pd or pd["text"] is None:
            pd["text"] = flow.request.get_text(strict=False) or ""
        req["postData"] = pd
    elif "postData" in req and not req["postData"].get("text"):
        del req["postData"]

    res = flow.response
    if res is not None:
        content = entry["response"]["content"]
        if res.raw_content is None:
            _omit(content, 0, "Body streamed by the proxy (large file), not saved.")
        else:
            if content.get("encoding") != "base64":
                try:
                    body = res.content
                except ValueError:
                    body = res.raw_content
                if body and _is_binary(body):  # SaveHar's check misses some binaries
                    content["text"] = base64.b64encode(body).decode("ascii")
                    content["encoding"] = "base64"
            size = len(content.get("text") or "")
            if size > max_body:
                _omit(content, size, "Body not saved: {size} characters.")
        # SaveHar reports the encoded size; HAR "size" is the decoded length.
        content["size"] = content.get("size", 0) + content.get("compression", 0)
    elif flow.error is not None:
        entry["comment"] = flow.error.msg
    # HAR 1.2 requires content.size and content.mimeType even with no response (strict importers reject the file).
    content = entry["response"].setdefault("content", {})
    content.setdefault("size", 0)
    content.setdefault("mimeType", "x-unknown")

    msgs = entry.get("_webSocketMessages")
    if msgs:
        total = len(msgs)
        if total > max_ws_messages:
            msgs = msgs[:max_ws_messages]
            entry["_webSocketMessagesTruncated"] = total
        entry["_webSocketMessages"] = msgs
    return entry


def limit_ws_data(entry, max_ws_bytes=64 * 1024):
    """Cuts long WebSocket messages. Call after redact.redact_entry: masking needs the whole message."""
    for m in entry.get("_webSocketMessages") or []:
        d = m.get("data")
        if isinstance(d, str) and len(d) > max_ws_bytes:
            m["data"] = d[:max_ws_bytes]
            m["_truncated"] = len(d)
    return entry


def summary(entry):
    """The short row the UI keeps in memory for one entry."""
    req = entry.get("request", {})
    res = entry.get("response", {})
    content = res.get("content") or {}
    return {
        "method": req.get("method", ""),
        "url": req.get("url", ""),
        "status": res.get("status", 0),
        "mime": (content.get("mimeType") or "").split(";")[0].strip(),
        "size": content.get("size", 0) or 0,
        "time": round(entry.get("time", 0) or 0, 1),
        "start": entry.get("startedDateTime", ""),
        "ws": len(entry.get("_webSocketMessages") or []),
        "error": res.get("_error") or "",
    }
