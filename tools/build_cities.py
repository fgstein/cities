#!/usr/bin/env python3
"""Génère data/cities.json : communes de France métropolitaine classées par population
municipale, avec leur contour simplifié (pour vérifier si le réticule est dans la commune).

Sources (aucune clé requise) :
  - populations : paquet npm @etalab/decoupage-administratif (data/communes.json, INSEE)
  - contours    : https://github.com/gregoiredavid/france-geojson (communes.geojson)

Usage :
  npm pack @etalab/decoupage-administratif && tar xzf etalab-decoupage-administratif-*.tgz
  curl -LO https://raw.githubusercontent.com/gregoiredavid/france-geojson/master/communes.geojson
  pip install shapely
  python3 tools/build_cities.py package/data/communes.json communes.geojson data/cities.json

Les contours source peuvent dater d'avant certaines fusions de communes : le contour d'une
commune nouvelle est donc reconstitué comme l'union des contours de ses communes déléguées
et associées.
"""
import json
import os
import sys

from shapely.geometry import shape, mapping, Polygon, MultiPolygon
from shapely.ops import unary_union

MIN_POPULATION = 10_000
SIMPLIFY_DEG = 0.0004  # ~30-45 m
DECIMALS = 5


def flat_ring(ring):
    flat = []
    for lon, lat in list(ring.coords)[:-1]:
        flat += [round(lon, DECIMALS), round(lat, DECIMALS)]
    return flat


def polygons(geom):
    """Liste de polygones, chacun [anneau extérieur, trous...], anneaux aplatis lon,lat,lon,lat..."""
    polys = [geom] if isinstance(geom, Polygon) else list(geom.geoms)
    out = []
    for p in polys:
        rings = [flat_ring(r) for r in [p.exterior, *p.interiors]]
        rings = [r for r in rings if len(r) >= 6]
        if rings:
            out.append(rings)
    return out


def main(communes_path, contours_path, out_path):
    communes = json.load(open(communes_path, encoding="utf-8"))
    deps_path = os.path.join(os.path.dirname(communes_path), "departements.json")
    dep_names = {d["code"]: d["nom"] for d in json.load(open(deps_path, encoding="utf-8"))}
    contours = {
        f["properties"]["code"]: shape(f["geometry"])
        for f in json.load(open(contours_path, encoding="utf-8"))["features"]
    }
    children = {}
    for c in communes:
        if c.get("type") in ("commune-deleguee", "commune-associee") and c.get("chefLieu"):
            children.setdefault(c["chefLieu"], []).append(c["code"])

    actual = [
        c for c in communes
        if c.get("type") == "commune-actuelle" and c.get("zone") == "metro"
        and (c.get("population") or 0) >= MIN_POPULATION
    ]
    actual.sort(key=lambda c: (-c["population"], c["nom"]))

    cities = []
    for c in actual:
        parts = [contours[k] for k in [c["code"], *children.get(c["code"], [])] if k in contours]
        if not parts:
            print(f"Pas de contour : {c['nom']} ({c['code']})", file=sys.stderr)
            continue
        geom = unary_union(parts).buffer(0)
        simple = geom.simplify(SIMPLIFY_DEG, preserve_topology=True)
        if isinstance(simple, MultiPolygon):
            # Écarte les miettes produites par l'union de contours imparfaitement jointifs.
            simple = MultiPolygon([p for p in simple.geoms if p.area > 1e-7]) or simple
        pt = geom.representative_point()
        cities.append({
            "code": c["code"],
            "name": c["nom"],
            "dep": c.get("departement", ""),
            "depName": dep_names.get(c.get("departement", ""), ""),
            "pop": c["population"],
            "lat": round(pt.y, DECIMALS),
            "lon": round(pt.x, DECIMALS),
            "polys": polygons(simple),
        })

    with open(out_path, "w", encoding="utf-8") as f:
        json.dump({"source": "INSEE (population municipale) via Etalab ; contours france-geojson",
                   "cities": cities}, f, ensure_ascii=False, separators=(",", ":"))
    print(f"{len(cities)} villes écrites dans {out_path}")


if __name__ == "__main__":
    main(*sys.argv[1:4])
