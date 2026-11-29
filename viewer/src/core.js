/*
 * HAR Viewer core: parse, summarize, redact, build cURL.
 * No DOM access. Runs in the browser (window.HarCore) and in Node (module.exports) for tests.
 */
(function (root, factory) {
  'use strict';
  var api = factory();
  if (typeof module === 'object' && module.exports) module.exports = api;
  else root.HarCore = api;
})(typeof self !== 'undefined' ? self : this, function () {
  'use strict';

  var MASK = '[REDACTED]';
  var MASK_URL = 'REDACTED';

  var DEFAULT_RULES = {
    // Header names (case-insensitive, exact). A rule with "*" matches every name that contains the rest
    // ("*token*" hides "X-Device-Token"). Headers whose name matches a key rule are masked too.
    headers: [
      'authorization', 'proxy-authorization', 'cookie', 'set-cookie',
      'x-auth-token', 'x-access-token', 'x-api-key', 'x-csrf-token', 'x-xsrf-token',
      'x-session-id', 'x-amz-security-token',
      'x-goog-api-key', 'x-signature', 'ocp-apim-subscription-key', 'sec-websocket-protocol',
      '*token*', '*secret*', '*signature*', '*api-key*', '*apikey*', '*authoriz*',
      '*session*', '*password*', '*credential*',
      // Request signatures and ids that follow one device or install across apps and days.
      '*-sig', '*device-id*', '*deviceid*', '*installation-id*', '*install-id*', '*channel-id*', '*advertising-id*'
    ],
    // JSON keys, query and form parameter names. A rule matches one word of the key
    // ("accessToken" -> access, token) or the whole key without separators ("first_name" -> firstname).
    // A rule that starts with "=" matches only the whole key ("=code" hides "code", not "countryCode").
    keys: [
      'token', 'password', 'passwd', 'pwd', 'secret', 'session', 'authorization', 'auth',
      // Keys written without separators ("SESSIONID", "ACCESSTOKEN") are one word, so list them too.
      'sessionid', 'sid', 'accesstoken', 'refreshtoken', 'idtoken', 'authtoken', 'clientsecret',
      'cookie', 'apikey', 'pin', 'cvv', 'cvc', 'iban', 'card', 'email', 'phone', 'mobile',
      'msisdn', 'birth', 'dob', 'birthdate', 'ssn', 'passport', 'address', 'postcode', 'zip',
      'username', 'firstname', 'lastname', 'surname', 'fullname',
      'otp', 'verificationcode', 'credential', 'credentials', 'signature', '=sig',
      'privatekey', 'cvv2', 'securitycode', '=pass', 'passcode', 'passphrase', 'nonce', 'hmac',
      'clientkey', 'givenname', 'familyname', 'accountnumber', 'sortcode', 'deviceid', 'jsessionid',
      'deviceidentifier', 'installationid', 'installid', 'channelid', 'advertisingid'
    ],
    // Extra names for URL query, fragment, matrix and form parameters only (whole name, case-insensitive).
    // "code" is here, not in keys: in JSON it is mostly an error code, in a URL or form it is an OAuth/OTP code.
    query: ['key', 'code'],
    // Also mask values that look like secrets anywhere: JWTs, Bearer/Basic credentials, emails, card numbers.
    values: true
  };

  function HarError(code, detail) {
    this.name = 'HarError';
    this.code = code;
    this.message = code + (detail ? ': ' + detail : '');
  }
  HarError.prototype = Object.create(Error.prototype);

  // ---------- rules ----------

  function normalizeRules(rules) {
    var r = rules || DEFAULT_RULES;
    function list(v, fallback) {
      if (!Array.isArray(v)) return fallback.slice();
      return v.map(function (s) { return String(s).trim().toLowerCase(); }).filter(Boolean);
    }
    return {
      headers: list(r.headers, DEFAULT_RULES.headers),
      keys: list(r.keys, DEFAULT_RULES.keys),
      query: list(r.query, DEFAULT_RULES.query),
      values: r.values !== false
    };
  }

  var partsCache = new Map();

  function keyParts(key) {
    var s = String(key);
    var hit = partsCache.get(s);
    if (hit) return hit;
    var spaced = s
      .replace(/([a-z0-9])([A-Z])/g, '$1 $2')
      .replace(/([A-Z]+)([A-Z][a-z])/g, '$1 $2');
    var parts = spaced.toLowerCase().split(/[^a-z0-9]+/).filter(Boolean);
    hit = { parts: parts, joined: parts.join('') };
    if (partsCache.size > 8192) partsCache.clear();
    partsCache.set(s, hit);
    return hit;
  }

  // { whole: Set, word: Set } for a rule list. Cached: keys are checked once per JSON key.
  var patternCache = new WeakMap();

  function compiled(patterns) {
    var hit = patternCache.get(patterns);
    if (hit && hit.len === patterns.length) return hit; // rule lists are replaced, not edited in place
    var whole = new Set(), word = new Set();
    patterns.forEach(function (x) {
      var p = String(x).toLowerCase();
      var q = p.replace(/[^a-z0-9]/g, '');
      if (!q) return;
      whole.add(q);
      if (p.charAt(0) !== '=') word.add(q);
    });
    hit = { len: patterns.length, whole: whole, word: word };
    patternCache.set(patterns, hit);
    return hit;
  }

  function keyMatches(key, patterns) {
    if (key == null) return false;
    var cp = compiled(patterns);
    var kp = keyParts(key);
    if (cp.whole.has(kp.joined)) return true;
    for (var i = 0; i < kp.parts.length; i++) if (cp.word.has(kp.parts[i])) return true;
    return false;
  }

  function exactMatches(key, names) {
    if (key == null) return false;
    return compiled(names).whole.has(keyParts(key).joined);
  }

  function paramMatches(name, rules, urlKeys) {
    return keyMatches(name, rules.keys) || (!!urlKeys && exactMatches(name, rules.query));
  }

  // '*' matches any characters: '*token*' = contains, '*-sig' = ends with.
  var GLOBS = {};
  function globRe(h) {
    if (!GLOBS[h]) {
      GLOBS[h] = new RegExp('^' + h.split('*').map(function (p) {
        return p.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
      }).join('[\\s\\S]*') + '$');
    }
    return GLOBS[h];
  }

  function headerMatches(name, rules) {
    var ln = String(name || '').toLowerCase();
    for (var i = 0; i < rules.headers.length; i++) {
      var h = rules.headers[i];
      if (h.indexOf('*') !== -1) {
        if (h.replace(/\*/g, '') && globRe(h).test(ln)) return true;
      } else if (h === ln) return true;
    }
    return keyMatches(name, rules.keys);
  }

  // ---------- value patterns ----------

  var JWT_RE = /\beyJ[A-Za-z0-9_-]{8,}\.[A-Za-z0-9_-]{8,}\.[A-Za-z0-9_-]{8,}/g;
  var AUTH_RE = /\b(Bearer|Basic|Token)\s+[A-Za-z0-9._~+\/=-]{8,}/gi;
  // The look-behind and the 64-char limit keep this linear: an unbounded local part is quadratic on long tokens without "@".
  var EMAIL_RE = /(?<![A-Za-z0-9._%+-])[A-Za-z0-9._%+-]{1,64}@[A-Za-z0-9-]+(?:\.[A-Za-z0-9-]+)*\.[A-Za-z]{2,}/g;
  var CARD_RE = /\b[2-6]\d{3}(?:[ -]?\d{4}){2}(?:[ -]?\d{3,4})\b/g;
  var REFRESH_RE = /^([^;,]*[;,][ \t]*url[ \t]*=[ \t]*)([\s\S]*)$/i;
  var LINK_URL_RE = /<([^>]*)>/g;
  var USERINFO_RE = /^([A-Za-z][A-Za-z0-9+.-]*:\/\/)([^\/@]*)@/;
  var URL_IN_TEXT_RE = /[A-Za-z][A-Za-z0-9+.-]*:\/\/[^ \t\r\n"'<>]+/g;
  // "key": "value" or "key": 123 in text that is not valid JSON (cut JSON, JSONP, scripts).
  var KV_RE = /"((?:[^"\\\r\n]|\\.){1,200})"[ \t\r\n]*:[ \t\r\n]*("(?:[^"\\]|\\.)*"|-?\d+(?:\.\d+)?)/g;
  var FORM_TEXT_RE = /^[^=& \t\r\n]+=[^& \t\r\n]*(?:&[^=& \t\r\n]+=[^& \t\r\n]*)*$/;
  var SSE_START_RE = /^(?:data|event|id|retry):/;
  var SSE_DATA_RE = /^data: ?/;
  var SOCKETIO_RE = /^\d+(?:\/[^,\[{]*,)?\d*(?=[\[{])/;
  var MULTIPART_RE = /multipart\//i;
  var BOUNDARY_RE = /boundary=(?:"([^"]+)"|([^;, \t]+))/i;
  var PART_NAME_RE = /(?:^|[; \t])name="([^"]*)"/i;
  var PART_FILE_RE = /[; \t]filename\*?=/i;
  var PART_TYPE_RE = /(?:^|\n)content-type:[ \t]*([^\r\n]*)/i;

  function wsTrim(s) { return s.replace(/^[ \t\r\n]+/, '').replace(/[ \t\r\n]+$/, ''); }

  function luhnOk(digits) {
    var sum = 0, alt = false;
    for (var i = digits.length - 1; i >= 0; i--) {
      var n = digits.charCodeAt(i) - 48;
      if (alt) { n *= 2; if (n > 9) n -= 9; }
      sum += n;
      alt = !alt;
    }
    return sum % 10 === 0;
  }

  function redactString(s, counter) {
    if (typeof s !== 'string' || s === '') return s;
    var c = counter || { n: 0 };
    var out = s
      .replace(JWT_RE, function () { c.n++; return MASK; })
      .replace(AUTH_RE, function (m, scheme) { c.n++; return scheme + ' ' + MASK; })
      .replace(EMAIL_RE, function () { c.n++; return MASK; })
      .replace(CARD_RE, function (m) {
        var d = m.replace(/[ -]/g, '');
        if ((d.length === 15 || d.length === 16) && luhnOk(d)) { c.n++; return MASK; }
        return m;
      });
    return out;
  }

  // A comment or error message: URLs in it are masked like URLs, then the value patterns apply.
  function redactFreeText(s, rules, c) {
    if (typeof s !== 'string' || s === '') return s;
    var out = s.replace(URL_IN_TEXT_RE, function (u) { return redactUrl(u, rules, c); });
    return rules.values ? redactString(out, c) : out;
  }

  // ---------- structured redaction ----------

  // True if some object in the (valid) JSON text has the same key twice. JSON.parse keeps only the last value.
  function hasDupKeys(t) {
    if (t.indexOf(':') === -1) return false;
    var stack = [], i = 0, n = t.length;
    while (i < n) {
      var ch = t.charCodeAt(i);
      if (ch === 34) {
        var j = i + 1, esc = false;
        while (j < n) {
          var cj = t.charCodeAt(j);
          if (cj === 92) { esc = true; j += 2; } else if (cj === 34) break; else j++;
        }
        var top = stack[stack.length - 1];
        if (top) {
          var k = j + 1;
          while (k < n && /[ \t\r\n]/.test(t.charAt(k))) k++;
          if (t.charCodeAt(k) === 58) {
            var key = esc ? JSON.parse(t.slice(i, j + 1)) : t.slice(i + 1, j);
            if (top.has(key)) return true;
            top.add(key);
          }
        }
        i = j + 1;
        continue;
      }
      if (ch === 123) stack.push(new Set());
      else if (ch === 91) stack.push(null);
      else if (ch === 125 || ch === 93) stack.pop();
      i++;
    }
    return false;
  }

  // t: trimmed text. Returns null if it is not JSON, else { changed, text }. Unchanged JSON keeps its text.
  function maskJsonText(t, rules, c) {
    var obj;
    try { obj = JSON.parse(t); } catch (e) { return null; }
    var before = c.n;
    var red;
    try { red = redactJson(obj, rules, c); } catch (e) { // nested too deep to check: leave it out
      if (!(e instanceof RangeError)) throw e;
      c.n++;
      return { changed: true, text: '"[REDACTED: nested too deep]"' };
    }
    if (hasDupKeys(t)) c.n++; // re-serialized below, so the hidden earlier value of a repeated key is gone
    if (c.n === before) return { changed: false, text: t };
    return { changed: true, text: JSON.stringify(red) };
  }

  function redactJson(v, rules, c) {
    if (Array.isArray(v)) return v.map(function (x) { return redactJson(x, rules, c); });
    if (v && typeof v === 'object') {
      // {"name": "password", "value": "..."}: the value belongs to the named field.
      var pair = Object.prototype.hasOwnProperty.call(v, 'value') && ['name', 'key'].some(function (n) {
        return Object.prototype.hasOwnProperty.call(v, n) && typeof v[n] === 'string' && keyMatches(v[n], rules.keys);
      });
      var out = {};
      Object.keys(v).forEach(function (k) {
        var val = v[k];
        if (((pair && k === 'value') || keyMatches(k, rules.keys)) && val !== null && val !== '' && typeof val !== 'boolean') {
          out[k] = MASK;
          c.n++;
        } else {
          out[k] = redactJson(val, rules, c);
        }
      });
      return out;
    }
    if (typeof v === 'string') {
      var t = wsTrim(v);
      if (t.length > 1 && (t.charAt(0) === '{' || t.charAt(0) === '[')) {
        var res = maskJsonText(t, rules, c); // JSON sent inside a JSON string
        if (res) return res.changed ? res.text : v;
      }
      return rules.values ? redactString(v, c) : v;
    }
    return v;
  }

  function safeDecode(s) {
    try { return decodeURIComponent(String(s).replace(/\+/g, ' ')); } catch (e) { return String(s); }
  }

  // Redacts "a=1&b=2" (no leading "?"). Keeps unmatched pairs byte-for-byte.
  function redactQueryString(qs, rules, c, mask, urlKeys) {
    if (!qs) return qs;
    var m = mask || MASK_URL;
    return qs.split('&').map(function (pair) {
      if (!pair) return pair;
      var eq = pair.indexOf('=');
      var rawKey = eq === -1 ? pair : pair.slice(0, eq);
      var rawVal = eq === -1 ? '' : pair.slice(eq + 1);
      if (eq !== -1 && rawVal !== '' && paramMatches(safeDecode(rawKey), rules, urlKeys)) {
        c.n++;
        return rawKey + '=' + m;
      }
      if (eq !== -1 && rules.values && rawVal !== '') {
        var before = c.n;
        redactString(safeDecode(rawVal), c);
        if (c.n !== before) return rawKey + '=' + m;
      }
      return pair;
    }).join('&');
  }

  // ;name=value parameters in path segments (";jsessionid=...").
  function redactMatrix(base, rules, c) {
    return base.split('/').map(function (seg) {
      if (seg.indexOf(';') === -1) return seg;
      var bits = seg.split(';');
      for (var j = 1; j < bits.length; j++) {
        var b = bits[j];
        var eq = b.indexOf('=');
        if (eq > 0 && eq < b.length - 1 && paramMatches(safeDecode(b.slice(0, eq)), rules, true)) {
          bits[j] = b.slice(0, eq + 1) + MASK_URL;
          c.n++;
        }
      }
      return bits.join(';');
    }).join('/');
  }

  function redactUrl(url, rules, c) {
    if (typeof url !== 'string' || url === '') return url;
    var hashAt = url.indexOf('#');
    var hash = hashAt === -1 ? '' : url.slice(hashAt);
    var noHash = hashAt === -1 ? url : url.slice(0, hashAt);
    var qAt = noHash.indexOf('?');
    var base = qAt === -1 ? noHash : noHash.slice(0, qAt);
    var qs = qAt === -1 ? null : noHash.slice(qAt + 1);
    var scheme = '', userinfo = '';
    var ui = USERINFO_RE.exec(base);
    if (ui) {
      scheme = ui[1];
      userinfo = '@';
      if (ui[2]) { userinfo = MASK_URL + '@'; c.n++; }
      base = scheme + base.slice(ui[0].length);
    }
    if (base.indexOf(';') !== -1) base = redactMatrix(base, rules, c);
    if (rules.values) {
      var before = c.n;
      var decodedBase = safeDecode(base);
      redactString(decodedBase, c);
      if (c.n !== before) {
        // A secret sits in the path: mask each path segment that holds one.
        base = base.split('/').map(function (seg) {
          var cc = { n: 0 };
          redactString(safeDecode(seg), cc);
          return cc.n ? MASK_URL : seg;
        }).join('/');
      }
    }
    if (userinfo) base = base.slice(0, scheme.length) + userinfo + base.slice(scheme.length);
    if (qs !== null) qs = redactQueryString(qs, rules, c, MASK_URL, true);
    if (hash && hash.indexOf('=') !== -1) hash = '#' + redactQueryString(hash.slice(1), rules, c, MASK_URL, true); // "#access_token=..."
    if (hash && rules.values) {
      var hc = { n: 0 };
      var h = redactString(hash, hc);
      if (hc.n) { c.n += hc.n; hash = h; }
    }
    return base + (qs !== null ? '?' + qs : '') + hash;
  }

  function isTextMime(mime) {
    var m = String(mime || '').toLowerCase();
    return /^text\//.test(m) ||
      /^application\/(json|xml|javascript|ecmascript|x-javascript|x-www-form-urlencoded|graphql|x-ndjson|problem\+json)/.test(m) ||
      /\+(json|xml)\b/.test(m) || /^image\/svg\+xml/.test(m);
  }

  // Images, fonts, audio and video: kept in the safe copy even when binary.
  function isMediaMime(mime) {
    return /^(image|audio|video|font)\/|woff|truetype|opentype/.test(String(mime || '').toLowerCase());
  }

  function b64ToUtf8(b64, fatal) {
    var bin = atob(String(b64).replace(/\s+/g, ''));
    var bytes = new Uint8Array(bin.length);
    for (var i = 0; i < bin.length; i++) bytes[i] = bin.charCodeAt(i);
    return new TextDecoder('utf-8', { fatal: !!fatal }).decode(bytes);
  }

  function utf8ToB64(text) {
    return btoa(utf8ToBinary(text));
  }

  // UTF-8 bytes of text as a string with one character per byte.
  function utf8ToBinary(text) {
    var bytes = new TextEncoder().encode(text);
    var bin = '';
    for (var i = 0; i < bytes.length; i += 0x8000) {
      bin += String.fromCharCode.apply(null, bytes.subarray(i, i + 0x8000));
    }
    return bin;
  }

  // Throws on bad UTF-8 when strict.
  function binaryToUtf8(bin, strict) {
    var bytes = new Uint8Array(bin.length);
    for (var i = 0; i < bin.length; i++) bytes[i] = bin.charCodeAt(i);
    return new TextDecoder('utf-8', { fatal: !!strict, ignoreBOM: true }).decode(bytes);
  }

  function b64Len(b64) {
    var s = String(b64).replace(/\s+/g, '');
    var pad = Math.min(2, s.length - s.replace(/=+$/, '').length);
    return Math.max(0, Math.floor(s.length * 3 / 4) - pad);
  }

  // Text that is not JSON: "key": "value" pairs by key name, then the value patterns.
  function redactPlain(s, rules, c) {
    var out = s.indexOf('"') === -1 ? s : s.replace(KV_RE, function (m, key, val) {
      if (val !== '""' && keyMatches(key, rules.keys)) {
        c.n++;
        return m.slice(0, m.length - val.length) + '"' + MASK + '"';
      }
      return m;
    });
    return rules.values ? redactString(out, c) : out;
  }

  // One line or frame: JSON (keeps the spaces around it) or plain text.
  function redactFragment(s, rules, c) {
    var t = wsTrim(s);
    if (t.charAt(0) === '{' || t.charAt(0) === '[') {
      var res = maskJsonText(t, rules, c);
      if (res) {
        if (!res.changed) return s;
        var lead = s.length - s.replace(/^[ \t\r\n]+/, '').length;
        return s.slice(0, lead) + res.text + s.slice(lead + t.length);
      }
    }
    return redactPlain(s, rules, c);
  }

  function redactLines(text, rules, c, sse) {
    var before = c.n;
    var out = text.split('\n').map(function (line) {
      if (!sse) return redactFragment(line, rules, c);
      var m = SSE_DATA_RE.exec(line);
      return m ? m[0] + redactFragment(line.slice(m[0].length), rules, c) : redactPlain(line, rules, c);
    });
    return c.n === before ? text : out.join('\n');
  }

  // raw: the body as a string with one character per byte. Returns null if it is not multipart,
  // else { text, omitted }. Text parts are masked by field name like form fields;
  // file and binary parts keep their headers, the content becomes a size note.
  function redactMultipart(raw, mime, rules, c) {
    var mt = mime || '';
    var bm = BOUNDARY_RE.exec(mt);
    if (!MULTIPART_RE.test(mt) || !bm) return null;
    var delim = '--' + (bm[1] || bm[2]);
    var pieces = raw.split(delim);
    if (pieces.length < 2) return null;
    var out = [];
    var omitted = 0;
    for (var i = 1; i < pieces.length; i++) {
      var piece = pieces[i];
      if (piece.slice(0, 2) === '--') { out.push(delim + '--\r\n'); break; }
      if (piece.slice(0, 2) === '\r\n') piece = piece.slice(2);
      else if (piece.charAt(0) === '\n') piece = piece.slice(1);
      if (piece.slice(-2) === '\r\n') piece = piece.slice(0, -2);
      else if (piece.slice(-1) === '\n') piece = piece.slice(0, -1);
      var sep = piece.indexOf('\r\n\r\n'), skip = 4;
      if (sep === -1) { sep = piece.indexOf('\n\n'); skip = 2; }
      var head = sep === -1 ? piece : piece.slice(0, sep);
      var body = sep === -1 ? '' : piece.slice(sep + skip);
      var headText = binaryToUtf8(head, false);
      var nm = PART_NAME_RE.exec(headText);
      var ct = PART_TYPE_RE.exec(headText);
      var value = null;
      if (!PART_FILE_RE.test(headText)) {
        try { value = binaryToUtf8(body, true); } catch (e) { value = null; }
        if (value !== null && value.indexOf('\u0000') !== -1) value = null;
      }
      var next;
      if (value === null) {
        if (body === '') next = '';
        else { next = '[binary omitted in safe mode: ' + body.length + ' bytes]'; omitted++; c.n++; }
      } else if (nm && value !== '' && keyMatches(nm[1], rules.keys)) {
        next = MASK;
        c.n++;
      } else {
        next = redactBodyText(value, ct ? ct[1] : '', rules, c);
      }
      out.push(delim + '\r\n' + headText + '\r\n\r\n' + next + '\r\n');
    }
    return { text: out.join(''), omitted: omitted };
  }

  function redactBodyText(text, mime, rules, c) {
    if (typeof text !== 'string' || text === '') return text;
    var mt = mime || '';
    var t = text.trim();
    if (/json/i.test(mt) || t.charAt(0) === '{' || t.charAt(0) === '[') {
      var res = maskJsonText(t, rules, c);
      if (res) return res.changed ? res.text : text;
    }
    var before;
    if (MULTIPART_RE.test(mt)) {
      before = c.n;
      var mp = redactMultipart(utf8ToBinary(text), mt, rules, c);
      if (mp) return c.n === before ? text : mp.text;
    }
    if (/x-www-form-urlencoded/i.test(mt)) return redactQueryString(text, rules, c, MASK_URL, true);
    if (/event-stream/i.test(mt) || SSE_START_RE.test(t)) return redactLines(text, rules, c, true);
    var sio = SOCKETIO_RE.exec(text);
    if (sio) { // Socket.IO frame: 42["event",{...}]
      before = c.n;
      var rest = redactFragment(text.slice(sio[0].length), rules, c);
      return c.n === before ? text : sio[0] + rest;
    }
    if (t.indexOf('\n') !== -1 && (/ndjson|jsonl/i.test(mt) || t.charAt(0) === '{' || t.charAt(0) === '[')) {
      return redactLines(text, rules, c, false);
    }
    if (FORM_TEXT_RE.test(t)) return redactQueryString(text, rules, c, MASK_URL, true);
    return redactPlain(text, rules, c);
  }

  function redactHeaders(headers, rules, c) {
    if (!Array.isArray(headers)) return headers;
    return headers.map(function (h) {
      var out = Object.assign({}, h);
      var name = String(h.name || '');
      var lname = name.toLowerCase();
      var value = h.value == null ? '' : String(h.value);
      var rm;
      if (value !== '' && headerMatches(name, rules)) {
        var scheme = /^(Bearer|Basic|Digest|Token)\s/i.exec(value);
        out.value = scheme ? scheme[1] + ' ' + MASK : MASK;
        c.n++;
      } else if (/^(location|referer|content-location|origin)$/i.test(name)) {
        out.value = redactUrl(value, rules, c);
      } else if (lname === 'refresh' && (rm = REFRESH_RE.exec(value))) {
        out.value = rm[1] + redactUrl(rm[2], rules, c);
      } else if (lname === 'link') {
        var v = value.replace(LINK_URL_RE, function (m, u) { return '<' + redactUrl(u, rules, c) + '>'; });
        out.value = rules.values ? redactString(v, c) : v;
      } else if (rules.values) {
        out.value = redactString(value, c);
      }
      return out;
    });
  }

  function redactCookies(cookies, c) {
    if (!Array.isArray(cookies)) return cookies;
    return cookies.map(function (ck) {
      var out = Object.assign({}, ck);
      if (ck.value != null && ck.value !== '') { out.value = MASK; c.n++; }
      return out;
    });
  }

  function redactParams(params, rules, c, urlKeys) {
    if (!Array.isArray(params)) return params;
    return params.map(function (p) {
      var out = Object.assign({}, p);
      if (p.value != null && p.value !== '' && paramMatches(p.name, rules, urlKeys)) { out.value = MASK; c.n++; }
      else if (rules.values && typeof p.value === 'string') out.value = redactString(p.value, c);
      return out;
    });
  }

  function omitBinary(holder, c) {
    holder.comment = 'Binary body omitted in safe mode (' + b64Len(holder.text) + ' bytes).';
    holder.text = '';
    delete holder.encoding;
    delete holder._encoding;
    c.n++;
  }

  function redactBinaryPost(pd, rules, c) {
    var res = null;
    var mime = pd.mimeType || '';
    if (MULTIPART_RE.test(mime)) {
      var raw = null;
      try { raw = atob(String(pd.text).replace(/\s+/g, '')); } catch (e) { raw = null; }
      if (raw !== null) res = redactMultipart(raw, mime, rules, c);
    }
    if (!res) { omitBinary(pd, c); return; }
    pd.text = res.text;
    delete pd._encoding;
    if (res.omitted) pd.comment = 'Contents of ' + res.omitted + ' file part(s) omitted in safe mode.';
  }

  function clone(obj) {
    if (typeof structuredClone === 'function') return structuredClone(obj);
    return JSON.parse(JSON.stringify(obj));
  }

  // Returns { entry: <redacted deep copy>, count: <number of masked values> }.
  // Binary bodies are left out (with a comment).
  function redactEntry(entry, rulesIn) {
    var rules = normalizeRules(rulesIn);
    var c = { n: 0 };
    var e = clone(entry || {});
    var req = e.request || {};
    var res = e.response || {};

    if (req.url) req.url = redactUrl(req.url, rules, c);
    req.headers = redactHeaders(req.headers, rules, c);
    req.cookies = redactCookies(req.cookies, c);
    req.queryString = redactParams(req.queryString, rules, c, true);
    if (req.postData) {
      if (typeof req.postData.text === 'string') {
        if (req.postData._encoding === 'base64') {
          if (req.postData.text !== '') redactBinaryPost(req.postData, rules, c);
        } else {
          req.postData.text = redactBodyText(req.postData.text, req.postData.mimeType, rules, c);
        }
      }
      req.postData.params = redactParams(req.postData.params, rules, c, true);
    }

    res.headers = redactHeaders(res.headers, rules, c);
    res.cookies = redactCookies(res.cookies, c);
    if (res.redirectURL) res.redirectURL = redactUrl(res.redirectURL, rules, c);
    if (typeof res._error === 'string') res._error = redactFreeText(res._error, rules, c);
    var content = res.content;
    if (content && typeof content.text === 'string' && content.text !== '') {
      if (content.encoding === 'base64') {
        if (isTextMime(content.mimeType)) {
          var decoded = null;
          try { decoded = b64ToUtf8(content.text, true); } catch (err) { decoded = null; }
          if (decoded === null) {
            omitBinary(content, c); // not UTF-8 text (compressed, broken): cannot be checked
          } else {
            var before = c.n;
            var red = redactBodyText(decoded, content.mimeType, rules, c);
            if (c.n !== before) content.text = utf8ToB64(red);
          }
        } else if (!isMediaMime(content.mimeType)) {
          omitBinary(content, c);
        }
      } else {
        content.text = redactBodyText(content.text, content.mimeType, rules, c);
      }
    }

    if (Array.isArray(e._webSocketMessages)) {
      e._webSocketMessages = e._webSocketMessages.map(function (m) {
        var out = Object.assign({}, m);
        if (typeof m.data === 'string') {
          if (m.opcode === 2) {
            if (m.data !== '') {
              out.data = '';
              out.comment = 'Binary message omitted in safe mode (' + b64Len(m.data) + ' bytes).';
              c.n++;
            }
          } else {
            out.data = redactBodyText(m.data, '', rules, c);
          }
        }
        return out;
      });
    }

    if (typeof e.comment === 'string') e.comment = redactFreeText(e.comment, rules, c);
    e.request = req;
    e.response = res;
    return { entry: e, count: c.n };
  }

  function redactHar(har, rulesIn) {
    var rules = normalizeRules(rulesIn);
    var out = clone(har);
    var total = 0;
    var entries = (out.log && out.log.entries) || [];
    out.log.entries = entries.map(function (en) {
      var r = redactEntry(en, rules);
      total += r.count;
      return r.entry;
    });
    if (Array.isArray(out.log.pages)) {
      out.log.pages = out.log.pages.map(function (p) {
        var cp = Object.assign({}, p);
        if (typeof cp.title === 'string') {
          var c = { n: 0 };
          cp.title = redactUrl(cp.title, rules, c);
          total += c.n;
        }
        return cp;
      });
    }
    var note = 'Sanitized by HAR Viewer: ' + total + ' values masked.';
    out.log.comment = out.log.comment ? out.log.comment + ' ' + note : note;
    return { har: out, count: total };
  }

  // ---------- parsing and summaries ----------

  function parseHar(text) {
    var obj;
    var t = String(text || '');
    if (t.charCodeAt(0) === 0xFEFF) t = t.slice(1);
    if (!t.trim()) throw new HarError('empty');
    try { obj = JSON.parse(t); } catch (e) { throw new HarError('notJson', e.message); }
    if (!obj || typeof obj !== 'object' || !obj.log || !Array.isArray(obj.log.entries)) {
      throw new HarError('noEntries');
    }
    return obj;
  }

  function category(mime, isWs) {
    if (isWs) return 'ws';
    var m = mime || '';
    if (/json|graphql|x-ndjson/.test(m)) return 'api';
    if (/xml/.test(m) && !/svg/.test(m)) return 'api';
    if (/html/.test(m)) return 'doc';
    if (/javascript|ecmascript/.test(m)) return 'js';
    if (/css/.test(m)) return 'css';
    if (/^image\//.test(m)) return 'img';
    if (/^font\/|woff|truetype|opentype/.test(m)) return 'font';
    if (/^(video|audio)\//.test(m) || /mpegurl|dash\+xml/.test(m)) return 'media';
    return 'other';
  }

  function statusClass(status) {
    if (!status) return 'failed';
    if (status < 200) return '1xx';
    if (status < 300) return '2xx';
    if (status < 400) return '3xx';
    if (status < 500) return '4xx';
    return '5xx';
  }

  function summarize(entry, index) {
    var req = entry.request || {};
    var res = entry.response || {};
    var url = String(req.url || '');
    var scheme = '', host = '', path = url;
    var m = /^([a-z][a-z0-9+.-]*):\/\/([^\/?#]*)([^#]*)/i.exec(url);
    if (m) { scheme = m[1].toLowerCase(); host = m[2]; path = m[3] || '/'; }
    var content = res.content || {};
    var mime = String(content.mimeType || '').split(';')[0].trim().toLowerCase();
    var status = typeof res.status === 'number' ? res.status : Number(res.status) || 0;
    var isWs = status === 101 || scheme === 'ws' || scheme === 'wss' ||
      entry._resourceType === 'websocket' || Array.isArray(entry._webSocketMessages);
    var size = 0;
    if (typeof content.size === 'number' && content.size >= 0) size = content.size;
    else if (typeof res.bodySize === 'number' && res.bodySize >= 0) size = res.bodySize;
    else if (typeof content.text === 'string') size = content.text.length;
    var start = Date.parse(entry.startedDateTime);
    var time = typeof entry.time === 'number' && entry.time >= 0 ? entry.time : 0;
    return {
      index: index,
      method: String(req.method || '').toUpperCase(),
      url: url,
      scheme: scheme,
      host: host,
      path: path,
      status: status,
      statusText: String(res.statusText || ''),
      statusClass: statusClass(status),
      mime: mime,
      type: category(mime, isWs),
      size: size,
      time: time,
      start: isNaN(start) ? null : start,
      wsCount: Array.isArray(entry._webSocketMessages) ? entry._webSocketMessages.length : 0
    };
  }

  function stats(rows) {
    var hosts = {}, errors = 0, bytes = 0, t0 = Infinity, t1 = -Infinity;
    rows.forEach(function (r) {
      if (r.host) hosts[r.host] = (hosts[r.host] || 0) + 1;
      if (r.status === 0 || r.status >= 400) errors++;
      bytes += r.size || 0;
      if (r.start != null) {
        if (r.start < t0) t0 = r.start;
        if (r.start + r.time > t1) t1 = r.start + r.time;
      }
    });
    return {
      requests: rows.length,
      errors: errors,
      hosts: Object.keys(hosts).length,
      hostCounts: hosts,
      bytes: bytes,
      t0: t0 === Infinity ? null : t0,
      span: t0 === Infinity ? 0 : Math.max(0, t1 - t0)
    };
  }

  // Returns { kind: 'text'|'binary'|'empty', text?, base64?, mime }.
  function decodeContent(content) {
    var c = content || {};
    var mime = String(c.mimeType || '').split(';')[0].trim().toLowerCase();
    if (typeof c.text !== 'string' || c.text === '') return { kind: 'empty', mime: mime };
    if (c.encoding === 'base64') {
      if (isTextMime(mime)) {
        try { return { kind: 'text', text: b64ToUtf8(c.text), mime: mime }; } catch (e) { /* fall through */ }
      }
      return { kind: 'binary', base64: c.text.replace(/\s+/g, ''), mime: mime };
    }
    return { kind: 'text', text: c.text, mime: mime };
  }

  function prettyJson(text) {
    if (typeof text !== 'string') return null;
    var t = text.trim();
    if (!t || (t.charAt(0) !== '{' && t.charAt(0) !== '[')) return null;
    try { return JSON.stringify(JSON.parse(t), null, 2); } catch (e) { return null; }
  }

  // ---------- cURL ----------

  function shellQuote(s) {
    return "'" + String(s).replace(/'/g, "'\\''") + "'";
  }

  function requestBody(req) {
    var pd = req.postData;
    if (!pd) return null;
    if (typeof pd.text === 'string') return pd.text;
    if (Array.isArray(pd.params)) {
      return pd.params.map(function (p) {
        return encodeURIComponent(p.name || '') + '=' + encodeURIComponent(p.value || '');
      }).join('&');
    }
    return null;
  }

  function buildCurl(entry) {
    var req = (entry && entry.request) || {};
    var method = String(req.method || 'GET').toUpperCase();
    var body = requestBody(req);
    var lines = ['curl ' + shellQuote(req.url || '')];
    if (!(method === 'GET' && body == null) && !(method === 'POST' && body != null && body !== '')) {
      lines.push('-X ' + method);
    }
    var compressed = false;
    (req.headers || []).forEach(function (h) {
      var n = String(h.name || '');
      var ln = n.toLowerCase();
      if (!n || n.charAt(0) === ':' || ln === 'content-length' || ln === 'host' || ln === 'connection') return;
      if (ln === 'accept-encoding') { compressed = true; return; }
      lines.push('-H ' + shellQuote(n + ': ' + (h.value == null ? '' : h.value)));
    });
    if (body != null && body !== '') lines.push('--data-raw ' + shellQuote(body));
    if (compressed) lines.push('--compressed');
    return lines.join(' \\\n  ');
  }

  return {
    MASK: MASK,
    DEFAULT_RULES: DEFAULT_RULES,
    HarError: HarError,
    normalizeRules: normalizeRules,
    keyMatches: keyMatches,
    headerMatches: headerMatches,
    redactString: redactString,
    redactUrl: redactUrl,
    redactBodyText: redactBodyText,
    redactHeaders: redactHeaders,
    redactEntry: redactEntry,
    redactHar: redactHar,
    parseHar: parseHar,
    summarize: summarize,
    statusClass: statusClass,
    stats: stats,
    decodeContent: decodeContent,
    prettyJson: prettyJson,
    isTextMime: isTextMime,
    buildCurl: buildCurl,
    shellQuote: shellQuote
  };
});
