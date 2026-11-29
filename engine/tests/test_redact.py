"""redact.py must mask exactly what the viewer's core.js masks.

Runs core.js (Node) and redact.py on the viewer's fixtures and compares every entry.
Needs Node and the fixtures: (cd viewer && node test/make-fixtures.js).
"""
import base64
import json
import os
import shutil
import subprocess
import sys
import time
import unittest

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
sys.path.insert(0, os.path.join(ROOT, "engine"))

import redact  # noqa: E402

FIX = os.path.join(ROOT, "viewer", "test", "fixtures")
CORE = os.path.join(ROOT, "viewer", "src", "core.js")

JS = r"""
const core = require(process.argv[1]);
const har = JSON.parse(require('fs').readFileSync(process.argv[2], 'utf8'));
const out = har.log.entries.map(e => core.redactEntry(e));
process.stdout.write(JSON.stringify({rules: core.DEFAULT_RULES, out}));
"""


def node_redact(path):
    res = subprocess.run(["node", "-e", JS, CORE, path], capture_output=True, text=True, check=True)
    return json.loads(res.stdout)


def normalize(entry):
    """Parse JSON texts so a re-serialized body equals the original one."""

    def norm_text(holder, key):
        if isinstance(holder, dict) and isinstance(holder.get(key), str):
            try:
                holder[key] = {"__json__": json.loads(holder[key])}
            except ValueError:
                pass

    e = json.loads(json.dumps(entry))
    norm_text(e.get("request", {}).get("postData"), "text")
    norm_text(e.get("response", {}).get("content"), "text")
    for m in e.get("_webSocketMessages") or []:
        norm_text(m, "data")
    return e


@unittest.skipUnless(shutil.which("node") and os.path.isdir(FIX), "needs node and viewer fixtures")
class ParityTest(unittest.TestCase):
    def test_same_default_rules(self):
        js = node_redact(os.path.join(FIX, "sample-proxy.har"))["rules"]
        self.assertEqual(js, redact.DEFAULT_RULES)

    def check_file(self, name):
        path = os.path.join(FIX, name)
        with open(path, encoding="utf-8") as f:
            har = json.load(f)
        js = node_redact(path)["out"]
        self.assertEqual(len(js), len(har["log"]["entries"]))
        for i, (src, ref) in enumerate(zip(har["log"]["entries"], js)):
            py_entry, py_count = redact.redact_entry(src)
            with self.subTest(file=name, entry=i, url=src["request"]["url"][:80]):
                self.assertEqual(py_count, ref["count"])
                self.assertEqual(normalize(py_entry), normalize(ref["entry"]))

    def test_proxy_fixture(self):
        self.check_file("sample-proxy.har")

    def test_chucker_fixture(self):
        self.check_file("sample-chucker.har")

    def test_edge_fixture(self):
        self.check_file("sample-edge.har")

    def test_no_secret_survives(self):
        with open(os.path.join(FIX, "secrets.json"), encoding="utf-8") as f:
            secrets = json.load(f)
        for name in ("sample-proxy.har", "sample-chucker.har", "sample-edge.har"):
            with open(os.path.join(FIX, name), encoding="utf-8") as f:
                har = json.load(f)
            text = json.dumps([redact.redact_entry(e)[0] for e in har["log"]["entries"]], ensure_ascii=False)
            for key, value in secrets.items():
                with self.subTest(file=name, secret=key):
                    self.assertNotIn(value, text)


class UnitTest(unittest.TestCase):
    def test_key_words(self):
        self.assertTrue(redact.key_matches("accessToken", ["token"]))
        self.assertTrue(redact.key_matches("first_name", ["firstname"]))
        self.assertTrue(redact.key_matches("SESSIONID", ["sessionid"]))
        self.assertFalse(redact.key_matches("tokenizerVersion", ["token"]))

    def test_luhn_card_only(self):
        self.assertEqual(redact.redact_string("card 4111 1111 1111 1111"), "card [REDACTED]")
        self.assertEqual(redact.redact_string("id 4111111111111112"), "id 4111111111111112")

    def test_unmasked_json_keeps_text(self):
        text = '{ "odds": 2.50, "market": "1x2" }'
        self.assertIs(redact.redact_body_text(text, "application/json", redact.normalize_rules(), redact.Counter()), text)


R = redact.normalize_rules()


def body(text, mime=""):
    return redact.redact_body_text(text, mime, R, redact.Counter())


def url(u):
    return redact.redact_url(u, R, redact.Counter())


def header(name, value):
    return redact.redact_headers([{"name": name, "value": value}], R, redact.Counter())[0]["value"]


def b64(data):
    return base64.b64encode(data).decode("ascii")


class RuleNamesTest(unittest.TestCase):
    """H2: key and header names that were missing."""

    def test_new_keys(self):
        for k in ("otp", "verificationCode", "credentials", "credential", "signature", "privateKey",
                  "cvv2", "securityCode", "pass", "passcode", "nonce", "hmac", "clientKey", "givenName",
                  "familyName", "accountNumber", "sortCode", "iban", "deviceId", "device_id", "sig", "jsessionid"):
            self.assertTrue(redact.key_matches(k, R["keys"]), k)

    def test_whole_key_rules_keep_compound_names(self):
        for k in ("countryCode", "statusCode", "errorCode", "currencyCode", "passThrough", "passCount", "key",
                  "sortKey", "lat", "lng", "ip", "eventId"):
            self.assertFalse(redact.key_matches(k, R["keys"]), k)
        # "code" in JSON is mostly an API error code: it stays visible. In a URL or a form it is an OAuth/OTP code.
        out = json.loads(body('{"countryCode":"GB","statusCode":200,"errorCode":"E1","code":0,"msg":"ok"}'))
        self.assertEqual(out, {"countryCode": "GB", "statusCode": 200, "errorCode": "E1", "code": 0, "msg": "ok"})
        self.assertNotIn("abc123", url("https://h.test/cb?code=abc123&state=s1"))
        self.assertIn("state=s1", url("https://h.test/cb?code=abc123&state=s1"))
        self.assertNotIn("abc123", body("grant_type=authorization_code&code=abc123", "application/x-www-form-urlencoded"))

    def test_email_pattern_is_fast_on_long_tokens(self):
        blob = "a" * 400_000  # a long base64url/hex token with no "@"
        t0 = time.time()
        self.assertEqual(body(blob, "text/plain"), blob)
        self.assertLess(time.time() - t0, 2.0)
        self.assertNotIn("jane@example.com", body("contact jane@example.com now", "text/plain"))

    def test_very_deep_json_is_left_out_not_dropped(self):
        deep = "[" * 3000 + "1" + "]" * 3000
        self.assertEqual(json.loads(body(deep)), "[REDACTED: nested too deep]")

    def test_name_value_pairs(self):
        out = json.loads(body('[{"name":"password","value":"x1"},{"key":"otp","value":"x2"},'
                              '{"name":"theme","value":"dark"},{"key":"lang","value":"en"}]'))
        self.assertEqual([o["value"] for o in out], [redact.MASK, redact.MASK, "dark", "en"])

    def test_headers(self):
        for n in ("X-Goog-Api-Key", "X-Signature", "Ocp-Apim-Subscription-Key", "Sec-WebSocket-Protocol",
                  "X-Device-Token", "X-Client-Secret", "X-My-Session", "X-Auth", "Auth-Key", "X-Password",
                  "X-Credential-Id", "X-Request-Signature", "My-Apikey"):
            self.assertEqual(header(n, "v4lue-123"), redact.MASK, n)
        for n in ("Content-Type", ":authority", "WWW-Authenticate", "Sec-WebSocket-Key", "X-Request-Id", "Accept"):
            self.assertEqual(header(n, "v4lue-123"), "v4lue-123", n)

    def test_header_globs_and_device_ids(self):
        # Found on a real phone: a request signature and ids that follow one device were left in the safe HAR.
        for n in ("Api-Sig", "X-Request-Sig", "X-Device-Identifier", "X-Device-Id", "X-Crashlytics-Installation-Id",
                  "X-UA-Channel-Id", "X-Advertising-Id"):
            self.assertEqual(header(n, "v4lue-123"), redact.MASK, n)
        # "*-sig" ends the name: the status next to the signature stays readable.
        for n in ("Api-Sig-Status", "X-Signal", "Sig-Version"):
            self.assertEqual(header(n, "v4lue-123"), "v4lue-123", n)
        self.assertEqual(redact.header_matches("x-my-token-2", redact.DEFAULT_RULES), True)

    def test_query_names(self):
        self.assertEqual(url("https://h.test/k?X-Amz-Credential=AKIA%2F1&X-Amz-Signature=dead&X-Amz-Security-Token=FQ"
                             "&sig=s1&signature=s2&key=k1&code=c1&state=st&keyword=football"),
                         "https://h.test/k?X-Amz-Credential=REDACTED&X-Amz-Signature=REDACTED"
                         "&X-Amz-Security-Token=REDACTED&sig=REDACTED&signature=REDACTED&key=REDACTED&code=REDACTED"
                         "&state=st&keyword=football")
        # "key" is a URL-only rule: a JSON "key" stays.
        self.assertEqual(json.loads(body('{"key":"football","id":1}')), {"key": "football", "id": 1})


class BodyFormatsTest(unittest.TestCase):
    """M1 and L3: secrets in bodies that are not one plain JSON document."""

    def test_duplicate_keys(self):
        self.assertEqual(body('{"password":"hunter2","password":""}'), '{"password":""}')
        self.assertEqual(body('{"a":{"password":"hunter2","password":true}}'), '{"a":{"password":true}}')
        c = redact.Counter()
        redact.redact_body_text('{"x":1,"x":2}', "application/json", R, c)
        self.assertEqual(c.n, 1)  # counted, so a base64 body is re-encoded
        e, n = redact.redact_entry({"response": {"content": {"mimeType": "application/json", "encoding": "base64",
                                                             "text": b64(b'{"password":"hunter2","password":""}')}}})
        self.assertNotIn(b"hunter2", base64.b64decode(e["response"]["content"]["text"]))

    def test_json_in_json_string(self):
        out = json.loads(body('{"payload":"{\\"password\\":\\"hunter2\\",\\"n\\":1}","s":"[1,2]"}'))
        self.assertEqual(json.loads(out["payload"]), {"password": redact.MASK, "n": 1})
        self.assertEqual(out["s"], "[1,2]")

    def test_ndjson(self):
        text = '{"token":"t1"}\n{"id":2}\n'
        self.assertEqual(body(text, "application/x-ndjson"), '{"token":"[REDACTED]"}\n{"id":2}\n')
        self.assertEqual(body('{"id":1}\n{"id":2}', ""), '{"id":1}\n{"id":2}')

    def test_sse(self):
        self.assertEqual(body('event: a\ndata: {"accessToken":"t1"}\n\ndata: hi\n', "text/event-stream"),
                         'event: a\ndata: {"accessToken":"[REDACTED]"}\n\ndata: hi\n')

    def test_socketio(self):
        self.assertEqual(body('42["login",{"password":"p1","room":"r"}]'), '42["login",{"password":"[REDACTED]","room":"r"}]')
        self.assertEqual(body('42/chat,7["x",{"token":"t"}]'), '42/chat,7["x",{"token":"[REDACTED]"}]')
        self.assertEqual(body("3"), "3")

    def test_form_as_text_plain(self):
        self.assertEqual(body("user=bob&password=p1&lang=en", "text/plain"), "user=bob&password=REDACTED&lang=en")
        self.assertEqual(body("just some text = fine", "text/plain"), "just some text = fine")

    def test_broken_json_and_jsonp(self):
        self.assertEqual(body('cb({"password":"p1","ok":true})', "application/javascript"),
                         'cb({"password":"[REDACTED]","ok":true})')
        self.assertEqual(body('{"password":"p1","data":"aaa', "application/json"), '{"password":"[REDACTED]","data":"aaa')

    def test_text_multipart(self):
        mp = ('--b\r\nContent-Disposition: form-data; name="password"\r\n\r\nhunter2\r\n'
              '--b\r\nContent-Disposition: form-data; name="note"\r\n\r\nhello\r\n--b--\r\n')
        out = body(mp, "multipart/form-data; boundary=b")
        self.assertNotIn("hunter2", out)
        self.assertIn("hello", out)
        plain = '--b\r\nContent-Disposition: form-data; name="note"\r\n\r\nhello\r\n--b--\r\n'
        self.assertIs(body(plain, "multipart/form-data; boundary=b"), plain)


class BinaryTest(unittest.TestCase):
    """H1: binary bodies are left out of the safe copy."""

    def test_multipart_with_file(self):
        mp = (b'--XyZ\r\nContent-Disposition: form-data; name="password"\r\n\r\nhunter2\r\n'
              b'--XyZ\r\nContent-Disposition: form-data; name="photo"; filename="id.png"\r\nContent-Type: image/png\r\n'
              b'\r\n\x89PNG\x00\x00FILESECRET\xff\r\n--XyZ--\r\n')
        e, n = redact.redact_entry({"request": {"postData": {"mimeType": "multipart/form-data; boundary=XyZ",
                                                             "text": b64(mp), "_encoding": "base64"}}})
        pd = e["request"]["postData"]
        self.assertNotIn("_encoding", pd)
        self.assertNotIn("hunter2", pd["text"])
        self.assertNotIn("FILESECRET", pd["text"])
        self.assertIn('filename="id.png"', pd["text"])
        self.assertIn("[binary omitted in safe mode: 17 bytes]", pd["text"])
        self.assertIn("1 file part", pd["comment"])
        self.assertEqual(n, 2)

    def test_binary_request_response_and_ws(self):
        e, n = redact.redact_entry({
            "request": {"postData": {"mimeType": "application/grpc", "text": b64(b"\x00\x01secret-proto"), "_encoding": "base64"}},
            "response": {"content": {"mimeType": "application/x-protobuf", "encoding": "base64", "text": b64(b"\x0asecret")}},
            "_webSocketMessages": [{"opcode": 2, "data": b64(b'{"token":"t"}')}, {"opcode": 1, "data": "hi"}]})
        self.assertEqual(e["request"]["postData"]["text"], "")
        self.assertIn("(14 bytes)", e["request"]["postData"]["comment"])
        self.assertEqual(e["response"]["content"]["text"], "")
        self.assertNotIn("encoding", e["response"]["content"])
        self.assertEqual(e["_webSocketMessages"][0]["data"], "")
        self.assertIn("(13 bytes)", e["_webSocketMessages"][0]["comment"])
        self.assertEqual(e["_webSocketMessages"][1]["data"], "hi")
        self.assertEqual(n, 3)

    def test_undecodable_text_body_left_out(self):
        e, n = redact.redact_entry({"response": {"content": {"mimeType": "application/json", "encoding": "base64",
                                                             "text": b64(b'\x1f\x8b\x08\xff{"token":"t"}')}}})
        self.assertEqual(e["response"]["content"]["text"], "")
        self.assertEqual(n, 1)

    def test_media_kept(self):
        png = b64(b"\x89PNG\r\n\x1a\n\x00\x00")
        e, n = redact.redact_entry({"response": {"content": {"mimeType": "image/png", "encoding": "base64", "text": png}}})
        self.assertEqual(e["response"]["content"]["text"], png)
        self.assertEqual(n, 0)


class UrlTest(unittest.TestCase):
    """M3: URL corners and URL-like headers."""

    def test_fragment_matrix_userinfo(self):
        self.assertEqual(url("myapp://cb#access_token=t1&state=s"), "myapp://cb#access_token=REDACTED&state=s")
        self.assertEqual(url("https://h.test/app;jsessionid=AB12;v=2/x?y=1"), "https://h.test/app;jsessionid=REDACTED;v=2/x?y=1")
        self.assertEqual(url("https://bob:hunter2@10.0.0.5/x"), "https://REDACTED@10.0.0.5/x")
        self.assertEqual(url("https://bob:hunter2@api.example.com/x"), "https://REDACTED@api.example.com/x")
        self.assertEqual(url("https://h.test/a#section-2"), "https://h.test/a#section-2")

    def test_refresh_and_link_headers(self):
        self.assertEqual(header("Refresh", "0; url=https://x.test/y?token=t1&p=2"), "0; url=https://x.test/y?token=REDACTED&p=2")
        self.assertEqual(header("Refresh", "5"), "5")
        self.assertEqual(header("Link", '<https://x.test/y?access_token=t1>; rel=next, <https://x.test/z?p=1>; rel="last"'),
                         '<https://x.test/y?access_token=REDACTED>; rel=next, <https://x.test/z?p=1>; rel="last"')


class FreeTextTest(unittest.TestCase):
    """L4: entry comment and response error text."""

    def test_comment_and_error(self):
        e, n = redact.redact_entry({"comment": "failed https://x.test/a?token=t1&n=1",
                                    "response": {"_error": "error for jane@example.com, see https://x.test/b#access_token=t2"}})
        self.assertEqual(e["comment"], "failed https://x.test/a?token=REDACTED&n=1")
        self.assertEqual(e["response"]["_error"], "error for [REDACTED], see https://x.test/b#access_token=REDACTED")
        self.assertEqual(n, 3)


class SpeedTest(unittest.TestCase):
    def test_large_json_body(self):
        big = json.dumps({"rows": [{"id": i, "name": "Team A v Team B", "countryCode": "GB", "odds": [1.8, 3.4]}
                                   for i in range(40000)]})
        t = time.monotonic()
        self.assertIs(body(big, "application/json"), big)
        self.assertLess(time.monotonic() - t, 5)


if __name__ == "__main__":
    unittest.main()
