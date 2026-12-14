"""
Regions of the OpenStreetMap tools: bounding boxes (south, west, north, east) and the 16
German states (Bundeslaender) with their official state code, the first two digits of the
municipality key (AGS) that also starts the second part of a German stop id (DHID, tag
ref:IFOPT, e.g. "de:11000:900100003" lies in Berlin, state 11; "de:05315:11201" in
Nordrhein-Westfalen, state 05).

Beyond Germany a region is whatever one extract of Geofabrik holds (a country, or a
sub-region of one): PACK_REGIONS names those the packs are built for, with their names for
the app, their country and where Geofabrik has the extract and its bounding polygon; see
pack_region() and tools/build_packs.py. A region that is not listed builds all the same (its
id is the name of its file).

Standard library only; shared by tools/extract_osm_pbf.py and tools/build_station_asset.py.
"""

import re

# The box around Berlin that tools/fetch_osm_stations.py asks in tiles (kept equal to its
# BERLIN_* constants, which tools/test_build_station_asset.py checks).
BERLIN_BOX = (52.33, 13.08, 52.68, 13.77)

# The states: slug -> (state code, bounding box). The boxes are generous and overlap (Berlin
# lies inside the box of Brandenburg, Bremen inside that of Niedersachsen); they are only the
# fallback of state_of() for things without a DHID near them, tried in STATE_ORDER.
STATES = {
    "schleswig-holstein": ("01", (53.36, 7.86, 55.06, 11.32)),
    "hamburg": ("02", (53.39, 9.73, 53.74, 10.33)),
    "niedersachsen": ("03", (51.29, 6.65, 53.89, 11.60)),
    "bremen": ("04", (53.01, 8.48, 53.61, 8.99)),
    "nordrhein-westfalen": ("05", (50.32, 5.86, 52.53, 9.46)),
    "hessen": ("06", (49.39, 7.77, 51.66, 10.24)),
    "rheinland-pfalz": ("07", (48.97, 6.11, 50.94, 8.51)),
    "baden-wuerttemberg": ("08", (47.53, 7.51, 49.79, 10.50)),
    "bayern": ("09", (47.27, 8.97, 50.56, 13.84)),
    "saarland": ("10", (49.11, 6.36, 49.64, 7.40)),
    "berlin": ("11", (52.34, 13.09, 52.68, 13.76)),
    "brandenburg": ("12", (51.36, 11.27, 53.56, 14.77)),
    "mecklenburg-vorpommern": ("13", (53.11, 10.59, 54.69, 14.41)),
    "sachsen": ("14", (50.17, 11.87, 51.69, 15.04)),
    "sachsen-anhalt": ("15", (50.94, 10.56, 53.04, 13.19)),
    "thueringen": ("16", (50.20, 9.88, 51.65, 12.65)),
}
STATE_OF_CODE = {code: slug for slug, (code, _) in STATES.items()}


def _box_area(box):
    return (box[2] - box[0]) * (box[3] - box[1])


# Smallest box first: the city states before the states around them.
STATE_ORDER = sorted(STATES, key=lambda slug: _box_area(STATES[slug][1]))

# The presets of --region. "berlin" is the Overpass box (a little larger than the state, it
# reaches into Brandenburg), so the default build stays what it was; the states are their
# state codes (by DHID, else nearest DHID, else box), the others plain boxes.
BOX_REGIONS = {
    "berlin": BERLIN_BOX,
    "munich": (47.98, 11.36, 48.25, 11.72),
    "germany": (47.27, 5.86, 55.06, 15.05),
}
REGIONS = dict(BOX_REGIONS)
for _slug, (_code, _box) in STATES.items():
    REGIONS.setdefault(_slug, _box)

DHID_RE = re.compile(r"^de:(\d{2})(\d{3}):[^:\s;]+")


def dhid_stop_place(value):
    """The stop place part of a German stop id ("de:11000:900100003" of
    "de:11000:900100003:2:53"), or None when [value] is none."""
    match = DHID_RE.match((value or "").strip())
    return match.group(0) if match else None


def dhid_state(value):
    """The state code ("11") of a DHID, or None."""
    match = DHID_RE.match((value or "").strip())
    return match.group(1) if match else None


def in_box(box, lat, lon):
    return box[0] <= lat <= box[2] and box[1] <= lon <= box[3]


def box_contains(outer, inner):
    return outer[0] <= inner[0] and outer[1] <= inner[1] and outer[2] >= inner[2] and outer[3] >= inner[3]


def expand(box, meters):
    import math
    dlat = meters / 111320.0
    dlon = meters / (111320.0 * max(0.2, math.cos(math.radians((box[0] + box[2]) / 2))))
    return (box[0] - dlat, box[1] - dlon, box[2] + dlat, box[3] + dlon)


class StateLocator(object):
    """The state of a point: of its own DHID; else of the nearest point with a DHID within
    about 15 km whose state box holds the point (a place outside the box of a state is not in
    that state: without this a village of Thuringia next to a Hessian stop went to Hessen,
    whose build does not reach it, and was lost from every pack); else the first state box
    (STATE_ORDER) containing it; else None."""

    CELL = 0.05  # degrees, about 5.5 km north-south

    def __init__(self):
        self.grid = {}

    @staticmethod
    def own(lat, lon, code):
        """[code] where it is a state whose box holds the point, else None: a DHID of a state
        far away is a mapping error (de:05156:... of Mettmann on stops in the Harz)."""
        if code in STATE_OF_CODE and in_box(STATES[STATE_OF_CODE[code]][1], lat, lon):
            return code
        return None

    def add(self, lat, lon, code):
        if self.own(lat, lon, code):
            self.grid.setdefault((int(lat // self.CELL), int(lon // self.CELL)), []).append((lat, lon, code))

    def nearest_by_state(self, lat, lon):
        """{state code: squared distance in degrees (longitude scaled)} of the nearest point
        with a DHID of each state near [lat, lon] whose state box holds it."""
        cy, cx = int(lat // self.CELL), int(lon // self.CELL)
        best = {}
        holds = {}
        for dy in (-2, -1, 0, 1, 2):
            for dx in (-3, -2, -1, 0, 1, 2, 3):
                for plat, plon, pcode in self.grid.get((cy + dy, cx + dx), ()):
                    ok = holds.get(pcode)
                    if ok is None:
                        ok = holds[pcode] = in_box(STATES[STATE_OF_CODE[pcode]][1], lat, lon)
                    if not ok:
                        continue
                    d = (plat - lat) ** 2 + ((plon - lon) * 0.63) ** 2
                    if pcode not in best or d < best[pcode]:
                        best[pcode] = d
        return best

    def locate(self, lat, lon, code=None):
        if self.own(lat, lon, code):
            return code
        best = self.nearest_by_state(lat, lon)
        if best:
            return min(best, key=best.get)
        for slug in STATE_ORDER:
            if in_box(STATES[slug][1], lat, lon):
                return STATES[slug][0]
        return None

    def near_state(self, lat, lon, state, band_meters, code=None):
        """True when a place of no DHID of its own ([code] None) may lie in [state]: its
        nearest DHID of that state is at most [band_meters] farther than its nearest DHID of
        any state. The state builds take such places on both sides of a border (the app
        drops the second copy where it loads both packs), since the extracts of two states
        differ near the border and could each place them in the other."""
        if self.own(lat, lon, code):
            return code == state
        best = self.nearest_by_state(lat, lon)
        if state not in best:
            return self.locate(lat, lon) == state
        to_degrees = band_meters / 111320.0
        nearest = min(best.values()) ** 0.5
        return best[state] ** 0.5 <= nearest + to_degrees


# ---------------------------------------------------------------------------------------
# Regions of the downloadable packs (pack format 2, docs/regions.md)

GEOFABRIK = "https://download.geofabrik.de/"

# id -> (German name, English name, ISO 3166-1 alpha-2, Geofabrik path without "-latest.osm.pbf").
# The id is the name of the Geofabrik file and of the pack ("osm-<id>.json"): lower-case words
# joined by hyphens. The German states are cut out of an extract by their stop ids (see
# StateLocator); every other region is the whole extract, whose outline is Geofabrik's
# polygon (<path>.poly), so the bounding polygon of a region never has to be kept here.
PACK_REGIONS = {
    "baden-wuerttemberg": ("Baden-Württemberg", "Baden-Württemberg", "DE", "europe/germany/baden-wuerttemberg"),
    "bayern": ("Bayern", "Bavaria", "DE", "europe/germany/bayern"),
    "berlin": ("Berlin", "Berlin", "DE", "europe/germany/berlin"),
    "brandenburg": ("Brandenburg", "Brandenburg", "DE", "europe/germany/brandenburg"),
    "bremen": ("Bremen", "Bremen", "DE", "europe/germany/bremen"),
    "hamburg": ("Hamburg", "Hamburg", "DE", "europe/germany/hamburg"),
    "hessen": ("Hessen", "Hesse", "DE", "europe/germany/hessen"),
    "mecklenburg-vorpommern": ("Mecklenburg-Vorpommern", "Mecklenburg-Western Pomerania", "DE", "europe/germany/mecklenburg-vorpommern"),
    "niedersachsen": ("Niedersachsen", "Lower Saxony", "DE", "europe/germany/niedersachsen"),
    "nordrhein-westfalen": ("Nordrhein-Westfalen", "North Rhine-Westphalia", "DE", "europe/germany/nordrhein-westfalen"),
    "rheinland-pfalz": ("Rheinland-Pfalz", "Rhineland-Palatinate", "DE", "europe/germany/rheinland-pfalz"),
    "saarland": ("Saarland", "Saarland", "DE", "europe/germany/saarland"),
    "sachsen": ("Sachsen", "Saxony", "DE", "europe/germany/sachsen"),
    "sachsen-anhalt": ("Sachsen-Anhalt", "Saxony-Anhalt", "DE", "europe/germany/sachsen-anhalt"),
    "schleswig-holstein": ("Schleswig-Holstein", "Schleswig-Holstein", "DE", "europe/germany/schleswig-holstein"),
    "thueringen": ("Thüringen", "Thuringia", "DE", "europe/germany/thueringen"),
    "austria": ("Österreich", "Austria", "AT", "europe/austria"),
    "belgium": ("Belgien", "Belgium", "BE", "europe/belgium"),
    "czech-republic": ("Tschechien", "Czechia", "CZ", "europe/czech-republic"),
    "denmark": ("Dänemark", "Denmark", "DK", "europe/denmark"),
    "france": ("Frankreich", "France", "FR", "europe/france"),
    "hungary": ("Ungarn", "Hungary", "HU", "europe/hungary"),
    "italy": ("Italien", "Italy", "IT", "europe/italy"),
    "luxembourg": ("Luxemburg", "Luxembourg", "LU", "europe/luxembourg"),
    "netherlands": ("Niederlande", "Netherlands", "NL", "europe/netherlands"),
    "poland": ("Polen", "Poland", "PL", "europe/poland"),
    # Poland is built per voivodeship (the whole country is too large for one pack). The id is
    # "poland-" and the name of Geofabrik's file, which alone ("slaskie") would not say the country:
    # save the extract as poland-<name>-latest.osm.pbf. The names are those of the voivodeships
    # (Województwo śląskie: "Schlesien", "Silesia"), not of their capitals.
    "poland-dolnoslaskie": ("Niederschlesien", "Lower Silesia", "PL", "europe/poland/dolnoslaskie"),
    "poland-kujawsko-pomorskie": ("Kujawien-Pommern", "Kuyavia-Pomerania", "PL", "europe/poland/kujawsko-pomorskie"),
    "poland-lodzkie": ("Łódź", "Łódź", "PL", "europe/poland/lodzkie"),
    "poland-lubelskie": ("Lublin", "Lublin", "PL", "europe/poland/lubelskie"),
    "poland-lubuskie": ("Lebus", "Lubusz", "PL", "europe/poland/lubuskie"),
    "poland-malopolskie": ("Kleinpolen", "Lesser Poland", "PL", "europe/poland/malopolskie"),
    "poland-mazowieckie": ("Masowien", "Masovia", "PL", "europe/poland/mazowieckie"),
    "poland-opolskie": ("Oppeln", "Opole", "PL", "europe/poland/opolskie"),
    "poland-podkarpackie": ("Karpatenvorland", "Subcarpathia", "PL", "europe/poland/podkarpackie"),
    "poland-podlaskie": ("Podlachien", "Podlaskie", "PL", "europe/poland/podlaskie"),
    "poland-pomorskie": ("Pommern", "Pomerania", "PL", "europe/poland/pomorskie"),
    "poland-slaskie": ("Schlesien", "Silesia", "PL", "europe/poland/slaskie"),
    "poland-swietokrzyskie": ("Heiligkreuz", "Świętokrzyskie", "PL", "europe/poland/swietokrzyskie"),
    "poland-warminsko-mazurskie": ("Ermland-Masuren", "Warmia-Masuria", "PL", "europe/poland/warminsko-mazurskie"),
    "poland-wielkopolskie": ("Großpolen", "Greater Poland", "PL", "europe/poland/wielkopolskie"),
    "poland-zachodniopomorskie": ("Westpommern", "West Pomerania", "PL", "europe/poland/zachodniopomorskie"),
    "slovakia": ("Slowakei", "Slovakia", "SK", "europe/slovakia"),
    "slovenia": ("Slowenien", "Slovenia", "SI", "europe/slovenia"),
    "switzerland": ("Schweiz", "Switzerland", "CH", "europe/switzerland"),
}

PACK_ID_RE = re.compile(r"^[a-z0-9]+(-[a-z0-9]+)*$")

# The regions of the whole world (tools/world-packs.tsv, built by tools/build-world-packs.command):
# id -> {"de", "en", "country", "url", "box", "options"}. A region listed in PACK_REGIONS keeps
# its entry there; the file adds every other one, so build_pack_manifest.py names them.
WORLD_PACKS_TSV = None  # set on first use; the path below unless a test changes it


def read_world_packs(path=None):
    """The rows of world-packs.tsv as {id: {...}} in the order of the file ({} where it is missing).
    Comment lines start with "#", the first other line is the header."""
    import os
    path = path or os.path.join(os.path.dirname(os.path.abspath(__file__)), "world-packs.tsv")
    rows = {}
    if not os.path.isfile(path):
        return rows
    header = None
    with open(path, encoding="utf-8") as handle:
        for line in handle:
            line = line.rstrip("\n")
            if not line.strip() or line.startswith("#"):
                continue
            cells = line.split("\t")
            if header is None:
                header = cells
                continue
            cells += [""] * (8 - len(cells))
            region_id, country, mb, url, de, en, box, options = cells[:8]
            if not PACK_ID_RE.match(region_id):
                raise ValueError("%s: %r is no region id" % (path, region_id))
            if region_id in rows:
                raise ValueError("%s: %s twice" % (path, region_id))
            rows[region_id] = {
                "de": de, "en": en, "country": country.upper(), "mb": float(mb or 0), "url": url,
                "box": tuple(float(v) for v in box.split(",")) if box.strip() else None,
                "options": dict(o.split("=", 1) for o in options.split() if "=" in o),
            }
    return rows


def world_packs():
    global WORLD_PACKS_TSV
    if WORLD_PACKS_TSV is None:
        import os
        # build_world_packs.py --list <file> passes its list on to the tools it runs.
        WORLD_PACKS_TSV = read_world_packs(os.environ.get("NEXTSTOP_WORLD_PACKS") or None)
    return WORLD_PACKS_TSV


def pack_id_of_file(path):
    """The region id of an extract by its file name: "luxembourg" of
    ".../luxembourg-latest.osm.pbf" or ".../luxembourg-251130.osm.pbf"; None where the name
    gives no id the packs can carry."""
    import os
    name = os.path.basename(path).lower()
    for end in (".osm.pbf", ".pbf", ".osm"):
        if name.endswith(end):
            name = name[:-len(end)]
            break
    name = re.sub(r"-(latest|\d{6}|\d{8})$", "", name).replace("_", "-")
    return name if PACK_ID_RE.match(name) else None


def pack_region(region_id):
    """What the manifest says of a region: {"id", "de", "en", "country", "geofabrik", "poly",
    "state"}; a region that PACK_REGIONS does not list is named after its id."""
    listed = PACK_REGIONS.get(region_id)
    world = world_packs().get(region_id)
    if listed:
        de, en, country, path = listed
    elif world:
        url = world["url"] if world["url"].startswith("https://") else ""
        return {
            "id": region_id, "de": world["de"], "en": world["en"], "country": world["country"],
            "geofabrik": url or None,
            "poly": (url[:-len("-latest.osm.pbf")] + ".poly") if url.endswith("-latest.osm.pbf") else None,
            "state": STATES[region_id][0] if region_id in STATES else None,
        }
    else:
        de = en = " ".join(part.capitalize() for part in region_id.split("-"))
        country, path = "", None
    return {
        "id": region_id,
        "de": de,
        "en": en,
        "country": country,
        "geofabrik": (GEOFABRIK + path + "-latest.osm.pbf") if path else None,
        # The outline of the extract, in Osmosis polygon format; the cover of a pack in the
        # manifest is made from what the pack holds (cells of 0.1 degrees), which follows it.
        "poly": (GEOFABRIK + path + ".poly") if path else None,
        # A German state is cut out of its extract by stop ids (StateLocator), all others are
        # the whole extract.
        "state": STATES[region_id][0] if region_id in STATES else None,
    }
