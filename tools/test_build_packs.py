#!/usr/bin/env python3
"""
Self-test of the pack tools (tools/build_pack_manifest.py, the region list of tools/regions.py
and the plan of tools/build_packs.py) on small made-up packs; no download and no pyosmium needed.

    python3 tools/test_build_packs.py
"""

import gzip
import hashlib
import json
import os
import sys
import tempfile

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import build_pack_manifest as bpm  # noqa: E402
import build_packs as bp  # noqa: E402
import build_region_coverage as brc  # noqa: E402
import regions as rg  # noqa: E402


def write(path, text):
    with open(path, "w", encoding="utf-8") as handle:
        handle.write(text)


def pack(lat, lon):
    return json.dumps({"stations": [{"lat": lat, "lon": lon, "entrances": [{"lat": lat, "lon": lon + 0.1}]}],
                       "stops": [{"lat": lat + 0.1, "lon": lon}], "stopAreas": [{"p": [[lat, lon + 0.3]]}]})


def check(condition, message):
    if not condition:
        raise SystemExit("FAILED: " + message)


def main():
    check(rg.pack_id_of_file("/x/luxembourg-latest.osm.pbf") == "luxembourg", "id of a latest file")
    check(rg.pack_id_of_file("czech-republic-251130.osm.pbf") == "czech-republic", "id of a dated file")
    check(rg.pack_id_of_file("Ile_de_France-latest.osm.pbf") == "ile-de-france", "underscores and capitals")
    check(rg.pack_id_of_file("my file.osm.pbf") is None, "a name that is no id")
    check(rg.pack_region("hungary")["country"] == "HU" and rg.pack_region("hungary")["de"] == "Ungarn", "a listed country")
    check(rg.pack_region("hungary")["poly"] == "https://download.geofabrik.de/europe/hungary.poly", "its polygon")
    check(rg.pack_region("bayern")["state"] == "09", "a German state keeps its code")
    check(rg.pack_region("north-macedonia")["en"] == "North Macedonia", "an unlisted region is named after its id")
    for region_id in rg.PACK_REGIONS:
        check(rg.PACK_ID_RE.match(region_id), "id %s" % region_id)
    check(set(rg.STATES) <= set(rg.PACK_REGIONS), "every state is a pack region")
    silesia = rg.pack_region("poland-slaskie")
    check(silesia["de"] == "Schlesien" and silesia["en"] == "Silesia" and silesia["country"] == "PL", "a voivodeship has its names")
    check(silesia["geofabrik"] == "https://download.geofabrik.de/europe/poland/slaskie-latest.osm.pbf", "and Geofabrik's file without the country")
    check(len([i for i in rg.PACK_REGIONS if i.startswith("poland-")]) == 16, "all 16 voivodeships")

    check(bpm.cover_runs([(5, 3), (5, 1), (5, 2), (5, 7), (4, -2), (4, -1), (6, 0)]) ==
          [[4, -2, -1], [5, 1, 3], [5, 7, 7], [6, 0, 0]], "runs of a cover")

    with tempfile.TemporaryDirectory() as tmp:
        packs = os.path.join(tmp, "packs")
        out = os.path.join(tmp, "out")
        os.makedirs(packs)
        write(os.path.join(packs, "osm-luxembourg.json"), pack(49.61, 6.13))
        write(os.path.join(packs, "transfer-walks-luxembourg.json"), "[1,2,3]")
        write(os.path.join(packs, "osm-change-positions-luxembourg.ndjson"), "")  # empty: left out
        write(os.path.join(packs, "osm-hungary.json"), pack(47.50, 19.04))
        write(os.path.join(packs, "osm-berlin.json"), pack(52.52, 13.40))  # a pack like the others now
        # Berlin's boarding positions under the name the app has always had for them.
        write(os.path.join(packs, "osm-change-positions.ndjson"), '{"a":1}\n')
        bpm.main(["--packs-dir", packs, "--out", out, "--data-date", "2026-11-30"])
        with open(os.path.join(out, "manifest.json"), encoding="utf-8") as handle:
            manifest = json.load(handle)
        check(manifest["format"] == 2 and manifest["cell"] == 0.1, "format and cell")
        check("OpenStreetMap" in manifest["attribution"], "attribution")
        check([r["id"] for r in manifest["regions"]] == ["berlin", "hungary", "luxembourg"], "regions, Berlin among them")
        berlin = manifest["regions"][0]
        check(berlin["name"] == {"de": "Berlin", "en": "Berlin"} and berlin["country"] == "DE", "Berlin's names")
        check([f["name"] for f in berlin["files"]] == ["osm-berlin.json", "osm-change-positions-berlin.ndjson"],
              "Berlin's boarding positions under the name of a pack: %s" % [f["name"] for f in berlin["files"]])
        lux = manifest["regions"][2]
        check(lux["name"] == {"de": "Luxemburg", "en": "Luxembourg"} and lux["country"] == "LU", "names")
        check(lux["dataDate"] == "2026-11-30", "data date")
        check([f["name"] for f in lux["files"]] == ["osm-luxembourg.json", "transfer-walks-luxembourg.json"], "files, empty one left out")
        check(lux["cover"] == [[496, 61, 62], [496, 64, 64], [497, 61, 61]], "cover %s" % lux["cover"])
        check(lux["stations"] == {"platforms": 0, "entrances": 1, "lifts": 0}, "what the station file holds %s" % lux["stations"])
        check(bpm.station_counts({"stations": [{"platforms": [{}, {}], "entrances": [],
                                                "lifts": [{"t": "elevator"}, {"t": "escalator"}, {}]}]})
              == {"platforms": 2, "entrances": 0, "lifts": 2}, "lifts are elevators, escalators are not")
        for region in manifest["regions"]:
            for entry in region["files"]:
                with open(os.path.join(out, entry["url"]), "rb") as handle:
                    packed = handle.read()
                check(len(packed) == entry["size"] and hashlib.sha256(packed).hexdigest() == entry["sha256"], "packed checksum")
                raw = gzip.decompress(packed)
                source = bpm.source_name(packs, region["id"], entry["name"])
                with open(os.path.join(packs, source), "rb") as handle:
                    check(raw == handle.read(), "unpacks to the pack file")
                check(len(raw) == entry["rawSize"] and hashlib.sha256(raw).hexdigest() == entry["rawSha256"], "raw checksum")
                check(entry["url"] == "20261130-%s.gz" % entry["name"] and entry["compression"] == "gzip", "url")
        before = sorted(os.listdir(out))
        first_bytes = open(os.path.join(out, lux["files"][0]["url"]), "rb").read()

        # The same input packs to the same bytes (no time in the gzip header).
        bpm.main(["--packs-dir", packs, "--out", out, "--data-date", "2026-11-30"])
        check(open(os.path.join(out, lux["files"][0]["url"]), "rb").read() == first_bytes, "deterministic gzip")

        # One region built again with newer data: its old files go, the other region stays as it was.
        write(os.path.join(packs, "osm-luxembourg.json"), pack(49.71, 6.13))
        bpm.main(["--packs-dir", packs, "--out", out, "--only", "luxembourg", "--data-date", "2027-01-15"])
        with open(os.path.join(out, "manifest.json"), encoding="utf-8") as handle:
            manifest = json.load(handle)
        after = sorted(os.listdir(out))
        check([r["dataDate"] for r in manifest["regions"]] == ["2026-11-30", "2026-11-30", "2027-01-15"], "dates after a partial build")
        check("20261130-osm-luxembourg.json.gz" not in after and "20270115-osm-luxembourg.json.gz" in after, "old files replaced")
        check("20261130-osm-hungary.json.gz" in after, "the other region kept")
        check(len(after) == len(before), "no stray files: %s" % after)

        # The plan of the driver: a country is the whole file, a state is cut out, Germany is its states, Berlin is skipped.
        check(bp.plan(["/x/luxembourg-latest.osm.pbf"], []) == [("luxembourg", os.path.abspath("/x/luxembourg-latest.osm.pbf"), None)], "plan of a country")
        check(bp.plan(["/x/saarland-latest.osm.pbf"], [])[0][2] == "saarland", "plan of a state")
        germany = bp.plan(["/x/germany-latest.osm.pbf"], [])
        check(len(germany) == 15 and all(job[2] == job[0] for job in germany) and "berlin" not in [j[0] for j in germany], "plan of Germany")
        check(bp.plan(["/x/germany-latest.osm.pbf"], ["bremen"]) == [("bremen", os.path.abspath("/x/germany-latest.osm.pbf"), "bremen")], "--region")
    # The coverage table: the rule on made-up sources, then on a few real feed files of Transitous
    # (tools/fixtures/transitous-feeds, state of 2026-12-01).
    def src(name, spec=None, url="", skip=False):
        entry = {"name": name, "type": "url", "url": url}
        if spec:
            entry["spec"] = spec
        if skip:
            entry["skip"] = True
        return entry

    check(brc.feed_of("PTA-Styria-2026") == "pta-styria" and brc.feed_of("swiss27") == "swiss" and brc.feed_of("VBB") == "vbb", "years off feed names")
    check(brc.level(0, 5) == "no" and brc.level(1, 5) == "partly" and brc.level(3, 5) == "yes", "share of many feeds")
    check(brc.level(1, 2) == "yes" and brc.level(1, 3) == "partly" and brc.level(1, 4) == "partly", "a national feed among few")
    national = brc.rate([src("all26"), src("all27"), src("all26", "gtfs-rt", "https://x/rt"), src("all26", "gtfs-rt", "https://x/gtfs-sa"),
                         src("bikes", "gbfs")])
    check(national == {"timetable": "yes", "realtime": "yes", "alerts": "yes", "feeds": 1, "realtimeFeeds": 1, "alertFeeds": 1,
                       "realtimeSources": 2, "operators": [["ALL", 3]]}, "one national feed of two years: %s" % national)
    many = brc.rate([src("a"), src("b"), src("c"), src("d"), src("e"), src("old", skip=True),
                     src("a", "siri", "https://x/et.xml"), src("b", "gtfs-rt", "https://x/vp.pb", skip=True)])
    check(many["realtime"] == "partly" and many["alerts"] == "unknown" and many["feeds"] == 5 and many["realtimeFeeds"] == 1,
          "one of five, skipped sources left out: %s" % many)
    check(brc.rate([src("a")])["alerts"] == "no" and brc.rate([])["timetable"] == "no", "no realtime, no feeds")
    check(brc.rate([src("a"), src("a", "siri", "https://x/siri-sx.xml")])["alerts"] == "yes", "SIRI SX")
    # Shared bikes named by an id only and the coaches of a brand of many countries count for nothing.
    bikes = {"name": "city-bikes", "type": "transitland-atlas", "transitland-atlas-id": "f-city~bikes~gbfs"}
    coach = brc.rate([src("bus"), src("rail"), src("north"), src("flixbus"), src("flixbus", "gtfs-rt", "https://x/rt.pb"), bikes])
    check(coach["feeds"] == 3 and coach["realtime"] == "no" and coach["realtimeSources"] == 0, "coaches and bikes left out: %s" % coach)
    check(brc.spec_of({"name": "x", "mdb-id": "gbfs-nextbike_xy"}) == "gbfs" and brc.spec_of({"name": "x", "mdb-id": "mdb-12"}) == "gtfs", "sharing ids")
    with tempfile.TemporaryDirectory() as tmp:
        out = os.path.join(tmp, "coverage.json")
        brc.main([os.path.join(HERE, "fixtures", "transitous-feeds"), "--out", out, "--data-date", "2026-12-01"])
        with open(out, encoding="utf-8") as handle:
            table = json.load(handle)
        check(table["format"] == 1 and table["generated"] == "2026-12-01", "format and date")
        check(sorted(table["countries"]) == ["DK", "LU", "NL", "SE"], "countries %s" % sorted(table["countries"]))
        # Luxembourg and Sweden: a timetable without realtime. Denmark: one national feed with SIRI. The Netherlands: with alerts.
        check(table["countries"]["LU"]["realtime"] == "no" and table["countries"]["LU"]["alerts"] == "no", "LU")
        check(table["countries"]["SE"]["timetable"] == "yes" and table["countries"]["SE"]["realtime"] == "no", "SE")
        check(table["countries"]["DK"]["realtime"] == "yes" and table["countries"]["DK"]["alerts"] == "unknown", "DK %s" % table["countries"]["DK"])
        check(table["countries"]["NL"] == {"timetable": "yes", "realtime": "yes", "alerts": "yes", "feeds": 1, "realtimeFeeds": 1,
                                           "alertFeeds": 1, "realtimeSources": 3, "operators": [["OpenOV", 3]]}, "NL %s" % table["countries"]["NL"])
        # Files that are no country are left out, regional files count for their country.
        feeds = os.path.join(tmp, "feeds")
        os.makedirs(feeds)
        write(os.path.join(feeds, "us-ca.json"), json.dumps({"sources": [src("c")]}))
        write(os.path.join(feeds, "us-ny.json"), json.dumps({"sources": [src("n"), src("n", "gtfs-rt")]}))
        write(os.path.join(feeds, "eu.json"), json.dumps({"sources": [src("flix")]}))
        brc.main([feeds, "--out", out])
        with open(out, encoding="utf-8") as handle:
            table = json.load(handle)
        check(list(table["countries"]) == ["US"] and table["countries"]["US"]["feeds"] == 2 and table["countries"]["US"]["realtime"] == "yes",
              "regions of a country: %s" % table["countries"])
    print("All checks passed")
    return 0


if __name__ == "__main__":
    sys.exit(main())
