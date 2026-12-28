#!/usr/bin/env python3
"""Génère le fond « relief » de la carte, embarqué dans l'appli :
  data/relief_france.webp, data/relief_large.webp   teintes d'altitude (projection Mercator)
  data/contours.geojson    courbes de niveau simplifiées
  data/base_map.geojson    mer, lacs, cours d'eau, frontières et villes, sans aucun nom
Les coins des deux images sont affichés à la fin : ils doivent correspondre à data/style.json.

Sources (aucune clé requise) : altitudes « Terrain Tiles » (AWS Open Data, format Terrarium) ; Natural Earth
(domaine public) ; departements.geojson de france-geojson ; data/cities.json et data/geo.json.

Usage : pip install shapely pillow numpy scipy contourpy
        python3 tools/build_relief.py <dossier de travail contenant departements.geojson>
"""
import io
import json
import math
import os
import sys
import urllib.request
from concurrent.futures import ThreadPoolExecutor

import numpy as np
from contourpy import contour_generator
from PIL import Image
from scipy.ndimage import gaussian_filter
from shapely.geometry import LineString, box, mapping, shape
from shapely.ops import unary_union

DATA = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "data")
DEM = "https://s3.amazonaws.com/elevation-tiles-prod/terrarium/{z}/{x}/{y}.png"
NE = "https://raw.githubusercontent.com/nvkelso/natural-earth-vector/master/geojson/"
# Teintes inspirées des cartes murales : vert, jaune, brun, puis blanc en haute montagne.
RAMP = [(-10, "9FBA8B"), (50, "AAC28F"), (150, "C8CF99"), (300, "E2D696"), (600, "DDB980"), (1000, "C69467"),
        (1500, "AB7853"), (2200, "A07F6E"), (3000, "D9D2CC"), (4200, "FFFFFF")]
LEVELS = [100, 200, 300, 400, 500, 600, 800, 1000, 1250, 1500, 1750, 2000, 2500, 3000, 3500]
EXTENT = box(-32, 14, 37, 71)


def fetch(url, path):
    if not os.path.exists(path):
        with urllib.request.urlopen(url, timeout=60) as r, open(path, "wb") as f:
            f.write(r.read())
    return path


def tile_xy(lon, lat, z):
    n = 2 ** z
    return ((lon + 180) / 360 * n, (1 - math.asinh(math.tan(math.radians(lat))) / math.pi) / 2 * n)


def lonlat(x, y, z):
    n = 2 ** z
    return [round(x / n * 360 - 180, 6), round(math.degrees(math.atan(math.sinh(math.pi * (1 - 2 * y / n)))), 6)]


def tint(folder, name, z, lon0, lat0, lon1, lat1, width, contours=False):
    """Mosaïque d'altitudes couvrant l'emprise (tuiles entières), convertie en teintes."""
    x0, y0 = map(int, tile_xy(lon0, lat1, z))
    x1, y1 = map(int, tile_xy(lon1, lat0, z))
    todo = [(x, y) for x in range(x0, x1 + 1) for y in range(y0, y1 + 1)]
    with ThreadPoolExecutor(8) as ex:
        paths = list(ex.map(lambda t: fetch(DEM.format(z=z, x=t[0], y=t[1]), os.path.join(folder, f"dem_{z}_{t[0]}_{t[1]}.png")), todo))
    alt = np.zeros(((y1 - y0 + 1) * 256, (x1 - x0 + 1) * 256), np.float32)
    for (x, y), p in zip(todo, paths):
        a = np.asarray(Image.open(p).convert("RGB"), np.float32)
        r, c = (y - y0) * 256, (x - x0) * 256
        alt[r:r + 256, c:c + 256] = a[..., 0] * 256 + a[..., 1] + a[..., 2] / 256 - 32768
    if contours:
        save_contours(alt, x0, y0, z)
    stops = [s for s, _ in RAMP]
    rgb = np.stack([np.interp(alt, stops, [int(h[i:i + 2], 16) for _, h in RAMP]) for i in (0, 2, 4)], -1)
    img = Image.fromarray(rgb.round().astype(np.uint8))
    img = img.resize((width, round(width * img.height / img.width)), Image.LANCZOS)
    img.save(os.path.join(DATA, name), quality=82, method=6)
    corners = [lonlat(x0, y0, z), lonlat(x1 + 1, y0, z), lonlat(x1 + 1, y1 + 1, z), lonlat(x0, y1 + 1, z)]
    print(name, img.size, "coordinates:", json.dumps(corners))


def save_contours(alt, x0, y0, z):
    """Deux jeux de courbes : simplifiées pour la vue d'ensemble, puis détaillées. De près, l'appli prend celles de l'IGN."""
    feats = []
    for near, sigma, tolerance, shortest in ((0, 2, 0.6, 50), (1, 0.7, 0.35, 16)):
        gen = contour_generator(z=gaussian_filter(alt, sigma))
        for level in LEVELS:
            lines = []
            for line in gen.lines(level):
                g = LineString(line)
                if g.length > shortest:
                    lines.append([[round(v, 3) for v in lonlat(x0 + (x + .5) / 256, y0 + (y + .5) / 256, z)]
                                  for x, y in g.simplify(tolerance).coords])
            feats.append({"type": "Feature", "properties": {"alt": level, "near": near},
                          "geometry": {"type": "MultiLineString", "coordinates": lines}})
    path = os.path.join(DATA, "contours.geojson")
    json.dump({"type": "FeatureCollection", "features": feats}, open(path, "w"), separators=(",", ":"))
    print("contours.geojson", os.path.getsize(path) // 1024, "Ko")


def rnd(v, d):
    return [rnd(x, d) for x in v] if isinstance(v, (list, tuple)) else round(v, d)


def main(folder):
    tint(folder, "relief_large.webp", 5, -30, 20, 36, 68, 1536)
    tint(folder, "relief_france.webp", 8, -5.6, 41.2, 9.8, 51.4, 1792, contours=True)

    ne = lambda n: json.load(open(fetch(NE + n, os.path.join(folder, n)), encoding="utf-8"))["features"]
    france = unary_union([shape(f["geometry"]).buffer(0) for f in
                          json.load(open(os.path.join(folder, "departements.geojson"), encoding="utf-8"))["features"]])
    france = france.simplify(0.001)
    france_in, france_out = france.simplify(0.01).buffer(-0.02), france.simplify(0.01).buffer(0.03)
    # Terre : côtes précises pour la France, Natural Earth ailleurs ; l'intérieur des terres comble les écarts aux frontières.
    others = [shape(f["geometry"]).buffer(0) for f in ne("ne_10m_admin_0_countries.geojson") if f["properties"]["ADM0_A3"] != "FRA"]
    others = [g.intersection(EXTENT).simplify(0.003) for g in others if g.intersects(EXTENT)]
    inner = unary_union([shape(f["geometry"]).buffer(0).intersection(EXTENT).simplify(0.01) for f in ne("ne_10m_land.geojson")]).buffer(-0.05)
    sea = EXTENT.difference(unary_union([france, inner, *others]))
    sea = unary_union([p for p in sea.geoms if p.area > 0.0005])

    out = []

    def add(kind, geom, digits=4, **props):
        g = mapping(geom)
        out.append({"type": "Feature", "properties": {"k": kind, **props},
                    "geometry": {"type": g["type"], "coordinates": rnd(g["coordinates"], digits)}})

    add("sea", sea)
    for f in ne("ne_10m_lakes.geojson"):
        g = shape(f["geometry"]).buffer(0)
        if g.intersects(EXTENT) and f["properties"]["scalerank"] <= 6 and not g.intersects(france_in):
            add("lake", g.simplify(0.003))
    for f in ne("ne_10m_rivers_lake_centerlines.geojson"):
        if not f["geometry"] or f["properties"]["scalerank"] > 6 or f["properties"]["featurecla"] != "River":
            continue
        g = shape(f["geometry"]).intersection(EXTENT).difference(france_out)
        if not g.is_empty and "Line" in g.geom_type:
            add("river", g.simplify(0.003), level=1 if f["properties"]["scalerank"] <= 4 else 2)
    for f in ne("ne_10m_admin_0_boundary_lines_land.geojson"):
        g = shape(f["geometry"]).intersection(EXTENT)
        if not g.is_empty:
            add("border", g.simplify(0.002))

    pts = lambda r: [[r[i], r[i + 1]] for i in range(0, len(r), 2)]
    for c in json.load(open(os.path.join(DATA, "geo.json"), encoding="utf-8"))["cities"]:
        if c["kind"] == "RIVER":
            add("river", shape({"type": "MultiLineString", "coordinates": [pts(l) for l in c["lines"]]}), level=c["level"])
        elif c.get("type") in ("Lac", "Étang") and "polys" in c:
            add("lake", shape({"type": "MultiPolygon", "coordinates": [[[*pts(r), pts(r)[0]] for r in p] for p in c["polys"]]}))
    for c in json.load(open(os.path.join(DATA, "cities.json"), encoding="utf-8"))["cities"]:
        out.append({"type": "Feature", "properties": {"k": "city", "pop": c["pop"]},
                    "geometry": {"type": "Point", "coordinates": [round(c["lon"], 4), round(c["lat"], 4)]}})
    path = os.path.join(DATA, "base_map.geojson")
    json.dump({"type": "FeatureCollection", "features": out}, open(path, "w", encoding="utf-8"), separators=(",", ":"))
    for n in ("base_map.geojson", "relief_france.webp", "relief_large.webp"):
        print(n, os.path.getsize(os.path.join(DATA, n)) // 1024, "Ko")


if __name__ == "__main__":
    main(sys.argv[1])
