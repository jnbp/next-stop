#!/usr/bin/env python3
"""
Self-test of the world list (tools/world-packs.tsv) and of tools/build_world_packs.py without
network or pyosmium:

    python3 tools/test_build_world_packs.py
"""

import json
import os
import sys
import tempfile

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import build_world_packs as bwp  # noqa: E402
import regions as rg  # noqa: E402

COVERAGE = os.path.join(os.path.dirname(HERE), "app", "src", "main", "assets", "region-coverage.json")
PUBLISHED_40 = (["berlin"] + [s for s in rg.STATES if s != "berlin"]
                + [k for k in rg.PACK_REGIONS if k.startswith("poland-")]
                + ["austria", "belgium", "czech-republic", "denmark", "hungary", "luxembourg", "netherlands", "switzerland"])


def test_list_is_valid():
    rows = rg.read_world_packs()
    assert len(rows) >= 200, len(rows)
    for region_id, row in rows.items():
        assert rg.PACK_ID_RE.match(region_id), region_id
        assert len(row["country"]) == 2 and row["country"].isalpha() and row["country"].isupper(), (region_id, row)
        assert row["de"] and row["en"], region_id
        assert row["url"].startswith("https://download.geofabrik.de/") and row["url"].endswith("-latest.osm.pbf") \
            or row["url"].startswith("repo:"), (region_id, row["url"])
        if row["box"]:
            s, w, n, e = row["box"]
            assert -90 <= s < n <= 90 and -180 <= w < e <= 180, region_id
        if row["url"].startswith("https://"):
            assert row["mb"] > 0, region_id


def test_keeps_the_published_regions():
    rows = rg.read_world_packs()
    assert len(PUBLISHED_40) == 40
    for region_id in PUBLISHED_40:
        assert region_id in rows, region_id
        listed = rg.PACK_REGIONS[region_id]
        assert (rows[region_id]["de"], rows[region_id]["en"], rows[region_id]["country"]) == listed[:3], region_id
    assert rows["berlin"]["url"].startswith("repo:") and rows["berlin"]["options"]["date"] == "2026-11-13"


def test_every_country_with_a_timetable_has_a_pack():
    with open(COVERAGE, encoding="utf-8") as handle:
        countries = json.load(handle)["countries"]
    wanted = {c for c, v in countries.items() if v.get("timetable") == "yes"}
    have = {row["country"] for row in rg.read_world_packs().values()}
    assert wanted <= have, sorted(wanted - have)


def test_one_download_per_extract():
    rows = bwp.rows_in_order()
    groups = bwp.groups_of(rows)
    urls = [g[0] for g in groups]
    assert len(urls) == len(set(urls))
    shared = {g[0]: [i for i, _ in g[1]] for g in groups if len(g[1]) > 1}
    assert any("singapore" in ids for ids in shared.values()), shared
    # A box region shares its extract with a whole-extract region or another box region.
    for ids in shared.values():
        assert sum(1 for i in ids if not rg.read_world_packs()[i]["box"]) <= 1, ids


def test_estimate_and_names():
    est = bwp.estimate(bwp.rows_in_order(only=["austria", "singapore", "malaysia"]))
    assert est["extracts"] == 2 and est["download_mb"] == 780 + 243, est
    assert rg.pack_region("us-new-york")["country"] == "US"
    assert rg.pack_region("japan-kanto")["en"].startswith("Kant")
    assert rg.pack_region("bayern")["state"] == "09"


def test_done_needs_mark_and_files():
    rows = dict(bwp.rows_in_order(only=["luxembourg"]))
    row = rows["luxembourg"]
    with tempfile.TemporaryDirectory() as out:
        work = os.path.join(out, ".work")
        assert not bwp.is_done(out, work, "luxembourg", row)
        bwp.mark_done(work, "luxembourg", row)
        assert not bwp.is_done(out, work, "luxembourg", row)  # no manifest yet
        with open(os.path.join(out, "manifest.json"), "w") as handle:
            json.dump({"format": 2, "regions": [{"id": "luxembourg", "files": [{"url": "x.gz"}]}]}, handle)
        assert not bwp.is_done(out, work, "luxembourg", row)  # its file is missing
        open(os.path.join(out, "x.gz"), "w").close()
        assert bwp.is_done(out, work, "luxembourg", row)
        moved = dict(row, url=row["url"].replace("europe", "elsewhere"))
        assert not bwp.is_done(out, work, "luxembourg", moved)  # built from another extract
        bwp.mark_done(work, "empty-one", row, empty=True)
        assert bwp.is_done(out, work, "empty-one", row)


if __name__ == "__main__":
    tests = [v for k, v in sorted(globals().items()) if k.startswith("test_")]
    for test in tests:
        test()
        print("ok  ", test.__name__)
    print("%d tests passed" % len(tests))
