#!/usr/bin/env python3
"""Génère data/geo.json : éléments du mode « Géographie physique » (liste : tools/geo_elements.py).

Sources (aucune clé requise), à placer dans un même dossier :
  pra.json                petites régions agricoles (ministère de l'Agriculture 2017, WFS de l'OFB)
  communes.geojson, arrondissements.geojson, departements.geojson    gregoiredavid/france-geojson
  riv1.json riv2.json riv3.json    cours d'eau BD Carthage, classes 1 à 3 (WFS du Sandre)
Les commandes de téléchargement sont dans le README. Les lacs, forêts et sommets sont demandés à
OpenStreetMap (Nominatim) et à l'IGN (BD TOPO), une requête par seconde, réponses gardées dans osm_ign.json.

Usage : pip install shapely ; python3 tools/build_geo.py <dossier des sources> data/geo.json
"""
import json
import os
import re
import sys
import time
import unicodedata
import urllib.parse
import urllib.request

from shapely import STRtree, coverage_is_valid, coverage_simplify, set_precision
from shapely.geometry import MultiLineString, Point, Polygon, box, shape
from shapely.ops import linemerge, polygonize, unary_union

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import geo_elements as E  # noqa: E402

DEC = 4                       # ~10 m
SIMPLIFY_AREA = 0.003         # ~250 m : contours indicatifs
SIMPLIFY_LINE = 0.0015
SIMPLIFY_CELLS = 0.006        # découpage des régions naturelles : équivaut à SIMPLIFY_AREA pour coverage_simplify
KM = 1 / 111.0
METRO = box(-5.6, 41.2, 9.8, 51.3)


def norm(s):
    s = unicodedata.normalize("NFD", s.lower().replace("œ", "oe").replace("’", "'"))
    return "".join(c for c in s if unicodedata.category(c) != "Mn").strip()


class Sources:
    def __init__(self, folder):
        self.folder = folder
        load = lambda n: json.load(open(os.path.join(folder, n), encoding="utf-8"))["features"]
        geo = lambda f: shape(f["geometry"]).buffer(0)
        self.pra = [(f["properties"]["libelle_pr"].rsplit(" - ", 1), geo(f)) for f in load("pra.json")]
        self.dep = {f["properties"]["code"]: (f["properties"]["nom"], geo(f)) for f in load("departements.geojson")}
        self.arr = {f["properties"]["nom"]: geo(f) for f in load("arrondissements.geojson")}
        self.com = {f["properties"]["code"]: f for f in load("communes.geojson")}
        self.rivers = {}
        for n in (1, 2, 3):
            for f in load(f"riv{n}.json"):
                name = norm(f["properties"]["NomEntiteHydrographique"] or "")
                name = re.sub(r"^(fleuve|riviere|bras d[eu]|bras) ", "", name)
                name = re.sub(r"^(l'|la |le |les )", "", name)
                self.rivers.setdefault(name, []).append(shape(f["geometry"]))
        self.cache_path = os.path.join(folder, "osm_ign.json")
        self.cache = json.load(open(self.cache_path)) if os.path.exists(self.cache_path) else {}

    def get(self, url):
        if url not in self.cache:
            time.sleep(1.1)
            req = urllib.request.Request(url, headers={"User-Agent": "geo-data-build/1.0"})
            self.cache[url] = json.load(urllib.request.urlopen(req, timeout=40))
            json.dump(self.cache, open(self.cache_path, "w"))
        return self.cache[url]

    def osm(self, names):
        for name in names.split("|"):
            name = name.strip()
            url = "https://nominatim.openstreetmap.org/search?" + urllib.parse.urlencode(
                {"q": name, "format": "json", "limit": 10, "polygon_geojson": 1, "polygon_threshold": 0.0005,
                 "viewbox": "-5.6,51.3,9.8,41.2", "bounded": 1})
            best = [shape(r["geojson"]).buffer(0) for r in self.get(url)
                    if r["class"] in ("natural", "landuse", "boundary", "place", "water", "leisure")
                    and r["type"] not in ("administrative",) and "olygon" in r["geojson"]["type"]
                    and norm(name) in norm(r["display_name"].split(",")[0])]
            if best:
                return max(best, key=lambda g: g.area)
        return None

    def ign(self, layer, name):
        """Surfaces de la BD TOPO portant exactement ce nom (forêts publiques, plans d'eau)."""
        url = "https://data.geopf.fr/wfs/ows?" + urllib.parse.urlencode(
            {"SERVICE": "WFS", "VERSION": "2.0.0", "REQUEST": "GetFeature", "COUNT": 20, "SRSNAME": "EPSG:4326",
             "TYPENAMES": "BDTOPO_V3:" + layer, "OUTPUTFORMAT": "application/json",
             "CQL_FILTER": "toponyme ILIKE '%s'" % name.replace("'", "''")})
        return [shape(f["geometry"]).buffer(0) for f in self.get(url)["features"]]

    def ign_point(self, name, lat, lon):
        """Point IGN portant ce nom le plus proche de la position donnée (moins de 3 km)."""
        d = 0.04
        url = "https://data.geopf.fr/wfs/ows?" + urllib.parse.urlencode(
            {"SERVICE": "WFS", "VERSION": "2.0.0", "REQUEST": "GetFeature", "COUNT": 300, "SRSNAME": "EPSG:4326",
             "TYPENAMES": "BDTOPO_V3:detail_orographique", "OUTPUTFORMAT": "application/json",
             "BBOX": f"{lat - d},{lon - d},{lat + d},{lon + d},urn:ogc:def:crs:EPSG::4326"})
        found = []
        for f in self.get(url)["features"]:
            top = f["properties"].get("toponyme") or ""
            if norm(name) in norm(top) and f["properties"].get("nature") in ("Sommet", "Col", "Crête", "Montagne", "Pic", "Rochers"):
                p = shape(f["geometry"]).centroid
                found.append((Point(lon, lat).distance(p) / KM, p, top))
        found.sort(key=lambda x: x[0])
        return found[0] if found and found[0][0] < 3 else None

    def token(self, tok):
        """Surfaces désignées par un terme de `spec`, et indicateur « approximatif »."""
        kind, val = tok.strip().split(":", 1)
        hit, approx = [], kind in ("dep", "arr", "xy")
        if kind == "pra":
            name, _, dep = val.partition("@")
            hit = [g for (n, d), g in self.pra
                   if (n.startswith(name[:-1]) if name.endswith("*") else n == name) and (not dep or d == dep)]
        elif kind == "dep":
            hit = [self.dep[c][1] for c in val.split(",")]
        elif kind == "arr":
            hit = [self.arr[c] for c in val.split(",")]
        elif kind == "com":
            hit = [shape(self.com[c]["geometry"]).buffer(0) for c in val.split(",")]
        elif kind == "xy":
            hit = [Polygon([tuple(map(float, p.split(","))) for p in val.split()]).buffer(0.02).buffer(-0.01)]
        elif kind in ("foret", "lac"):
            hit = self.ign("foret_publique" if kind == "foret" else "plan_d_eau", val)
        elif kind == "osm":
            g = self.osm(val)
            hit = [g] if g is not None else []
        if not hit:
            raise LookupError(tok)
        return hit, approx

    def area(self, spec, close=0.004):
        """Contour décrit par `spec` et indicateur « approximatif » ; [close] bouche les fentes étroites."""
        parts, approx = [], False
        for term in spec.split(" + "):
            cut = [self.token(t) for t in term.split(" & ")]
            approx |= any(a for _, a in cut)
            hit = cut[0][0]
            for other, _ in cut[1:]:
                hit = [unary_union(hit).intersection(unary_union(other))]
            parts += hit
        g = unary_union(parts)
        return (g.buffer(close).buffer(-close) if close else g), approx


def partition(areas):
    """Découpage sans recouvrement ni fente : frontières communes identiques des deux côtés, même simplifiées.

    `areas` : (nom, contour) ; en cas de recouvrement, le premier de la liste garde la zone.
    """
    lines = unary_union([set_precision(g, 1e-5).boundary for _, g in areas])
    owned = {n: [] for n, _ in areas}
    holes = []
    for face in polygonize(lines):
        p = face.representative_point()
        n = next((n for n, g in areas if g.contains(p)), None)
        if n:
            owned[n].append(face)
        else:
            holes.append(face)
    for h in holes:  # fentes entre voisines (moins de ~1 km de large) : à celle qui la borde le plus
        if h.buffer(-0.005).is_empty:
            best = max(owned, key=lambda n: sum(h.boundary.intersection(f.boundary).length for f in owned[n]))
            owned[best].append(h)
    names = list(owned)
    geoms = [unary_union(owned[n]) for n in names]
    big = [max(getattr(g, "geoms", [g]), key=lambda p: p.area).area for g in geoms]
    geoms = [unary_union([p for p in getattr(g, "geoms", [g]) if p.area > b * 0.004]) for g, b in zip(geoms, big)]
    assert coverage_is_valid(geoms)
    return dict(zip(names, coverage_simplify(geoms, SIMPLIFY_CELLS)))


def flat(coords):
    return [round(v, DEC) for c in coords for v in c[:2]]


def out_polys(g, tol):
    g = g.simplify(tol)
    polys = [g] if isinstance(g, Polygon) else list(g.geoms)
    big = max(p.area for p in polys)
    out = []
    for p in polys:
        if p.area < big * 0.004:
            continue
        rings = [p.exterior] + [r for r in p.interiors if Polygon(r).area > big * 0.01]
        out.append([flat(list(r.coords)[:-1]) for r in rings])
    return out


def main(folder, out_path):
    src = Sources(folder)
    deps = [(c, n, g) for c, (n, g) in src.dep.items()]
    tree = STRtree([g for _, _, g in deps])

    def where(g):
        """Départements concernés, du plus au moins couvert (trois au plus)."""
        ext = g if g.geom_type != "Point" else g.buffer(0.02)
        cut = [(ext.intersection(deps[i][2]), deps[i]) for i in tree.query(ext)]
        cut = sorted(((x.area or x.length, d) for x, d in cut if not x.is_empty), key=lambda x: -x[0])
        if not cut:
            i = tree.nearest(g)
            return deps[i][1], deps[i][0]
        keep = [d for a, d in cut if a > cut[0][0] * 0.08]
        return ", ".join(d[1] for d in keep[:3]) + ("…" if len(keep) > 3 else ""), keep[0][0]

    items, problems = [], []

    def add(kind, i, n, name, level, type_, tol, label, geom, **kw):
        dep_name, dep = where(geom)
        items.append((level, i / n, {
            "code": f"geo:{kind.lower()}:" + re.sub(r"[^a-z0-9]+", "-", norm(name)).strip("-"), "name": name,
            "dep": dep, "depName": dep_name, "lat": round(label.y, DEC), "lon": round(label.x, DEC),
            "kind": kind, "type": type_, "level": level, "tol": tol, **kw}))

    def rank(rows):
        """Position de chaque ligne dans son niveau, pour alterner les catégories."""
        seen, total = {}, {}
        for r in rows:
            total[r[1]] = total.get(r[1], 0) + 1
        for r in rows:
            seen[r[1]] = seen.get(r[1], 0) + 1
            yield seen[r[1]], total[r[1]], r

    first = lambda n: n not in E.CELLS_FIRST
    cell_specs = {n: s for n, _, s, *_ in E.REGIONS + [r for r in E.HISTORIC if r[0] in E.CELLS_EXTRA]}
    split = partition([(n, src.area(cell_specs[n], close=0)[0]) for n in sorted(cell_specs, key=first) if n not in E.CELLS_NESTED])

    for kind, default, rows, tol, eps in (
        ("REGION", "Région naturelle", E.REGIONS, 5, SIMPLIFY_AREA), ("MASSIF", "Massif", E.MASSIFS, 5, SIMPLIFY_AREA),
        ("HISTORIC", "Région historique", E.HISTORIC, 5, SIMPLIFY_AREA), ("FOREST", "Forêt", E.FORESTS, 2, 0.001),
        ("COAST", "", E.COAST, 2, 0.0008),
    ):
        for i, n, (name, level, spec, *t) in rank(rows):
            type_ = t[0] if t else default
            if spec.startswith("pt:"):
                lat, lon, *km = map(float, spec[3:].split(","))
                p = Point(lon, lat)
                add(kind, i, n, name, level, type_, km[0] if km else 5, p, p, lines=[[lon, lat]])
                continue
            try:
                g, approx = src.area(spec)
            except (LookupError, KeyError) as e:
                problems.append(f"{name} : contour introuvable ({e})")
                continue
            kw = {"approx": True} if approx else {}
            if name in cell_specs:
                kw["cell"] = True
            g = split.get(name, g)
            add(kind, i, n, name, level, type_, tol, g.representative_point(), g, polys=out_polys(g, 0 if name in split else eps), **kw)

    for i, n, (name, level, *rest) in rank(E.RIVERS):
        alias = rest[0] if rest else []
        near = rest[1] if len(rest) > 1 else None
        keys = [norm(name)] + alias if "(" not in name else alias
        lines = [g for k in keys for g in src.rivers.get(k, []) if g.intersects(METRO)]
        if near:
            c = Point(near[1], near[0])
            lines = [g for g in lines if g.distance(c) < near[2] * KM]
        if not lines:
            problems.append(f"{name} : cours d'eau introuvable")
            continue
        parts = [p for g in lines for p in (g.geoms if hasattr(g, "geoms") else [g])]
        merged = linemerge(MultiLineString(parts)) if len(parts) > 1 else parts[0]
        merged = merged.simplify(SIMPLIFY_LINE)
        segs = list(merged.geoms) if hasattr(merged, "geoms") else [merged]
        # Morceaux séparés de plus de 15 km : homonymes. On garde l'ensemble le plus long.
        zone = unary_union([s.buffer(0.07) for s in segs])
        if hasattr(zone, "geoms"):
            inside = lambda z: [s for s in segs if z.intersects(s)]
            segs = max((inside(z) for z in zone.geoms), key=lambda ss: sum(s.length for s in ss))
            problems.append(f"{name} : homonymes écartés ({len(zone.geoms) - 1})")
        total = sum(s.length for s in segs)
        segs = [s for s in segs if s.length > min(0.01, total * 0.02)]
        main_seg = max(segs, key=lambda s: s.length)
        add("RIVER", i, n, name, level, "Cours d'eau", 5, main_seg.interpolate(0.5, normalized=True), MultiLineString(segs),
            lines=[flat(s.coords) for s in segs])

    for i, n, (name, level, lat, lon, alt, ign, *t) in rank(E.SUMMITS):
        hit = src.ign_point(ign, lat, lon)
        if hit is None:
            problems.append(f"{name} : pas de point IGN à moins de 3 km")
        elif hit[0] > 1:
            problems.append(f"{name} : point IGN « {hit[2]} » à {hit[0]:.1f} km")
        p = hit[1] if hit else Point(lon, lat)
        add("SUMMIT", i, n, name, level, t[0] if t else "Sommet", 5, p, p, lines=[flat([(p.x, p.y)])], alt=alt)

    items.sort(key=lambda x: (x[0], x[1]))
    cities = [x[2] for x in items]
    codes = [c["code"] for c in cities]
    assert len(set(codes)) == len(codes), "codes en double"
    with open(out_path, "w", encoding="utf-8") as f:
        json.dump({"source": "Petites régions agricoles (ministère de l'Agriculture, OFB) ; BD Carthage (Sandre/IGN) ; BD TOPO (IGN) ; "
                             "© contributeurs OpenStreetMap (ODbL) ; contours administratifs france-geojson ; tracés approximatifs",
                   "cities": cities}, f, ensure_ascii=False, separators=(",", ":"))
    print(f"{len(cities)} éléments écrits dans {out_path}, {os.path.getsize(out_path) // 1024} Ko")
    print("\n".join(problems))


if __name__ == "__main__":
    main(*sys.argv[1:3])
