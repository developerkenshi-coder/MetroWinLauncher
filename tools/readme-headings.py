#!/usr/bin/env python3
"""Turns the ## and ### titles of README.md / README.it.md into Windows Phone style SVG banners.

Writes docs/readme/{en,it}/h-<slug>.svg and rewrites the titles as
<h2 id="slug"><img src=... alt="title"></h2>. The id keeps the GitHub anchor (#slug) alive.
Safe to run again: banners already in place are read back and redrawn.
Usage: python3 tools/readme-headings.py
"""
import re
import unicodedata
from pathlib import Path
from xml.sax.saxutils import escape

ROOT = Path(__file__).resolve().parent.parent
ACCENTS = ["#1ba1e2", "#d80073", "#a4c400", "#6a00ff", "#fa6800", "#60a917"]
FONT = "'Segoe UI Light','Segoe UI','Selawik','Helvetica Neue',Helvetica,Arial,sans-serif"
PLAIN = re.compile(r"^(#{2,3}) (.+)$")
DONE = re.compile(r'^<h([23]) id="([^"]+)"><img src="[^"]+" alt="(.+)"></h\1>$')


def slug(title):
    """GitHub anchor: lowercase, punctuation out, spaces to hyphens (letters with accents stay)."""
    return re.sub(r"[^\w\- ]", "", title.lower()).replace(" ", "-")


def ascii_name(text):
    return re.sub(r"[^a-z0-9]+", "-", unicodedata.normalize("NFKD", text.lower()).encode("ascii", "ignore").decode()).strip("-")


def banner(level, title, accent):
    if level == 2:
        w, h = 900, 96
        body = (f'<rect x="0" y="16" width="10" height="64" fill="{accent}"/>'
                f'<text x="34" y="68" font-family="{FONT}" font-size="58" font-weight="200" fill="#ffffff">{escape(title)}</text>')
    else:
        w, h = 900, 52
        body = (f'<rect x="0" y="14" width="22" height="22" fill="{accent}"/>'
                f'<text x="38" y="36" font-family="{FONT}" font-size="28" font-weight="300" fill="#ffffff">{escape(title)}</text>')
    return (f'<svg xmlns="http://www.w3.org/2000/svg" width="{w}" height="{h}" viewBox="0 0 {w} {h}" role="img" aria-label="{escape(title)}">\n'
            f'<rect width="{w}" height="{h}" fill="#000"/>\n{body}\n</svg>\n')


def process(readme, lang):
    out_dir = ROOT / "docs" / "readme" / lang
    lines = readme.read_text(encoding="utf-8").splitlines()
    n = {2: 0, 3: 0}
    fence = False
    for i, line in enumerate(lines):
        if line.startswith("```"):
            fence = not fence
        if fence:
            continue
        m, d = PLAIN.match(line), DONE.match(line)
        if m:
            level, title = len(m.group(1)), m.group(2).strip()
        elif d:
            level, title = int(d.group(1)), d.group(3)
        else:
            continue
        accent = ACCENTS[n[level] % len(ACCENTS)]
        n[level] += 1
        name = f"h-{ascii_name(title)}.svg"
        (out_dir / name).write_text(banner(level, title, accent), encoding="utf-8")
        lines[i] = f'<h{level} id="{slug(title)}"><img src="docs/readme/{lang}/{name}" alt="{escape(title)}"></h{level}>'
    # An HTML block runs until a blank line: without one, a list right under the title would show as raw text.
    spaced = []
    for i, line in enumerate(lines):
        spaced.append(line)
        if DONE.match(line) and i + 1 < len(lines) and lines[i + 1].strip():
            spaced.append("")
    readme.write_text("\n".join(spaced) + "\n", encoding="utf-8")
    # The installation notice banner (red, like a Windows Phone message dialog).
    word = "important" if lang == "en" else "importante"
    (out_dir / "h-important.svg").write_text(banner(2, word, "#e51400"), encoding="utf-8")
    return n


if __name__ == "__main__":
    for f, lang in (("README.md", "en"), ("README.it.md", "it")):
        print(f, process(ROOT / f, lang))
