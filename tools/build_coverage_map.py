#!/usr/bin/env python3
"""Builds app/src/main/assets/coverage-map.txt: the outlines of the schematic coverage map of the
regions (ui/CoverageMapView.kt, data/CoverageMap.kt). Three layers, all Natural Earth, public domain
(https://www.naturalearthdata.com/about/terms-of-use/):

- the world: every country outside Europe from 1:110m admin-0, simplified very hard (the map
  opens on the whole world before it moves to the region, so the size of the coverage shows);
- Europe: its countries from 1:50m admin-0, simplified hard, harder far from the middle
  (Iceland, the north of Scandinavia, the islands of the Atlantic);
- the states of Germany and the voivodeships of Poland (packs of their own) from 1:10m admin-1.

Written as hundredths of a degree, each ring as its first point and then the steps between
points. Countries come first (drawn below), the states after them. Antarctica is left out.

Usage: build_coverage_map.py <ne_110m_admin_0_countries.geojson> <ne_50m_admin_0_countries.geojson>
                             <ne_10m_admin_1_states_provinces.geojson> <out>
"""
import json
import math
import sys

# The European countries drawn from the 1:50m outlines; the rest of the world from 1:110m.
# Russia, Turkey and Kazakhstan are too big to need the detail: they stay in the world layer.
EUROPE = {
    "AD", "AL", "AT", "BA", "BE", "BG", "BY", "CH", "CY", "CZ", "DK", "EE", "ES", "FI", "FO", "FR",
    "GB", "GG", "GI", "GR", "HR", "HU", "IE", "IM", "IS", "IT", "JE", "LI", "LT", "LU", "LV", "MC",
    "MD", "ME", "MK", "MT", "NL", "NO", "PT", "RO", "RS", "SE", "SI", "SK", "SM", "UA", "VA", "XK",
}
# The middle of the map, where the packs are: drawn finer than the rest of Europe.
CORE = {"AT", "BE", "CH", "CZ", "DK", "FR", "HU", "IT", "LI", "LU", "MC", "NL", "SI", "SK", "SM", "VA", "AD"}
CORE_TOLERANCE = 0.06
EUROPE_TOLERANCE = 0.12
# Long ragged coasts far from the packs.
FAR_TOLERANCE = {"NO": 0.25, "IS": 0.2, "FO": 0.2, "SE": 0.15, "FI": 0.15, "GB": 0.12, "IE": 0.12, "GR": 0.12, "HR": 0.1}
WORLD_TOLERANCE = 0.5
STATE_TOLERANCE = 0.045
# Rings smaller than this (square degrees) go, unless they are the only ring of an area.
MIN_RING_EUROPE = 0.08
MIN_RING_WORLD = 2.0
LEFT_OUT = {"AQ"}

GERMAN = {
    "DE-BW": "baden-wuerttemberg", "DE-BY": "bayern", "DE-BE": "berlin", "DE-BB": "brandenburg",
    "DE-HB": "bremen", "DE-HH": "hamburg", "DE-HE": "hessen", "DE-MV": "mecklenburg-vorpommern",
    "DE-NI": "niedersachsen", "DE-NW": "nordrhein-westfalen", "DE-RP": "rheinland-pfalz",
    "DE-SL": "saarland", "DE-SN": "sachsen", "DE-ST": "sachsen-anhalt", "DE-SH": "schleswig-holstein",
    "DE-TH": "thueringen",
}
POLISH = {
    "PL-DS": "dolnoslaskie", "PL-KP": "kujawsko-pomorskie", "PL-LD": "lodzkie", "PL-LU": "lubelskie",
    "PL-LB": "lubuskie", "PL-MA": "malopolskie", "PL-MZ": "mazowieckie", "PL-OP": "opolskie",
    "PL-PK": "podkarpackie", "PL-PD": "podlaskie", "PL-PM": "pomorskie", "PL-SL": "slaskie",
    "PL-SK": "swietokrzyskie", "PL-WN": "warminsko-mazurskie", "PL-WP": "wielkopolskie",
    "PL-ZP": "zachodniopomorskie",
}


def simplify(points, tolerance):
    if len(points) < 4:
        return points
    keep = [False] * len(points)
    keep[0] = keep[-1] = True
    stack = [(0, len(points) - 1)]
    while stack:
        a, b = stack.pop()
        ax, ay = points[a]
        bx, by = points[b]
        dx, dy = bx - ax, by - ay
        length = math.hypot(dx, dy)
        best, at = -1.0, -1
        for i in range(a + 1, b):
            px, py = points[i]
            d = abs(dy * (px - ax) - dx * (py - ay)) / length if length > 0 else math.hypot(px - ax, py - ay)
            if d > best:
                best, at = d, i
        if best > tolerance:
            keep[at] = True
            stack += [(a, at), (at, b)]
    return [p for p, k in zip(points, keep) if k]


def area(ring):
    return abs(sum(ring[i - 1][0] * ring[i][1] - ring[i][0] * ring[i - 1][1] for i in range(len(ring)))) / 2


def rings_of(geometry):
    polygons = geometry["coordinates"] if geometry["type"] == "MultiPolygon" else [geometry["coordinates"]]
    # Outer rings only: holes (Berlin in Brandenburg) are their own areas, found first by size.
    return [[(p[0], p[1]) for p in polygon[0]] for polygon in polygons]


def encode(rings, tolerance, min_ring):
    kept = []
    for ring in rings:
        if ring and ring[0] == ring[-1]:
            ring = ring[:-1]
        if len(ring) < 3:
            continue
        # Simplified as an open line from the westmost point round to it.
        start = min(range(len(ring)), key=lambda i: ring[i])
        ring = ring[start:] + ring[:start] + [ring[start]]
        # A small island or city state keeps its shape: never simplified by more than a sixth of its size.
        xs = [p[0] for p in ring]
        ys = [p[1] for p in ring]
        size = math.hypot(max(xs) - min(xs), max(ys) - min(ys))
        ring = simplify(ring, min(tolerance, size / 6))[:-1]
        quantised = []
        for x, y in ring:
            q = (round(x * 100), round(y * 100))
            if not quantised or quantised[-1] != q:
                quantised.append(q)
        if len(quantised) >= 3:
            kept.append(quantised)
    if not kept:
        return []
    biggest = max(kept, key=area)
    kept = [r for r in kept if r is biggest or area(r) >= min_ring * 10000]
    lines = []
    for ring in kept:
        parts = ["%d %d" % ring[0]]
        for (x0, y0), (x1, y1) in zip(ring, ring[1:]):
            parts.append("%d %d" % (x1 - x0, y1 - y0))
        lines.append("r " + " ".join(parts))
    return lines


def code_of(feature):
    code = feature["properties"].get("ISO_A2_EH") or feature["properties"].get("ISO_A2")
    return code if code and len(code) == 2 and code.isalpha() else None


def main(world_path, europe_path, states_path, out_path):
    out = ["# Outlines of the coverage map (tools/build_coverage_map.py). Natural Earth, public domain:",
           "# 1:110m countries of the world, 1:50m countries of Europe, 1:10m states (Germany, Poland).",
           "# Hundredths of a degree; a ring is its first point, then the steps to the next points."]
    countries = {}
    for feature in json.load(open(world_path, encoding="utf-8"))["features"]:
        code = code_of(feature)
        if code is None or code in EUROPE or code in LEFT_OUT or code in ("DE", "PL"):
            continue
        lines = encode(rings_of(feature["geometry"]), WORLD_TOLERANCE, MIN_RING_WORLD)
        if lines:
            countries.setdefault(code, []).extend(lines)
    for feature in json.load(open(europe_path, encoding="utf-8"))["features"]:
        code = code_of(feature)
        if code is None or code not in EUROPE:
            continue
        tolerance = CORE_TOLERANCE if code in CORE else FAR_TOLERANCE.get(code, EUROPE_TOLERANCE)
        lines = encode(rings_of(feature["geometry"]), tolerance, MIN_RING_EUROPE)
        if lines:
            countries.setdefault(code, []).extend(lines)
    for code in sorted(countries):
        out.append("c " + code)
        out += countries[code]
    states = json.load(open(states_path, encoding="utf-8"))
    for feature in sorted(states["features"], key=lambda f: f["properties"]["iso_3166_2"]):
        iso = feature["properties"]["iso_3166_2"]
        if iso in GERMAN:
            out.append("s DE " + GERMAN[iso])
        elif iso in POLISH:
            out.append("s PL poland-" + POLISH[iso])
        else:
            continue
        lines = encode(rings_of(feature["geometry"]), STATE_TOLERANCE, MIN_RING_EUROPE)
        assert lines, iso
        out += lines
    open(out_path, "w", encoding="utf-8").write("\n".join(out) + "\n")


if __name__ == "__main__":
    main(*sys.argv[1:5])
