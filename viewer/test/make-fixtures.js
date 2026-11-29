#!/usr/bin/env node
/*
 * Writes test/fixtures/*.har with fake data only (example.test hosts, fake tokens).
 * SECRETS lists every value that must not survive redaction.
 */
'use strict';
const fs = require('fs');
const path = require('path');

const OUT = path.join(__dirname, 'fixtures');

const SECRETS = {
  jwt: 'eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJzdWIiOiJ0ZXN0LXVzZXItNDIiLCJleHAiOjE5MDAwMDAwMDB9.c2lnbmF0dXJlLXRlc3QtdmFsdWU',
  refresh: 'rt_9f8e7d6c5b4a3210',
  password: 'Hunter2-Test!',
  email: 'jane.tester@example.com',
  phone: '+447700900123',
  card: '4111111111111111',
  cookie: 'sess_abc123XYZ',
  apiKey: 'test-api-key-0001',
  pin: '4321',
  dob: '1990-01-01',
  queryToken: 'qtok_5566778899',
  wsToken: 'wsTok_1122',
  redirectToken: 'redir_7788',
  b64Email: 'b64.user@example.com',
  // sample-edge.har
  mpPassword: 'mpPass-7781',
  fileBytes: 'FILESECRET-42',
  protoSecret: 'protoSecret-31',
  grpcResp: 'grpcResp-55',
  brokenUtf8: 'brokenJson-56',
  otp: 'otp-918273',
  oauthCode: 'oauthCode-123',
  nvPass: 'nvPass-99',
  dupPass: 'dupPass-11',
  nestTok: 'nestTok-22',
  ndTok: 'ndTok-33',
  sseTok: 'sseTok-44',
  sioPass: 'sioPass-55',
  ftPass: 'ftPass-66',
  fragTok: 'fragTok-77',
  jsess: 'JSESS-88',
  uiPass: 'uiPass-99',
  refTok: 'refTok-10',
  linkTok: 'linkTok-12',
  googKey: 'googKey-13',
  devTok: 'devTok-14',
  amzSig: 'amzSig-15',
  urlKey: 'urlKey-16',
  cmtTok: 'cmtTok-17',
  errMail: 'err.user@example.test',
  jsonpPass: 'jsonpPass-18',
  wsBin: 'wsBin-19'
};

const T0 = Date.parse('2026-11-22T10:00:00.000Z');
let clock = 0;

function hdr(obj) { return Object.keys(obj).map((name) => ({ name, value: String(obj[name]) })); }

function entry(o) {
  clock += o.gap == null ? 120 : o.gap;
  const time = o.time == null ? 80 : o.time;
  const url = o.url;
  const qs = [];
  const q = url.indexOf('?');
  if (q !== -1) {
    url.slice(q + 1).split('&').forEach((p) => {
      const [k, v = ''] = p.split('=');
      qs.push({ name: decodeURIComponent(k), value: decodeURIComponent(v) });
    });
  }
  const resText = o.resText == null ? '' : o.resText;
  const e = {
    startedDateTime: new Date(T0 + clock).toISOString(),
    time,
    request: {
      method: o.method || 'GET',
      url,
      httpVersion: 'HTTP/2.0',
      headers: hdr(Object.assign({ 'User-Agent': 'okhttp/4.12.0', Accept: 'application/json', 'Accept-Encoding': 'gzip' }, o.reqHeaders || {})),
      queryString: qs,
      cookies: o.reqCookies || [],
      headersSize: -1,
      bodySize: o.reqBody ? o.reqBody.length : 0
    },
    response: {
      status: o.status == null ? 200 : o.status,
      statusText: o.statusText || (o.status === 0 ? '' : 'OK'),
      httpVersion: 'HTTP/2.0',
      headers: hdr(Object.assign({ 'Content-Type': o.mime || 'application/json; charset=utf-8' }, o.resHeaders || {})),
      cookies: o.resCookies || [],
      content: Object.assign({ size: o.size == null ? Buffer.byteLength(resText) : o.size, mimeType: o.mime || 'application/json; charset=utf-8' },
        o.encoding ? { encoding: o.encoding } : {}, resText !== '' ? { text: resText } : {}),
      redirectURL: o.redirectURL || '',
      headersSize: -1,
      bodySize: o.size == null ? Buffer.byteLength(resText) : o.size
    },
    cache: {},
    timings: o.timings || { blocked: 1, dns: 0, connect: 0, ssl: 0, send: 1, wait: Math.max(time - 10, 1), receive: 8 },
    serverIPAddress: '192.0.2.10'
  };
  if (o.reqBody != null) e.request.postData = { mimeType: o.reqMime || 'application/json; charset=utf-8', text: o.reqBody };
  if (o.ws) { e._resourceType = 'websocket'; e._webSocketMessages = o.ws; }
  if (o.extra) Object.assign(e, o.extra);
  return e;
}

const auth = { Authorization: 'Bearer ' + SECRETS.jwt };
const PNG_1x1 = 'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==';

function proxyEntries() {
  clock = 0;
  const list = [];
  list.push(entry({
    method: 'POST', url: 'https://api.example.test/auth/login', time: 420,
    reqBody: JSON.stringify({ username: 'jane', password: SECRETS.password, deviceId: 'dev-001' }),
    resText: JSON.stringify({ accessToken: SECRETS.jwt, refresh_token: SECRETS.refresh, expiresIn: 3600, user: { id: 42, email: SECRETS.email, phoneNumber: SECRETS.phone, dateOfBirth: SECRETS.dob, emailVerified: true } }),
    resCookies: [{ name: 'SESSION', value: SECRETS.cookie, path: '/', httpOnly: true, secure: true }],
    resHeaders: { 'Set-Cookie': 'SESSION=' + SECRETS.cookie + '; Path=/; HttpOnly; Secure' }
  }));
  list.push(entry({
    url: 'https://api.example.test/account/profile', reqHeaders: Object.assign({ Cookie: 'SESSION=' + SECRETS.cookie }, auth),
    reqCookies: [{ name: 'SESSION', value: SECRETS.cookie }],
    resText: JSON.stringify({ id: 42, firstName: 'Jane', lastName: 'Tester', address: { line1: '1 Test Street', postcode: 'TE1 1ST' }, contact: 'Reach me at ' + SECRETS.email, balance: 25.5, currency: 'GBP' })
  }));
  list.push(entry({
    url: 'https://api.example.test/sports/home?lang=en&access_token=' + SECRETS.queryToken, reqHeaders: auth, time: 1850,
    resText: JSON.stringify({ sections: Array.from({ length: 12 }, (_, i) => ({ id: i, title: 'Section ' + i, events: [{ id: 1000 + i, name: 'Team A v Team B', odds: [1.8, 3.4, 4.2] }] })) })
  }));
  list.push(entry({
    method: 'POST', url: 'https://api.example.test/payments/deposit', reqHeaders: Object.assign({ 'X-Api-Key': SECRETS.apiKey }, auth),
    reqBody: JSON.stringify({ amount: 10, cardNumber: SECRETS.card, cvv: '123', note: 'card ' + SECRETS.card }),
    status: 500, statusText: 'Internal Server Error',
    resText: JSON.stringify({ error: 'PAYMENT_PROVIDER_TIMEOUT', message: 'Provider did not answer in 30 s', traceId: 'trace-abc-123' })
  }));
  list.push(entry({
    method: 'POST', url: 'https://api.example.test/account/pin', reqMime: 'application/x-www-form-urlencoded',
    reqBody: 'username=jane&pin=' + SECRETS.pin + '&remember=true', status: 401, statusText: 'Unauthorized',
    resText: JSON.stringify({ error: 'INVALID_PIN' })
  }));
  list.push(entry({
    url: 'https://api.example.test/promo/redirect', status: 302, statusText: 'Found', mime: 'text/html',
    resHeaders: { Location: 'https://www.example.test/landing?token=' + SECRETS.redirectToken + '&utm=app' },
    redirectURL: 'https://www.example.test/landing?token=' + SECRETS.redirectToken + '&utm=app'
  }));
  list.push(entry({ url: 'https://api.example.test/config', status: 304, statusText: 'Not Modified', resText: '' }));
  list.push(entry({
    url: 'https://api.example.test/account/summary', reqHeaders: auth, encoding: 'base64',
    resText: Buffer.from(JSON.stringify({ name: 'Jane', mail: SECRETS.b64Email, bets: 3 })).toString('base64')
  }));
  list.push(entry({ url: 'https://cdn.example.test/img/logo.png', mime: 'image/png', encoding: 'base64', resText: PNG_1x1, size: 70 }));
  list.push(entry({ url: 'https://cdn.example.test/js/widget.js', mime: 'application/javascript', resText: 'console.log("widget");' }));
  list.push(entry({ url: 'https://cdn.example.test/css/app.css', mime: 'text/css', resText: 'body{margin:0}' }));
  list.push(entry({ url: 'https://www.example.test/help', mime: 'text/html; charset=utf-8', resText: '<!doctype html><title>Help</title><p>Contact support@example.test</p>' }));
  list.push(entry({ url: 'https://analytics.example.test/collect?event=open&uid=42', method: 'POST', status: 0, statusText: '', reqBody: '{"event":"open"}', resText: '', time: 0 }));
  // Failed request: no answer from the server, status 0.
  list[list.length - 1].response = { status: 0, statusText: '', httpVersion: '', headers: [], cookies: [], content: { size: 0, mimeType: '' }, redirectURL: '', headersSize: -1, bodySize: -1, _error: 'net::ERR_CONNECTION_RESET' };
  list.push(entry({
    url: 'wss://ws.example.test/odds', status: 101, statusText: 'Switching Protocols', mime: '', resText: '', time: 30000,
    reqHeaders: { Authorization: 'Bearer ' + SECRETS.jwt },
    ws: [
      { type: 'send', time: (T0 + clock + 50) / 1000, opcode: 1, data: JSON.stringify({ op: 'auth', token: SECRETS.wsToken }) },
      { type: 'receive', time: (T0 + clock + 120) / 1000, opcode: 1, data: JSON.stringify({ op: 'ok' }) },
      { type: 'receive', time: (T0 + clock + 900) / 1000, opcode: 1, data: JSON.stringify({ op: 'odds', eventId: 1001, odds: [1.75, 3.5, 4.4] }) },
      { type: 'receive', time: (T0 + clock + 1500) / 1000, opcode: 2, data: 'AAEC' }
    ]
  }));
  for (let i = 0; i < 30; i++) {
    list.push(entry({
      url: 'https://api.example.test/events/' + (2000 + i) + '/markets?page=' + (i % 3), gap: 60, time: 40 + (i * 37) % 300,
      status: i === 17 ? 404 : 200, statusText: i === 17 ? 'Not Found' : 'OK',
      resText: JSON.stringify({ eventId: 2000 + i, markets: [{ id: i, name: 'Match result', selections: 3 }] })
    }));
  }
  return list;
}

// Bodies and headers that masking once missed: binary, multipart, NDJSON, SSE, Socket.IO, URL corners.
function edgeEntries() {
  clock = 0;
  const S = SECRETS;
  const b64 = (s) => Buffer.from(s, 'latin1').toString('base64');
  const list = [];
  const mp = '--XyZ\r\nContent-Disposition: form-data; name="username"\r\n\r\njane\r\n' +
    '--XyZ\r\nContent-Disposition: form-data; name="password"\r\n\r\n' + S.mpPassword + '\r\n' +
    '--XyZ\r\nContent-Disposition: form-data; name="meta"\r\nContent-Type: application/json\r\n\r\n{"otp":"' + S.otp + '","countryCode":"GB"}\r\n' +
    '--XyZ\r\nContent-Disposition: form-data; name="photo"; filename="id.png"\r\nContent-Type: image/png\r\n\r\n\x89PNG\x00\x00' + S.fileBytes + '\x00\xff\r\n' +
    '--XyZ--\r\n';
  const e1 = entry({ method: 'POST', url: 'https://api.example.test/kyc/upload', reqMime: 'multipart/form-data; boundary=XyZ', reqBody: '' });
  e1.request.postData = { mimeType: 'multipart/form-data; boundary=XyZ', text: b64(mp), _encoding: 'base64', params: [] };
  list.push(e1);
  const e2 = entry({ method: 'POST', url: 'https://api.example.test/rpc', reqBody: '', mime: 'application/grpc', encoding: 'base64',
    resText: b64('\x00\x00\x00\x00\x10\x0a\x0e' + S.grpcResp) });
  e2.request.postData = { mimeType: 'application/x-protobuf', text: b64('\x0a\x0e' + S.protoSecret + '\x00\x01'), _encoding: 'base64' };
  list.push(e2);
  list.push(entry({ url: 'https://api.example.test/gz', mime: 'application/json', encoding: 'base64', resText: b64('\x1f\x8b\x08\xff{"token":"' + S.brokenUtf8 + '"}') }));
  list.push(entry({
    method: 'POST', url: 'https://api.example.test/verify?code=' + S.oauthCode + '&state=keepState&key=' + S.urlKey + '&X-Amz-Signature=' + S.amzSig,
    reqBody: JSON.stringify({ verificationCode: 'x' + S.otp, code: 'E_TIMEOUT', countryCode: 'GB', statusCode: 200, errorCode: 'E42', fields: [{ name: 'password', value: S.nvPass }, { name: 'nickname', value: 'kept-nick' }], payload: JSON.stringify({ token: S.nestTok, sport: 'football' }) }),
    resText: '{"password":"' + S.dupPass + '","password":"","market":"1x2"}'
  }));
  list.push(entry({ url: 'https://api.example.test/feed', mime: 'application/x-ndjson',
    resText: JSON.stringify({ id: 1, token: S.ndTok }) + '\n' + JSON.stringify({ id: 2, name: 'kept-line' }) + '\n' }));
  list.push(entry({ url: 'https://api.example.test/stream', mime: 'text/event-stream',
    resText: 'event: auth\ndata: {"accessToken":"' + S.sseTok + '","n":1}\n\ndata: plain kept-sse\n\n' }));
  list.push(entry({ method: 'POST', url: 'https://api.example.test/legacy', reqMime: 'text/plain', reqBody: 'user=jim&password=' + S.ftPass + '&lang=en',
    mime: 'application/javascript', resText: 'cb({"password":"' + S.jsonpPass + '","ok":true})' }));
  list.push(entry({
    url: 'https://bob:' + S.uiPass + '@api.example.test/app;jsessionid=' + S.jsess + ';v=2/home', status: 302, statusText: 'Found', mime: 'text/html',
    reqHeaders: { 'X-Goog-Api-Key': S.googKey, 'X-Device-Token': S.devTok, 'X-Request-Id': 'req-kept-1' },
    resHeaders: { Location: 'app://cb#access_token=' + S.fragTok + '&state=keepFrag', Refresh: '0; url=https://www.example.test/?token=' + S.refTok + '&page=2', Link: '<https://api.example.test/p?access_token=' + S.linkTok + '&page=3>; rel=next' }
  }));
  const e9 = entry({ url: 'https://api.example.test/fail', status: 0, statusText: '', resText: '' });
  e9.response._error = 'net error for ' + S.errMail;
  e9.comment = 'failed https://api.example.test/x?token=' + S.cmtTok + '&n=1';
  list.push(e9);
  list.push(entry({
    url: 'wss://ws.example.test/socket.io/?EIO=4&transport=websocket', status: 101, statusText: 'Switching Protocols', mime: '', resText: '',
    ws: [
      { type: 'send', time: (T0 + clock + 50) / 1000, opcode: 1, data: '42["login",{"password":"' + S.sioPass + '","room":"kept-room"}]' },
      { type: 'receive', time: (T0 + clock + 60) / 1000, opcode: 1, data: '3' },
      { type: 'receive', time: (T0 + clock + 70) / 1000, opcode: 2, data: b64('{"token":"' + S.wsBin + '"}') }
    ]
  }));
  return list;
}

function har(creator, entries) {
  return { log: { version: '1.2', creator, pages: [], entries } };
}

fs.mkdirSync(OUT, { recursive: true });
const proxy = proxyEntries();
fs.writeFileSync(path.join(OUT, 'sample-proxy.har'), JSON.stringify(har({ name: 'mitmproxy', version: '11.1.3' }, proxy), null, 2));
const chuckerEntries = proxy.filter((e) => /^https:\/\/api\./.test(e.request.url)).slice(0, 12);
fs.writeFileSync(path.join(OUT, 'sample-chucker.har'), JSON.stringify(har({ name: 'Chucker', version: '4.3.1' }, chuckerEntries), null, 2));
fs.writeFileSync(path.join(OUT, 'sample-edge.har'), JSON.stringify(har({ name: 'mitmproxy', version: '12.3.1' }, edgeEntries()), null, 2));
fs.writeFileSync(path.join(OUT, 'not-a-har.json'), JSON.stringify({ hello: 'world' }));
fs.writeFileSync(path.join(OUT, 'secrets.json'), JSON.stringify(SECRETS, null, 2));
console.log('fixtures written to ' + OUT + ' (' + proxy.length + ' proxy entries, ' + chuckerEntries.length + ' chucker entries)');
