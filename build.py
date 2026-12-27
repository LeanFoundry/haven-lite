#!/usr/bin/env python3
"""Generate guide.html, privacy-policy.html, translate.html and the localized landing pages.

Usage: python build.py <haven-lite checkout>     (needs the "markdown" package)
index.html, size.html and the stylesheets are written by hand.
"""
import html
import pathlib
import re
import sys

import markdown

SRC = pathlib.Path(sys.argv[1])
OUT = pathlib.Path(__file__).parent
REPO = "https://github.com/LeanFoundry/haven-lite"
GUIDE = ["connections", "terminal", "desktops", "files-and-cloud", "security",
         "usb", "automation", "reticulum", "i18n"]

THEME_SCRIPT = ('<script>(()=>{let t;try{t=localStorage.getItem("haven-lite-theme")}catch(e){}'
                'if(t!=="light"&&t!=="dark")return;document.documentElement.dataset.theme=t;'
                'for(const m of document.querySelectorAll("meta[name=theme-color]"))'
                'm.content=t==="dark"?"#11151d":"#edf0f4"})()</script>')
THEME_BUTTON = (OUT / "index.html").read_text(encoding="utf-8")
THEME_BUTTON = re.search(r'<button type="button" class="theme".*?</button>', THEME_BUTTON, re.S).group(0)


def slug(text):
    text = html.unescape(re.sub(r"<[^>]+>", "", text)).lower()
    return re.sub(r"[\s]+", "-", re.sub(r"[^\w\s-]", "", text)).strip("-")


def strip_front(raw):
    return re.sub(r"\A---\n.*?\n---\n", "", raw.replace("\r\n", "\n"), flags=re.S)


def render(raw):
    # GitHub allows a list or table straight after a paragraph; Python-Markdown wants a blank line.
    raw = re.sub(r"(?m)^(?!\s*[-|*\d])(\S.*)\n(?=(?:- |\| |\d+\. ))", r"\1\n\n", raw)
    return markdown.markdown(raw, extensions=["tables", "fenced_code", "sane_lists"])


def shift(body, prefix):
    """h1 -> h2, h2 -> h3 ... with ids unique within the page. Returns (html, [(level, id, text)])."""
    toc = []

    def sub(m):
        level = int(m.group(1)) + 1
        text = m.group(2)
        anchor = prefix if level == 2 else f"{prefix}-{slug(text)}"
        toc.append((level, anchor, re.sub(r"<[^>]+>", "", text)))
        return f'<h{level} id="{anchor}">{text}</h{level}>'
    return re.sub(r"<h([1-5])>(.*?)</h\1>", sub, body, flags=re.S), toc


def link(target, prefix, up):
    if re.match(r"[a-z]+:", target):
        return target
    if target.startswith("#"):
        return f"#{prefix}-{target[1:]}"
    path, _, frag = target.partition("#")
    name = path.rsplit("/", 1)[-1]
    if name in ("FEATURES.md", "index.md"):
        return f"{up}guide.html" if up else "#top"
    if name.endswith(".md"):
        page = name[:-3]
        anchor = page + (f"-{frag}" if frag else "")
        return f"{up}guide.html#{anchor}" if up else f"#{anchor}"
    if path.endswith(".html"):
        return up + name
    return target


def fix_links(body, prefix, up=""):
    return re.sub(r'href="([^"]+)"', lambda m: f'href="{link(m.group(1), prefix, up)}"', body)


def nav_html(toc):
    out, open_sub = ["<ul>"], False
    for i, (level, anchor, text) in enumerate(toc):
        if level == 2:
            if open_sub:
                out.append("</ul>")
                open_sub = False
            if i:
                out.append("</li>")
            out.append(f'<li><a href="#{anchor}">{text}</a>')
        elif level == 3:
            if not open_sub:
                out.append("<ul>")
                open_sub = True
            out.append(f'<li><a href="#{anchor}">{text}</a></li>')
    out.append(("</ul>" if open_sub else "") + "</li></ul>")
    return "\n".join(out)


def page(title, description, body, toc=None, up="", lang="en", rtl=False, head="", current=""):
    nav = f'''<details class="toc" open>
<summary>Contents</summary>
<nav aria-label="Contents">
{nav_html(toc)}
</nav>
</details>''' if toc else ""

    def item(href, text):
        cur = ' aria-current="page"' if href == current else ""
        return f'<a href="{up}{href}"{cur}>{text}</a>'
    return f'''<!doctype html>
<html lang="{lang}"{' dir="rtl"' if rtl else ''}>
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>{title}</title>
<meta name="description" content="{html.escape(description)}">
<meta name="theme-color" content="#edf0f4" media="(prefers-color-scheme: light)">
<meta name="theme-color" content="#11151d" media="(prefers-color-scheme: dark)">
{THEME_SCRIPT}
<link rel="icon" href="{up}icon.svg" type="image/svg+xml">
<link rel="stylesheet" href="{up}font.css">
<link rel="stylesheet" href="{up}doc.css">
<script src="{up}site.js" defer></script>
{head}</head>
<body id="top">
<header class="bar" dir="ltr">
  <nav class="menu" aria-label="Site">
    <a class="org" href="https://leanfoundry.github.io/">Lean Foundry</a>
    <a href="{up or './'}" rel="home"><img src="{up}icon.svg" alt="" width="30" height="30">haven-lite</a>
    {item("guide.html", "Guide")}
    {THEME_BUTTON}
    <a href="{REPO}">Source</a>
  </nav>
</header>
<div class="doc{' with-toc' if toc else ''}">
{nav}
<main>
{body}
</main>
</div>
<footer class="foot" dir="ltr">
  <p>{item("guide.html", "User guide")} · {item("size.html", "App size")} · {item("privacy-policy.html", "Privacy policy")} · {item("translate.html", "Translate")} · <a href="{REPO}/issues">Issues</a></p>
  <p>Open source under <a href="{REPO}/blob/main/LICENSE">AGPL-3.0</a>. Built on <a href="https://github.com/GlassHaven/Haven">Haven</a> by GlassHaven and its contributors.</p>
</footer>
</body>
</html>
'''


def write(name, text):
    path = OUT / name
    path.parent.mkdir(exist_ok=True)
    path.write_text(text, encoding="utf-8", newline="\n")
    print(name, len(text.encode()))


def build_guide():
    parts, toc = [], []
    for name in GUIDE + ["backup-format"]:
        folder = SRC / "docs" / ("" if name == "backup-format" else "features")
        raw = strip_front((folder / f"{name}.md").read_text(encoding="utf-8"))
        raw = re.sub(r"\n---\s*\n+\[← All features\].*\Z", "\n", raw, flags=re.S)
        body, sub = shift(render(raw), name)
        parts.append(f"<section>\n{fix_links(body, name)}\n</section>")
        toc += sub
    body = "<h1 class=\"ts-title\">haven-lite user guide</h1>\n" + "\n".join(parts)
    write("guide.html", page("haven-lite user guide",
          "How to use haven-lite: connections, terminal, remote desktops, files, security keys, USB forwarding and backup.",
          body, toc, current="guide.html"))


def build_privacy():
    raw = (SRC / "docs/privacy-policy.html").read_text(encoding="utf-8")
    body = re.search(r"<body>(.*)</body>", raw, re.S).group(1)
    toc = []

    def sub(m):
        anchor = slug(m.group(1))
        toc.append((2, anchor, m.group(1)))
        return f'<h2 id="{anchor}">{m.group(1)}</h2>'
    body = re.sub(r"<h2>(.*?)</h2>", sub, body)
    body = re.sub(r"<h1>.*?</h1>", '<h1 class="ts-title">Privacy policy</h1>', body)
    write("privacy-policy.html", page("haven-lite privacy policy",
          "What haven-lite stores, which services it contacts and why it needs each permission.",
          body, toc, current="privacy-policy.html"))


def build_translate():
    raw = strip_front((SRC / "docs/translate.html").read_text(encoding="utf-8"))
    raw = raw.replace('<link rel="stylesheet" href="i18n/translate.css" />', "")
    raw = raw.replace("<h1>", '<h1 class="ts-title">')
    write("translate.html", page("Translate haven-lite", "Help translate haven-lite into your language.", raw,
          head='<link rel="stylesheet" href="i18n/translate.css">\n', current="translate.html")
          .replace('<body id="top">', '<body id="top" class="light-only">'))
    js = (SRC / "docs/i18n/translate.js").read_text(encoding="utf-8")
    local = 'fetch("i18n/strings.json")'
    assert js.count(local) == 1
    # The string list is read from the main branch, so this site never holds a stale copy.
    js = js.replace(local, 'fetch("https://raw.githubusercontent.com/LeanFoundry/haven-lite/main/docs/i18n/strings.json")')
    write("i18n/translate.js", js)
    write("i18n/translate.css", (SRC / "docs/i18n/translate.css").read_text(encoding="utf-8"))


def build_locales():
    for path in sorted((SRC / "docs").glob("*/index.md")):
        lang = path.parent.name
        body = render(strip_front(path.read_text(encoding="utf-8")))
        body = '<h1 class="ts-title">haven-lite</h1>\n' + fix_links(body, "", "../")
        body = re.sub(r'href="\.\./(\w\w)/"', r'href="../\1/"', body)
        write(f"{lang}/index.html", page("haven-lite", "haven-lite", body, up="../",
              lang={"zh": "zh-Hans"}.get(lang, lang), rtl=lang == "ar"))


build_guide()
build_privacy()
build_translate()
build_locales()
