"""Masking of private data in HAR entries.

Port of the HAR viewer core (viewer/src/core.js) (redactEntry and its helpers). The same rules give the same result:
engine/tests/test_redact.py runs both on the same files and compares them.
A JSON text with nothing to mask keeps its original text (both sides).

Standard library only: this file runs inside the portable mitmdump.
"""
import base64
import binascii
import copy
import functools
import json
import re
from urllib.parse import unquote

MASK = "[REDACTED]"
MASK_URL = "REDACTED"

DEFAULT_RULES = {
    # Header names (case-insensitive, exact). "*" matches any characters: "*token*" hides "X-Device-Token",
    # "*-sig" hides "Api-Sig" but not "Api-Sig-Status". Headers whose name matches a key rule are masked too.
    "headers": [
        "authorization", "proxy-authorization", "cookie", "set-cookie",
        "x-auth-token", "x-access-token", "x-api-key", "x-csrf-token", "x-xsrf-token",
        "x-session-id", "x-amz-security-token",
        "x-goog-api-key", "x-signature", "ocp-apim-subscription-key", "sec-websocket-protocol",
        "*token*", "*secret*", "*signature*", "*api-key*", "*apikey*", "*authoriz*",
        "*session*", "*password*", "*credential*",
        # Request signatures and ids that follow one device or install across apps and days.
        "*-sig", "*device-id*", "*deviceid*", "*installation-id*", "*install-id*", "*channel-id*", "*advertising-id*",
    ],
    # JSON keys, query and form parameter names. A rule matches one word of the key
    # ("accessToken" -> access, token) or the whole key without separators ("first_name" -> firstname).
    # A rule that starts with "=" matches only the whole key ("=code" hides "code", not "countryCode").
    "keys": [
        "token", "password", "passwd", "pwd", "secret", "session", "authorization", "auth",
        "sessionid", "sid", "accesstoken", "refreshtoken", "idtoken", "authtoken", "clientsecret",
        "cookie", "apikey", "pin", "cvv", "cvc", "iban", "card", "email", "phone", "mobile",
        "msisdn", "birth", "dob", "birthdate", "ssn", "passport", "address", "postcode", "zip",
        "username", "firstname", "lastname", "surname", "fullname",
        "otp", "verificationcode", "credential", "credentials", "signature", "=sig",
        "privatekey", "cvv2", "securitycode", "=pass", "passcode", "passphrase", "nonce", "hmac",
        "clientkey", "givenname", "familyname", "accountnumber", "sortcode", "deviceid", "jsessionid",
        "deviceidentifier", "installationid", "installid", "channelid", "advertisingid",
    ],
    # Extra names for URL query, fragment, matrix and form parameters only (whole name, case-insensitive).
    # "code" is here, not in keys: in JSON it is mostly an error code, in a URL or form it is an OAuth/OTP code.
    "query": ["key", "code"],
    # Also mask values that look like secrets anywhere: JWTs, Bearer/Basic credentials, emails, card numbers.
    "values": True,
}


class Counter:
    __slots__ = ("n",)

    def __init__(self):
        self.n = 0


# ---------- rules ----------

def normalize_rules(rules=None):
    r = rules or DEFAULT_RULES

    def lst(v, fallback):
        if not isinstance(v, list):
            return list(fallback)
        out = [str(s).strip().lower() for s in v]
        return [s for s in out if s]

    return {
        "headers": lst(r.get("headers"), DEFAULT_RULES["headers"]),
        "keys": lst(r.get("keys"), DEFAULT_RULES["keys"]),
        "query": lst(r.get("query"), DEFAULT_RULES["query"]),
        "values": r.get("values", True) is not False,
    }


_CAMEL1 = re.compile(r"([a-z0-9])([A-Z])")
_CAMEL2 = re.compile(r"([A-Z]+)([A-Z][a-z])")
_SPLIT = re.compile(r"[^a-z0-9]+")
_NON_ALNUM = re.compile(r"[^a-z0-9]")


@functools.lru_cache(maxsize=8192)
def _key_parts(key):
    spaced = _CAMEL2.sub(r"\1 \2", _CAMEL1.sub(r"\1 \2", key))
    parts = tuple(p for p in _SPLIT.split(spaced.lower()) if p)
    return parts, "".join(parts)


def key_parts(key):
    parts, joined = _key_parts(str(key))
    return list(parts), joined


_PATTERNS = {}


def _compiled(patterns):
    """(whole-key set, word set) for a rule list. Cached: keys are checked once per JSON key."""
    k = tuple(patterns)
    hit = _PATTERNS.get(k)
    if hit is None:
        whole, word = set(), set()
        for p in patterns:
            p = str(p).lower()
            q = _NON_ALNUM.sub("", p)
            if q:
                whole.add(q)
                if not p.startswith("="):
                    word.add(q)
        if len(_PATTERNS) > 32:
            _PATTERNS.clear()
        hit = _PATTERNS[k] = (frozenset(whole), frozenset(word))
    return hit


def key_matches(key, patterns):
    if key is None:
        return False
    whole, word = _compiled(patterns)
    parts, joined = _key_parts(str(key))
    return joined in whole or any(p in word for p in parts)


def exact_matches(key, names):
    if key is None:
        return False
    return _key_parts(str(key))[1] in _compiled(names)[0]


def _param_matches(name, rules, url_keys):
    return key_matches(name, rules["keys"]) or (url_keys and exact_matches(name, rules["query"]))


_GLOBS = {}


def _glob(h):
    """'*' matches any characters: '*token*' = contains, '*-sig' = ends with."""
    g = _GLOBS.get(h)
    if g is None:
        g = _GLOBS[h] = re.compile(".*".join(re.escape(p) for p in h.split("*")), re.DOTALL)
    return g


def header_matches(name, rules):
    ln = str(name or "").lower()
    for h in rules["headers"]:
        if "*" in h:
            if h.replace("*", "") and _glob(h).fullmatch(ln):
                return True
        elif h == ln:
            return True
    return key_matches(name, rules["keys"])


# ---------- value patterns ----------

_A = re.ASCII
JWT_RE = re.compile(r"\beyJ[A-Za-z0-9_-]{8,}\.[A-Za-z0-9_-]{8,}\.[A-Za-z0-9_-]{8,}", _A)
AUTH_RE = re.compile(r"\b(Bearer|Basic|Token)\s+[A-Za-z0-9._~+/=-]{8,}", _A | re.IGNORECASE)
# The look-behind and the 64-char limit keep this linear: an unbounded local part is quadratic on long tokens without "@".
EMAIL_RE = re.compile(r"(?<![A-Za-z0-9._%+-])[A-Za-z0-9._%+-]{1,64}@[A-Za-z0-9-]+(?:\.[A-Za-z0-9-]+)*\.[A-Za-z]{2,}", _A)
CARD_RE = re.compile(r"\b[2-6]\d{3}(?:[ -]?\d{4}){2}(?:[ -]?\d{3,4})\b", _A)
SCHEME_RE = re.compile(r"^(Bearer|Basic|Digest|Token)\s", _A | re.IGNORECASE)
LINK_HEADER_RE = re.compile(r"^(location|referer|content-location|origin)$", re.IGNORECASE)
BAD_PERCENT_RE = re.compile(r"%(?![0-9A-Fa-f]{2})")
REFRESH_RE = re.compile(r"^([^;,]*[;,][ \t]*url[ \t]*=[ \t]*)(.*)\Z", re.IGNORECASE | re.DOTALL)
LINK_URL_RE = re.compile(r"<([^>]*)>")
USERINFO_RE = re.compile(r"^([A-Za-z][A-Za-z0-9+.-]*://)([^/@]*)@")
URL_IN_TEXT_RE = re.compile(r"[A-Za-z][A-Za-z0-9+.-]*://[^ \t\r\n\"'<>]+")
# "key": "value" or "key": 123 in text that is not valid JSON (cut JSON, JSONP, scripts).
KV_RE = re.compile(r'"((?:[^"\\\r\n]|\\.){1,200})"[ \t\r\n]*:[ \t\r\n]*("(?:[^"\\]|\\.)*"|-?\d+(?:\.\d+)?)')
FORM_TEXT_RE = re.compile(r"[^=& \t\r\n]+=[^& \t\r\n]*(?:&[^=& \t\r\n]+=[^& \t\r\n]*)*")
SSE_START_RE = re.compile(r"^(?:data|event|id|retry):")
SSE_DATA_RE = re.compile(r"^data:[ ]?")
SOCKETIO_RE = re.compile(r"^\d+(?:/[^,\[{]*,)?\d*(?=[\[{])")
MULTIPART_RE = re.compile(r"multipart/", re.IGNORECASE)
BOUNDARY_RE = re.compile(r'boundary=(?:"([^"]+)"|([^;, \t]+))', re.IGNORECASE)
PART_NAME_RE = re.compile(r'(?:^|[; \t])name="([^"]*)"', re.IGNORECASE)
PART_FILE_RE = re.compile(r"[; \t]filename\*?=", re.IGNORECASE)
PART_TYPE_RE = re.compile(r"(?:^|\n)content-type:[ \t]*([^\r\n]*)", re.IGNORECASE)
_WS = " \t\r\n"


def luhn_ok(digits):
    total, alt = 0, False
    for ch in reversed(digits):
        n = ord(ch) - 48
        if alt:
            n *= 2
            if n > 9:
                n -= 9
        total += n
        alt = not alt
    return total % 10 == 0


def redact_string(s, c=None):
    if not isinstance(s, str) or s == "":
        return s
    c = c or Counter()

    def mask(_m):
        c.n += 1
        return MASK

    def auth(m):
        c.n += 1
        return m.group(1) + " " + MASK

    def card(m):
        d = m.group(0).replace(" ", "").replace("-", "")
        if len(d) in (15, 16) and luhn_ok(d):
            c.n += 1
            return MASK
        return m.group(0)

    out = JWT_RE.sub(mask, s)
    out = AUTH_RE.sub(auth, out)
    out = EMAIL_RE.sub(mask, out)
    out = CARD_RE.sub(card, out)
    return out


def redact_free_text(s, rules, c):
    """A comment or error message: URLs in it are masked like URLs, then the value patterns apply."""
    if not isinstance(s, str) or s == "":
        return s
    out = URL_IN_TEXT_RE.sub(lambda m: redact_url(m.group(0), rules, c), s)
    return redact_string(out, c) if rules["values"] else out


# ---------- structured redaction ----------

def _loads(t):
    """json.loads that also says whether some object had the same key twice (the last value wins)."""
    dup = [False]

    def hook(pairs):
        d = dict(pairs)
        if len(d) != len(pairs):
            dup[0] = True
        return d

    return json.loads(t, object_pairs_hook=hook), dup[0]


def _mask_json_text(t, rules, c):
    """t: trimmed text. Returns None if it is not JSON, else (changed, text). Unchanged JSON keeps its text."""
    try:
        obj, dup = _loads(t)
    except ValueError:
        return None
    except RecursionError:  # JSON too deep to even parse (Windows has a smaller stack): leave it out
        c.n += 1
        return True, '"[REDACTED: nested too deep]"'
    before = c.n
    try:
        red = redact_json(obj, rules, c)
    except RecursionError:  # nested too deep to check: leave it out
        c.n += 1
        return True, '"[REDACTED: nested too deep]"'
    if dup:
        c.n += 1  # re-serialized below, so the hidden earlier value of a repeated key is gone
    if c.n == before:
        return False, t
    return True, _dumps(red)


def redact_json(v, rules, c):
    if isinstance(v, list):
        return [redact_json(x, rules, c) for x in v]
    if isinstance(v, dict):
        # {"name": "password", "value": "..."}: the value belongs to the named field.
        pair = "value" in v and any(
            isinstance(v.get(n), str) and key_matches(v[n], rules["keys"]) for n in ("name", "key"))
        out = {}
        for k, val in v.items():
            if ((pair and k == "value") or key_matches(k, rules["keys"])) \
                    and val is not None and val != "" and not isinstance(val, bool):
                out[k] = MASK
                c.n += 1
            else:
                out[k] = redact_json(val, rules, c)
        return out
    if isinstance(v, str):
        t = v.strip(_WS)
        if len(t) > 1 and t[0] in ("{", "["):
            res = _mask_json_text(t, rules, c)  # JSON sent inside a JSON string
            if res is not None:
                return res[1] if res[0] else v
        return redact_string(v, c) if rules["values"] else v
    return v


def safe_decode(s):
    s = str(s)
    if BAD_PERCENT_RE.search(s):
        return s  # decodeURIComponent throws on this; core.js then keeps the raw text
    try:
        return unquote(s.replace("+", " "), errors="strict")
    except UnicodeDecodeError:
        return s


def redact_query_string(qs, rules, c, mask=MASK_URL, url_keys=False):
    """Redacts "a=1&b=2" (no leading "?"). Keeps unmatched pairs byte-for-byte."""
    if not qs:
        return qs
    out = []
    for pair in qs.split("&"):
        if not pair:
            out.append(pair)
            continue
        eq = pair.find("=")
        raw_key = pair if eq == -1 else pair[:eq]
        raw_val = "" if eq == -1 else pair[eq + 1:]
        if eq != -1 and raw_val != "" and _param_matches(safe_decode(raw_key), rules, url_keys):
            c.n += 1
            out.append(raw_key + "=" + mask)
            continue
        if eq != -1 and rules["values"] and raw_val != "":
            before = c.n
            redact_string(safe_decode(raw_val), c)
            if c.n != before:
                out.append(raw_key + "=" + mask)
                continue
        out.append(pair)
    return "&".join(out)


def _redact_matrix(base, rules, c):
    """;name=value parameters in path segments (";jsessionid=...")."""
    segs = base.split("/")
    for i, seg in enumerate(segs):
        if ";" not in seg:
            continue
        bits = seg.split(";")
        for j in range(1, len(bits)):
            b = bits[j]
            eq = b.find("=")
            if 0 < eq < len(b) - 1 and _param_matches(safe_decode(b[:eq]), rules, True):
                bits[j] = b[:eq + 1] + MASK_URL
                c.n += 1
        segs[i] = ";".join(bits)
    return "/".join(segs)


def redact_url(url, rules, c):
    if not isinstance(url, str) or url == "":
        return url
    hash_at = url.find("#")
    frag = "" if hash_at == -1 else url[hash_at:]
    no_hash = url if hash_at == -1 else url[:hash_at]
    q_at = no_hash.find("?")
    base = no_hash if q_at == -1 else no_hash[:q_at]
    qs = None if q_at == -1 else no_hash[q_at + 1:]
    scheme, userinfo = "", ""
    m = USERINFO_RE.match(base)
    if m:
        scheme = m.group(1)
        userinfo = "@"
        if m.group(2):
            userinfo = MASK_URL + "@"
            c.n += 1
        base = scheme + base[m.end():]
    if ";" in base:
        base = _redact_matrix(base, rules, c)
    if rules["values"]:
        before = c.n
        redact_string(safe_decode(base), c)
        if c.n != before:
            # A secret sits in the path: mask each path segment that holds one.
            segs = []
            for seg in base.split("/"):
                cc = Counter()
                redact_string(safe_decode(seg), cc)
                segs.append(MASK_URL if cc.n else seg)
            base = "/".join(segs)
    if userinfo:
        base = base[:len(scheme)] + userinfo + base[len(scheme):]
    if qs is not None:
        qs = redact_query_string(qs, rules, c, MASK_URL, True)
    if frag and "=" in frag:
        frag = "#" + redact_query_string(frag[1:], rules, c, MASK_URL, True)  # "#access_token=..."
    if frag and rules["values"]:
        hc = Counter()
        h = redact_string(frag, hc)
        if hc.n:
            c.n += hc.n
            frag = h
    return base + ("?" + qs if qs is not None else "") + frag


_TEXT_MIME = [
    re.compile(r"^text/"),
    re.compile(r"^application/(json|xml|javascript|ecmascript|x-javascript|x-www-form-urlencoded|graphql|x-ndjson|problem\+json)"),
    re.compile(r"\+(json|xml)\b", _A),
    re.compile(r"^image/svg\+xml"),
]
_MEDIA_MIME = re.compile(r"^(image|audio|video|font)/|woff|truetype|opentype")


def is_text_mime(mime):
    m = str(mime or "").lower()
    return any(r.search(m) for r in _TEXT_MIME)


def is_media_mime(mime):
    """Images, fonts, audio and video: kept in the safe copy even when binary."""
    return _MEDIA_MIME.search(str(mime or "").lower()) is not None


def _js_trim(s):
    return s.strip().strip("﻿").strip()


def _dumps(obj):
    return json.dumps(obj, ensure_ascii=False, separators=(",", ":"))


def _redact_plain(s, rules, c):
    """Text that is not JSON: "key": "value" pairs by key name, then the value patterns."""
    def kv(m):
        val = m.group(2)
        if val != '""' and key_matches(m.group(1), rules["keys"]):
            c.n += 1
            return m.group(0)[:m.start(2) - m.start(0)] + '"' + MASK + '"'
        return m.group(0)

    out = KV_RE.sub(kv, s) if '"' in s else s
    return redact_string(out, c) if rules["values"] else out


def _redact_fragment(s, rules, c):
    """One line or frame: JSON (keeps the spaces around it) or plain text."""
    t = s.strip(_WS)
    if t[:1] in ("{", "["):
        res = _mask_json_text(t, rules, c)
        if res is not None:
            if not res[0]:
                return s
            lead = len(s) - len(s.lstrip(_WS))
            return s[:lead] + res[1] + s[lead + len(t):]
    return _redact_plain(s, rules, c)


def _redact_lines(text, rules, c, sse):
    before = c.n
    out = []
    for line in text.split("\n"):
        if sse:
            m = SSE_DATA_RE.match(line)
            out.append(line[:m.end()] + _redact_fragment(line[m.end():], rules, c) if m else _redact_plain(line, rules, c))
        else:
            out.append(_redact_fragment(line, rules, c))
    return text if c.n == before else "\n".join(out)


def _latin1_to_utf8(s, strict):
    return s.encode("latin-1").decode("utf-8", "strict" if strict else "replace")


def redact_multipart(raw, mime, rules, c):
    """raw: the body as a latin-1 string (one character per byte).

    Returns None if it is not multipart, else (text, number of omitted file parts). Text parts are masked by
    field name like form fields; file and binary parts keep their headers, the content becomes a size note.
    """
    mt = mime or ""
    bm = BOUNDARY_RE.search(mt)
    if not MULTIPART_RE.search(mt) or not bm:
        return None
    delim = "--" + (bm.group(1) or bm.group(2))
    pieces = raw.split(delim)
    if len(pieces) < 2:
        return None
    out = []
    omitted = 0
    for piece in pieces[1:]:
        if piece.startswith("--"):
            out.append(delim + "--\r\n")
            break
        if piece.startswith("\r\n"):
            piece = piece[2:]
        elif piece.startswith("\n"):
            piece = piece[1:]
        if piece.endswith("\r\n"):
            piece = piece[:-2]
        elif piece.endswith("\n"):
            piece = piece[:-1]
        sep, skip = piece.find("\r\n\r\n"), 4
        if sep == -1:
            sep, skip = piece.find("\n\n"), 2
        head, body = (piece, "") if sep == -1 else (piece[:sep], piece[sep + skip:])
        head_text = _latin1_to_utf8(head, False)
        nm = PART_NAME_RE.search(head_text)
        ct = PART_TYPE_RE.search(head_text)
        value = None
        if not PART_FILE_RE.search(head_text):
            try:
                value = _latin1_to_utf8(body, True)
            except UnicodeDecodeError:
                value = None
            if value is not None and "\x00" in value:
                value = None
        if value is None:
            if body == "":
                new = ""
            else:
                new = "[binary omitted in safe mode: {} bytes]".format(len(body))
                omitted += 1
                c.n += 1
        elif nm and value != "" and key_matches(nm.group(1), rules["keys"]):
            new = MASK
            c.n += 1
        else:
            new = redact_body_text(value, ct.group(1) if ct else "", rules, c)
        out.append(delim + "\r\n" + head_text + "\r\n\r\n" + new + "\r\n")
    return "".join(out), omitted


def redact_body_text(text, mime, rules, c):
    if not isinstance(text, str) or text == "":
        return text
    mime = mime or ""
    t = _js_trim(text)
    if re.search("json", mime, re.IGNORECASE) or t[:1] in ("{", "["):
        res = _mask_json_text(t, rules, c)
        if res is not None:
            return res[1] if res[0] else text
    if MULTIPART_RE.search(mime):
        before = c.n
        res = redact_multipart(text.encode("utf-8", "surrogatepass").decode("latin-1"), mime, rules, c)
        if res is not None:
            return text if c.n == before else res[0]
    if re.search("x-www-form-urlencoded", mime, re.IGNORECASE):
        return redact_query_string(text, rules, c, MASK_URL, True)
    if re.search("event-stream", mime, re.IGNORECASE) or SSE_START_RE.match(t):
        return _redact_lines(text, rules, c, True)
    m = SOCKETIO_RE.match(text)
    if m:  # Socket.IO frame: 42["event",{...}]
        before = c.n
        rest = _redact_fragment(text[m.end():], rules, c)
        return text if c.n == before else text[:m.end()] + rest
    if "\n" in t and (re.search("ndjson|jsonl", mime, re.IGNORECASE) or t[:1] in ("{", "[")):
        return _redact_lines(text, rules, c, False)
    if FORM_TEXT_RE.fullmatch(t):
        return redact_query_string(text, rules, c, MASK_URL, True)
    return _redact_plain(text, rules, c)


def redact_headers(headers, rules, c):
    if not isinstance(headers, list):
        return headers
    out = []
    for h in headers:
        o = dict(h)
        name = str(h.get("name") or "")
        lname = name.lower()
        value = "" if h.get("value") is None else str(h.get("value"))
        if value != "" and header_matches(name, rules):
            m = SCHEME_RE.match(value)
            o["value"] = (m.group(1) + " " + MASK) if m else MASK
            c.n += 1
        elif LINK_HEADER_RE.match(name):
            o["value"] = redact_url(value, rules, c)
        elif lname == "refresh" and REFRESH_RE.match(value):
            m = REFRESH_RE.match(value)
            o["value"] = m.group(1) + redact_url(m.group(2), rules, c)
        elif lname == "link":
            v = LINK_URL_RE.sub(lambda m: "<" + redact_url(m.group(1), rules, c) + ">", value)
            o["value"] = redact_string(v, c) if rules["values"] else v
        elif rules["values"]:
            o["value"] = redact_string(value, c)
        out.append(o)
    return out


def redact_cookies(cookies, c):
    if not isinstance(cookies, list):
        return cookies
    out = []
    for ck in cookies:
        o = dict(ck)
        if ck.get("value") is not None and ck.get("value") != "":
            o["value"] = MASK
            c.n += 1
        out.append(o)
    return out


def redact_params(params, rules, c, url_keys=False):
    if not isinstance(params, list):
        return params
    out = []
    for p in params:
        o = dict(p)
        val = p.get("value")
        if val is not None and val != "" and _param_matches(p.get("name"), rules, url_keys):
            o["value"] = MASK
            c.n += 1
        elif rules["values"] and isinstance(val, str):
            o["value"] = redact_string(val, c)
        out.append(o)
    return out


def _b64_clean(b64):
    s = re.sub(r"\s+", "", str(b64))
    return s + "=" * (-len(s) % 4)


def _b64_to_text(b64):
    return base64.b64decode(_b64_clean(b64), validate=True).decode("utf-8-sig")


def _b64_len(b64):
    s = re.sub(r"\s+", "", str(b64))
    pad = min(2, len(s) - len(s.rstrip("=")))
    return max(0, len(s) * 3 // 4 - pad)


def _omit_binary(holder, c):
    holder["comment"] = "Binary body omitted in safe mode ({} bytes).".format(_b64_len(holder["text"]))
    holder["text"] = ""
    holder.pop("encoding", None)
    holder.pop("_encoding", None)
    c.n += 1


def _redact_binary_post(pd, rules, c):
    res = None
    mime = pd.get("mimeType") or ""
    if MULTIPART_RE.search(mime):
        try:
            raw = base64.b64decode(_b64_clean(pd["text"]), validate=True).decode("latin-1")
        except (binascii.Error, ValueError):
            raw = None
        if raw is not None:
            res = redact_multipart(raw, mime, rules, c)
    if res is None:
        _omit_binary(pd, c)
        return
    pd["text"] = res[0]
    pd.pop("_encoding", None)
    if res[1]:
        pd["comment"] = "Contents of {} file part(s) omitted in safe mode.".format(res[1])


def _set(d, key, fn):
    if key in d:
        d[key] = fn(d[key])


def redact_entry(entry, rules=None):
    """Returns (redacted deep copy, number of masked values). Binary bodies are left out (with a comment)."""
    rules = normalize_rules(rules)
    c = Counter()
    e = copy.deepcopy(entry or {})
    req = e.get("request") or {}
    res = e.get("response") or {}

    if req.get("url"):
        req["url"] = redact_url(req["url"], rules, c)
    _set(req, "headers", lambda v: redact_headers(v, rules, c))
    _set(req, "cookies", lambda v: redact_cookies(v, c))
    _set(req, "queryString", lambda v: redact_params(v, rules, c, True))
    pd = req.get("postData")
    if pd:
        if isinstance(pd.get("text"), str):
            if pd.get("_encoding") == "base64":
                if pd["text"] != "":
                    _redact_binary_post(pd, rules, c)
            else:
                pd["text"] = redact_body_text(pd["text"], pd.get("mimeType"), rules, c)
        _set(pd, "params", lambda v: redact_params(v, rules, c, True))

    _set(res, "headers", lambda v: redact_headers(v, rules, c))
    _set(res, "cookies", lambda v: redact_cookies(v, c))
    if res.get("redirectURL"):
        res["redirectURL"] = redact_url(res["redirectURL"], rules, c)
    if isinstance(res.get("_error"), str):
        res["_error"] = redact_free_text(res["_error"], rules, c)
    content = res.get("content")
    if content and isinstance(content.get("text"), str) and content["text"] != "":
        if content.get("encoding") == "base64":
            mime = content.get("mimeType")
            if is_text_mime(mime):
                try:
                    decoded = _b64_to_text(content["text"])
                except (binascii.Error, ValueError):
                    decoded = None
                if decoded is None:
                    _omit_binary(content, c)  # not UTF-8 text (compressed, broken): cannot be checked
                else:
                    before = c.n
                    red = redact_body_text(decoded, mime, rules, c)
                    if c.n != before:
                        content["text"] = base64.b64encode(red.encode("utf-8")).decode("ascii")
            elif not is_media_mime(mime):
                _omit_binary(content, c)
        else:
            content["text"] = redact_body_text(content["text"], content.get("mimeType"), rules, c)

    msgs = e.get("_webSocketMessages")
    if isinstance(msgs, list):
        out = []
        for m in msgs:
            o = dict(m)
            d = m.get("data")
            if isinstance(d, str):
                if m.get("opcode") == 2:
                    if d != "":
                        o["data"] = ""
                        o["comment"] = "Binary message omitted in safe mode ({} bytes).".format(_b64_len(d))
                        c.n += 1
                else:
                    o["data"] = redact_body_text(d, "", rules, c)
            out.append(o)
        e["_webSocketMessages"] = out

    if isinstance(e.get("comment"), str):
        e["comment"] = redact_free_text(e["comment"], rules, c)
    if "request" in e or req:
        e["request"] = req
    if "response" in e or res:
        e["response"] = res
    return e, c.n
