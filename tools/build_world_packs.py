#!/usr/bin/env python3
"""
Builds the station packs of the whole world (docs/regions.md, "Building packs"), one Geofabrik
extract at a time, for tools/build-world-packs.command (double-click on a Mac) or by hand:

    python3 tools/build_world_packs.py --out ../next-stop-analysis/packs-world
    python3 tools/build_world_packs.py --out /tmp/packs --only luxembourg --only singapore
    python3 tools/build_world_packs.py --out /tmp/packs --estimate        # sizes and time, nothing run

The regions are the rows of tools/world-packs.tsv. Per extract: download it (curl, continued
where it stopped, checked against Geofabrik's .md5), build every region of the row(s) that name
it with tools/build_packs.py, then delete the extract, its pass caches and the large work files,
so the disk holds one extract at a time. A region is done when manifest.json in the output folder
has it with all its files and its mark is in .work/done/: a run that was stopped goes on where it
stopped. One failing region is logged and the others are still built. manifest.json is written
after every region (tools/build_pack_manifest.py), in the format the app reads.

Nothing is uploaded. Needs python3 (3.8+) with pyosmium 4 and curl; network only for the
extracts (and, where an address of the list is gone, Geofabrik's index to find the new one).

Data (c) OpenStreetMap contributors, ODbL 1.0.
"""

import argparse
import hashlib
import json
import os
import shutil
import subprocess
import sys
import time

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.dirname(HERE)
sys.path.insert(0, HERE)
import regions as rg  # noqa: E402

INDEX_URL = "https://download.geofabrik.de/index-v1-nogeom.json"
# Measured on the Linux VM of the Mac (docs/regions.md): 20 to 35 s per 100 MB of extract.
SECONDS_PER_MB = 0.3
# Packed download per MB of extract, from the 40 regions of December 2026 (0.12 % to 0.37 %);
# outside Europe less is mapped per MB, so the low end is likelier there.
PACK_PER_MB = (0.0010, 0.0030)
# Room for an extract beyond its own size: the pass caches (100 to 600 MB per region, more for
# large ones) and the work files.
DISK_FACTOR = 2.5
DISK_RESERVE_MB = 2048


class Log(object):
    def __init__(self, path):
        self.path = path
        os.makedirs(os.path.dirname(path), exist_ok=True)

    def __call__(self, text="", quiet=False):
        line = "%s %s" % (time.strftime("%Y-%m-%d %H:%M:%S"), text)
        with open(self.path, "a", encoding="utf-8") as handle:
            handle.write(line + "\n")
        if not quiet:
            print(text)
            sys.stdout.flush()


def rows_in_order(path=None, only=()):
    """[(id, row)] of world-packs.tsv in the order of the file, filtered by [only]."""
    rows = rg.read_world_packs(path)
    missing = [i for i in only if i not in rows]
    if missing:
        raise SystemExit("Nicht in der Liste: %s" % ", ".join(missing))
    return [(i, r) for i, r in rows.items() if not only or i in only]


def groups_of(rows):
    """[(url, [(id, row), ...])] in the order of first appearance: one download per url."""
    groups = []
    index = {}
    for region_id, row in rows:
        if row["url"] not in index:
            index[row["url"]] = len(groups)
            groups.append((row["url"], []))
        groups[index[row["url"]]][1].append((region_id, row))
    return groups


def estimate(rows):
    """{"extracts", "download_mb", "largest_mb", "hours", "packs_mb"} of [rows]."""
    groups = groups_of(rows)
    sizes = [g[1][0][1]["mb"] for g in groups if g[0].startswith("https://")]
    work = sum(r["mb"] for _, r in rows if r["url"].startswith("https://"))  # a box region passes its extract again
    return {
        "extracts": len(sizes),
        "download_mb": sum(sizes),
        "largest_mb": max(sizes) if sizes else 0,
        "hours": work * SECONDS_PER_MB / 3600.0,
        "packs_mb": (work * PACK_PER_MB[0], work * PACK_PER_MB[1]),
        "peak_disk_mb": (max(sizes) if sizes else 0) * DISK_FACTOR,
    }


def manifest_regions(out):
    path = os.path.join(out, "manifest.json")
    if not os.path.isfile(path):
        return {}
    try:
        with open(path, encoding="utf-8") as handle:
            manifest = json.load(handle)
    except ValueError:
        return {}
    return {r["id"]: r for r in manifest.get("regions", [])}


def is_done(out, work, region_id, row):
    """True when the region was built from this row and its files are in the output folder."""
    mark = os.path.join(work, "done", region_id)
    if os.path.isfile(mark + ".empty"):
        with open(mark + ".empty", encoding="utf-8") as handle:
            return handle.read().strip() == row["url"]
    if not os.path.isfile(mark):
        return False
    with open(mark, encoding="utf-8") as handle:
        if handle.read().strip() != row["url"]:
            return False
    region = manifest_regions(out).get(region_id)
    return bool(region) and all(os.path.isfile(os.path.join(out, f["url"])) for f in region["files"])


def mark_done(work, region_id, row, empty=False):
    folder = os.path.join(work, "done")
    os.makedirs(folder, exist_ok=True)
    with open(os.path.join(folder, region_id + (".empty" if empty else "")), "w", encoding="utf-8") as handle:
        handle.write(row["url"] + "\n")


def md5_of(path):
    digest = hashlib.md5()
    with open(path, "rb") as handle:
        for block in iter(lambda: handle.read(1 << 20), b""):
            digest.update(block)
    return digest.hexdigest()


def curl_text(url):
    try:
        return subprocess.check_output(["curl", "-fsSL", "--retry", "3", "--max-time", "120", url],
                                       stderr=subprocess.DEVNULL).decode("utf-8", "replace")
    except (subprocess.CalledProcessError, OSError):
        return None


_INDEX = {}


def moved_url(url, work, log):
    """Where Geofabrik has the extract of [url] now (found in its index by the file name), or None."""
    if "data" not in _INDEX:
        text = curl_text(INDEX_URL)
        try:
            _INDEX["data"] = json.loads(text) if text else None
        except ValueError:
            _INDEX["data"] = None
    data = _INDEX["data"]
    if not data:
        return None
    name = url.rsplit("/", 1)[-1]
    tail = url.split("download.geofabrik.de/", 1)[-1]
    found = []
    for feature in data.get("features", []):
        pbf = feature.get("properties", {}).get("urls", {}).get("pbf", "")
        if pbf.endswith("/" + name):
            found.append(pbf)
    if not found:
        return None
    # Of several (georgia: the country and the US state) the one sharing most of the old path.
    def shared(candidate):
        a, b = candidate.split("download.geofabrik.de/", 1)[-1].split("/"), tail.split("/")
        return sum(1 for x, y in zip(a, b) if x == y)
    best = max(found, key=shared)
    log("   Adresse verschoben: %s -> %s" % (url, best))
    return best


def download(url, target, work, log):
    """Downloads [url] to [target] (continued where a part file stopped), checked against its .md5.
    Returns the path, or None after a failure (logged)."""
    if os.path.isfile(target) and os.path.isfile(target + ".ok"):
        return target
    part = target + ".part"
    for attempt in (1, 2):
        expected = curl_text(url + ".md5")
        if expected is None:
            other = moved_url(url, work, log)
            if other and other != url:
                url = other
                expected = curl_text(url + ".md5")
        expected = (expected or "").split()[0] if expected and expected.split() else None
        code = subprocess.call(["curl", "-fL", "-C", "-", "--retry", "5", "--retry-delay", "15",
                                "--connect-timeout", "30", "--progress-bar", "-o", part, url])
        # 33: the server cannot continue (the part file is whole already, or the file changed).
        if code not in (0, 33) or not os.path.isfile(part):
            log("   Download fehlgeschlagen (curl %d): %s" % (code, url))
            if attempt == 2:
                return None
            time.sleep(30)
            continue
        if expected and md5_of(part) != expected:
            log("   Prüfsumme passt nicht (neue Version beim Server?), lade neu: %s" % url)
            os.remove(part)
            continue
        os.replace(part, target)
        with open(target + ".ok", "w") as handle:
            handle.write((expected or "no md5") + "\n")
        return target
    return None


def local_extract(local, url, region_id):
    if not local:
        return None
    for name in (url.rsplit("/", 1)[-1], "%s-latest.osm.pbf" % region_id):
        path = os.path.join(local, name)
        if os.path.isfile(path):
            return path
    return None


def run_logged(command, log, region_id):
    """Runs [command], its output into the log file; returns (exit code, the last lines)."""
    started = time.time()
    with open(log.path, "a", encoding="utf-8") as handle:
        handle.write("$ %s\n" % " ".join(command))
        handle.flush()
        process = subprocess.Popen(command, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
        tail = []
        for raw in process.stdout:
            line = raw.decode("utf-8", "replace")
            handle.write(line)
            tail = (tail + [line.rstrip()])[-15:]
        code = process.wait()
    log("   %s: %s in %d min %02d s" % (region_id, "fertig" if code == 0 else "FEHLER", (time.time() - started) // 60,
                                     (time.time() - started) % 60), quiet=False)
    return code, tail


def build_region(region_id, row, pbf, args, work, log):
    """'ok', 'empty' or 'failed'."""
    py = sys.executable
    if row["url"].startswith("repo:"):
        packs_dir = os.path.join(REPO, row["url"][len("repo:"):])
        command = [py, os.path.join(HERE, "build_pack_manifest.py"), "--packs-dir", packs_dir, "--out", args.out,
                   "--only", region_id]
        if row["options"].get("date"):
            command += ["--data-date", row["options"]["date"]]
    else:
        command = [py, os.path.join(HERE, "build_packs.py"), "--out", args.out, "--work", work, "--region", region_id]
        if row["box"]:
            command += ["--bbox=" + ",".join("%.5f" % v for v in row["box"])]
        command.append(pbf)
    code, tail = run_logged(command, log, region_id)
    if code == 0:
        return "ok"
    text = "\n".join(tail)
    if "nothing to cover" in text or "no stations" in text.lower():
        return "empty"
    for line in tail[-4:]:
        log("     | " + line, quiet=False)
    return "failed"


def clean_after(region_ids, pbf, work, keep_extract):
    """Deletes what a built extract leaves: the extract, its pass caches and the large work files
    (the unpacked pack files in .work/packs stay: build_pack_manifest.py packs them again)."""
    if pbf and not keep_extract:
        for path in (pbf, pbf + ".ok"):
            if os.path.isfile(path):
                os.remove(path)
    if pbf:
        cache = os.path.join(work, "cache-%s" % (rg.pack_id_of_file(pbf) or "file"))
        shutil.rmtree(cache, ignore_errors=True)
    for region_id in region_ids:
        for name in ("%s-stations.json" % region_id, "%s-walk-graph.json" % region_id):
            for path in (os.path.join(work, name), os.path.join(work, name) + ".done"):
                if os.path.isfile(path):
                    os.remove(path)


def free_mb(path):
    return shutil.disk_usage(path).free / 1e6


def fmt_mb(mb):
    return ("%.1f GB" % (mb / 1000.0)).replace(".", ",") if mb >= 1000 else ("%.0f MB" % mb)


def fmt_hours(hours):
    minutes = int(round(hours * 60))
    return "%d h %02d min" % (minutes // 60, minutes % 60) if minutes >= 60 else "%d min" % minutes


def default_out():
    """next-stop-analysis/packs-world beside the repository (in the folder that holds it)."""
    repo = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    return os.path.join(os.path.dirname(repo), "next-stop-analysis", "packs-world")


def main(argv=None):
    parser = argparse.ArgumentParser(description="Station packs of the whole world (tools/world-packs.tsv).")
    parser.add_argument("--out", default=default_out(),
                        help="the folder for the host: packed files and manifest.json (work files in <out>/.work)")
    parser.add_argument("--list", dest="tsv", default=None, help="the region list (default: tools/world-packs.tsv)")
    parser.add_argument("--only", action="append", default=[], help="only this region (may be repeated)")
    parser.add_argument("--local-osm", default=None,
                        help="a folder with extracts already downloaded (taken from there, never deleted)")
    parser.add_argument("--keep-extracts", action="store_true", help="do not delete the extracts after use")
    parser.add_argument("--estimate", action="store_true", help="print sizes and time, build nothing")
    args = parser.parse_args(argv)
    args.out = os.path.abspath(os.path.expanduser(args.out))
    if args.tsv:
        args.tsv = os.path.abspath(args.tsv)
        os.environ["NEXTSTOP_WORLD_PACKS"] = args.tsv
    rows = rows_in_order(args.tsv, args.only)
    total = estimate(rows)
    print("Regionen: %d, Länder: %d, Auszüge: %d" % (len(rows), len({r["country"] for _, r in rows}), total["extracts"]))
    print("Download insgesamt etwa %s (größter Auszug %s), Platzbedarf höchstens etwa %s auf einmal"
          % (fmt_mb(total["download_mb"]), fmt_mb(total["largest_mb"]), fmt_mb(total["peak_disk_mb"] + DISK_RESERVE_MB)))
    print("Rechenzeit grob %s (ohne Download), Pakete zusammen etwa %s bis %s"
          % (fmt_hours(total["hours"]), fmt_mb(total["packs_mb"][0]), fmt_mb(total["packs_mb"][1])))
    if args.estimate:
        return 0
    os.makedirs(args.out, exist_ok=True)
    work = os.path.join(args.out, ".work")
    osm = os.path.join(work, "osm")
    os.makedirs(osm, exist_ok=True)
    log = Log(os.path.join(args.out, "build-world.log"))
    log("=== Start: %d Regionen nach %s" % (len(rows), args.out), quiet=True)
    started = time.time()
    built, skipped, empty, failed = [], [], [], []
    groups = groups_of(rows)
    done_mb = 0.0
    todo_mb = sum(g[1][0][1]["mb"] for g in groups
                  if not all(is_done(args.out, work, i, r) for i, r in g[1]))
    for number, (url, members) in enumerate(groups, 1):
        pending = [(i, r) for i, r in members if not is_done(args.out, work, i, r)]
        names = ", ".join(r["de"] for _, r in members)
        if not pending:
            skipped += [i for i, _ in members]
            continue
        mb = members[0][1]["mb"]
        eta = ""
        if done_mb > 0:
            rate = (time.time() - started) / done_mb
            eta = " · noch etwa %s" % fmt_hours(rate * max(0.0, todo_mb - done_mb) / 3600.0)
        log("[%d/%d] %s (%s)%s" % (number, len(groups), names, fmt_mb(mb) if mb else "aus der App", eta))
        pbf = None
        local = False
        if url.startswith("https://"):
            pbf = local_extract(args.local_osm, url, pending[0][0])
            local = pbf is not None
            need = mb * (DISK_FACTOR - (1 if local else 0)) + DISK_RESERVE_MB
            if free_mb(args.out) < need:
                log("   Zu wenig Platz: frei %s, gebraucht etwa %s. Abbruch - Platz schaffen und neu starten."
                    % (fmt_mb(free_mb(args.out)), fmt_mb(need)))
                failed += [i for i, _ in pending]
                break
            if not pbf:
                pbf = download(url, os.path.join(osm, url.rsplit("/", 1)[-1]), work, log)
            if not pbf:
                failed += [i for i, _ in pending]
                done_mb += mb
                continue
        for region_id, row in pending:
            result = build_region(region_id, row, pbf, args, work, log)
            if result == "ok":
                mark_done(work, region_id, row)
                built.append(region_id)
            elif result == "empty":
                mark_done(work, region_id, row, empty=True)
                log("   %s: keine Bahnhöfe oder Haltestellen im Auszug, kein Paket" % region_id)
                empty.append(region_id)
            else:
                failed.append(region_id)
        skipped += [i for i, _ in members if (i, _) not in pending]
        clean_after([i for i, _ in members], pbf, work, args.keep_extracts or local)
        done_mb += mb
    regions = manifest_regions(args.out)
    size = sum(f["size"] for r in regions.values() for f in r["files"])
    raw = sum(f["rawSize"] for r in regions.values() for f in r["files"])
    log("")
    log("=== Zusammenfassung (%s)" % fmt_hours((time.time() - started) / 3600.0))
    log("Neu gebaut: %d · schon fertig: %d · ohne Daten: %d · Fehler: %d" % (len(built), len(skipped), len(empty), len(failed)))
    if empty:
        log("Ohne Bahnhöfe (kein Paket): %s" % ", ".join(empty))
    if failed:
        log("Fehlgeschlagen: %s" % ", ".join(failed))
        log("Einfach noch einmal starten: Fertiges wird übersprungen. Details: %s" % log.path)
    log("manifest.json: %d Regionen in %d Ländern, %s zum Laden (%s entpackt)"
        % (len(regions), len({r.get("country") for r in regions.values()}), fmt_mb(size / 1e6), fmt_mb(raw / 1e6)))
    log("Hochladen: alle *.gz und zuletzt manifest.json aus %s (nicht .work, nicht die Logdatei)." % args.out)
    return 1 if failed else 0


if __name__ == "__main__":
    raise SystemExit(main())
