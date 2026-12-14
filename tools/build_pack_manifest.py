#!/usr/bin/env python3
"""
The downloadable station packs (pack format 2, docs/regions.md): takes the packs of a folder
(osm-<region>.json of build_station_asset.py with, where they were built, its
osm-change-positions-<region>.ndjson, transfer-walks-<region>.json and
transfer-paths-<region>.json), gzips each file into the output folder and writes the
manifest the app reads there (manifest.json): per region its names, the day of its data, the
cells of 0.1 degrees it has things in (as runs per row) and its files with size and SHA-256,
packed and unpacked.

    python3 tools/build_pack_manifest.py --packs-dir tools/osm-packs/states --out /tmp/packs
    python3 tools/build_pack_manifest.py --packs-dir work/packs --out out --only luxembourg --data-date 2026-11-30

The output folder is what goes onto the host as it is, flat (GitHub Releases assets, or an R2
bucket): the app asks <base URL>/manifest.json and then the files it names. A file is called
<day>-<name>.gz, so a new build never overwrites what a phone is loading, and hosts may cache
the files for ever; only manifest.json changes. Regions already in the manifest of the output
folder and not built now stay in it (so countries can be built one by one); the packed files of
a region built again are replaced. Berlin is a pack like the others (its files in the assets of
the app: --packs-dir app/src/main/assets --only berlin); its boarding positions, which the app
has always called osm-change-positions.ndjson, go up as osm-change-positions-berlin.ndjson.

Standard library only. Data (c) OpenStreetMap contributors, ODbL 1.0.
"""

import argparse
import glob
import gzip
import hashlib
import io
import json
import os
import sys
import time

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import regions as rg  # noqa: E402
from build_region_index import CELL, cells_of  # noqa: E402

FORMAT = 2  # keep equal to REGION_MANIFEST_FORMAT of RegionManifest.kt
ATTRIBUTION = "© OpenStreetMap contributors, ODbL 1.0, https://www.openstreetmap.org/copyright"
# The name Berlin's boarding positions have in the assets of the app (and in build_station_asset.py).
BERLIN_CHANGE_POSITIONS = "osm-change-positions.ndjson"


def pack_file_names(region_id):
    """The files of a pack, the station file first; keep equal to regionPackFileNames of RegionManifest.kt."""
    return ["osm-%s.json" % region_id,
            "osm-change-positions-%s.ndjson" % region_id,
            "transfer-walks-%s.json" % region_id,
            "transfer-paths-%s.json" % region_id]


def source_name(packs_dir, region_id, name):
    """The file in [packs_dir] that the pack file [name] of [region_id] is made of: itself, or for
    Berlin's boarding positions the name the app has always had for them."""
    if region_id == "berlin" and name == "osm-change-positions-berlin.ndjson" \
            and not os.path.isfile(os.path.join(packs_dir, name)):
        return BERLIN_CHANGE_POSITIONS
    return name


def cover_runs(cells):
    """[(row, column), ...] as runs [[row, first column, last column], ...], rows and columns ascending."""
    runs = []
    for row, column in sorted(cells):
        if runs and runs[-1][0] == row and runs[-1][2] == column - 1:
            runs[-1][2] = column
        else:
            runs.append([row, column, column])
    return runs


def sha256(raw):
    return hashlib.sha256(raw).hexdigest()


def gzip_bytes(raw):
    """Gzip without a time or name in its header: the same input gives the same bytes."""
    out = io.BytesIO()
    with gzip.GzipFile(filename="", mode="wb", fileobj=out, compresslevel=9, mtime=0) as handle:
        handle.write(raw)
    return out.getvalue()


def region_ids(packs_dir):
    ids = []
    for path in sorted(glob.glob(os.path.join(packs_dir, "osm-*.json"))):
        name = os.path.basename(path)[len("osm-"):-len(".json")]
        if name.startswith("change-positions") or not rg.PACK_ID_RE.match(name):
            continue
        ids.append(name)
    return ids


def station_counts(pack):
    """What the station file holds, for the app's line "Darin: ..." (only what is there is named):
    platforms, entrances and lifts (elevators; escalators are not lifts) over all its stations."""
    counts = {"platforms": 0, "entrances": 0, "lifts": 0}
    for station in pack.get("stations", []):
        counts["platforms"] += len(station.get("platforms", []))
        counts["entrances"] += len(station.get("entrances", []))
        counts["lifts"] += sum(1 for lift in station.get("lifts", []) if lift.get("t") != "escalator")
    return counts


def build_region(region_id, packs_dir, out_dir, data_date):
    """Packs the files of one region into [out_dir] and returns its manifest entry."""
    def present(name):
        path = os.path.join(packs_dir, source_name(packs_dir, region_id, name))
        return os.path.isfile(path) and os.path.getsize(path) > 0
    names = [n for n in pack_file_names(region_id) if present(n)]
    with open(os.path.join(packs_dir, names[0]), "rb") as handle:
        station_raw = handle.read()
    stations = json.loads(station_raw.decode("utf-8"))
    cells = cells_of(stations)
    if not cells:
        raise SystemExit("%s: the pack has no stations or stops, nothing to cover" % region_id)
    day = data_date.replace("-", "")
    files = []
    keep = set()
    for name in names:
        with open(os.path.join(packs_dir, source_name(packs_dir, region_id, name)), "rb") as handle:
            raw = handle.read()
        packed = gzip_bytes(raw)
        url = "%s-%s.gz" % (day, name)
        partial = os.path.join(out_dir, url + ".part")
        with open(partial, "wb") as handle:
            handle.write(packed)
        os.replace(partial, os.path.join(out_dir, url))
        keep.add(url)
        files.append({"name": name, "url": url, "compression": "gzip", "size": len(packed), "sha256": sha256(packed),
                      "rawSize": len(raw), "rawSha256": sha256(raw)})
    # The packed files of an earlier build of this region.
    for name in pack_file_names(region_id):
        for old in glob.glob(os.path.join(out_dir, "*-%s.gz" % name)):
            if os.path.basename(old) not in keep and os.path.basename(old)[8:9] == "-":
                os.remove(old)
    info = rg.pack_region(region_id)
    return {
        "id": region_id,
        "name": {"de": info["de"], "en": info["en"]},
        "country": info["country"],
        "dataDate": data_date,
        "source": info["geofabrik"] or "",
        "files": files,
        "cover": cover_runs(cells),
        "stations": station_counts(stations),
    }


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__.strip().splitlines()[0])
    parser.add_argument("--packs-dir", required=True, help="where the osm-<region>.json packs and their walks are")
    parser.add_argument("--out", required=True, help="the folder for the host: the packed files and manifest.json")
    parser.add_argument("--only", action="append", default=[], help="build only this region (may be repeated)")
    parser.add_argument("--data-date", default=None,
                        help="the day of the OpenStreetMap extract, YYYY-MM-DD (default: today)")
    args = parser.parse_args(argv)
    data_date = args.data_date or time.strftime("%Y-%m-%d", time.gmtime())
    if len(data_date) != 10 or data_date[4] != "-" or data_date[7] != "-":
        raise SystemExit("--data-date wants YYYY-MM-DD")
    os.makedirs(args.out, exist_ok=True)
    ids = [i for i in region_ids(args.packs_dir) if not args.only or i in args.only]
    missing = [i for i in args.only if i not in ids]
    if missing:
        raise SystemExit("No pack of %s in %s" % (", ".join(missing), args.packs_dir))
    manifest_path = os.path.join(args.out, "manifest.json")
    regions = {}
    if os.path.isfile(manifest_path):
        with open(manifest_path, encoding="utf-8") as handle:
            old = json.load(handle)
        if old.get("format") == FORMAT:
            # Only regions whose files are still there.
            for region in old.get("regions", []):
                if all(os.path.isfile(os.path.join(args.out, f["url"])) for f in region["files"]):
                    # Its names, country and source as tools/regions.py has them now (a region
                    # listed there after its pack was built is renamed without building it anew).
                    info = rg.pack_region(region["id"])
                    region["name"] = {"de": info["de"], "en": info["en"]}
                    region["country"] = info["country"]
                    region["source"] = info["geofabrik"] or ""
                    regions[region["id"]] = region
    for region_id in ids:
        regions[region_id] = build_region(region_id, args.packs_dir, args.out, data_date)
    manifest = {
        "format": FORMAT,
        "generated": time.strftime("%Y-%m-%d", time.gmtime()),
        "attribution": ATTRIBUTION,
        "cell": CELL,
        "regions": [regions[i] for i in sorted(regions)],
    }
    partial = manifest_path + ".part"
    with open(partial, "w", encoding="utf-8") as handle:
        json.dump(manifest, handle, ensure_ascii=False, separators=(",", ":"))
    os.replace(partial, manifest_path)
    print("%s: %d regions, %d bytes" % (manifest_path, len(regions), os.path.getsize(manifest_path)))
    print("  %-24s %-10s %6s %10s %10s  %s" % ("region", "data", "cells", "download", "installed", "files"))
    total = total_raw = 0
    for region_id in sorted(regions):
        region = regions[region_id]
        size = sum(f["size"] for f in region["files"])
        raw = sum(f["rawSize"] for f in region["files"])
        total += size
        total_raw += raw
        cells = sum(run[2] - run[1] + 1 for run in region["cover"])
        print("  %-24s %-10s %6d %8.2f MB %8.2f MB  %d%s" % (region_id, region["dataDate"], cells, size / 1e6, raw / 1e6,
                                                         len(region["files"]), "" if region_id in ids else "  (kept)"))
    print("  %-24s %-10s %6s %8.2f MB %8.2f MB" % ("all", "", "", total / 1e6, total_raw / 1e6))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
