#!/usr/bin/env python3
"""Downloads country flags (flagcdn.com) and builds:
  - build/RevonCountry-Pack.zip   resource pack (flags as font glyphs in the default font)
  - build/RevonCountry-Pack.sha1  SHA-1 of the pack
  - src/main/resources/glyphs.properties   country code -> glyph, bundled into the plugin jar
Both outputs come from the same run, so the plugin and the pack always match.
"""
import hashlib, io, json, os, sys, time, urllib.request, zipfile
from PIL import Image

START = 0xF400        # first private-use character used for flags
SRC_HEIGHT = 16       # flag height inside the pack (px)
FONT_HEIGHT = 8
FONT_ASCENT = 7
CODES_URL = "https://flagcdn.com/en/codes.json"
FLAG_URL = "https://flagcdn.com/h80/{}.png"
OUT = "build"


def fetch(url, tries=4):
    for i in range(tries):
        try:
            req = urllib.request.Request(url, headers={"User-Agent": "RevonCountry-build/1.0"})
            with urllib.request.urlopen(req, timeout=30) as r:
                return r.read()
        except Exception:
            if i == tries - 1:
                raise
            time.sleep(2 * (i + 1))


def main():
    codes = json.loads(fetch(CODES_URL))
    codes = sorted(c for c in codes if len(c) == 2 and c.isalpha())
    if len(codes) < 100:
        sys.exit("Country list looks wrong (%d entries)" % len(codes))

    files = {}
    providers = []
    glyphs = []
    for code in codes:
        try:
            raw = fetch(FLAG_URL.format(code))
            img = Image.open(io.BytesIO(raw)).convert("RGBA")
        except Exception as e:
            print("skip %s: %s" % (code, e))
            continue
        w = max(1, round(img.width * SRC_HEIGHT / img.height))
        img = img.resize((w, SRC_HEIGHT), Image.LANCZOS)
        buf = io.BytesIO()
        img.save(buf, "PNG", optimize=True)

        ch = chr(START + len(glyphs))
        files["assets/revoncountry/textures/flags/%s.png" % code] = buf.getvalue()
        providers.append({
            "type": "bitmap",
            "file": "revoncountry:flags/%s.png" % code,
            "ascent": FONT_ASCENT,
            "height": FONT_HEIGHT,
            "chars": [ch],
        })
        glyphs.append((code.upper(), ch))

    if len(glyphs) < 100:
        sys.exit("Too many flags failed to download")

    files["pack.mcmeta"] = json.dumps({
        "pack": {
            "pack_format": 22,
            "supported_formats": {"min_inclusive": 15, "max_inclusive": 99},
            "description": "RevonCountry flags",
        }
    }).encode()
    files["assets/minecraft/font/default.json"] = json.dumps({"providers": providers}).encode()

    os.makedirs(OUT, exist_ok=True)
    zpath = os.path.join(OUT, "RevonCountry-Pack.zip")
    with zipfile.ZipFile(zpath, "w", zipfile.ZIP_DEFLATED) as z:
        for name in sorted(files):
            zi = zipfile.ZipInfo(name, date_time=(2020, 1, 1, 0, 0, 0))
            zi.compress_type = zipfile.ZIP_DEFLATED
            z.writestr(zi, files[name])

    sha1 = hashlib.sha1(open(zpath, "rb").read()).hexdigest()
    open(os.path.join(OUT, "RevonCountry-Pack.sha1"), "w").write(sha1)

    os.makedirs("src/main/resources", exist_ok=True)
    with open("src/main/resources/glyphs.properties", "w", encoding="ascii") as f:
        for code, ch in glyphs:
            f.write("%s=\\u%04X\n" % (code, ord(ch)))

    print("Flags: %d  pack sha1: %s" % (len(glyphs), sha1))


if __name__ == "__main__":
    main()
