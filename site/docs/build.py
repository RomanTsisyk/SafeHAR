#!/usr/bin/env python3
"""Builds the SafeHAR docs site from Markdown. Python 3 standard library only.

    python3 -I site/docs/build.py           # writes site/docs/{index.html,en/,search-index.js}
    python3 -I site/docs/build.py --check   # also checks every link, anchor and image; exit 1 on a problem

Sources: docs/<lang>/*.md for each language in LANGS (English only for now). Pages and their order are in PAGES below.
The output works from the file system (file://): relative links only, no fetch, no CDN.

Markdown subset: # headings (optional {#id}), paragraphs, - and 1. lists (nested by indent), ``` code,
| tables |, > notes, ![alt](path "caption") on its own line = figure, **bold**, *italic*, `code`,
[links](page.md#anchor), raw <kbd> and <br>. An image named *-light.png gets its *-dark.png for dark mode.
"""
import html
import json
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.normpath(os.path.join(HERE, "..", ".."))
SRC = os.path.join(ROOT, "docs")
VERSION = "0.2.1"

# (page id, section key). Developer pages exist in English only.
PAGES = [
    ("index", "guide"), ("install", "guide"), ("first-recording", "guide"), ("certificate", "guide"),
    ("window", "guide"), ("recording", "guide"), ("troubleshooting", "guide"), ("faq", "guide"),
    ("settings", "ref"), ("masking", "ref"), ("files", "ref"), ("security", "ref"),
    ("build", "dev"), ("contributing", "dev"), ("release", "dev"),
]
EN_ONLY = {"build", "contributing", "release"}
# Add a language: its code here, a UI block below and docs/<code>/*.md (the code handles any number).
LANGS = ["en"]

UI = {
    "en": {
        "docs": "Docs", "product": "Product page", "guide": "User guide", "ref": "Reference", "dev": "Developers",
        "pages": "Pages", "onpage": "On this page", "prev": "Previous", "next": "Next", "search": "Search the docs",
        "noresults": "Nothing found.", "skip": "Skip to content", "copy": "Copy", "copied": "Copied",
        "presscopy": "Press ⌘C", "version": "version", "enonly": "",
        "footer": "SafeHAR docs · version {v}. Facts checked against the code of this version.",
        "lang_label": "Language",
    },
}


# ---------------------------------------------------------------- markdown

def slug(text):
    s = re.sub(r"<[^>]+>", "", text).lower()
    s = re.sub(r"[^\w\s-]", "", s, flags=re.UNICODE)
    return re.sub(r"[\s_]+", "-", s).strip("-") or "section"


class Page:
    def __init__(self, lang, pid, path):
        self.lang, self.pid, self.path = lang, pid, path
        self.title = pid
        self.headings = []  # (level, id, text)
        self.links = []     # (href as written, resolved target file or None, anchor)
        self.images = []    # absolute paths
        self.text = []      # plain text for search: (heading id, heading text, text)


def inline(s, page, out_dir):
    """Inline Markdown to HTML. Code spans are protected first."""
    codes = []

    def keep_code(m):
        codes.append("<code>" + html.escape(m.group(1), quote=False) + "</code>")
        return "\x00%d\x00" % (len(codes) - 1)

    s = re.sub(r"`([^`]+)`", keep_code, s)
    s = html.escape(s, quote=False)
    s = re.sub(r"&lt;(/?)(kbd|br)&gt;", r"<\1\2>", s)

    def link(m):
        text, href = m.group(1), m.group(2)
        return '<a href="%s">%s</a>' % (html.escape(rewrite_link(href, page, out_dir)), text)

    s = re.sub(r"\[([^\]]+)\]\(([^)\s]+)\)", link, s)
    s = re.sub(r"\*\*(.+?)\*\*", r"<strong>\1</strong>", s)
    s = re.sub(r"(?<![\w*])\*(?!\s)(.+?)(?<!\s)\*(?![\w*])", r"<em>\1</em>", s)
    return re.sub(r"\x00(\d+)\x00", lambda m: codes[int(m.group(1))], s)


def rewrite_link(href, page, out_dir):
    if re.match(r"^[a-z]+:", href) or href.startswith("#"):
        if href.startswith("#"):
            page.links.append((href, page.path, href[1:]))
        return href
    path, _, anchor = href.partition("#")
    src = os.path.normpath(os.path.join(os.path.dirname(page.path), path))
    if path.endswith(".md"):
        lang_dir = os.path.basename(os.path.dirname(src))
        name = os.path.splitext(os.path.basename(src))[0] + ".html"
        target = os.path.join(HERE, lang_dir, name)
        page.links.append((href, src, anchor))
    else:
        target = src
        page.links.append((href, src, None))
    rel = os.path.relpath(target, out_dir).replace(os.sep, "/")
    return rel + ("#" + anchor if anchor else "")


def figure(alt, path, caption, page, out_dir):
    src = os.path.normpath(os.path.join(os.path.dirname(page.path), path))
    page.images.append(src)
    rel = os.path.relpath(src, out_dir).replace(os.sep, "/")
    dark = ""
    if src.endswith("-light.png"):
        d = src[: -len("-light.png")] + "-dark.png"
        if os.path.exists(d):
            page.images.append(d)
            dark = '<source media="(prefers-color-scheme: dark)" srcset="%s">' % html.escape(
                os.path.relpath(d, out_dir).replace(os.sep, "/"))
    cap = "<figcaption>%s</figcaption>" % inline(caption, page, out_dir) if caption else ""
    return ('<figure class="shot"><a href="{r}" target="_blank" rel="noopener"><picture>{d}'
            '<img src="{r}" alt="{a}" loading="lazy"></picture></a>{c}</figure>').format(
        r=html.escape(rel), d=dark, a=html.escape(alt), c=cap)


def render(md, page, out_dir):
    lines = md.replace("\r\n", "\n").split("\n")
    out = []
    i = 0
    cur_h = ("", "")
    plain = []

    def flush_plain():
        if plain:
            page.text.append((cur_h[0], cur_h[1], " ".join(plain)))
            plain.clear()

    def strip_md(s):
        s = re.sub(r"!\[[^\]]*\]\([^)]*\)", "", s)
        s = re.sub(r"\[([^\]]+)\]\([^)]*\)", r"\1", s)
        s = re.sub(r"\s*\|\s*", " · ", s.strip().strip("|"))
        return re.sub(r"[*`<>]|kbd|-{3,}", "", s).strip(" ·")

    while i < len(lines):
        line = lines[i]
        if not line.strip():
            i += 1
            continue
        m = re.match(r"^(#{1,4})\s+(.*?)(?:\s+\{#([\w-]+)\})?\s*$", line)
        if m:
            level, text, hid = len(m.group(1)), m.group(2), m.group(3)
            hid = hid or slug(text)
            if level == 1:
                page.title = re.sub(r"[`*]", "", text)
                out.append("<h1>%s</h1>" % inline(text, page, out_dir))
            else:
                flush_plain()
                cur_h = (hid, re.sub(r"[`*]", "", text))
                page.headings.append((level, hid, cur_h[1]))
                out.append('<h{l} id="{i}">{t} <a class="anchor" href="#{i}" aria-hidden="true" tabindex="-1">#</a></h{l}>'
                           .format(l=level, i=hid, t=inline(text, page, out_dir)))
            i += 1
            continue
        if line.startswith("```"):
            lang = line[3:].strip()
            body = []
            i += 1
            while i < len(lines) and not lines[i].startswith("```"):
                body.append(lines[i])
                i += 1
            i += 1
            code = html.escape("\n".join(body), quote=False)
            out.append('<div class="code"><pre><code%s>%s</code></pre><button type="button" class="copy">%s</button></div>'
                       % (' class="lang-%s"' % lang if lang else "", code, UI[page.lang]["copy"]))
            plain.append(" ".join(body))
            continue
        m = re.match(r'^!\[([^\]]*)\]\(([^)\s]+)(?:\s+"([^"]*)")?\)\s*$', line)
        if m:
            out.append(figure(m.group(1), m.group(2), m.group(3), page, out_dir))
            i += 1
            continue
        if line.startswith("|"):
            rows = []
            while i < len(lines) and lines[i].startswith("|"):
                rows.append(lines[i])
                i += 1
            out.append(table(rows, page, out_dir))
            plain.extend(strip_md(r) for r in rows)
            continue
        if line.startswith(">"):
            body = []
            while i < len(lines) and lines[i].startswith(">"):
                body.append(lines[i][1:].strip())
                i += 1
            text = " ".join(body)
            kind = "note"
            if text.startswith("[!WARNING]"):
                kind, text = "note warn", text[len("[!WARNING]"):].strip()
            out.append('<div class="%s"><p>%s</p></div>' % (kind, inline(text, page, out_dir)))
            plain.append(strip_md(text))
            continue
        if re.match(r"^\s*([-*]|\d+\.)\s+", line):
            block = []
            while i < len(lines) and (lines[i].strip() == "" or re.match(r"^\s*([-*]|\d+\.)\s+", lines[i])
                                      or lines[i].startswith("  ")):
                if lines[i].strip() == "" and (i + 1 >= len(lines) or not (
                        re.match(r"^\s*([-*]|\d+\.)\s+", lines[i + 1]) or lines[i + 1].startswith("  "))):
                    break
                block.append(lines[i])
                i += 1
            out.append(list_html(block, page, out_dir))
            plain.extend(strip_md(b) for b in block)
            continue
        para = []
        while i < len(lines) and lines[i].strip() and not re.match(r"^(#{1,4}\s|```|\||>|!\[|\s*([-*]|\d+\.)\s+)", lines[i]):
            para.append(lines[i].strip())
            i += 1
        if not para:  # a line no rule took: keep it as text
            para, i = [line.strip()], i + 1
        out.append("<p>%s</p>" % inline(" ".join(para), page, out_dir))
        plain.append(strip_md(" ".join(para)))
    flush_plain()
    return "\n".join(out)


def table(rows, page, out_dir):
    def cells(r):
        r = r.strip()
        if r.startswith("|"):
            r = r[1:]
        if r.endswith("|"):
            r = r[:-1]
        return [c.strip() for c in re.split(r"(?<!\\)\|", r)]

    head = cells(rows[0])
    body = [cells(r) for r in rows[2:]]
    h = "".join('<th scope="col">%s</th>' % inline(c, page, out_dir) for c in head)
    b = "".join("<tr>%s</tr>" % "".join("<td>%s</td>" % inline(c.replace("\\|", "|"), page, out_dir) for c in r)
                for r in body)
    return '<div class="tw"><table><thead><tr>%s</tr></thead><tbody>%s</tbody></table></div>' % (h, b)


def list_html(block, page, out_dir):
    """Lists with nesting by indent. Continuation lines join the item above."""
    items = []  # (indent, ordered, text)
    for raw in block:
        if not raw.strip():
            continue
        m = re.match(r"^(\s*)([-*]|\d+\.)\s+(.*)$", raw)
        if m:
            items.append([len(m.group(1)), m.group(2)[0].isdigit(), m.group(3), m.group(2).rstrip(".")])
        elif items:
            items[-1][2] += " " + raw.strip()

    def build(start, indent):
        ordered = items[start][1]
        first = items[start][3]
        parts = [("<ol start=\"%s\">" % first if first != "1" else "<ol>") if ordered else "<ul>"]
        j = start
        while j < len(items) and items[j][0] >= indent:
            if items[j][0] > indent:
                sub, j = build(j, items[j][0])
                parts[-1] = parts[-1][: -len("</li>")] + sub + "</li>"
                continue
            parts.append("<li>%s</li>" % inline(items[j][2], page, out_dir))
            j += 1
        parts.append("</ol>" if ordered else "</ul>")
        return "".join(parts), j

    out, _ = build(0, items[0][0])
    return out


# ---------------------------------------------------------------- pages

CSS_HREF = "../docs.css"


def nav_html(lang, cur, titles):
    t = UI[lang]
    sections = []
    for key in ("guide", "ref", "dev"):
        lis = []
        for pid, sec in PAGES:
            if sec != key:
                continue
            plang = "en" if (pid in EN_ONLY) else lang
            if pid not in titles[plang]:
                continue
            href = ("%s.html" % pid) if plang == lang else "../en/%s.html" % pid
            title = titles[plang][pid] + (t["enonly"] if plang != lang else "")
            cls = ' aria-current="page"' if pid == cur else ""
            lis.append('<li><a href="%s"%s>%s</a></li>' % (href, cls, html.escape(title)))
        sections.append("<p class=\"navsec\">%s</p><ul>%s</ul>" % (t[key], "".join(lis)))
    return "".join(sections)


def page_html(page, body, titles, order):
    lang, pid = page.lang, page.pid
    t = UI[lang]
    nav = nav_html(lang, pid, titles)
    toc = [h for h in page.headings if h[0] == 2]
    toc_html = ""
    if len(toc) >= 3:
        toc_html = '<nav class="toc" aria-label="%s"><p class="navsec">%s</p><ul>%s</ul></nav>' % (
            t["onpage"], t["onpage"], "".join('<li><a href="#%s">%s</a></li>' % (i, html.escape(x)) for _, i, x in toc))
    idx = order.index(pid)
    pn = []
    if idx > 0:
        p = order[idx - 1]
        pn.append('<a class="pn prev" href="%s"><span>%s</span>%s</a>' % (link_to(lang, p), t["prev"], html.escape(title_in(lang, p, titles))))
    if idx < len(order) - 1:
        n = order[idx + 1]
        pn.append('<a class="pn next" href="%s"><span>%s</span>%s</a>' % (link_to(lang, n), t["next"], html.escape(title_in(lang, n, titles))))
    return TEMPLATE.format(
        lang=lang, title=html.escape(page.title), docs=t["docs"], skip=t["skip"], product=t["product"],
        langs=lang_switch(lang, pid),
        search=t["search"], pages=t["pages"], nav=nav, body=body, toc=toc_html, pn="".join(pn),
        footer=t["footer"].format(v=VERSION),
        ui=html.escape(json.dumps({k: t[k] for k in ("copy", "copied", "presscopy", "noresults")}, ensure_ascii=False)),
    )


def lang_switch(lang, pid):
    """EN | XX links when there is more than one language; nothing otherwise."""
    if len(LANGS) < 2:
        return ""
    links = []
    for code in LANGS:
        target = pid if (code == "en" or pid not in EN_ONLY) else "index"
        cur = ' aria-current="true"' if code == lang else ""
        href = "#" if code == lang else "../%s/%s.html" % (code, target)
        links.append('<a href="%s" lang="%s" hreflang="%s" data-lang="%s"%s>%s</a>' % (href, code, code, code, cur, code.upper()))
    return '    <div class="lang" role="group" aria-label="%s">%s</div>\n' % (UI[lang]["lang_label"], "".join(links))


def link_to(lang, pid):
    if pid in EN_ONLY and lang != "en":
        return "../en/%s.html" % pid
    return "%s.html" % pid


def title_in(lang, pid, titles):
    if pid in EN_ONLY:
        return titles["en"][pid] + UI[lang]["enonly"]
    return titles[lang][pid]


TEMPLATE = """<!doctype html>
<html lang="{lang}">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>{title} · SafeHAR {docs}</title>
<meta name="color-scheme" content="light dark">
<link rel="icon" type="image/png" href="../../img/icon.png">
<link rel="stylesheet" href="../docs.css">
</head>
<body data-ui="{ui}">
<a class="skip" href="#main">{skip}</a>
<header class="top">
  <div class="bar">
    <a class="brand" href="index.html"><img src="../../img/icon.png" width="28" height="28" alt=""><span>SafeHAR <span class="muted">{docs}</span></span></a>
    <div class="search" role="search">
      <input type="search" id="q" placeholder="{search}" aria-label="{search}" autocomplete="off">
      <ul id="results" hidden></ul>
    </div>
    <a class="plink" href="../../index.html">{product}</a>
{langs}  </div>
</header>
<div class="layout">
  <aside class="side"><nav aria-label="{pages}">{nav}</nav></aside>
  <main id="main">
    <details class="mnav"><summary>{pages}</summary><nav aria-label="{pages}">{nav}</nav></details>
    <article>
{body}
    </article>
    <nav class="pager">{pn}</nav>
    <footer>{footer}</footer>
  </main>
  {toc}
</div>
<script src="../search-index.js"></script>
<script src="../docs.js"></script>
</body>
</html>
"""

INDEX = """<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>SafeHAR docs</title>
<meta name="color-scheme" content="light dark">
<link rel="icon" type="image/png" href="../img/icon.png">
<link rel="stylesheet" href="docs.css">
<meta http-equiv="refresh" content="0; url=en/index.html">
</head>
<body>
<main class="chooser">
  <img src="../img/icon.png" width="56" height="56" alt="">
  <h1>SafeHAR docs</h1>
  <p><a class="btn" href="en/index.html" hreflang="en">Open the docs</a></p>
</main>
</body>
</html>
"""


def main():
    check = "--check" in sys.argv
    titles = {l: {} for l in LANGS}
    pages = []
    for lang in LANGS:
        for pid, _ in PAGES:
            if lang != "en" and pid in EN_ONLY:
                continue
            path = os.path.join(SRC, lang, pid + ".md")
            if not os.path.exists(path):
                print("missing source: %s" % os.path.relpath(path, ROOT))
                continue
            out_dir = os.path.join(HERE, lang)
            page = Page(lang, pid, path)
            with open(path, encoding="utf-8") as f:
                body = render(f.read(), page, out_dir)
            titles[lang][pid] = page.title
            pages.append((page, body))
    search = {l: [] for l in LANGS}
    for page, body in pages:
        order = [p for p, _ in PAGES if p in titles[page.lang] or (p in EN_ONLY and p in titles["en"])]
        out_dir = os.path.join(HERE, page.lang)
        os.makedirs(out_dir, exist_ok=True)
        with open(os.path.join(out_dir, page.pid + ".html"), "w", encoding="utf-8") as f:
            f.write(page_html(page, body, titles, order))
        for hid, htext, text in page.text:
            search[page.lang].append({"u": page.pid + ".html" + ("#" + hid if hid else ""), "p": page.title,
                                      "h": htext, "x": text[:600], "l": page.lang})
    with open(os.path.join(HERE, "search-index.js"), "w", encoding="utf-8") as f:
        f.write("window.TR_SEARCH=" + json.dumps(search, ensure_ascii=False, separators=(",", ":")) + ";\n")
    with open(os.path.join(HERE, "index.html"), "w", encoding="utf-8") as f:
        f.write(INDEX)
    print("built %d pages" % len(pages))
    if check:
        sys.exit(1 if check_links(pages) else 0)


def check_links(pages):
    ids = {}
    for page, _ in pages:
        ids[page.path] = {h[1] for h in page.headings}
    problems = 0
    for page, _ in pages:
        rel = os.path.relpath(page.path, ROOT)
        for href, target, anchor in page.links:
            if href.startswith("http") or href.startswith("mailto:"):
                print("%s: external link %s (allowed, not checked)" % (rel, href))
                continue
            if target is None:
                continue
            if not os.path.exists(target):
                print("%s: broken link %s" % (rel, href))
                problems += 1
            elif anchor and target in ids and anchor not in ids[target]:
                print("%s: missing anchor %s" % (rel, href))
                problems += 1
        for img in page.images:
            if not os.path.exists(img):
                print("%s: missing image %s" % (rel, os.path.relpath(img, ROOT)))
                problems += 1
    # The same ids on both language versions, so links with anchors work in either.
    by = {}
    for page, _ in pages:
        by.setdefault(page.pid, {})[page.lang] = {h[1] for h in page.headings}
    for pid, langs in by.items():
        for other, ids_other in langs.items():
            if other != "en" and "en" in langs and langs["en"] != ids_other:
                print("%s: heading ids differ EN/%s: only EN %s, only %s %s" % (
                    pid, other.upper(), sorted(langs["en"] - ids_other), other.upper(), sorted(ids_other - langs["en"])))
                problems += 1
    print("check: %d problem(s)" % problems)
    return problems


if __name__ == "__main__":
    main()
