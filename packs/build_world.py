"""
World base map for Derech: every OpenFreeMap tile from zoom 0 to MAXZOOM (default 5) in one
PMTiles file (about 50 MB), so the whole world and each country show with no signal.
Usage: python3 build_world.py out.pmtiles [maxzoom]
"""
import gzip, json, sys, time, urllib.request
import mapbox_vector_tile
from concurrent.futures import ThreadPoolExecutor
from pmtiles.tile import zxy_to_tileid, TileType, Compression
from pmtiles.writer import Writer

UA = {"User-Agent": "Derech world base map builder (https://github.com/mbrose138-rgb/Derech-Maps)", "Accept-Encoding": "gzip"}


def get(url, tries=4):
    for i in range(tries):
        try:
            with urllib.request.urlopen(urllib.request.Request(url, headers=UA), timeout=60) as r:
                return r.read()
        except Exception:
            if i == tries - 1: raise
            time.sleep(2 * (i + 1))


# Name fields the map style reads; the dozens of other languages (name:ar, name:zh, ...) are dropped
KEEP_NAMES = {"name", "name_en", "name:latin", "name:nonlatin", "name_int"}


def slim(raw):
    """Same tile without the extra name translations (they make up most of a low-zoom tile)."""
    tile = mapbox_vector_tile.decode(raw, default_options={"y_coord_down": True})
    layers = []
    for name, layer in tile.items():
        feats = [{"geometry": f["geometry"], "id": f.get("id"),
                  "properties": {k: v for k, v in f["properties"].items() if not k.startswith("name") or k in KEEP_NAMES}}
                 for f in layer["features"]]
        layers.append({"name": name, "features": feats})
    ext = next(iter(tile.values()))["extent"] if tile else 4096
    return mapbox_vector_tile.encode(layers, default_options={"extents": ext, "y_coord_down": True})


def main(out, maxzoom=5):
    raw = get("https://tiles.openfreemap.org/planet")
    tj = json.loads(gzip.decompress(raw) if raw[:2] == b"\x1f\x8b" else raw)
    url = tj["tiles"][0]
    jobs = [(z, x, y) for z in range(maxzoom + 1) for x in range(2 ** z) for y in range(2 ** z)]

    def fetch(t):
        z, x, y = t
        b = get(url.format(z=z, x=x, y=y))
        raw = gzip.decompress(b) if b[:2] == b"\x1f\x8b" else b
        return zxy_to_tileid(z, x, y), gzip.compress(slim(raw), 9)

    with ThreadPoolExecutor(6) as ex:
        tiles = sorted(ex.map(fetch, jobs))
    total = 0
    with open(out, "wb") as f:
        w = Writer(f)
        for tid, b in tiles:
            w.write_tile(tid, b); total += len(b)
        w.finalize(
            {"tile_type": TileType.MVT, "tile_compression": Compression.GZIP, "min_zoom": 0, "max_zoom": maxzoom,
             "min_lon_e7": -1800000000, "min_lat_e7": -850000000, "max_lon_e7": 1800000000, "max_lat_e7": 850000000,
             "center_zoom": 2, "center_lon_e7": 0, "center_lat_e7": 0},
            {"name": "Derech world base map", "attribution": "© OpenMapTiles © OpenStreetMap contributors",
             "vector_layers": tj.get("vector_layers", [])},
        )
    print(f"{len(tiles)} tiles, {total / 1e6:.1f} MB")


if __name__ == "__main__":
    main(sys.argv[1], int(sys.argv[2]) if len(sys.argv) > 2 else 5)
