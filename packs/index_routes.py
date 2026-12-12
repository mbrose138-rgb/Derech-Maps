"""
Lists where each routing tile sits inside a region's routing.tar (which may be split into
1900 MB pieces), so the app can fetch just the tiles around an area you pick, with HTTP
range requests, and build a small routes file on the phone.

Writes <id>-routing-index.json:
  {"chunks": ["...part00", ...] or [], "chunkSize": bytes, "tiles": [[name, offset, size], ...]}
Offsets count from the start of the whole (joined) tar.
"""
import json, sys, tarfile, urllib.request

BASE = "https://github.com/mbrose138-rgb/Derech-Maps/releases/download/packs/"
CHUNK = 1900 * 1024 * 1024


class Joined:
    """Reads the pieces one after another as if they were one file."""
    def __init__(self, urls):
        self.urls = list(urls); self.cur = None
    def read(self, n=-1):
        out = b""
        while n < 0 or len(out) < n:
            if self.cur is None:
                if not self.urls: break
                self.cur = urllib.request.urlopen(self.urls.pop(0), timeout=120)
            b = self.cur.read(-1 if n < 0 else n - len(out))
            if not b: self.cur.close(); self.cur = None; continue
            out += b
        return out


def main(manifest_path):
    m = json.load(open(manifest_path))
    for r in m["regions"]:
        parts = r["parts"]
        p = parts.get("routing") if isinstance(parts, dict) else next((x for x in parts if x.get("part") == "routing"), None)
        if not p: continue
        chunks = p.get("chunks") or []
        urls = [BASE + c for c in chunks] if chunks else [BASE + p["file"]]
        tiles = []
        with tarfile.open(fileobj=Joined(urls), mode="r|") as t:
            for mem in t:
                if mem.isfile() and mem.name.endswith(".gph"):
                    tiles.append([mem.name, mem.offset_data, mem.size])
        out = f"{r['id']}-routing-index.json"
        json.dump({"chunks": chunks, "chunkSize": CHUNK, "tiles": tiles}, open(out, "w"), separators=(",", ":"))
        print(r["id"], len(tiles), "tiles")


if __name__ == "__main__":
    main(sys.argv[1])
