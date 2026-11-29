#!/usr/bin/env node
// Test-only static server: 127.0.0.1, read-only, serves dist/ and test/fixtures/ (fake data).
'use strict';
const http = require('http');
const fs = require('fs');
const path = require('path');

const ROOT = path.resolve(__dirname, '..');
const PORT = Number(process.argv[2]) || 8765;
const ALLOWED = [path.join(ROOT, 'dist'), path.join(ROOT, 'test', 'fixtures')];
const TYPES = { '.html': 'text/html; charset=utf-8', '.har': 'application/json', '.json': 'application/json' };

http.createServer((req, res) => {
  const url = decodeURIComponent((req.url || '/').split('?')[0]);
  const rel = url === '/' ? 'dist/har-viewer.html' : url.replace(/^\/+/, '');
  const file = path.resolve(ROOT, rel);
  if (!ALLOWED.some((dir) => file.startsWith(dir + path.sep)) || !fs.existsSync(file) || fs.statSync(file).isDirectory()) {
    res.writeHead(404, { 'Content-Type': 'text/plain' });
    res.end('not found');
    return;
  }
  res.writeHead(200, { 'Content-Type': TYPES[path.extname(file)] || 'application/octet-stream', 'Cache-Control': 'no-store' });
  fs.createReadStream(file).pipe(res);
}).listen(PORT, '127.0.0.1', () => console.log('serving on http://127.0.0.1:' + PORT));
