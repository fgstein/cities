#!/usr/bin/env python3
"""Génère data/agglos.json : agglomérations (unités urbaines INSEE 2020) de France métropolitaine,
classées par population (somme des populations municipales de leurs communes), avec le contour
réuni de toutes leurs communes. Même format que data/cities.json, plus "n" (nombre de communes).

Sources (aucune clé requise) :
  - composition : https://www.insee.fr/fr/information/4802589 (UU2020_au_01-01-2026.zip)
  - populations, contours : comme tools/build_cities.py

Usage :
  python3 tools/build_agglos.py package/data/communes.json communes.geojson \\
      UU2020_au_01-01-2026.xlsx data/agglos.json
"""
import json
import os
import sys
from collections import defaultdict

from shapely.geometry import shape, MultiPolygon
from shapely.ops import unary_union

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from build_cities import polygons, DECIMALS  # noqa: E402
import xlsx_min  # noqa: E402

MIN_POPULATION = 10_000
SIMPLIFY_DEG = 0.0006  # contours plus grands : un peu plus de simplification (~50 m)


def clean_name(name):
    return name.replace(" (partie française)", "")


def main(communes_path, contours_path, uu_path, out_path):
    communes = json.load(open(communes_path, encoding="utf-8"))
    deps_path = os.path.join(os.path.dirname(communes_path), "departements.json")
    dep_names = {d["code"]: d["nom"] for d in json.load(open(deps_path, encoding="utf-8"))}
    pop = {c["code"]: c.get("population") or 0 for c in communes if c.get("type") == "commune-actuelle"}
    children = defaultdict(list)
    for c in communes:
        if c.get("type") in ("commune-deleguee", "commune-associee") and c.get("chefLieu"):
            children[c["chefLieu"]].append(c["code"])
    contours = {
        f["properties"]["code"]: shape(f["geometry"])
        for f in json.load(open(contours_path, encoding="utf-8"))["features"]
    }

    rows = xlsx_min.read(uu_path)["Variables"]
    header = rows[5]
    idx = {k: header.index(k) for k in ("CODGEO", "UU2020", "LIBUU2020", "DEP")}
    groups, labels = defaultdict(list), {}
    for r in rows[6:]:
        if not r or not r[0]:
            continue
        uu, dep = r[idx["UU2020"]], r[idx["DEP"]]
        if uu.endswith("000") or dep.startswith("97"):  # hors unité urbaine, outre-mer
            continue
        groups[uu].append(r[idx["CODGEO"]])
        labels[uu] = r[idx["LIBUU2020"]]

    agglos = []
    for uu, codes in groups.items():
        total = sum(pop.get(c, 0) for c in codes)
        if total < MIN_POPULATION:
            continue
        parts = [contours[k] for c in codes for k in [c, *children.get(c, [])] if k in contours]
        if not parts:
            print(f"Pas de contour : {labels[uu]}", file=sys.stderr)
            continue
        geom = unary_union([p.buffer(0) for p in parts]).buffer(0.00005).buffer(-0.00005)
        simple = geom.simplify(SIMPLIFY_DEG, preserve_topology=True)
        if isinstance(simple, MultiPolygon):
            simple = MultiPolygon([p for p in simple.geoms if p.area > 1e-7]) or simple
        # Repère : la commune la plus peuplée (ville-centre), à défaut un point intérieur.
        main_code = max(codes, key=lambda c: pop.get(c, 0))
        center = contours.get(main_code)
        pt = (center if center is not None and center.intersects(geom) else geom).representative_point()
        dep = next((c.get("departement", "") for c in communes if c["code"] == main_code), "")
        agglos.append({
            "code": "UU" + uu,
            "name": clean_name(labels[uu]),
            "dep": dep,
            "depName": dep_names.get(dep, ""),
            "pop": total,
            "n": len(codes),
            "lat": round(pt.y, DECIMALS),
            "lon": round(pt.x, DECIMALS),
            "polys": polygons(simple),
        })
    agglos.sort(key=lambda a: (-a["pop"], a["name"]))
    with open(out_path, "w", encoding="utf-8") as f:
        json.dump({"source": "INSEE unités urbaines 2020 (géographie 2026) ; populations municipales via Etalab ; "
                             "contours france-geojson", "cities": agglos},
                  f, ensure_ascii=False, separators=(",", ":"))
    print(f"{len(agglos)} agglomérations écrites dans {out_path}")


if __name__ == "__main__":
    main(*sys.argv[1:5])
