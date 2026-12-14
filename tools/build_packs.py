#!/usr/bin/env python3
"""
Builds the downloadable station packs (pack format 2, docs/regions.md) from OpenStreetMap
extracts of Geofabrik, one region per file, with the tools that build the app's own assets:

    extract_osm_pbf.py      stations, stop areas, entrances, routes   -> <work>/<id>-stations.json
    build_station_asset.py  the pack and its boarding positions       -> <work>/packs/osm-<id>.json, osm-change-positions-<id>.ndjson
    walk_graph.py           the walking network around the stations   -> <work>/<id>-walk-graph.json
    build_transfer_walks.py measured change walks and their ways      -> <work>/packs/transfer-walks-<id>.json, transfer-paths-<id>.json
    build_pack_manifest.py  gzip, checksums, manifest.json            -> <out>/

    python3 tools/build_packs.py --out /tmp/packs ~/osm/luxembourg-latest.osm.pbf
    python3 tools/build_packs.py --out /tmp/packs --region saarland ~/osm/germany-latest.osm.pbf
    python3 tools/build_packs.py --out /tmp/packs --list ~/osm/*.osm.pbf        # what would be built, nothing run

The region of a file is its name ("luxembourg" of luxembourg-latest.osm.pbf; see
regions.pack_id_of_file) and covers the whole file, whose box is read from its header. A
German state (by name, or --region <state> with a file that holds it, such as
germany-latest.osm.pbf) is cut out by its stop ids instead, as the bundled packs are.
"germany" stands for the 15 states outside Berlin, one pack each. "berlin" is not built: the
app has Berlin built in (docs/development.md, "Berlin only").

Every step is skipped when its result is there and newer than the extract (--force builds
anew), so a run that was broken off goes on where it stopped; the passes over the extract
are cached beside the work files as well. Needs pyosmium 4 or newer (pip3 install --user
osmium) and nothing else; no network. Memory: the station step holds the stations of the whole
region; a country like Poland wants about 3 GB free (see docs/regions.md for times and sizes).

Data (c) OpenStreetMap contributors, ODbL 1.0.
"""

import argparse
import os
import subprocess
import sys
import time

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import regions as rg  # noqa: E402

BUILT_IN = "berlin"


def header_of(path):
    """(south, west, north, east) and the day of the data of an extract, from its header;
    (None, "") where it has none. pyosmium is imported here so --help and --list work without it."""
    import osmium
    import osmium.io
    reader = osmium.io.Reader(path, osmium.osm.NOTHING)
    try:
        header = reader.header()
        stamp = header.get("osmosis_replication_timestamp") or header.get("timestamp") or ""
        box = None
        try:
            b = header.box()
            if b.valid():
                box = (b.bottom_left.lat, b.bottom_left.lon, b.top_right.lat, b.top_right.lon)
        except Exception:  # noqa: BLE001 (a file without a box)
            box = None
        return box, stamp[:10]
    finally:
        reader.close()


def done_mark(output):
    return output + ".done"


def fresh(outputs, inputs):
    """True when every output is there, was finished (its step wrote the mark beside it: a
    step that was killed leaves a file that only looks whole) and is not older than any input."""
    if not all(os.path.isfile(o) and os.path.getsize(o) > 0 and os.path.isfile(done_mark(o)) for o in outputs):
        return False
    newest = max(os.path.getmtime(i) for i in inputs)
    return min(os.path.getmtime(o) for o in outputs) >= newest


def run(step, command, log_path, dry, outputs=()):
    for output in outputs:
        if not dry and os.path.isfile(done_mark(output)):
            os.remove(done_mark(output))
    _run(step, command, log_path, dry)
    for output in outputs:
        if not dry and os.path.isfile(output):
            with open(done_mark(output), "w") as handle:
                handle.write("ok\n")


def _run(step, command, log_path, dry):
    print("    %-9s %s" % (step, " ".join(os.path.relpath(c) if os.path.isabs(c) and os.path.exists(c) else c for c in command[1:])))
    sys.stdout.flush()
    if dry:
        return
    started = time.time()
    with open(log_path, "a", encoding="utf-8") as log:
        log.write("\n== %s: %s\n" % (step, " ".join(command)))
        log.flush()
        code = subprocess.call(command, stdout=log, stderr=subprocess.STDOUT)
    if code != 0:
        raise SystemExit("%s failed (exit %d); see %s" % (step, code, log_path))
    print("              done in %.0f s" % (time.time() - started))


def plan(files, only):
    """[(region id, file, state slug or None)] of what the files give, in the order given."""
    jobs = []
    for path in files:
        file_id = rg.pack_id_of_file(path)
        if file_id is None:
            raise SystemExit("%s: the file name gives no region id (lower-case words joined by hyphens)" % path)
        if only:
            ids = only
        elif file_id == "germany":
            ids = [s for s in sorted(rg.STATES) if s != BUILT_IN]
        else:
            ids = [file_id]
        for region_id in ids:
            if region_id == BUILT_IN:
                print("  berlin is built into the app and left out (docs/development.md)")
                continue
            if not rg.PACK_ID_RE.match(region_id):
                raise SystemExit("%s is no region id" % region_id)
            jobs.append((region_id, os.path.abspath(path), region_id if region_id in rg.STATES else None))
    return jobs


def build(region_id, pbf, state, args):
    work = os.path.abspath(args.work or os.path.join(args.out, ".work"))
    packs = os.path.join(work, "packs")
    os.makedirs(packs, exist_ok=True)
    log_path = os.path.join(work, "%s.log" % region_id)
    cache = os.path.join(work, "cache-%s" % (rg.pack_id_of_file(pbf) or "file"))
    stations = os.path.join(work, "%s-stations.json" % region_id)
    graph = os.path.join(work, "%s-walk-graph.json" % region_id)
    pack = os.path.join(packs, "osm-%s.json" % region_id)
    changes = os.path.join(packs, "osm-change-positions-%s.ndjson" % region_id)
    walks = os.path.join(packs, "transfer-walks-%s.json" % region_id)
    paths = os.path.join(packs, "transfer-paths-%s.json" % region_id)
    py = sys.executable
    tool = lambda name: os.path.join(HERE, name)  # noqa: E731
    info = rg.pack_region(region_id)
    print("  %s (%s)%s" % (region_id, info["en"], " as German state %s" % info["state"] if state else ""))
    if args.dry:
        box, day = None, ""
        where = ["--region", state] if state else ["--bbox", "<box of the file>"]
    else:
        box, day = header_of(pbf)
        if state:
            where = ["--region", state]
        else:
            if args.bbox:
                box = args.bbox
            if box is None:
                raise SystemExit("%s has no bounding box in its header: give the region as a German state, "
                                 "or run extract_osm_pbf.py and build_station_asset.py with --bbox by hand" % pbf)
            where = ["--bbox=" + ",".join("%.5f" % v for v in box)]
    named = where if state else where + ["--name", region_id]
    started = time.time()
    if args.force or not fresh([stations], [pbf]):
        run("stations", [py, tool("extract_osm_pbf.py"), pbf, "--out", stations, "--cache-dir", cache] + where, log_path, args.dry, [stations])
    if args.generic_boarding and not state:
        named = named + ["--generic-change-positions"]
    if args.force or not fresh([pack], [stations]):
        run("pack", [py, tool("build_station_asset.py"), "--source", stations, "--out-dir", packs] + named, log_path, args.dry, [pack])
    if not args.no_walks:
        if args.force or not fresh([graph], [stations]):
            run("graph", [py, tool("walk_graph.py"), pbf, "--stations", stations, "--out", graph, "--cache-dir", cache], log_path, args.dry, [graph])
        if args.force or not fresh([walks], [graph, pack]):
            run("walks", [py, tool("build_transfer_walks.py"), "--source", stations, "--graph", graph, "--asset", pack,
                          "--out", walks, "--paths", paths], log_path, args.dry, [walks])
    else:
        for stale in (walks, paths):
            if os.path.isfile(stale) and not args.dry:
                os.remove(stale)
    data_date = args.data_date or day or time.strftime("%Y-%m-%d", time.gmtime(os.path.getmtime(pbf)))
    run("manifest", [py, tool("build_pack_manifest.py"), "--packs-dir", packs, "--out", os.path.abspath(args.out),
                     "--only", region_id, "--data-date", data_date], log_path, args.dry)
    if not args.dry:
        sizes = ", ".join("%s %.2f MB" % (os.path.basename(p).split("-" + region_id)[0], os.path.getsize(p) / 1e6)
                          for p in (pack, changes, walks, paths) if os.path.isfile(p))
        print("    %s in %.0f s: %s" % (region_id, time.time() - started, sizes))


def parse_box(text):
    """(south, west, north, east) of "s,w,n,e"."""
    values = tuple(float(v) for v in text.split(","))
    if len(values) != 4 or not (values[0] < values[2] and values[1] < values[3]):
        raise argparse.ArgumentTypeError("a box is south,west,north,east")
    return values


def main(argv=None):
    parser = argparse.ArgumentParser(description="Build downloadable station packs from Geofabrik extracts (see docs/regions.md).")
    parser.add_argument("files", nargs="+", help=".osm.pbf files, each named after its region (luxembourg-latest.osm.pbf)")
    parser.add_argument("--out", required=True, help="the folder for the host: packed files and manifest.json")
    parser.add_argument("--work", default=None, help="intermediate files and logs (default: <out>/.work)")
    parser.add_argument("--region", action="append", default=[],
                        help="build this region from the file instead of the one its name gives (a German state of "
                             "germany-latest.osm.pbf; may be repeated)")
    parser.add_argument("--bbox", type=parse_box, default=None,
                        help="south,west,north,east: build only what lies in this box instead of the box of the file "
                             "(a country of an extract that holds several, e.g. Singapore of malaysia-singapore-brunei)")
    parser.add_argument("--generic-boarding", action="store_true",
                        help="boarding positions outside Germany too (build_station_asset.py --generic-change-positions; "
                             "not released: see docs/regions.md)")
    parser.add_argument("--no-walks", action="store_true", help="stations and boarding positions only, no measured walks")
    parser.add_argument("--data-date", default=None, help="YYYY-MM-DD (default: the timestamp in the header of the file)")
    parser.add_argument("--force", action="store_true", help="build every step anew")
    parser.add_argument("--list", dest="dry", action="store_true", help="print the steps, run nothing")
    args = parser.parse_args(argv)
    for path in args.files:
        if not os.path.isfile(path):
            raise SystemExit("No such file: %s" % path)
    jobs = plan(args.files, args.region)
    print("%d region%s -> %s" % (len(jobs), "" if len(jobs) == 1 else "s", os.path.abspath(args.out)))
    started = time.time()
    for region_id, pbf, state in jobs:
        build(region_id, pbf, state, args)
    if not args.dry:
        print("All done in %.0f s. Upload the files of %s (not .work) as they are." % (time.time() - started, os.path.abspath(args.out)))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
