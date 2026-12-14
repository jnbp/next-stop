#!/usr/bin/env python3
"""
What Transitous has per country, for the overview "Regionen" of the app: reads the feed list
of a local checkout of https://github.com/public-transport/transitous (feeds/<country>.json and
feeds/<country>-<region>.json) and writes app/src/main/assets/region-coverage.json, a small
table country -> timetable, realtime, alerts ("yes", "partly", "no" or "unknown") with the
numbers they were made from.

    git clone --depth 1 https://github.com/public-transport/transitous /tmp/transitous
    python3 tools/build_region_coverage.py /tmp/transitous/feeds --data-date 2026-12-01 --print

The feed list: each file has "sources", each source a "name", a "type" and optionally a "spec":
gtfs (the default) and netex are timetables, gtfs-rt, siri and siri-json are realtime, gbfs
(shared bikes) does not count. A realtime source carries the name of the timetable feed it
belongs to. Sources marked "skip" do not count. Feeds of several years of one timetable
("...-2026", "...-2027", "...26") count as one.

How a country is rated. A raw count says little (one national feed can cover a whole country),
so the measure is the share of timetable feeds that have realtime, and countries with one to
three feeds are judged by those alone:

  timetable  "yes" with at least one timetable feed, else "no"
  realtime   "no" without a realtime source; "yes" (broad) where at least 60 % of the timetable
             feeds have one, or at least half of them in a country of at most three feeds (a
             national feed with realtime); else "partly"
  alerts     of the realtime sources, those that say in their name or address that they carry
             alerts (alerts, service-alerts, gtfs-sa, situation, SIRI SX) are counted the same
             way: "yes" / "partly"; "unknown" where there are realtime sources and none says so
             (a combined feed may carry alerts without saying); "no" without realtime

What does not count, in either number, because it says nothing about a country's own transit:
shared bikes, scooters and cars that the list names without a spec (a Transitland or Mobility
Database id with "gbfs" in it), and the coaches of brands that run across many countries
(CROSS_BORDER: a Flixbus feed with realtime was all the "partly" of Great Britain and Turkey
stood on). Where the count still misleads and somebody has looked, OVERRIDES sets the level of
realtime by hand, each with its reason; the entry then carries a "note".

This is a rule of thumb over the feed list, not a measurement of the data: "partly" is the
answer wherever the rule is unsure (Germany: the national feed has realtime for a part of its
operators only). Files that are no country ("eu.json") are left out; regional files count for
their country ("us-ca.json" for US). The app shows "unknown" for every country the table does
not have.

The operators list (the fold-out "Verkehrsunternehmen und Datenquellen" of a country): per
country "operators", the timetable feeds that counted above as [display name, marks] with
marks 0 (timetable only), 1 (realtime), 2 (says it carries alerts) or 3 (both), those with
realtime first, then by name. The display name is the feed's name made readable
(display_name: no year or number at its end, no "gtfs"/"siri"/"netex" words, hyphens as
spaces, short all-lower names in capitals, at most 48 characters). Feeds whose names read the
same count once; a "... flex" feed (demand-responsive services of the same operator) is folded
into its base name. A country keeps at most OPERATORS_MOST of them (--operators N); how many were
left out is "operatorsMore", which the app says as "... and N more". Sharing feeds and the
coach brands of CROSS_BORDER are left out here as they are from the counts.

Where the names are mostly the titles of data sets and not operators (France: "Donnees
theoriques et temps reel du reseau ..."), a list says nothing a person can use: a name is such a
title when it is longer than TITLE_LONG characters and has a word of data-set vocabulary
(TITLE_WORDS: "donnees", "jeu de", "dataset", "contient", "reseau", "horaires", ...), or reads as
a sentence (ends with a full stop, or six or more words all in lower case after the first).
Where at least TITLE_SHARE of a country's names are titles, the entry has no "operators" and
no "operatorsMore" but "datasetsOnly": true, and the app says only how many data sets there
are and how many of them have realtime ("feeds", "realtimeFeeds"). Standard library only.
"""

import argparse
import glob
import json
import os
import re
import sys
import time

HERE = os.path.dirname(os.path.abspath(__file__))
OUTPUT = os.path.join(HERE, "..", "app", "src", "main", "assets", "region-coverage.json")
FORMAT = 1  # keep equal to REGION_COVERAGE_FORMAT of RegionCoverage.kt
NOT_A_COUNTRY = {"eu", "xx", "un"}
TIMETABLE_SPECS = ("gtfs", "netex")
REALTIME_SPECS = ("gtfs-rt", "siri", "siri-json")
ALERT_HINT = re.compile(r"alert|situation|gtfs-sa|siri-?sx|(^|[/_.-])sx([/_.-]|$)", re.I)
# "f-wienmobil~rad~vienna~gbfs" (Transitland), "gbfs-nextbike_ba" (Mobility Database): sharing, no timetable.
SHARING_ID = re.compile(r"(^|[~_-])gbfs([~_-]|$)", re.I)
# Coach brands of many countries: their feed is not the country's transit.
CROSS_BORDER = re.compile(r"^(flixbus|blablacar)", re.I)
# Realtime set by hand where the count misleads: country -> (level, reason). Keep it short and dated.
OVERRIDES = {
    # The national feed (DELFI) has realtime for a part of its operators only; without the 77
    # sharing feeds that were counted as timetables before, the share alone would say "yes".
    "DE": ("partly", "the national feed has realtime for a part of its operators"),
    # 2026-12: the one realtime source (NTA TripUpdates) is the buses'; trains and trams have none.
    "IE": ("partly", "realtime for buses only"),
}
YEAR_END = re.compile(r"[-_ ]?(?:20)?\d{2}$")
BROAD_SHARE = 0.6
FEW_FEEDS = 3
FEW_SHARE = 0.5
# The most operators kept per country; the rest is counted in "operatorsMore" (France has several hundred feeds).
OPERATORS_MOST = 40
NAME_MOST = 48
TRAILING_ID = re.compile(r"[-_ ]+\d{3,}$")
# "PTA Styria Flex", "opentransportdataswiss-flex": the demand-responsive feed of an operator, shown under its base name.
FLEX_END = re.compile(r"[-_ ]+flex$", re.I)
# Names of data sets rather than operators (see the docstring); the share of them that makes a country count only.
TITLE_LONG = 40
TITLE_WORDS = re.compile(r"donn[\u00e9e]es|\bjeux? de\b|data ?set|contient|r[\u00e9e]seaux?|horaires|th[\u00e9e]oriques?|temps r[\u00e9e]el|\boffre\b", re.I)
TITLE_SHARE = 0.4
FORMAT_WORD = re.compile(r"(^|[-_ ])(gtfs([-_ ]?(rt|sa|flex))?|siri|netex)(?=$|[-_ ])", re.I)


def spec_of(source):
    spec = (source.get("spec") or "").lower()
    if spec:
        return spec
    ids = (source.get("transitland-atlas-id"), source.get("mdb-id"))
    return "gbfs" if any(SHARING_ID.search(i) for i in ids if isinstance(i, str)) else "gtfs"


def feed_of(name):
    """The feed a source name stands for: without the year at its end, lower case."""
    return YEAR_END.sub("", (name or "").strip().lower())


def display_name(name, most=NAME_MOST):
    """A feed name as a person reads it: "caen-la-mer-reseau-twisto-gtfs-siri" -> "Caen la mer
    reseau twisto", "opentransportdataswiss26" -> "Opentransportdataswiss", "sncb" -> "SNCB"."""
    text = (name or "").strip()
    text = TRAILING_ID.sub("", text)
    text = YEAR_END.sub("", text)
    text = FORMAT_WORD.sub(" ", text)
    text = re.sub(r"[-_\s]+", " ", text).strip(" .,")
    text = FLEX_END.sub("", text).strip(" .,")
    # A name that is only a number or a sign names nobody.
    if not re.search(r"[^\W\d_]", text):
        return ""
    if text == text.lower():
        text = text.upper() if len(text) <= 5 and " " not in text else text[0].upper() + text[1:]
    if most is not None and len(text) > most:
        text = text[:most - 1].rstrip() + "\u2026"
    return text


def is_dataset_title(name):
    """True where [name] (the feed's name as written) reads as the title of a data set, not as an operator."""
    text = display_name(name, most=None)
    words = text.split()
    sentence = (name or "").strip().endswith(".") or (
        len(text) > TITLE_LONG and len(words) >= 6 and all(word == word.lower() for word in words[1:]))
    return bool(text) and (sentence or (len(text) > TITLE_LONG and TITLE_WORDS.search(text) is not None))


def datasets_only(feeds, names):
    """True where at least TITLE_SHARE of the named timetable [feeds] are titles of data sets."""
    shown = {}
    for feed in feeds:
        name = names.get(feed, feed)
        key = display_name(name, most=None).lower()
        if key:
            shown[key] = shown.get(key, False) or is_dataset_title(name)
    return bool(shown) and sum(shown.values()) >= TITLE_SHARE * len(shown)


def operators_of(feeds, with_realtime, with_alerts, names, most=OPERATORS_MOST):
    """([[display name, marks], ...], how many were left out) of the timetable [feeds] (their
    keys of feed_of); [names] maps a key to the name as the list writes it."""
    marks = {}
    for feed in feeds:
        shown = display_name(names.get(feed, feed))
        if not shown:
            continue
        mark = (1 if feed in with_realtime else 0) | (2 if feed in with_alerts else 0)
        key = shown.lower()
        marks[key] = (shown, marks[key][1] | mark) if key in marks else (shown, mark)
    ordered = sorted(marks.values(), key=lambda entry: (0 if entry[1] & 1 else 1, entry[0].lower()))
    kept = ordered if most is None or most < 0 else ordered[:most]
    return [[shown, mark] for shown, mark in kept], len(ordered) - len(kept)


def level(covered, total):
    """"no", "partly" or "yes" for [covered] of [total] timetable feeds."""
    if covered <= 0 or total <= 0:
        return "no"
    share = covered / float(total)
    if share >= BROAD_SHARE or (total <= FEW_FEEDS and share >= FEW_SHARE):
        return "yes"
    return "partly"


def rate(sources, most=OPERATORS_MOST):
    """The entry of one country: its levels, the numbers behind them and its operators."""
    live = [s for s in sources if isinstance(s, dict) and not s.get("skip") and not CROSS_BORDER.match((s.get("name") or "").strip())]
    feeds = {feed_of(s.get("name")) for s in live if spec_of(s) in TIMETABLE_SPECS}
    # The name as written (with its capitals), without the year: of the first source of each feed.
    names = {}
    for s in live:
        if spec_of(s) in TIMETABLE_SPECS:
            names.setdefault(feed_of(s.get("name")), YEAR_END.sub("", (s.get("name") or "").strip()))
    realtime = [s for s in live if spec_of(s) in REALTIME_SPECS]
    with_realtime = feeds & {feed_of(s.get("name")) for s in realtime}
    alert_sources = [s for s in realtime
                     if ALERT_HINT.search("%s %s %s" % (s.get("name") or "", s.get("url") or "", s.get("transitland-atlas-id") or ""))]
    with_alerts = feeds & {feed_of(s.get("name")) for s in alert_sources}
    if not realtime:
        alerts = "no"
    elif with_alerts:
        alerts = level(len(with_alerts), len(feeds))
    else:
        alerts = "unknown"
    titles = datasets_only(feeds, names)
    operators, more = ([], 0) if titles else operators_of(feeds, with_realtime, with_alerts, names, most)
    entry = {
        "timetable": "yes" if feeds else "no",
        "realtime": level(len(with_realtime), len(feeds)) if realtime else "no",
        "alerts": alerts,
        "feeds": len(feeds),
        "realtimeFeeds": len(with_realtime),
        "alertFeeds": len(with_alerts),
        "realtimeSources": len(realtime),
    }
    if operators:
        entry["operators"] = operators
    if more > 0:
        entry["operatorsMore"] = more
    if titles:
        entry["datasetsOnly"] = True
    return entry


def read_feeds(folder):
    """{country code: [sources]} of the feed files of [folder]."""
    by_country = {}
    for path in sorted(glob.glob(os.path.join(folder, "*.json"))):
        stem = os.path.basename(path)[:-len(".json")].lower()
        code = stem[:2]
        if not re.match(r"^[a-z]{2}($|[-_])", stem) or code in NOT_A_COUNTRY:
            continue
        with open(path, encoding="utf-8") as handle:
            sources = (json.load(handle) or {}).get("sources") or []
        by_country.setdefault(code.upper(), []).extend(sources)
    return by_country


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__.strip().splitlines()[0])
    parser.add_argument("feeds", help="the feeds/ folder of a checkout of public-transport/transitous")
    parser.add_argument("--out", default=OUTPUT, help="output (default: app/src/main/assets/region-coverage.json)")
    parser.add_argument("--data-date", default=None, help="the day of the checkout, YYYY-MM-DD (default: today)")
    parser.add_argument("--operators", type=int, default=OPERATORS_MOST,
                        help="the most operators kept per country (default %d; -1: all, 0: none)" % OPERATORS_MOST)
    parser.add_argument("--print", dest="show", action="store_true", help="print the table")
    args = parser.parse_args(argv)
    if not os.path.isdir(args.feeds):
        raise SystemExit("No such folder: %s" % args.feeds)
    countries = {code: rate(sources, args.operators) for code, sources in read_feeds(args.feeds).items()}
    for code, (realtime, reason) in OVERRIDES.items():
        if code in countries and countries[code]["timetable"] == "yes":
            countries[code]["realtime"] = realtime
            countries[code]["note"] = reason
    if not countries:
        raise SystemExit("No feed files (<country>.json) in %s" % args.feeds)
    table = {
        "format": FORMAT,
        "generated": args.data_date or time.strftime("%Y-%m-%d", time.gmtime()),
        "source": "Transitous feed list, https://github.com/public-transport/transitous",
        "countries": {code: countries[code] for code in sorted(countries)},
    }
    out = os.path.abspath(args.out)
    with open(out + ".part", "w", encoding="utf-8") as handle:
        json.dump(table, handle, ensure_ascii=False, separators=(",", ":"))
        handle.write("\n")
    os.replace(out + ".part", out)
    print("%s: %d countries, %d bytes" % (os.path.relpath(out), len(countries), os.path.getsize(out)))
    counted = sorted(code for code, c in countries.items() if c.get("datasetsOnly"))
    print("  counts only (names are titles of data sets): %s" % (", ".join(counted) or "no country"))
    capped = {code: c["operatorsMore"] for code, c in countries.items() if c.get("operatorsMore")}
    print("  operators: %d named, capped at %d per country in %s" % (
        sum(len(c.get("operators", [])) for c in countries.values()), args.operators,
        ", ".join("%s (+%d)" % (code, capped[code]) for code in sorted(capped)) or "no country"))
    if args.show:
        for code in sorted(countries):
            c = countries[code]
            print("  %s  timetable %-3s realtime %-6s alerts %-7s (%d feeds, %d with realtime, %d with alerts; %d realtime sources)"
                  % (code, c["timetable"], c["realtime"], c["alerts"], c["feeds"], c["realtimeFeeds"], c["alertFeeds"], c["realtimeSources"]))
    return 0


if __name__ == "__main__":
    sys.exit(main())
