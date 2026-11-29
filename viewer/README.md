# HAR Viewer

One HTML file that opens a network recording (`.har`) in the browser, hides private data, and saves a safe copy to share.

- **Offline by design.** The page has a Content-Security-Policy with `connect-src 'none'` and hashed inline code only. It cannot send the file anywhere, load scripts, fonts or remote images. Checked in Chrome: `fetch` and remote images are blocked.
- **Private data hidden by default.** Tokens, cookies, `Authorization` and other secret headers (any name with `token`, `secret`, `signature`, `api-key`, `session`, `password`, `credential`, names ending in `-sig`), device and install ids (`X-Device-Id`, `…-Installation-Id`, `…-Channel-Id`), passwords, one-time codes, emails, phone numbers, card numbers (Luhn-checked), bank details, JWTs, and secret query, fragment (`#access_token=`) and `;jsessionid=` parameters, `user:password@` in URLs, also in `Refresh` and `Link` headers, error texts and comments. Bodies: JSON (also JSON inside a JSON string, and repeated keys), forms (also sent as `text/plain`), multipart, NDJSON, server-sent events, Socket.IO frames, and `"key": "value"` pairs in other text. The safe copy leaves out binary bodies (protobuf, gRPC, binary WebSocket messages, files in multipart, compressed text) and keeps only a size note; images, fonts, audio and video stay. Rules can be edited in the page (saved only in that browser): a key rule matches one word of the name (`token` hides `accessToken`), `=code` matches only the whole name (not `countryCode`), in a header rule `*` matches any characters (`*token*` hides `X-Device-Token`, `*-sig` hides `Api-Sig` but not `Api-Sig-Status`). Not masked: coordinates, IP addresses, opaque ids in URL paths.
- **Safe copy.** "Save safe copy" writes `<name>.safe.har` with every rule applied. Share only that file.
- **Works with** HAR from Chucker (in-app), mitmproxy, Charles, Proxyman and browser DevTools. Charles opens the same file: File → Import.
- Request list with status, method, server, path, size, time and a timeline. Filters: text (all words must match, `-word` excludes, optional body search), status, type, method, server, "slower than". Details: headers, query, cookies, formatted JSON, images, WebSocket messages, timing. Copy URL / cURL / response (masked when masking is on).
- English and Ukrainian. Light and dark theme. Works on a phone-width screen.

## Use

Double-click `dist/har-viewer.html`. Drag a `.har` file onto the page, or press **Open file**.

Keys: `/` search, `↑` `↓` (or `k` `j`) move through requests, `Esc` close details.

## Share the file safely

Share `dist/har-viewer.html` as a file, or host it on an internal server. Do not put it on a public host: a changed copy could read the files people drop in. Check that a copy is unchanged with:

```bash
shasum -a 256 dist/har-viewer.html
```

and compare with `dist/har-viewer.html.sha256`.

## Develop

```bash
node test/make-fixtures.js      # fake HAR files in test/fixtures/
node --test test/core.test.js   # parser, redaction, cURL tests
python3 -I build.py             # writes dist/har-viewer.html and its sha256
```

- `src/core.js`: parsing, redaction, cURL. No DOM. Also loads in Node for tests.
- `src/app.js`: UI. All file data goes into the page through `textContent`, never `innerHTML`.
- `src/style.css`, `src/index.html`: layout and template. `build.py` inlines everything and writes the CSP hashes.
- `test/serve.js`: test-only static server on 127.0.0.1 (pages opened as `file://` in some embedded browsers do not run scripts).

Masking is a safety net, not a guarantee: a field with an unusual name can slip through. Look at the safe copy before you share it.
