#!/usr/bin/env python3
"""Build dist/har-viewer.html: one self-contained file.

Inlines src/style.css and src/core.js + src/app.js into src/index.html and writes a
Content-Security-Policy with sha256 hashes of the inline <style> and <script>, so the page
can run nothing else and connect nowhere (connect-src 'none').

Usage: python3 -I build.py
Output: dist/har-viewer.html and dist/har-viewer.html.sha256 (pin this hash when you share the file).
"""
import base64
import hashlib
import pathlib
import sys

ROOT = pathlib.Path(__file__).resolve().parent
SRC = ROOT / "src"
DIST = ROOT / "dist"


def csp_hash(text: str) -> str:
    digest = hashlib.sha256(text.encode("utf-8")).digest()
    return "'sha256-" + base64.b64encode(digest).decode("ascii") + "'"


def main() -> int:
    template = (SRC / "index.html").read_text("utf-8")
    css = (SRC / "style.css").read_text("utf-8")
    js = (SRC / "core.js").read_text("utf-8") + "\n" + (SRC / "app.js").read_text("utf-8")

    if "</style" in css.lower():
        print("error: style.css contains </style", file=sys.stderr)
        return 1
    if "</script" in js.lower() or "<!--" in js:
        print("error: JS contains </script or <!--", file=sys.stderr)
        return 1

    style_body = "\n" + css + "\n"
    script_body = "\n" + js + "\n"
    csp = "; ".join([
        "default-src 'none'",
        "script-src " + csp_hash(script_body),
        "style-src " + csp_hash(style_body),
        "img-src data: blob:",
        "connect-src 'none'",
        "font-src 'none'",
        "media-src 'none'",
        "object-src 'none'",
        "frame-src 'none'",
        "worker-src 'none'",
        "manifest-src 'none'",
        "form-action 'none'",
        "base-uri 'none'",
    ])

    markers = ["__CSP__", "<style>/*CSS*/</style>", "<script>/*JS*/</script>"]
    for m in markers:
        if template.count(m) != 1:
            print("error: marker %r must appear once in index.html" % m, file=sys.stderr)
            return 1

    out = (template
           .replace("__CSP__", csp)
           .replace("<style>/*CSS*/</style>", "<style>" + style_body + "</style>")
           .replace("<script>/*JS*/</script>", "<script>" + script_body + "</script>"))

    DIST.mkdir(exist_ok=True)
    target = DIST / "har-viewer.html"
    target.write_text(out, "utf-8")
    file_hash = hashlib.sha256(out.encode("utf-8")).hexdigest()
    (DIST / "har-viewer.html.sha256").write_text(file_hash + "  har-viewer.html\n", "utf-8")
    print("built %s (%d KB)" % (target, len(out.encode("utf-8")) // 1024))
    print("sha256 %s" % file_hash)
    return 0


if __name__ == "__main__":
    sys.exit(main())
