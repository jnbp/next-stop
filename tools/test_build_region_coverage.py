#!/usr/bin/env python3
"""
Tests of tools/build_region_coverage.py (the table "what Transitous has per country" and its
operators list) on a small feed list of its own. Standard library only:

    python3 tools/test_build_region_coverage.py
"""

import json
import os
import sys
import tempfile

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import build_region_coverage as brc  # noqa: E402


def check(condition, message):
    if not condition:
        raise SystemExit("FAILED: " + message)


def source(name, spec=None, **more):
    entry = {"name": name, "type": "http"}
    if spec:
        entry["spec"] = spec
    entry.update(more)
    return entry


def main():
    check(brc.display_name("caen-la-mer-reseau-twisto-gtfs-siri") == "Caen la mer reseau twisto", "format words and hyphens go")
    check(brc.display_name("opentransportdataswiss26") == "Opentransportdataswiss", "a year at the end goes")
    check(brc.display_name("sncb") == "SNCB", "a short lower-case name is an abbreviation")
    check(brc.display_name("AVV-Aachen") == "AVV Aachen", "capitals as written stay")
    check(brc.display_name("versions-des-horaires--83282") == "Versions des horaires", "an id at the end goes")
    check(brc.display_name("3") == "" and brc.display_name("gtfs") == "", "a number or a format alone names nobody")
    long_name = brc.display_name("horaires-theoriques-et-temps-reel-des-bus-et-tramways-circulant-sur-le-territoire")
    check(len(long_name) <= brc.NAME_MOST and long_name.endswith("…"), "a long name is cut")

    sources = [
        source("Alpha"), source("Alpha", "gtfs-rt", url="https://x.example/tripupdates"),
        source("beta-line-2026"), source("beta-line-2027"), source("beta-line-2026", "gtfs-rt", url="https://x.example/alerts.pb"),
        source("Gamma"),
        source("flixbus"), source("flixbus", "gtfs-rt"),
        source("City.nextbike", **{"type": "transitland-atlas", "transitland-atlas-id": "f-city~nextbike~gbfs"}),
        source("Scooters", "gbfs"),
        source("Skipped", skip=True),
    ]
    entry = brc.rate(sources)
    check(entry["feeds"] == 3 and entry["realtimeFeeds"] == 2 and entry["alertFeeds"] == 1, "the counts: %r" % entry)
    check(entry["operators"] == [["Alpha", 1], ["Beta line", 3], ["Gamma", 0]], "realtime first, then by name; no coach brand, no sharing: %r" % entry["operators"])
    check("operatorsMore" not in entry, "nothing left out")
    capped = brc.rate(sources, most=2)
    check(capped["operators"] == [["Alpha", 1], ["Beta line", 3]] and capped["operatorsMore"] == 1, "capped, the rest counted")
    none = brc.rate(sources, most=0)
    check("operators" not in none and none["operatorsMore"] == 3, "no list on request")
    twice = brc.rate([source("Stadt-Bus"), source("stadt_bus", "gtfs-rt")])
    check(len(twice["operators"]) == 1, "names that read the same count once: %r" % twice["operators"])
    check(brc.display_name("PTA-Styria-Flex") == "PTA Styria" and brc.display_name("opentransportdataswiss-flex") == "Opentransportdataswiss",
          "a flex feed goes under its base name")
    flex = brc.rate([source("PTA-Styria"), source("PTA-Styria-Flex"), source("PTA-Styria-Flex", "gtfs-rt")])
    check(flex["operators"] == [["PTA Styria", 1]] and flex["feeds"] == 2, "the flex variant folds into its base, its marks with it: %r" % flex)
    check(brc.is_dataset_title("donnees-theoriques-et-temps-reel-du-reseau-de-la-ville-de-quelque-part"), "a data-set title")
    check(brc.is_dataset_title("Ce jeu de donnees contient la liste des arrets et horaires."), "a sentence")
    check(not brc.is_dataset_title("Société-Nationale-des-Transports-Ferroviaires-(SNTF)"), "a long operator name is no title")
    check(not brc.is_dataset_title("reseau-twisto"), "a short name with a data-set word is no title")
    titles = brc.rate([source("donnees-theoriques-et-temps-reel-du-reseau-urbain-de-quelque-part"),
                       source("donnees-theoriques-et-temps-reel-du-reseau-urbain-de-quelque-part", "gtfs-rt"),
                       source("horaires-theoriques-du-reseau-interurbain-de-la-region-du-nord"), source("Ametis")])
    check("operators" not in titles and "operatorsMore" not in titles and titles.get("datasetsOnly") is True
          and titles["feeds"] == 3 and titles["realtimeFeeds"] == 1, "mostly titles: counts only: %r" % titles)
    check("datasetsOnly" not in entry, "operator names keep their list")

    with tempfile.TemporaryDirectory() as tmp:
        feeds = os.path.join(tmp, "feeds")
        os.makedirs(feeds)
        with open(os.path.join(feeds, "xa.json"), "w", encoding="utf-8") as handle:
            json.dump({"sources": sources}, handle)
        with open(os.path.join(feeds, "xa-north.json"), "w", encoding="utf-8") as handle:
            json.dump({"sources": [source("Delta")]}, handle)
        with open(os.path.join(feeds, "eu.json"), "w", encoding="utf-8") as handle:
            json.dump({"sources": [source("Everywhere")]}, handle)
        out = os.path.join(tmp, "coverage.json")
        check(brc.main([feeds, "--out", out, "--data-date", "2026-12-01"]) == 0, "the tool runs")
        with open(out, encoding="utf-8") as handle:
            table = json.load(handle)
        check(table["format"] == brc.FORMAT and table["generated"] == "2026-12-01", "format and day")
        check(list(table["countries"]) == ["XA"], "regional files count for their country, eu.json for none")
        check([o[0] for o in table["countries"]["XA"]["operators"]] == ["Alpha", "Beta line", "Delta", "Gamma"], "operators of both files")
    print("ok")


if __name__ == "__main__":
    main()
