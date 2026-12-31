"""Makes app/src/main/assets/words/<language>.txt from the wordfreq package: the most common words first, one a line.

Usage: python make_words.py path/to/wordfreq-3.1.1-py3-none-any.whl
The package is only read, not installed. Its data is CC BY-SA 4.0 (Robyn Speer), and so are the lists made from it.
The English list, words.txt, was made earlier and has a filter of its own.
"""
import gzip, pathlib, re, struct, sys, unicodedata, zipfile

OUT = pathlib.Path(__file__).resolve().parent.parent / "app/src/main/assets/words"
MOST = 20000
SCRIPTS = {"ru": "\u0400-\u04ff", "uk": "\u0430-\u0449\u044c\u044e\u044f\u0454\u0456\u0457\u0491", "el": "\u0370-\u03ff", "he": "\u05d0-\u05ea", "ar": "\u0621-\u0652",
           "fa": "\u0621-\u06cc\u200c", "ur": "\u0621-\u06d3", "hi": "\u0901-\u094d", "bn": "\u0981-\u09cd\u09ce", "ta": "\u0b82-\u0bcd"}
SOURCE = {"hr": "sh"}
LANGUAGES = "es fr de pt it nl pl tr id ms fil ru uk el he sv nb da fi cs ro hu hr ar fa ur hi bn ta".split()


def unpack(b, at=0):
    """The little of MessagePack that these files use."""
    t = b[at]
    if t < 0x80: return t, at + 1
    if t < 0x90: return many(b, at + 1, (t & 15) * 2, True)
    if t < 0xa0: return many(b, at + 1, t & 15)
    if t < 0xc0: return text(b, at + 1, t & 31)
    if t == 0xd9: return text(b, at + 2, b[at + 1])
    if t == 0xda: return text(b, at + 3, struct.unpack_from(">H", b, at + 1)[0])
    if t == 0xdc: return many(b, at + 3, struct.unpack_from(">H", b, at + 1)[0])
    if t == 0xdd: return many(b, at + 5, struct.unpack_from(">I", b, at + 1)[0])
    if t == 0xcc: return b[at + 1], at + 2
    if t == 0xcd: return struct.unpack_from(">H", b, at + 1)[0], at + 3
    if t == 0xc0: return None, at + 1
    raise ValueError(hex(t))


def text(b, at, n): return b[at:at + n].decode("utf-8"), at + n


def many(b, at, n, pairs=False):
    out = []
    for _ in range(n):
        v, at = unpack(b, at)
        out.append(v)
    return out, at


# The package writes every German sharp s as ss. After a long vowel it is put back; words such as "Masse" and "Maße", which
# differ only by it, stay as they are.
SHARP = re.compile("(?<=ie|eu|ei|\u00e4u)ss|(?<=au)ss(?=e[rn])|(?:(?<=stra)|(?<=spa)|(?<=gem\u00e4))ss|(?<=gro|sto|blo|gru|gr\u00f6|st\u00f6|gr\u00fc)ss"
                   "|(?<=s\u00fc)ss|(?<=m\u00e4)ss(?=ig)|(?<=ma)ss(?=nahm|stab|geb)|(?<=ausma)ss")
WHOLE = {"mass": "ma\u00df", "sass": "sa\u00df", "sassen": "sa\u00dfen", "besass": "besa\u00df", "vergass": "verga\u00df", "ass": "a\u00df",
         "draussen": "drau\u00dfen", "strauss": "strau\u00df"}


def right(code, w, seen):
    if code == "el" and w.endswith("\u03c3"): return w[:-1] + "\u03c2"
    if code == "de" and "ss" in w and not re.match("(beweis|preis|kreis|eis)s", w):
        w = WHOLE.get(w) or SHARP.sub("\u00df", w)
        return re.sub("(^|[^l])fuss", "\\1fu\u00df", w)
    if code == "tr" and w[0] == "\u0131" and "i" + w[1:] in seen: return ""
    return w


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(sys.argv[1]) as z:
        names = z.namelist()
        for code in LANGUAGES:
            source = SOURCE.get(code, code)
            name = next(n for size in ("large", "small") for n in names if n.endswith(f"data/{size}_{source}.msgpack.gz"))
            groups, _ = unpack(gzip.decompress(z.read(name)))
            script = re.compile("[%s]+" % SCRIPTS[code]) if code in SCRIPTS else re.compile("[a-z\u00df-\u00f6\u00f8-\u024f\u0219\u021b]+")
            words = []
            for w in (w for g in groups[1:] for w in g):
                w = unicodedata.normalize("NFC", w)
                if script.fullmatch(w) and (len(w) > 1 or len(words) < 200) and len(w) <= 24: words.append(w)
                if len(words) == MOST: break
            seen = set(words)
            words = [w for w in dict.fromkeys(right(code, w, seen) for w in words) if w]
            (OUT / f"{code}.txt").write_text("\n".join(words) + "\n", encoding="utf-8", newline="\n")
            print(code, name.rsplit("/", 1)[1], len(words), " ".join(words[:8]))


main()
