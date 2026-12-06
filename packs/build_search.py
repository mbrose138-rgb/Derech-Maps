#!/usr/bin/env python3
"""Build an offline search index (SQLite FTS4) from an OpenStreetMap .osm.pbf extract.

Rows: named places, points of interest, streets and addresses, with a centre point,
a category, and a rough importance used to sort results.
Usage: build_search.py region.osm.pbf out.db
"""
import sqlite3, sys
import osmium

KEYS = ["amenity", "shop", "tourism", "leisure", "railway", "public_transport", "highway",
        "place", "office", "craft", "historic", "natural", "aeroway", "healthcare", "sport", "building"]
PLACE_RANK = {"city": 100, "town": 80, "suburb": 60, "village": 55, "quarter": 50, "neighbourhood": 45, "hamlet": 40}

def category(tags):
    for k in KEYS:
        v = tags.get(k)
        if v and v not in ("yes", "no"):
            return k, v
    return "", ""

def importance(key, val, tags):
    if key == "place":
        return PLACE_RANK.get(val, 30)
    if key in ("railway", "public_transport") or val in ("station", "bus_station", "aerodrome"):
        return 35
    if key == "highway":
        return 15 if val in ("primary", "secondary", "trunk") else 8
    if tags.get("wikidata"):
        return 30
    return 20

class Handler(osmium.SimpleHandler):
    def __init__(self, db):
        super().__init__()
        self.db = db
        self.rows = []
        self.streets_seen = set()

    def add(self, name, key, val, tags, lat, lon):
        street = " ".join(x for x in [tags.get("addr:housenumber", ""), tags.get("addr:street", "")] if x)
        address = ", ".join(x for x in [street, tags.get("addr:city", ""), tags.get("addr:postcode", "")] if x)
        self.rows.append((name, key, val, address, tags.get("opening_hours", ""), tags.get("phone", tags.get("contact:phone", "")),
                          tags.get("website", tags.get("contact:website", "")), round(lat, 6), round(lon, 6), importance(key, val, tags)))
        if len(self.rows) >= 20000:
            self.flush()

    def flush(self):
        self.db.executemany("INSERT INTO places(name,osm_key,osm_value,address,hours,phone,website,lat,lon,rank) VALUES (?,?,?,?,?,?,?,?,?,?)", self.rows)
        self.rows = []

    def handle(self, tags, lat, lon):
        name = tags.get("name")
        key, val = category(tags)
        if name:
            if key == "highway":
                # one row per street name per ~1 km cell, so long streets aren't repeated hundreds of times
                cell = (name, round(lat, 2), round(lon, 2))
                if cell in self.streets_seen:
                    return
                self.streets_seen.add(cell)
            self.add(name, key, val, tags, lat, lon)
        elif tags.get("addr:housenumber") and tags.get("addr:street"):
            label = f'{tags.get("addr:housenumber")} {tags.get("addr:street")}'
            self.add(label, "address", "house", tags, lat, lon)

    def node(self, n):
        if len(n.tags) == 0:
            return
        self.handle(dict(n.tags), n.location.lat, n.location.lon)

    def way(self, w):
        if len(w.tags) == 0:
            return
        tags = dict(w.tags)
        if not (tags.get("name") or tags.get("addr:housenumber")):
            return
        try:
            pts = [(n.lat, n.lon) for n in w.nodes if n.location.valid()]
        except osmium.InvalidLocationError:
            return
        if not pts:
            return
        # middle node for streets (stays on the road), average for areas
        if tags.get("highway"):
            lat, lon = pts[len(pts) // 2]
        else:
            lat = sum(p[0] for p in pts) / len(pts); lon = sum(p[1] for p in pts) / len(pts)
        self.handle(tags, lat, lon)

def main():
    pbf, out = sys.argv[1], sys.argv[2]
    db = sqlite3.connect(out)
    db.execute("PRAGMA journal_mode=OFF")
    db.execute("CREATE VIRTUAL TABLE places USING fts4(name, osm_key, osm_value, address, hours, phone, website, lat, lon, rank, notindexed=osm_key, notindexed=osm_value, notindexed=hours, notindexed=phone, notindexed=website, notindexed=lat, notindexed=lon, notindexed=rank, tokenize=unicode61)")
    h = Handler(db)
    h.apply_file(pbf, locations=True, idx="flex_mem")
    h.flush()
    db.execute("INSERT INTO places(places) VALUES('optimize')")
    db.commit()
    n = db.execute("SELECT count(*) FROM places").fetchone()[0]
    db.execute("CREATE TABLE info(k TEXT, v TEXT)")
    db.execute("INSERT INTO info VALUES ('rows', ?)", (str(n),))
    db.commit(); db.execute("VACUUM"); db.close()
    print(f"search index: {n} places")

if __name__ == "__main__":
    main()
