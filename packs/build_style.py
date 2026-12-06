#!/usr/bin/env python3
"""Download the map style's sprites and the glyph ranges it needs, so the map draws with no internet.

Writes style/style.json (original OpenFreeMap Liberty), style/sprites/*, style/fonts/<font>/<range>.pbf.
The app rewrites the tile source and the sprite / glyph URLs to these local files at runtime.
"""
import json, os, urllib.request, urllib.parse

STYLE = "https://tiles.openfreemap.org/styles/liberty"
UA = {"User-Agent": "Derech offline pack builder (https://github.com/mbrose138-rgb/Derech-Maps)"}

def get(url):
    with urllib.request.urlopen(urllib.request.Request(url, headers=UA), timeout=60) as r:
        return r.read()

def fonts_in(style):
    found = set()
    def walk(v):
        if isinstance(v, list):
            if v and all(isinstance(x, str) for x in v) and any("Noto" in x or "Sans" in x or "Serif" in x for x in v):
                found.update(v)
            for x in v: walk(x)
        elif isinstance(v, dict):
            for x in v.values(): walk(x)
    for layer in style.get("layers", []):
        tf = layer.get("layout", {}).get("text-font")
        if tf is not None: walk(tf)
    return sorted(found) or ["Noto Sans Regular"]

def main():
    os.makedirs("style/sprites", exist_ok=True)
    style = json.loads(get(STYLE))
    with open("style/style.json", "w") as f: json.dump(style, f)
    sprite = style.get("sprite")
    if isinstance(sprite, list): sprite = sprite[0]["url"]
    for suffix in [".json", ".png", "@2x.json", "@2x.png"]:
        try:
            data = get(sprite + suffix)
            with open("style/sprites/ofm" + suffix, "wb") as f: f.write(data)
        except Exception as e:
            print("sprite", suffix, e)
    glyphs = style["glyphs"]
    # Latin, Greek, Cyrillic, Hebrew, Arabic and punctuation: code points 0..8959
    ranges = [(s, s + 255) for s in range(0, 8960, 256)]
    for font in fonts_in(style):
        d = os.path.join("style/fonts", font); os.makedirs(d, exist_ok=True)
        for a, b in ranges:
            url = glyphs.replace("{fontstack}", urllib.parse.quote(font)).replace("{range}", f"{a}-{b}")
            try:
                with open(os.path.join(d, f"{a}-{b}.pbf"), "wb") as f: f.write(get(url))
            except Exception as e:
                print("glyph", font, a, e)
    print("style pack ready")

if __name__ == "__main__":
    main()
