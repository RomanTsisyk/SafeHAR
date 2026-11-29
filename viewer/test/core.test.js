'use strict';
// Run: node --test test/   (after: node test/make-fixtures.js)
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('fs');
const path = require('path');
const C = require('../src/core.js');

const FIX = path.join(__dirname, 'fixtures');
const read = (f) => fs.readFileSync(path.join(FIX, f), 'utf8');
const SECRETS = JSON.parse(read('secrets.json'));

test('keyMatches: word and whole-key matching', () => {
  const k = C.DEFAULT_RULES.keys;
  for (const yes of ['accessToken', 'refresh_token', 'X-Auth-Token', 'password', 'firstName', 'dateOfBirth', 'cardNumber', 'pinCode', 'phoneNumber', 'user_email', 'SESSIONID', 'sessionId']) {
    assert.ok(C.keyMatches(yes, k), 'should match: ' + yes);
  }
  for (const no of ['spinner', 'scorecard', 'company', 'author', 'shipping', 'eventId', 'odds', 'gzip', 'markets']) {
    assert.ok(!C.keyMatches(no, k), 'should not match: ' + no);
  }
});

test('redactString: JWT, Bearer, email, card; keeps timestamps and ids', () => {
  const c = { n: 0 };
  const s = 'jwt ' + SECRETS.jwt + ' auth Bearer abcdefgh12345678 mail ' + SECRETS.email + ' card 4111 1111 1111 1111';
  const out = C.redactString(s, c);
  assert.ok(!out.includes(SECRETS.jwt));
  assert.ok(!out.includes('abcdefgh12345678'));
  assert.ok(out.includes('Bearer ' + C.MASK));
  assert.ok(!out.includes(SECRETS.email));
  assert.ok(!out.includes('4111 1111 1111 1111'));
  assert.equal(c.n, 4);
  // 13-digit ms timestamp, 16-digit non-Luhn number, 16-digit µs timestamp starting with 1: kept.
  for (const keep of ['1763805600000', '4111111111111112', '1763805600000000']) {
    assert.equal(C.redactString('v ' + keep, { n: 0 }), 'v ' + keep);
  }
});

test('redactUrl: query keys and secret-looking values; keeps the rest', () => {
  const c = { n: 0 };
  const u = C.redactUrl('https://h.test/a/b?lang=en&access_token=xyz123&mail=a%40b.test#frag', C.normalizeRules(), c);
  assert.equal(u, 'https://h.test/a/b?lang=en&access_token=REDACTED&mail=REDACTED#frag');
  assert.equal(c.n, 2);
  assert.equal(C.redactUrl('https://h.test/users/a@b.test/x', C.normalizeRules(), { n: 0 }), 'https://h.test/users/REDACTED/x');
});

test('redactHar: no fixture secret survives in the safe copy', () => {
  for (const f of ['sample-proxy.har', 'sample-chucker.har', 'sample-edge.har']) {
    const har = C.parseHar(read(f));
    const original = JSON.stringify(har);
    const { har: safe, count } = C.redactHar(har, C.DEFAULT_RULES);
    // Text of a HAR plus its decoded base64 text bodies.
    const fullText = (h) => JSON.stringify(h) + '\n' + h.log.entries
      .map((e) => e.response && e.response.content)
      .filter((c) => c && c.encoding === 'base64' && C.isTextMime(c.mimeType))
      .map((c) => Buffer.from(c.text, 'base64').toString('utf8'))
      .join('\n');
    const before = fullText(har);
    const all = fullText(safe);
    const present = Object.keys(SECRETS).filter((k) => before.includes(SECRETS[k]));
    assert.ok(present.length >= 5, f + ': fixture has too few secrets');
    for (const k of present) {
      assert.ok(!all.includes(SECRETS[k]), f + ': secret "' + k + '" survived');
    }
    assert.ok(count > 0, f + ': nothing was masked');
    assert.match(safe.log.comment, /Sanitized by HAR Viewer/);
    // The original object is untouched.
    assert.equal(JSON.stringify(har), original);
  }
});

test('redactHar: useful data stays', () => {
  const har = C.parseHar(read('sample-proxy.har'));
  const text = JSON.stringify(C.redactHar(har).har);
  for (const keep of ['PAYMENT_PROVIDER_TIMEOUT', 'trace-abc-123', 'Match result', 'emailVerified\\":true', '\\"expiresIn\\":3600', 'Team A v Team B', 'lang=en', 'utm=app']) {
    assert.ok(text.includes(keep), 'lost: ' + keep);
  }
});

test('redactEntry: base64 JSON body is decoded, masked and re-encoded', () => {
  const har = C.parseHar(read('sample-proxy.har'));
  const e = har.log.entries.find((x) => x.request.url.endsWith('/account/summary'));
  const r = C.redactEntry(e);
  const body = Buffer.from(r.entry.response.content.text, 'base64').toString('utf8');
  assert.ok(!body.includes(SECRETS.b64Email));
  assert.ok(body.includes('"bets":3'));
});

test('redactEntry: binary image stays byte-identical', () => {
  const har = C.parseHar(read('sample-proxy.har'));
  const e = har.log.entries.find((x) => x.request.url.endsWith('logo.png'));
  assert.equal(C.redactEntry(e).entry.response.content.text, e.response.content.text);
});

test('redactEntry: rules with values:false still mask headers and keys', () => {
  const har = C.parseHar(read('sample-proxy.har'));
  const login = har.log.entries[0];
  const r = C.redactEntry(login, { headers: ['set-cookie'], keys: ['password', 'token'], values: false });
  const text = JSON.stringify(r.entry);
  assert.ok(!text.includes(SECRETS.password));
  assert.ok(!text.includes(SECRETS.refresh));
  assert.ok(text.includes(SECRETS.email), 'email has no key rule and value matching is off');
});

test('parseHar: errors have codes', () => {
  assert.throws(() => C.parseHar(''), (e) => e.code === 'empty');
  assert.throws(() => C.parseHar('{nope'), (e) => e.code === 'notJson');
  assert.throws(() => C.parseHar(read('not-a-har.json')), (e) => e.code === 'noEntries');
  assert.equal(C.parseHar('\uFEFF{"log":{"entries":[]}}').log.entries.length, 0);
});

test('summarize: types, status classes, websocket', () => {
  const har = C.parseHar(read('sample-proxy.har'));
  const rows = har.log.entries.map(C.summarize);
  const byUrl = (s) => rows.find((r) => r.url.includes(s));
  assert.equal(byUrl('logo.png').type, 'img');
  assert.equal(byUrl('widget.js').type, 'js');
  assert.equal(byUrl('app.css').type, 'css');
  assert.equal(byUrl('/help').type, 'doc');
  assert.equal(byUrl('wss://').type, 'ws');
  assert.equal(byUrl('wss://').wsCount, 4);
  assert.equal(byUrl('analytics').statusClass, 'failed');
  assert.equal(byUrl('deposit').statusClass, '5xx');
  assert.equal(byUrl('/account/pin').statusClass, '4xx');
  assert.equal(byUrl('/sports/home').host, 'api.example.test');
  const st = C.stats(rows);
  assert.equal(st.requests, rows.length);
  assert.ok(st.errors >= 4);
  assert.ok(st.span > 0);
});

test('buildCurl: quoting, method, body, compressed', () => {
  const e = {
    request: {
      method: 'POST', url: "https://h.test/a?b=1",
      headers: [{ name: ':authority', value: 'h.test' }, { name: 'Content-Type', value: 'application/json' }, { name: 'Accept-Encoding', value: 'gzip' }, { name: 'X-Q', value: "it's" }],
      postData: { mimeType: 'application/json', text: '{"a":"it\'s"}' }
    }
  };
  const c = C.buildCurl(e);
  assert.ok(c.startsWith("curl 'https://h.test/a?b=1'"));
  assert.ok(!c.includes('-X POST'), 'POST with body needs no -X');
  assert.ok(!c.includes(':authority'));
  assert.ok(c.includes("-H 'X-Q: it'\\''s'"));
  assert.ok(c.includes("--data-raw '{\"a\":\"it'\\''s\"}'"));
  assert.ok(c.includes('--compressed'));
  assert.ok(C.buildCurl({ request: { method: 'DELETE', url: 'https://h.test/x', headers: [] } }).includes('-X DELETE'));
});

// ---------- masking gaps found in the 2026-11-23 review ----------

const R = C.normalizeRules();
const body = (text, mime) => C.redactBodyText(text, mime || '', R, { n: 0 });
const url = (u) => C.redactUrl(u, R, { n: 0 });
const header = (name, value) => C.redactHeaders([{ name, value }], R, { n: 0 })[0].value;
const b64 = (s) => Buffer.from(s, 'latin1').toString('base64');

test('keys: new names; whole-key rules keep compound names (H2)', () => {
  for (const k of ['otp', 'verificationCode', 'credentials', 'signature', 'privateKey', 'cvv2', 'securityCode',
    'pass', 'passcode', 'nonce', 'hmac', 'clientKey', 'givenName', 'familyName', 'accountNumber', 'sortCode', 'deviceId', 'sig']) {
    assert.ok(C.keyMatches(k, R.keys), 'should match: ' + k);
  }
  for (const k of ['countryCode', 'statusCode', 'errorCode', 'passThrough', 'key', 'sortKey', 'lat', 'lng', 'ip']) {
    assert.ok(!C.keyMatches(k, R.keys), 'should not match: ' + k);
  }
  // "code" in JSON is mostly an API error code: visible. In a URL or a form it is an OAuth/OTP code: masked.
  assert.deepEqual(JSON.parse(body('{"countryCode":"GB","statusCode":200,"code":0,"key":"football"}')),
    { countryCode: 'GB', statusCode: 200, code: 0, key: 'football' });
  assert.ok(!url('https://h.test/cb?code=abc123&state=s1').includes('abc123'));
  assert.ok(!body('grant_type=authorization_code&code=abc123', 'application/x-www-form-urlencoded').includes('abc123'));
});

test('email pattern stays fast on long tokens; very deep JSON is left out', () => {
  const blob = 'a'.repeat(400000);
  const t0 = Date.now();
  assert.equal(body(blob, 'text/plain'), blob);
  assert.ok(Date.now() - t0 < 2000);
  assert.ok(!body('contact jane@example.com now', 'text/plain').includes('jane@example.com'));
  const deep = '['.repeat(20000) + '1' + ']'.repeat(20000);
  assert.equal(JSON.parse(body(deep)), '[REDACTED: nested too deep]');
  assert.deepEqual(JSON.parse(body('[{"name":"password","value":"x1"},{"name":"theme","value":"dark"}]')).map((o) => o.value), [C.MASK, 'dark']);
});

test('headers: new names and "*" rules (H2)', () => {
  for (const n of ['X-Goog-Api-Key', 'X-Signature', 'Ocp-Apim-Subscription-Key', 'Sec-WebSocket-Protocol', 'X-Device-Token', 'X-Client-Secret', 'X-Auth', 'My-Apikey']) {
    assert.equal(header(n, 'v4lue-123'), C.MASK, n);
  }
  for (const n of ['Content-Type', ':authority', 'WWW-Authenticate', 'Sec-WebSocket-Key', 'X-Request-Id']) {
    assert.equal(header(n, 'v4lue-123'), 'v4lue-123', n);
  }
});

test('headers: "*" is a glob; signatures and device ids are masked', () => {
  for (const n of ['Api-Sig', 'X-Request-Sig', 'X-Device-Identifier', 'X-Device-Id', 'X-Crashlytics-Installation-Id', 'X-UA-Channel-Id', 'X-Advertising-Id']) {
    assert.equal(header(n, 'v4lue-123'), C.MASK, n);
  }
  for (const n of ['Api-Sig-Status', 'X-Signal', 'Sig-Version']) {
    assert.equal(header(n, 'v4lue-123'), 'v4lue-123', n);
  }
});

test('urls: query names, fragment, matrix, userinfo, Refresh and Link (H2, M3)', () => {
  assert.equal(url('https://h.test/k?X-Amz-Signature=d&sig=s&key=k&code=c&state=st'), 'https://h.test/k?X-Amz-Signature=REDACTED&sig=REDACTED&key=REDACTED&code=REDACTED&state=st');
  assert.equal(url('myapp://cb#access_token=t1&state=s'), 'myapp://cb#access_token=REDACTED&state=s');
  assert.equal(url('https://h.test/app;jsessionid=AB12;v=2/x'), 'https://h.test/app;jsessionid=REDACTED;v=2/x');
  assert.equal(url('https://bob:hunter2@api.example.com/x'), 'https://REDACTED@api.example.com/x');
  assert.equal(header('Refresh', '0; url=https://x.test/y?token=t1'), '0; url=https://x.test/y?token=REDACTED');
  assert.equal(header('Link', '<https://x.test/y?access_token=t1>; rel=next'), '<https://x.test/y?access_token=REDACTED>; rel=next');
});

test('bodies: duplicate keys, JSON in strings, NDJSON, SSE, Socket.IO, text forms, cut JSON (M1, L3)', () => {
  assert.equal(body('{"password":"hunter2","password":""}', 'application/json'), '{"password":""}');
  assert.equal(JSON.parse(JSON.parse(body('{"p":"{\\"token\\":\\"t\\"}"}')).p).token, C.MASK);
  assert.equal(body('{"token":"t1"}\n{"id":2}\n', 'application/x-ndjson'), '{"token":"[REDACTED]"}\n{"id":2}\n');
  assert.equal(body('data: {"accessToken":"t1"}\n\n', 'text/event-stream'), 'data: {"accessToken":"[REDACTED]"}\n\n');
  assert.equal(body('42["login",{"password":"p1"}]'), '42["login",{"password":"[REDACTED]"}]');
  assert.equal(body('user=bob&password=p1', 'text/plain'), 'user=bob&password=REDACTED');
  assert.equal(body('{"password":"p1","data":"aaa', 'application/json'), '{"password":"[REDACTED]","data":"aaa');
  const text = '{ "odds": 2.50 }';
  assert.equal(body(text, 'application/json'), text, 'unmasked JSON keeps its text');
});

test('binary bodies are left out; multipart text parts are masked (H1)', () => {
  const mp = '--b\r\nContent-Disposition: form-data; name="password"\r\n\r\nhunter2\r\n' +
    '--b\r\nContent-Disposition: form-data; name="f"; filename="a.png"\r\n\r\n\x89PNG\x00FILESECRET\r\n--b--\r\n';
  const r = C.redactEntry({
    request: { postData: { mimeType: 'multipart/form-data; boundary=b', text: b64(mp), _encoding: 'base64' } },
    response: { content: { mimeType: 'application/x-protobuf', encoding: 'base64', text: b64('\x0asecret') } },
    _webSocketMessages: [{ opcode: 2, data: b64('{"token":"t"}') }]
  });
  const pd = r.entry.request.postData;
  assert.ok(!pd.text.includes('hunter2') && !pd.text.includes('FILESECRET') && pd.text.includes('filename="a.png"'));
  assert.equal(pd._encoding, undefined);
  assert.equal(r.entry.response.content.text, '');
  assert.match(r.entry.response.content.comment, /omitted in safe mode \(7 bytes\)/);
  assert.equal(r.entry._webSocketMessages[0].data, '');
  assert.equal(r.count, 4);
});

test('comment and _error are masked (L4)', () => {
  const r = C.redactEntry({ comment: 'failed https://x.test/a?token=t1', response: { _error: 'error for jane@example.com' } });
  assert.equal(r.entry.comment, 'failed https://x.test/a?token=REDACTED');
  assert.equal(r.entry.response._error, 'error for [REDACTED]');
});
