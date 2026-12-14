#!/bin/sh
# Copies captures of the selection check (part 2 of the UI walkthrough, docs/ui-walkthrough.md)
# into the fixtures of the unit tests, app/src/test/resources/selection-captures, where
# SelectionCaptureFixturesTest checks the selection of the code of the day on them.
#
#   sh tools/selection_fixtures.sh [results folder] [capture files...]
#
# The folder defaults to app/build/ui-walkthrough/selection. Without names it takes, per pair,
# the first capture of the level held ("held", n = 1). Only captures of the pairs of the selection
# check (SELECTION_PAIRS in SelectionCheckPlan.kt and, rv115, the pool in SelectionPool.kt) are
# taken, never another capture.
# NEXTSTOP_PRIVATE_NAMES must name a file (kept outside the repository) with one place name per
# line: a capture that holds any of them anywhere (a stop on the way, a walk in a journey's id
# too) is refused. Without it nothing is copied; NEXTSTOP_PRIVATE_NAMES=none copies unchecked.
set -eu
cd "$(dirname "$0")/.."
SRC=${1:-app/build/ui-walkthrough/selection}
[ $# -gt 0 ] && shift
exec python3 - "$SRC" app/src/test/resources/selection-captures app/src/androidTest/java/io/github/jnbp/nextstop/walkthrough/SelectionCheckPlan.kt:app/src/selectionPlan/java/io/github/jnbp/nextstop/walkthrough/SelectionPool.kt "$@" <<'PY'
import base64, gzip, json, os, re, shutil, sys, unicodedata

src, dest, plan, names = sys.argv[1], sys.argv[2], sys.argv[3], sys.argv[4:]
pairs = set(re.findall(r'SelectionPair\("(\w+)"', "".join(open(p, encoding="utf-8").read() for p in plan.split(":"))))
manifest = os.path.join(src, "manifest.tsv")
if not os.path.isfile(manifest):
    sys.exit("no manifest.tsv in %s: run the selection check first (docs/ui-walkthrough.md)" % src)
lines = [l.rstrip("\n").split("\t") for l in open(manifest, encoding="utf-8") if l.strip()]
head, rows = lines[0], [dict(zip(lines[0], l)) for l in lines[1:]]
if not names:
    names = [r["file"] for r in rows if r.get("kind") == "held" and r.get("n") == "1"]
def folded(text):
    return unicodedata.normalize("NFC", text).casefold()

# rv66: the deny-list is not optional (a capture holds every stop and walk of every journey).
deny = os.environ.get("NEXTSTOP_PRIVATE_NAMES", "")
if not deny:
    sys.exit("set NEXTSTOP_PRIVATE_NAMES to a file outside the repository with one private place name per line (or to 'none')")
private = set()
if deny != "none":
    private = {folded(l.strip()) for l in open(deny, encoding="utf-8") if l.strip()}

def capture_json(text):
    text = text.strip()
    if text.startswith("NSGZ1:"):
        text = gzip.decompress(base64.b64decode(text[len("NSGZ1:"):])).decode("utf-8")
    return json.loads(text)

def place_names(root):
    # rv66: every string, keys too: the ids of journeys and the keys of boards hold places as well.
    found = set()
    def walk(value):
        if isinstance(value, dict):
            for key, inner in value.items():
                found.add(key)
                walk(inner)
        elif isinstance(value, list):
            for inner in value:
                walk(inner)
        elif isinstance(value, str):
            found.add(value)
    walk(root)
    return found

os.makedirs(dest, exist_ok=True)
kept_rows = []
for name in names:
    name = os.path.basename(name)
    row = next((r for r in rows if r["file"] == name), None)
    pair = row["pair"] if row else (name.split("-")[1] if name.startswith("sel-") else "")
    if pair not in pairs:
        print("refused %s: not a pair of the selection check" % name)
        continue
    text = open(os.path.join(src, name), encoding="utf-8").read()
    try:
        root = capture_json(text)
    except Exception as e:
        print("refused %s: not a capture (%s)" % (name, e))
        continue
    hits = [n for n in place_names(root) if any(p in folded(n) for p in private)]
    if hits:
        print("refused %s: holds %d private place name(s)" % (name, len(hits)))
        continue
    shutil.copyfile(os.path.join(src, name), os.path.join(dest, name))
    if row:
        kept_rows.append(row)
    print("copied %s (%d kB, %d journeys, level %s)" % (name, len(text) // 1000, len(root.get("journeys", [])), root.get("level")))

if kept_rows:
    target = os.path.join(dest, "manifest.tsv")
    old = [l.rstrip("\n").split("\t") for l in open(target, encoding="utf-8") if l.strip()] if os.path.isfile(target) else []
    old_rows = [dict(zip(old[0], l)) for l in old[1:]] if old else []
    files = {r["file"] for r in kept_rows}
    merged = [r for r in old_rows if r.get("file") not in files] + kept_rows
    with open(target, "w", encoding="utf-8") as out:
        out.write("\t".join(head) + "\n")
        for r in merged:
            out.write("\t".join(r.get(k, "") for k in head) + "\n")
print("fixtures in %s: run SelectionCaptureFixturesTest" % dest)
PY
