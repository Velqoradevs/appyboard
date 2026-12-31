"""Writes docs/site/languages.js, the layouts for the website, from the app's own Language.kt."""
import json, pathlib, re

ROOT = pathlib.Path(__file__).resolve().parent.parent
s = (ROOT / "app/src/main/java/app/appy/board/Language.kt").read_text(encoding="utf-8")
STRING = r'"((?:[^"\\]|\\.)*)"'
plain = lambda t: re.sub(r"\\u([0-9a-fA-F]{4})", lambda m: chr(int(m[1], 16)), t)
const = {m[1]: plain(m[2]) for m in re.finditer(r"const val (\w+) = " + STRING, s)}
out = []
for m in re.finditer(r'Language\("(\w+)", ' + STRING + ", " + STRING + r", (?:(\w+)|" + STRING + r")(?:,\s*(?:(DEVANAGARI_2)|" + STRING + r"))?([^\n]*(?:\n {16}[^\n]*)?)", s):
    code, name, english, row, rows, layer, layers, rest = m.groups()
    out.append({"code": code, "name": name, "en": english, "rows": (const[row] if row else plain(rows)).split(" "),
                "layer": (const[layer] if layer else plain(layers or "")).split(" ") if layer or layers else None,
                "rtl": "rtl = true" in rest, "cased": "cased = false" not in rest,
                "stop": (re.search(r"stop = '(.)'", rest) or [0, "."])[1], "comma": (re.search(r"comma = '(.)'", rest) or [0, ","])[1]})
(ROOT / "docs/site/languages.js").write_text("/* Made by tools/make_site_languages.py from the app's Language.kt */\nwindow.LANGUAGES=" +
    json.dumps(out, ensure_ascii=False, separators=(",", ":")) + "\n", encoding="utf-8", newline="\n")
print(len(out), "languages:", " ".join(l["code"] for l in out))
print([l for l in out if l["code"] in ("en", "ur", "hi")])
