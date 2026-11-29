/*
 * HAR Viewer UI. Depends on window.HarCore (core.js).
 * Rules: all file data goes into the DOM through textContent, never innerHTML.
 * No network: the page CSP sets connect-src 'none'.
 */
(function () {
  'use strict';
  var C = window.HarCore;
  var MASK = C.MASK;
  var SLOW_MS = 1000;
  var BODY_LIMIT = 200000;
  var HIGHLIGHT_LIMIT = 300000;
  var HAY_LIMIT = 2000000;

  var STR = {
    en: {
      title: 'HAR Viewer', open: 'Open file', mask: 'Hide private data',
      maskHint: 'Hides tokens, cookies, passwords, emails, phone and card numbers on screen and in copies',
      export: 'Save safe copy', exportHint: 'Saves a copy of the file with private data hidden. Share only this copy.',
      rules: 'Rules', search: 'Search in URLs', searchHint: 'Several words: all must match. -word: hide matches. Shortcut: /',
      inBodies: 'also in bodies',
      all: 'All', failed: 'No response', slower: 'Slower than', reset: 'Reset',
      emptyTitle: 'Open a network recording', emptyText: 'Drag a .har file here, or press the button.',
      fact1: 'The file stays on this computer. This page cannot connect to the internet.',
      fact2: 'Tokens, cookies, emails and card numbers are hidden by default.',
      fact3: 'Works with HAR files from Chucker, mitmproxy, Charles, Proxyman and browser DevTools.',
      colStatus: 'Status', colMethod: 'Method', colHost: 'Server', colPath: 'Path', colType: 'Type',
      colSize: 'Size', colTime: 'Time', colWaterfall: 'Timeline',
      noRows: 'No requests match the filters.',
      rulesTitle: 'What to hide', rulesText: 'One name per line. Changes are saved in this browser only.',
      rulesHeaders: 'Header names',
      rulesKeys: 'JSON keys and parameters (a word inside the name is enough: "token" hides "accessToken")',
      rulesValues: 'Also hide values that look like tokens, emails or card numbers anywhere',
      rulesDefault: 'Default rules', cancel: 'Cancel', save: 'Save', dropHere: 'Drop the file to open it',
      allTypes: 'All types', allMethods: 'All methods', allHosts: 'All servers',
      type_api: 'API', type_doc: 'Page', type_js: 'Script', type_css: 'Style', type_img: 'Image',
      type_font: 'Font', type_media: 'Media', type_ws: 'WebSocket', type_other: 'Other',
      countOf: '{shown} of {total}',
      stRequests: 'Requests', stErrors: 'Errors', stHosts: 'Servers', stBytes: 'Downloaded',
      stSpan: 'Duration', stSource: 'Recorded by', unknownTool: 'Unknown tool',
      noteChucker: 'This file was recorded inside the app (Chucker). It has only the app\'s own HTTP calls: no WebSocket, WebView or third-party SDK traffic. For a full recording, ask a developer.',
      noteMaskOff: 'Private data is visible now. Turn on "Hide private data" before you share a screenshot.',
      err_empty: 'The file is empty.',
      err_notJson: 'This is not a HAR file: it is not valid JSON.',
      err_noEntries: 'This is not a HAR file: it has no list of requests (log.entries).',
      errRead: 'The file could not be read.',
      loading: 'Opening the file…', loaded: 'Opened {n} requests',
      pick: 'Select a request to see the details.',
      tab_summary: 'Overview', tab_request: 'Request', tab_response: 'Response',
      tab_messages: 'Messages', tab_timing: 'Timing',
      secHeaders: 'Headers', secQuery: 'Query parameters', secCookies: 'Cookies', secBody: 'Body',
      secForm: 'Form fields', none: 'None', noBody: 'No body.', binary: 'Binary data, {size}.',
      truncated: 'Showing the first {n} of {total} characters.', showAll: 'Show all',
      pretty: 'Formatted', raw: 'Raw', copyUrl: 'Copy URL', copyCurl: 'Copy as cURL',
      copyBody: 'Copy response', copy: 'Copy', copied: 'Copied', copyFail: 'Could not copy',
      back: 'Back', failedReq: 'No response', maskedN: '{n} hidden',
      f_url: 'URL', f_method: 'Method', f_status: 'Status', f_remote: 'Server address',
      f_http: 'HTTP version', f_started: 'Started', f_duration: 'Duration', f_reqSize: 'Request size',
      f_resSize: 'Response size', f_mime: 'Content type', f_conn: 'Connection', f_redirect: 'Redirect to',
      f_comment: 'Comment', f_messages: 'Messages',
      charlesHint: 'Charles opens the same file: File → Import.',
      ph_blocked: 'Waiting', ph_dns: 'DNS', ph_connect: 'Connect', ph_ssl: 'TLS', ph_send: 'Send',
      ph_wait: 'Server time', ph_receive: 'Download', ph_total: 'Total',
      noTiming: 'No timing data in this file.',
      wsSend: 'sent', wsReceive: 'received', wsBinary: 'binary frame',
      moreRows: 'Show {n} more', exported: 'Saved {file}. {n} values hidden.',
      rulesSaved: 'Rules saved', langTitle: 'Українська', close: 'Close'
    },
    uk: {
      title: 'Переглядач HAR', open: 'Відкрити файл', mask: 'Приховати особисті дані',
      maskHint: 'Приховує токени, cookie, паролі, email, номери телефонів і карток на екрані та в копіях',
      export: 'Зберегти безпечну копію', exportHint: 'Зберігає копію файлу без особистих даних. Діліться лише цією копією.',
      rules: 'Правила', search: 'Пошук в адресах', searchHint: 'Кілька слів: мають збігтися всі. -слово: сховати збіги. Клавіша: /',
      inBodies: 'також у тілах',
      all: 'Усі', failed: 'Без відповіді', slower: 'Довше за', reset: 'Скинути',
      emptyTitle: 'Відкрийте запис мережі', emptyText: 'Перетягніть сюди файл .har або натисніть кнопку.',
      fact1: 'Файл залишається на цьому комп\'ютері. Сторінка не може підключитися до інтернету.',
      fact2: 'Токени, cookie, email і номери карток приховані за замовчуванням.',
      fact3: 'Працює з файлами HAR із Chucker, mitmproxy, Charles, Proxyman і DevTools браузера.',
      colStatus: 'Статус', colMethod: 'Метод', colHost: 'Сервер', colPath: 'Шлях', colType: 'Тип',
      colSize: 'Розмір', colTime: 'Час', colWaterfall: 'Шкала часу',
      noRows: 'Жоден запит не відповідає фільтрам.',
      rulesTitle: 'Що приховувати', rulesText: 'Одна назва на рядок. Зміни зберігаються лише в цьому браузері.',
      rulesHeaders: 'Назви заголовків',
      rulesKeys: 'Ключі JSON і параметри (достатньо слова в назві: «token» приховує «accessToken»)',
      rulesValues: 'Також приховувати будь-де значення, схожі на токени, email або номери карток',
      rulesDefault: 'Стандартні правила', cancel: 'Скасувати', save: 'Зберегти',
      dropHere: 'Відпустіть файл, щоб відкрити його',
      allTypes: 'Усі типи', allMethods: 'Усі методи', allHosts: 'Усі сервери',
      type_api: 'API', type_doc: 'Сторінка', type_js: 'Скрипт', type_css: 'Стиль', type_img: 'Зображення',
      type_font: 'Шрифт', type_media: 'Медіа', type_ws: 'WebSocket', type_other: 'Інше',
      countOf: '{shown} з {total}',
      stRequests: 'Запити', stErrors: 'Помилки', stHosts: 'Сервери', stBytes: 'Завантажено',
      stSpan: 'Тривалість', stSource: 'Записано через', unknownTool: 'Невідомий інструмент',
      noteChucker: 'Цей файл записано всередині застосунку (Chucker). У ньому лише власні HTTP-запити застосунку: немає WebSocket, WebView і трафіку сторонніх SDK. Для повного запису зверніться до розробника.',
      noteMaskOff: 'Зараз особисті дані видно. Увімкніть «Приховати особисті дані», перш ніж ділитися знімком екрана.',
      err_empty: 'Файл порожній.',
      err_notJson: 'Це не файл HAR: він не є коректним JSON.',
      err_noEntries: 'Це не файл HAR: у ньому немає списку запитів (log.entries).',
      errRead: 'Не вдалося прочитати файл.',
      loading: 'Відкриваю файл…', loaded: 'Відкрито запитів: {n}',
      pick: 'Виберіть запит, щоб побачити деталі.',
      tab_summary: 'Огляд', tab_request: 'Запит', tab_response: 'Відповідь',
      tab_messages: 'Повідомлення', tab_timing: 'Час',
      secHeaders: 'Заголовки', secQuery: 'Параметри запиту', secCookies: 'Cookie', secBody: 'Тіло',
      secForm: 'Поля форми', none: 'Немає', noBody: 'Тіла немає.', binary: 'Двійкові дані, {size}.',
      truncated: 'Показано перші {n} з {total} символів.', showAll: 'Показати все',
      pretty: 'Форматовано', raw: 'Як є', copyUrl: 'Копіювати URL', copyCurl: 'Копіювати як cURL',
      copyBody: 'Копіювати відповідь', copy: 'Копіювати', copied: 'Скопійовано',
      copyFail: 'Не вдалося скопіювати', back: 'Назад', failedReq: 'Немає відповіді',
      maskedN: 'приховано: {n}',
      f_url: 'URL', f_method: 'Метод', f_status: 'Статус', f_remote: 'Адреса сервера',
      f_http: 'Версія HTTP', f_started: 'Початок', f_duration: 'Тривалість', f_reqSize: 'Розмір запиту',
      f_resSize: 'Розмір відповіді', f_mime: 'Тип вмісту', f_conn: 'З\'єднання',
      f_redirect: 'Перенаправлення', f_comment: 'Коментар', f_messages: 'Повідомлення',
      charlesHint: 'Charles відкриває цей самий файл: File → Import.',
      ph_blocked: 'Очікування', ph_dns: 'DNS', ph_connect: 'Підключення', ph_ssl: 'TLS',
      ph_send: 'Відправлення', ph_wait: 'Час сервера', ph_receive: 'Завантаження', ph_total: 'Загалом',
      noTiming: 'У файлі немає даних про час.',
      wsSend: 'відправлено', wsReceive: 'отримано', wsBinary: 'двійковий кадр',
      moreRows: 'Показати ще {n}', exported: 'Збережено {file}. Приховано значень: {n}.',
      rulesSaved: 'Правила збережено', langTitle: 'English', close: 'Закрити'
    }
  };

  // ---------- small helpers ----------

  function $(id) { return document.getElementById(id); }

  var store = {
    get: function (k) { try { return window.localStorage.getItem(k); } catch (e) { return null; } },
    set: function (k, v) { try { window.localStorage.setItem(k, v); } catch (e) { /* storage blocked */ } }
  };
  var RULES_KEY = 'harviewer.rules.v1';
  var LANG_KEY = 'harviewer.lang';

  function loadRules() {
    var raw = store.get(RULES_KEY);
    if (raw) { try { return C.normalizeRules(JSON.parse(raw)); } catch (e) { /* bad value */ } }
    return C.normalizeRules(C.DEFAULT_RULES);
  }

  function initLang() {
    var l = store.get(LANG_KEY);
    if (l === 'en' || l === 'uk') return l;
    var nav = String(navigator.language || 'en').toLowerCase();
    return nav.indexOf('uk') === 0 ? 'uk' : 'en';
  }

  var S = {
    har: null, fileName: '', rows: [], filtered: [], st: null, sel: -1,
    mask: true, rules: loadRules(), lang: initLang(),
    sort: { key: 'start', dir: 1 },
    f: { q: '', bodies: false, status: 'all', type: '', method: '', host: '', slow: 0 },
    red: new Map(), hay: new Map(), tab: 'summary', limit: 1000, showFull: {}, rawBody: false,
    notice: { error: null, chucker: false, closed: {} }
  };

  function t(key, vars) {
    var s = (STR[S.lang] && STR[S.lang][key]) || STR.en[key] || key;
    if (vars) s = s.replace(/\{(\w+)\}/g, function (m, k) { return vars[k] != null ? String(vars[k]) : m; });
    return s;
  }

  function h(tag, props) {
    var el = document.createElement(tag);
    if (props) {
      Object.keys(props).forEach(function (k) {
        var v = props[k];
        if (v == null || v === false) return;
        if (k === 'class') el.className = v;
        else if (k === 'text') el.textContent = v;
        else if (k === 'dataset') Object.assign(el.dataset, v);
        else if (k.slice(0, 2) === 'on' && typeof v === 'function') el.addEventListener(k.slice(2), v);
        else el.setAttribute(k, v === true ? '' : String(v));
      });
    }
    for (var i = 2; i < arguments.length; i++) append(el, arguments[i]);
    return el;
  }
  function append(el, kid) {
    if (kid == null || kid === false) return;
    if (Array.isArray(kid)) { kid.forEach(function (k) { append(el, k); }); return; }
    el.append(kid instanceof Node ? kid : document.createTextNode(String(kid)));
  }

  // Text with every MASK occurrence wrapped in a highlight span.
  function masked(text) {
    var s = text == null ? '' : String(text);
    if (s.indexOf(MASK) === -1) return document.createTextNode(s);
    var frag = document.createDocumentFragment();
    s.split(MASK).forEach(function (part, i) {
      if (i > 0) frag.append(h('span', { class: 'redacted' }, MASK));
      if (part) frag.append(part);
    });
    return frag;
  }

  function fmtBytes(n) {
    if (!n || n < 0) return '0 B';
    if (n < 1024) return n + ' B';
    if (n < 1048576) return (n / 1024).toFixed(n < 10240 ? 1 : 0) + ' KB';
    return (n / 1048576).toFixed(1) + ' MB';
  }
  function fmtMs(ms) {
    if (ms == null || isNaN(ms)) return '–';
    if (ms < 1) return ms > 0 ? '<1 ms' : '0 ms';
    if (ms < 1000) return Math.round(ms) + ' ms';
    if (ms < 60000) return (ms / 1000).toFixed(ms < 10000 ? 2 : 1) + ' s';
    var m = Math.floor(ms / 60000);
    return m + ' min ' + Math.round((ms % 60000) / 1000) + ' s';
  }
  function fmtDate(ts) {
    if (ts == null) return '–';
    var d = new Date(ts);
    var loc = S.lang === 'uk' ? 'uk-UA' : 'en-GB';
    var ms = String(d.getMilliseconds()).padStart(3, '0');
    return d.toLocaleDateString(loc) + ' ' + d.toLocaleTimeString(loc, { hour12: false }) + '.' + ms;
  }
  function typeLabel(type) { return t('type_' + type); }
  function isNarrow() { return window.matchMedia('(max-width: 900px)').matches; }

  var toastTimer = null;
  function toast(text) {
    var el = $('toast');
    el.textContent = text;
    el.classList.add('show');
    clearTimeout(toastTimer);
    toastTimer = setTimeout(function () { el.classList.remove('show'); }, 2600);
  }

  function copy(text) {
    function done() { toast(t('copied')); }
    function fallback() {
      var ta = document.createElement('textarea');
      ta.value = text;
      ta.style.position = 'fixed';
      ta.style.opacity = '0';
      document.body.append(ta);
      ta.select();
      var ok = false;
      try { ok = document.execCommand('copy'); } catch (e) { ok = false; }
      ta.remove();
      toast(ok ? t('copied') : t('copyFail'));
    }
    if (navigator.clipboard && window.isSecureContext) navigator.clipboard.writeText(text).then(done, fallback);
    else fallback();
  }

  // ---------- data access ----------

  function rawEntry(row) { return S.har.log.entries[row.index]; }

  // The entry as shown: redacted when masking is on.
  function shown(row) {
    if (!S.mask) return { entry: rawEntry(row), count: 0 };
    var r = S.red.get(row.index);
    if (!r) { r = C.redactEntry(rawEntry(row), S.rules); S.red.set(row.index, r); }
    return r;
  }

  function computeMaskedUrls() {
    S.rows.forEach(function (r) {
      var mu = C.redactUrl(r.url, S.rules, { n: 0 });
      r.mUrl = mu;
      var m = /^[a-z][a-z0-9+.-]*:\/\/[^\/?#]*([^#]*)/i.exec(mu);
      r.mPath = m ? (m[1] || '/') : mu;
    });
  }

  function bodyHay(row) {
    var key = row.index;
    if (S.hay.has(key)) return S.hay.get(key);
    var e = shown(row).entry;
    var parts = [];
    var pd = e.request && e.request.postData;
    if (pd && typeof pd.text === 'string') parts.push(pd.text);
    var dc = C.decodeContent(e.response && e.response.content);
    if (dc.kind === 'text') parts.push(dc.text);
    (e._webSocketMessages || []).forEach(function (m) { if (typeof m.data === 'string') parts.push(m.data); });
    var s = parts.join('\n');
    if (s.length > HAY_LIMIT) s = s.slice(0, HAY_LIMIT);
    s = s.toLowerCase();
    S.hay.set(key, s);
    return s;
  }

  function invalidateMasking() {
    S.red = new Map();
    S.hay = new Map();
    if (S.har) computeMaskedUrls();
  }

  // ---------- loading ----------

  function openFile(file) {
    if (!file) return;
    toast(t('loading'));
    var reader = new FileReader();
    reader.onload = function () { loadText(String(reader.result || ''), file.name); };
    reader.onerror = function () { setError('errRead'); };
    reader.readAsText(file);
  }

  function setError(key) {
    S.notice.error = key;
    S.notice.closed.error = false;
    renderNotices();
  }

  function loadText(text, name) {
    var har;
    try { har = C.parseHar(text); }
    catch (e) { setError(e && e.code ? 'err_' + e.code : 'errRead'); return; }

    S.har = har;
    S.fileName = name || 'capture.har';
    S.rows = har.log.entries.map(function (en, i) { return C.summarize(en || {}, i); });
    S.st = C.stats(S.rows);
    S.sel = -1;
    S.showFull = {};
    S.limit = 1000;
    S.tab = 'summary';
    invalidateMasking();

    var creator = (har.log.creator && har.log.creator.name) || '';
    S.notice = {
      error: null,
      chucker: /chucker/i.test(creator) || /chucker/i.test(String(har.log.comment || '')),
      closed: {}
    };

    S.f = { q: '', bodies: false, status: 'all', type: '', method: '', host: '', slow: 0 };
    $('q').value = '';
    $('qBodies').checked = false;
    $('slow').value = '';

    $('fileName').textContent = S.fileName;
    $('fileName').title = S.fileName;
    $('empty').hidden = true;
    $('workspace').hidden = false;
    $('filters').hidden = false;
    $('stats').hidden = false;
    $('exportBtn').disabled = false;

    fillSelects();
    renderChips();
    renderStats();
    renderNotices();
    applyFilters();
    renderDetail();
    $('list').scrollTop = 0;
    toast(t('loaded', { n: S.rows.length }));
  }

  // ---------- notices and stats ----------

  function noticeEl(kind, id, text) {
    return h('div', { class: 'notice' + (kind === 'error' ? ' error' : '') },
      h('span', { class: 'icon', 'aria-hidden': 'true' }, kind === 'error' ? '!' : 'i'),
      h('span', null, text),
      h('button', {
        class: 'close', type: 'button', 'aria-label': t('close'), title: t('close'),
        onclick: function () { S.notice.closed[id] = true; renderNotices(); }
      }, '×'));
  }

  function renderNotices() {
    var box = $('notice');
    box.textContent = '';
    var items = [];
    if (S.notice.error && !S.notice.closed.error) items.push(noticeEl('error', 'error', t(S.notice.error)));
    if (S.har && !S.mask && !S.notice.closed.maskOff) items.push(noticeEl('error', 'maskOff', t('noteMaskOff')));
    if (S.har && S.notice.chucker && !S.notice.closed.chucker) items.push(noticeEl('info', 'chucker', t('noteChucker')));
    box.hidden = items.length === 0;
    // The container is itself styled as a notice; use it only as a wrapper here.
    box.className = '';
    items.forEach(function (n) { box.append(n); });
  }

  function tile(value, label, cls) {
    return h('div', { class: 'tile' + (cls ? ' ' + cls : '') },
      h('div', { class: 'v' }, value), h('div', { class: 'l' }, label));
  }

  function renderStats() {
    if (!S.st) return;
    var box = $('stats');
    box.textContent = '';
    var cr = S.har.log.creator || {};
    var src = cr.name ? cr.name + (cr.version ? ' ' + cr.version : '') : t('unknownTool');
    box.append(
      tile(String(S.st.requests), t('stRequests')),
      tile(String(S.st.errors), t('stErrors'), S.st.errors ? 'bad' : ''),
      tile(String(S.st.hosts), t('stHosts')),
      tile(fmtBytes(S.st.bytes), t('stBytes')),
      tile(fmtMs(S.st.span), t('stSpan')),
      tile(src, t('stSource') + (S.st.t0 != null ? ' · ' + fmtDate(S.st.t0) : ''), 'src')
    );
  }

  // ---------- filters ----------

  function option(value, label, selected) {
    var o = h('option', { value: value }, label);
    if (selected) o.selected = true;
    return o;
  }

  function countBy(key) {
    var m = {};
    S.rows.forEach(function (r) { var v = r[key]; if (v) m[v] = (m[v] || 0) + 1; });
    return m;
  }

  function fillSelects() {
    if (!S.har) return;
    var types = countBy('type'), methods = countBy('method'), hosts = countBy('host');
    var order = ['api', 'doc', 'js', 'css', 'img', 'font', 'media', 'ws', 'other'];

    var ts = $('typeSel'); ts.textContent = '';
    ts.append(option('', t('allTypes'), !S.f.type));
    order.forEach(function (k) { if (types[k]) ts.append(option(k, typeLabel(k) + ' (' + types[k] + ')', S.f.type === k)); });

    var ms = $('methodSel'); ms.textContent = '';
    ms.append(option('', t('allMethods'), !S.f.method));
    Object.keys(methods).sort().forEach(function (k) { ms.append(option(k, k + ' (' + methods[k] + ')', S.f.method === k)); });

    var hs = $('hostSel'); hs.textContent = '';
    hs.append(option('', t('allHosts'), !S.f.host));
    Object.keys(hosts).sort(function (a, b) { return hosts[b] - hosts[a] || a.localeCompare(b); })
      .forEach(function (k) { hs.append(option(k, k + ' (' + hosts[k] + ')', S.f.host === k)); });
  }

  function renderChips() {
    var counts = { all: S.rows.length };
    S.rows.forEach(function (r) { counts[r.statusClass] = (counts[r.statusClass] || 0) + 1; });
    document.querySelectorAll('#statusChips .chip').forEach(function (b) {
      var k = b.dataset.status;
      var label = k === 'all' ? t('all') : k === 'failed' ? t('failed') : k;
      b.textContent = label + (S.har && counts[k] ? ' · ' + counts[k] : '');
      b.classList.toggle('on', S.f.status === k);
      b.setAttribute('aria-pressed', S.f.status === k ? 'true' : 'false');
    });
  }

  function compare(a, b, key) {
    var va = a[key], vb = b[key];
    if (key === 'path') { va = S.mask ? a.mPath : a.path; vb = S.mask ? b.mPath : b.path; }
    if (va == null && vb == null) return a.index - b.index;
    if (va == null) return 1;
    if (vb == null) return -1;
    if (typeof va === 'number' && typeof vb === 'number') return va - vb || a.index - b.index;
    return String(va).localeCompare(String(vb)) || a.index - b.index;
  }

  function applyFilters() {
    if (!S.har) return;
    var f = S.f;
    var terms = f.q.trim().toLowerCase().split(/\s+/).filter(Boolean);
    var inc = [], exc = [];
    terms.forEach(function (x) { if (x.charAt(0) === '-' && x.length > 1) exc.push(x.slice(1)); else inc.push(x); });

    var out = S.rows.filter(function (r) {
      if (f.status !== 'all' && r.statusClass !== f.status) return false;
      if (f.type && r.type !== f.type) return false;
      if (f.method && r.method !== f.method) return false;
      if (f.host && r.host !== f.host) return false;
      if (f.slow && r.time < f.slow) return false;
      if (inc.length || exc.length) {
        var hay = (S.mask ? r.mUrl : r.url).toLowerCase() + ' ' + r.status + ' ' + r.method.toLowerCase();
        if (f.bodies) hay += ' ' + bodyHay(r);
        for (var i = 0; i < inc.length; i++) if (hay.indexOf(inc[i]) === -1) return false;
        for (var j = 0; j < exc.length; j++) if (hay.indexOf(exc[j]) !== -1) return false;
      }
      return true;
    });
    var key = S.sort.key, dir = S.sort.dir;
    out.sort(function (a, b) { return dir * compare(a, b, key); });
    S.filtered = out;
    renderTable();
  }

  // ---------- table ----------

  function wfBar(r) {
    var wrap = h('div', { class: 'wf' });
    if (r.start == null || S.st.t0 == null) return wrap;
    var span = S.st.span || 1;
    var b = h('div', { class: 'b' + (r.time >= SLOW_MS ? ' slow' : '') });
    b.style.left = (((r.start - S.st.t0) / span) * 100).toFixed(3) + '%';
    b.style.width = Math.max((r.time / span) * 100, 0.4).toFixed(3) + '%';
    wrap.append(b);
    wrap.title = fmtMs(r.start - S.st.t0) + ' → ' + fmtMs(r.time);
    return wrap;
  }

  function rowEl(r) {
    var path = S.mask ? r.mPath : r.path;
    var cls = (r.index === S.sel ? 'sel' : '') + (r.status === 0 || r.status >= 400 ? ' bad' : '');
    var tr = h('tr', { class: cls.trim(), dataset: { i: String(r.index) } },
      h('td', { class: 'c-idx' }, String(r.index + 1)),
      h('td', { class: 'c-status' }, h('span', { class: 'st st-' + r.statusClass }, r.status ? String(r.status) : '✕')),
      h('td', { class: 'c-method' }, r.method),
      h('td', { class: 'c-host', title: r.host }, r.host),
      h('td', { class: 'c-path', title: path }, path),
      h('td', { class: 'c-type' }, h('span', { class: 'tag' + (r.type === 'ws' ? ' ws' : '') }, typeLabel(r.type))),
      h('td', { class: 'c-size num' }, fmtBytes(r.size)),
      h('td', { class: 'c-time num' + (r.time >= SLOW_MS ? ' slow-t' : '') }, fmtMs(r.time)),
      h('td', { class: 'c-wf' }, wfBar(r)));
    return tr;
  }

  function renderTable() {
    var tb = $('tbody');
    tb.textContent = '';
    var frag = document.createDocumentFragment();
    var list = S.filtered.slice(0, S.limit);
    list.forEach(function (r) { frag.append(rowEl(r)); });
    tb.append(frag);

    var more = $('more');
    more.textContent = '';
    var left = S.filtered.length - list.length;
    if (left > 0) {
      more.append(h('button', {
        class: 'btn', type: 'button',
        onclick: function () { S.limit += 1000; renderTable(); }
      }, t('moreRows', { n: Math.min(left, 1000) })));
    }
    $('noRows').hidden = S.filtered.length !== 0;
    $('count').textContent = t('countOf', { shown: S.filtered.length, total: S.rows.length });

    document.querySelectorAll('#table thead th').forEach(function (th) {
      var on = th.dataset.sort === S.sort.key;
      th.classList.toggle('sorted', on);
      th.classList.toggle('desc', on && S.sort.dir < 0);
      th.setAttribute('aria-sort', on ? (S.sort.dir < 0 ? 'descending' : 'ascending') : 'none');
    });
  }

  function select(index, opts) {
    S.sel = index;
    var tb = $('tbody');
    var prev = tb.querySelector('tr.sel');
    if (prev) prev.classList.remove('sel');
    var tr = tb.querySelector('tr[data-i="' + index + '"]');
    if (tr) {
      tr.classList.add('sel');
      if (opts && opts.scroll) tr.scrollIntoView({ block: 'nearest' });
    }
    renderDetail();
    if (isNarrow()) $('detail').classList.add('open');
  }

  function move(step) {
    if (!S.filtered.length) return;
    var pos = -1;
    for (var i = 0; i < S.filtered.length; i++) if (S.filtered[i].index === S.sel) { pos = i; break; }
    var next = pos === -1 ? 0 : Math.min(Math.max(pos + step, 0), S.filtered.length - 1);
    if (next >= S.limit) { S.limit = next + 500; renderTable(); }
    select(S.filtered[next].index, { scroll: true });
  }

  function closeDetail() { $('detail').classList.remove('open'); }

  // ---------- detail ----------

  function kvTable(list, plain) {
    if (!list || !list.length) return h('div', { class: 'hint' }, t('none'));
    var tb = h('tbody');
    list.forEach(function (p) {
      tb.append(h('tr', null, h('td', null, p[0]), h('td', null, masked(p[1]))));
    });
    return h('table', { class: 'kv' + (plain ? ' plain' : '') }, tb);
  }

  function pairs(arr) {
    return (arr || []).map(function (x) { return [String(x.name == null ? '' : x.name), x.value == null ? '' : String(x.value)]; });
  }

  function section(title, content, extra) {
    return h('div', { class: 'sec' }, h('h3', null, title, extra || null), content);
  }

  var JSON_TOKEN = /("(?:\\u[a-fA-F0-9]{4}|\\[^u]|[^\\"])*")(\s*:)?|\b(true|false|null)\b|-?\d+(?:\.\d+)?(?:[eE][+\-]?\d+)?|[{}\[\],]/g;
  var MASK_JSON = JSON.stringify(MASK);

  function jsonHighlight(text) {
    var pre = h('pre', { class: 'code' });
    var frag = document.createDocumentFragment();
    var last = 0, m;
    JSON_TOKEN.lastIndex = 0;
    while ((m = JSON_TOKEN.exec(text)) !== null) {
      if (m.index > last) frag.append(text.slice(last, m.index));
      if (m[1] !== undefined) {
        if (m[2] !== undefined) { frag.append(h('span', { class: 'k' }, m[1])); frag.append(m[2]); }
        else frag.append(h('span', { class: m[1] === MASK_JSON ? 's r' : 's' }, m[1]));
      } else if (m[3] !== undefined) frag.append(h('span', { class: 'b' }, m[0]));
      else if (/^[{}\[\],]$/.test(m[0])) frag.append(h('span', { class: 'p' }, m[0]));
      else frag.append(h('span', { class: 'n' }, m[0]));
      last = JSON_TOKEN.lastIndex;
    }
    if (last < text.length) frag.append(text.slice(last));
    pre.append(frag);
    return pre;
  }

  function plainCode(text) {
    var pre = h('pre', { class: 'code' });
    pre.append(masked(text));
    return pre;
  }

  // key: unique id for "show all" state. body: { kind, text?, base64?, mime }
  function bodyView(key, body) {
    if (!body || body.kind === 'empty') return h('div', { class: 'hint' }, t('noBody'));
    if (body.kind === 'binary') {
      var bytes = Math.floor(body.base64.length * 3 / 4);
      var box = h('div', null, h('div', { class: 'hint' }, t('binary', { size: fmtBytes(bytes) }) + ' ' + (body.mime || '')));
      if (/^image\//.test(body.mime) && !/svg/.test(body.mime) && body.base64.length < 8000000) {
        box.append(h('img', { class: 'preview-img', alt: '', src: 'data:' + body.mime + ';base64,' + body.base64 }));
      }
      return box;
    }
    var pretty = S.rawBody ? null : C.prettyJson(body.text);
    var canPretty = S.rawBody ? C.prettyJson(body.text) !== null : pretty !== null;
    var display = pretty || body.text;
    var full = !!S.showFull[key];
    var cut = !full && display.length > BODY_LIMIT;
    var part = cut ? display.slice(0, BODY_LIMIT) : display;

    var tools = h('div', { class: 'body-tools' },
      h('span', null, (body.mime || 'text') + ' · ' + display.length.toLocaleString() + ' ch'),
      h('span', { class: 'spacer' }),
      canPretty ? h('button', {
        class: 'btn small', type: 'button',
        onclick: function () { S.rawBody = !S.rawBody; renderDetail(); }
      }, S.rawBody ? t('pretty') : t('raw')) : null,
      h('button', { class: 'btn small', type: 'button', onclick: function () { copy(display); } }, t('copy')));

    var code = pretty && part.length <= HIGHLIGHT_LIMIT ? jsonHighlight(part) : plainCode(part);
    var wrap = h('div', null, tools, code);
    if (cut) {
      wrap.append(h('div', { class: 'body-tools' },
        h('span', null, t('truncated', { n: BODY_LIMIT.toLocaleString(), total: display.length.toLocaleString() })),
        h('button', {
          class: 'btn small', type: 'button',
          onclick: function () { S.showFull[key] = true; renderDetail(); }
        }, t('showAll'))));
    }
    return wrap;
  }

  function requestBodyOf(req) {
    var pd = req.postData;
    if (!pd) return { kind: 'empty' };
    var mime = String(pd.mimeType || '').split(';')[0].trim().toLowerCase();
    if (typeof pd.text === 'string' && pd.text !== '') return { kind: 'text', text: pd.text, mime: mime };
    return { kind: 'empty', mime: mime };
  }

  function tabSummary(row, e) {
    var req = e.request || {}, res = e.response || {};
    var content = res.content || {};
    var reqSize = (req.headersSize > 0 ? req.headersSize : 0) + (req.bodySize > 0 ? req.bodySize : 0);
    var list = [
      [t('f_url'), req.url || ''],
      [t('f_method'), row.method],
      [t('f_status'), row.status ? row.status + ' ' + (res.statusText || '') : t('failedReq')],
      [t('f_remote'), e.serverIPAddress || '–'],
      [t('f_http'), req.httpVersion || res.httpVersion || '–'],
      [t('f_started'), fmtDate(row.start)],
      [t('f_duration'), fmtMs(row.time)],
      [t('f_reqSize'), reqSize ? fmtBytes(reqSize) : '–'],
      [t('f_resSize'), fmtBytes(row.size) + (res._transferSize > 0 ? ' (' + fmtBytes(res._transferSize) + ' on the wire)' : '')],
      [t('f_mime'), content.mimeType || '–']
    ];
    if (e.connection) list.push([t('f_conn'), String(e.connection)]);
    if (res.redirectURL) list.push([t('f_redirect'), res.redirectURL]);
    if (row.wsCount) list.push([t('f_messages'), String(row.wsCount)]);
    if (e.comment) list.push([t('f_comment'), String(e.comment)]);
    return [kvTable(list, true), h('div', { class: 'hint' }, t('charlesHint'))];
  }

  function tabRequest(row, e) {
    var req = e.request || {};
    var out = [section(t('secHeaders'), kvTable(pairs(req.headers)))];
    if (req.queryString && req.queryString.length) out.push(section(t('secQuery'), kvTable(pairs(req.queryString))));
    if (req.cookies && req.cookies.length) out.push(section(t('secCookies'), kvTable(pairs(req.cookies))));
    var pd = req.postData;
    if (pd && Array.isArray(pd.params) && pd.params.length && !pd.text) {
      out.push(section(t('secForm'), kvTable(pairs(pd.params))));
    } else {
      out.push(section(t('secBody'), bodyView(row.index + ':req', requestBodyOf(req))));
    }
    return out;
  }

  function tabResponse(row, e) {
    var res = e.response || {};
    var out = [section(t('secHeaders'), kvTable(pairs(res.headers)))];
    if (res.cookies && res.cookies.length) out.push(section(t('secCookies'), kvTable(pairs(res.cookies))));
    out.push(section(t('secBody'), bodyView(row.index + ':res', C.decodeContent(res.content))));
    return out;
  }

  function tabMessages(row, e) {
    var msgs = e._webSocketMessages || [];
    var box = h('div', { class: 'msgs' });
    msgs.slice(0, 3000).forEach(function (m, i) {
      var dir = m.type === 'send' ? 'send' : 'receive';
      var rel = row.start != null && typeof m.time === 'number' ? fmtMs(m.time * 1000 - row.start) : '';
      var data = typeof m.data === 'string' ? m.data : '';
      var bin = m.opcode === 2;
      var pretty = bin ? null : C.prettyJson(data);
      box.append(h('div', { class: 'msg' },
        h('div', { class: 'msg-h' },
          h('span', { class: 'dir ' + dir }, (dir === 'send' ? '↑ ' : '↓ ') + t(dir === 'send' ? 'wsSend' : 'wsReceive')),
          h('span', null, '#' + (i + 1)),
          rel ? h('span', null, '+' + rel) : null,
          h('span', null, bin ? t('wsBinary') : fmtBytes(data.length))),
        bin ? null : (pretty && pretty.length <= 50000 ? jsonHighlight(pretty) : plainCode(data.length > 20000 ? data.slice(0, 20000) + ' …' : data))));
    });
    return [box];
  }

  function tabTiming(row, e) {
    var tm = e.timings || {};
    var phases = ['blocked', 'dns', 'connect', 'send', 'wait', 'receive'];
    var vals = phases.map(function (p) { return typeof tm[p] === 'number' && tm[p] > 0 ? tm[p] : 0; });
    var sum = vals.reduce(function (a, b) { return a + b; }, 0);
    var total = Math.max(row.time || 0, sum);
    if (!total) return [h('div', { class: 'hint' }, t('noTiming'))];
    var grid = h('div', { class: 'timing' });
    var at = 0, connectEnd = 0;
    phases.forEach(function (p, i) {
      var v = vals[i];
      var left = at;
      at += v;
      if (p === 'connect') connectEnd = at;
      if (typeof tm[p] !== 'number' || tm[p] < 0) return;
      var fill = h('div', { class: 'fill' + (p === 'wait' ? ' wait' : p === 'receive' ? ' recv' : '') });
      fill.style.left = ((left / total) * 100).toFixed(3) + '%';
      fill.style.width = Math.max((v / total) * 100, 0.3).toFixed(3) + '%';
      grid.append(h('span', null, t('ph_' + p)), h('div', { class: 'track' }, fill), h('span', { class: 'v' }, fmtMs(v)));
      if (p === 'connect' && typeof tm.ssl === 'number' && tm.ssl > 0) {
        var sf = h('div', { class: 'fill' });
        sf.style.left = (((connectEnd - tm.ssl) / total) * 100).toFixed(3) + '%';
        sf.style.width = Math.max((tm.ssl / total) * 100, 0.3).toFixed(3) + '%';
        grid.append(h('span', null, '  ' + t('ph_ssl')), h('div', { class: 'track' }, sf), h('span', { class: 'v' }, fmtMs(tm.ssl)));
      }
    });
    grid.append(h('strong', null, t('ph_total')), h('span'), h('strong', { class: 'v' }, fmtMs(total)));
    return [grid];
  }

  function renderDetail() {
    var d = $('detail');
    d.textContent = '';
    var row = S.sel === -1 || !S.har ? null : S.rows[S.sel];
    if (!row) {
      d.classList.remove('open');
      d.append(h('div', { class: 'detail-empty' }, t('pick')));
      return;
    }
    var red = shown(row);
    var e = red.entry;
    var req = e.request || {}, res = e.response || {};
    var hasMsgs = Array.isArray(e._webSocketMessages) && e._webSocketMessages.length > 0;
    if (S.tab === 'messages' && !hasMsgs) S.tab = 'summary';

    var resBody = C.decodeContent(res.content);
    var tabs = ['summary', 'request', 'response'];
    if (hasMsgs) tabs.push('messages');
    tabs.push('timing');

    var tabBar = h('div', { class: 'tabs', role: 'tablist' });
    tabs.forEach(function (k) {
      tabBar.append(h('button', {
        class: 'tab' + (S.tab === k ? ' on' : ''), type: 'button', role: 'tab',
        'aria-selected': S.tab === k ? 'true' : 'false',
        onclick: function () { S.tab = k; renderDetail(); }
      }, t('tab_' + k), k === 'messages' ? h('span', { class: 'n' }, String(e._webSocketMessages.length)) : null));
    });

    var head = h('div', { class: 'd-head' },
      h('div', { class: 'd-title' },
        h('button', { class: 'btn small d-back', type: 'button', onclick: closeDetail }, '← ' + t('back')),
        h('span', { class: 'd-method' }, row.method),
        h('span', { class: 'd-status st st-' + row.statusClass }, row.status ? row.status + ' ' + (res.statusText || '') : t('failedReq')),
        h('span', { class: 'tag' + (row.type === 'ws' ? ' ws' : '') }, typeLabel(row.type)),
        S.mask && red.count ? h('span', { class: 'redacted' }, t('maskedN', { n: red.count })) : null),
      h('div', { class: 'd-url' }, masked(req.url || '')),
      h('div', { class: 'd-actions' },
        h('button', { class: 'btn small', type: 'button', onclick: function () { copy(req.url || ''); } }, t('copyUrl')),
        h('button', { class: 'btn small', type: 'button', onclick: function () { copy(C.buildCurl(e)); } }, t('copyCurl')),
        resBody.kind === 'text' ? h('button', {
          class: 'btn small', type: 'button',
          onclick: function () { copy(C.prettyJson(resBody.text) || resBody.text); }
        }, t('copyBody')) : null),
      tabBar);

    var content;
    if (S.tab === 'request') content = tabRequest(row, e);
    else if (S.tab === 'response') content = tabResponse(row, e);
    else if (S.tab === 'messages') content = tabMessages(row, e);
    else if (S.tab === 'timing') content = tabTiming(row, e);
    else content = tabSummary(row, e);

    d.append(head, h('div', { class: 'd-body', role: 'tabpanel' }, content));
  }

  // ---------- export ----------

  function exportSafe() {
    if (!S.har) return;
    var r = C.redactHar(S.har, S.rules);
    var blob = new Blob([JSON.stringify(r.har, null, 2)], { type: 'application/json' });
    var base = S.fileName.replace(/\.(har|json)$/i, '').replace(/\.safe$/i, '');
    var name = base + '.safe.har';
    var url = URL.createObjectURL(blob);
    var a = h('a', { href: url, download: name });
    document.body.append(a);
    a.click();
    setTimeout(function () { URL.revokeObjectURL(url); a.remove(); }, 1500);
    toast(t('exported', { file: name, n: r.count }));
  }

  // ---------- rules dialog ----------

  function openRules() {
    $('rulesHeaders').value = S.rules.headers.join('\n');
    $('rulesKeys').value = S.rules.keys.join('\n');
    $('rulesValues').checked = S.rules.values;
    var dlg = $('rulesDlg');
    if (typeof dlg.showModal === 'function') dlg.showModal(); else dlg.setAttribute('open', '');
  }
  function closeRules() {
    var dlg = $('rulesDlg');
    if (typeof dlg.close === 'function') dlg.close(); else dlg.removeAttribute('open');
  }
  function lines(v) { return String(v || '').split(/[\n,]+/).map(function (s) { return s.trim(); }).filter(Boolean); }
  function saveRules() {
    S.rules = C.normalizeRules({
      headers: lines($('rulesHeaders').value),
      keys: lines($('rulesKeys').value),
      values: $('rulesValues').checked
    });
    store.set(RULES_KEY, JSON.stringify(S.rules));
    closeRules();
    invalidateMasking();
    if (S.har) { applyFilters(); renderDetail(); }
    toast(t('rulesSaved'));
  }

  // ---------- i18n ----------

  function applyI18n() {
    document.documentElement.lang = S.lang;
    document.title = t('title');
    document.querySelectorAll('[data-i18n]').forEach(function (el) { el.textContent = t(el.dataset.i18n); });
    document.querySelectorAll('[data-i18n-ph]').forEach(function (el) { el.placeholder = t(el.dataset.i18nPh); });
    document.querySelectorAll('[data-i18n-title]').forEach(function (el) { el.title = t(el.dataset.i18nTitle); });
    $('exportBtn').title = t('exportHint');
    var lb = $('langBtn');
    lb.textContent = S.lang === 'en' ? 'УКР' : 'ENG';
    lb.title = t('langTitle');
    renderChips();
    if (S.har) {
      fillSelects();
      renderStats();
      renderNotices();
      renderTable();
      renderDetail();
    } else {
      renderNotices();
      renderDetail();
    }
  }

  // ---------- events ----------

  function debounce(fn, ms) {
    var id = null;
    return function () { clearTimeout(id); id = setTimeout(fn, ms); };
  }

  function bind() {
    var fileInput = $('fileInput');
    function pick() { fileInput.click(); }
    $('openBtn').addEventListener('click', pick);
    $('openBtn2').addEventListener('click', pick);
    fileInput.addEventListener('change', function () {
      if (fileInput.files && fileInput.files[0]) openFile(fileInput.files[0]);
      fileInput.value = '';
    });

    $('maskToggle').addEventListener('change', function (ev) {
      S.mask = ev.target.checked;
      S.hay = new Map();
      S.notice.closed.maskOff = false;
      renderNotices();
      if (S.har) { applyFilters(); renderDetail(); }
    });
    $('exportBtn').addEventListener('click', exportSafe);
    $('rulesBtn').addEventListener('click', openRules);
    $('rulesSave').addEventListener('click', saveRules);
    $('rulesCancel').addEventListener('click', closeRules);
    $('rulesDefault').addEventListener('click', function () {
      $('rulesHeaders').value = C.DEFAULT_RULES.headers.join('\n');
      $('rulesKeys').value = C.DEFAULT_RULES.keys.join('\n');
      $('rulesValues').checked = true;
    });
    $('langBtn').addEventListener('click', function () {
      S.lang = S.lang === 'en' ? 'uk' : 'en';
      store.set(LANG_KEY, S.lang);
      applyI18n();
    });

    var runFilters = debounce(function () { S.limit = 1000; applyFilters(); }, 120);
    $('q').addEventListener('input', function (ev) { S.f.q = ev.target.value; runFilters(); });
    $('qBodies').addEventListener('change', function (ev) { S.f.bodies = ev.target.checked; runFilters(); });
    $('slow').addEventListener('input', function (ev) { S.f.slow = Math.max(0, Number(ev.target.value) || 0); runFilters(); });
    $('typeSel').addEventListener('change', function (ev) { S.f.type = ev.target.value; runFilters(); });
    $('methodSel').addEventListener('change', function (ev) { S.f.method = ev.target.value; runFilters(); });
    $('hostSel').addEventListener('change', function (ev) { S.f.host = ev.target.value; runFilters(); });
    $('statusChips').addEventListener('click', function (ev) {
      var b = ev.target.closest('.chip');
      if (!b) return;
      S.f.status = b.dataset.status;
      renderChips();
      S.limit = 1000;
      applyFilters();
    });
    $('resetFilters').addEventListener('click', function () {
      S.f = { q: '', bodies: false, status: 'all', type: '', method: '', host: '', slow: 0 };
      $('q').value = ''; $('qBodies').checked = false; $('slow').value = '';
      fillSelects(); renderChips(); S.limit = 1000; applyFilters();
    });

    document.querySelector('#table thead').addEventListener('click', function (ev) {
      var th = ev.target.closest('th');
      if (!th || !th.dataset.sort) return;
      var key = th.dataset.sort;
      if (S.sort.key === key) S.sort.dir = -S.sort.dir;
      else S.sort = { key: key, dir: key === 'size' || key === 'time' ? -1 : 1 };
      applyFilters();
    });
    $('tbody').addEventListener('click', function (ev) {
      var tr = ev.target.closest('tr');
      if (tr && tr.dataset.i) select(Number(tr.dataset.i));
    });

    document.addEventListener('keydown', function (ev) {
      var tag = (ev.target && ev.target.tagName) || '';
      var typing = /^(INPUT|TEXTAREA|SELECT)$/.test(tag);
      if ($('rulesDlg').open) return;
      if (ev.key === 'Escape') {
        if (typing && ev.target.id === 'q' && ev.target.value) { ev.target.value = ''; S.f.q = ''; applyFilters(); return; }
        closeDetail();
        return;
      }
      if (typing || ev.metaKey || ev.ctrlKey || ev.altKey) return;
      if (ev.key === '/') { ev.preventDefault(); $('q').focus(); return; }
      if (!S.har) return;
      if (ev.key === 'ArrowDown' || ev.key === 'j') { ev.preventDefault(); move(1); }
      else if (ev.key === 'ArrowUp' || ev.key === 'k') { ev.preventDefault(); move(-1); }
    });

    // Drag and drop anywhere on the page.
    var depth = 0;
    function hasFiles(ev) {
      var types = ev.dataTransfer && ev.dataTransfer.types;
      return !!types && Array.prototype.indexOf.call(types, 'Files') !== -1;
    }
    window.addEventListener('dragenter', function (ev) {
      if (!hasFiles(ev)) return;
      ev.preventDefault();
      depth++;
      $('dropOverlay').hidden = false;
    });
    window.addEventListener('dragover', function (ev) {
      if (!hasFiles(ev)) return;
      ev.preventDefault();
      ev.dataTransfer.dropEffect = 'copy';
    });
    window.addEventListener('dragleave', function (ev) {
      if (!hasFiles(ev)) return;
      depth = Math.max(0, depth - 1);
      if (!depth) $('dropOverlay').hidden = true;
    });
    window.addEventListener('drop', function (ev) {
      if (!hasFiles(ev)) return;
      ev.preventDefault();
      depth = 0;
      $('dropOverlay').hidden = true;
      var f = ev.dataTransfer.files && ev.dataTransfer.files[0];
      if (f) openFile(f);
    });
  }

  bind();
  applyI18n();

  // Test hook: lets a test harness load text without the file picker. Data still stays in the page.
  window.HarViewer = { loadText: loadText };
})();
