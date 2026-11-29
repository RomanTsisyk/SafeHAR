// SafeHAR docs: search, copy buttons, remembered language. Works from file:// (no fetch).
(function () {
  var ui = {};
  try { ui = JSON.parse(document.body.getAttribute("data-ui") || "{}"); } catch (e) {}
  var lang = document.documentElement.lang;


  // Copy buttons on code blocks.
  document.querySelectorAll(".code .copy").forEach(function (btn) {
    btn.addEventListener("click", function () {
      var pre = btn.parentNode.querySelector("pre");
      var flash = function (msg) { btn.textContent = msg; setTimeout(function () { btn.textContent = ui.copy; }, 1500); };
      var fallback = function () {
        try { var r = document.createRange(); r.selectNodeContents(pre); var s = getSelection(); s.removeAllRanges(); s.addRange(r); } catch (e) {}
        flash(ui.presscopy);
      };
      try { navigator.clipboard.writeText(pre.textContent).then(function () { flash(ui.copied); }, fallback); }
      catch (e) { fallback(); }
    });
  });

  // Search over search-index.js (all words must match).
  var q = document.getElementById("q"), box = document.getElementById("results");
  var data = (window.TR_SEARCH || {})[lang] || [];
  if (!q || !box) return;
  function esc(s) { return s.replace(/[&<>"]/g, function (c) { return { "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;" }[c]; }); }
  function run() {
    var words = q.value.toLowerCase().split(/\s+/).filter(Boolean);
    box.innerHTML = "";
    if (!words.length) { box.hidden = true; return; }
    var hits = [];
    data.forEach(function (d) {
      var hay = (d.p + " " + d.h + " " + d.x).toLowerCase();
      if (!words.every(function (w) { return hay.indexOf(w) >= 0; })) return;
      var score = words.reduce(function (s, w) { return s + ((d.h + " " + d.p).toLowerCase().indexOf(w) >= 0 ? 3 : 1); }, 0);
      hits.push([score, d]);
    });
    hits.sort(function (a, b) { return b[0] - a[0]; });
    hits.slice(0, 12).forEach(function (h) {
      var d = h[1], x = d.x, i = x.toLowerCase().indexOf(words[0]);
      var snip = esc(x.slice(Math.max(0, i - 40), i + 90));
      var li = document.createElement("li");
      li.innerHTML = '<a href="' + esc(d.u) + '"><b>' + esc(d.h || d.p) + "</b>" + (d.h ? " · " + esc(d.p) : "") + "<small>" + snip + "</small></a>";
      box.appendChild(li);
    });
    if (!hits.length) box.innerHTML = '<li class="none">' + esc(ui.noresults) + "</li>";
    box.hidden = false;
  }
  q.addEventListener("input", run);
  q.addEventListener("keydown", function (e) {
    if (e.key === "Escape") { q.value = ""; run(); }
    if (e.key === "Enter") { var a = box.querySelector("a"); if (a) location.href = a.href; }
    if (e.key === "ArrowDown") { var f = box.querySelector("a"); if (f) { e.preventDefault(); f.focus(); } }
  });
  document.addEventListener("click", function (e) { if (!e.target.closest(".search")) box.hidden = true; });
  document.addEventListener("keydown", function (e) {
    if (e.key === "/" && document.activeElement !== q && !/input|textarea/i.test(document.activeElement.tagName)) { e.preventDefault(); q.focus(); }
  });
})();
