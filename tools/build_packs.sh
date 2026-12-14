#!/bin/bash
# Builds the downloadable station packs of every Geofabrik extract in a folder, the smallest
# first (see docs/regions.md and tools/build_packs.py, which does the work for one file).
#
#   tools/build_packs.sh <folder with *.osm.pbf> <output folder> [region ...]
#   tools/build_packs.sh ~/osm /tmp/packs                 # every file of the folder
#   tools/build_packs.sh ~/osm /tmp/packs luxembourg      # only luxembourg-*.osm.pbf
#   NO_WALKS=1 tools/build_packs.sh ~/osm /tmp/packs      # stations only, no measured walks
#
# Needs python3 with pyosmium 4 or newer; no network. A region that fails is reported and
# the others are still built; run it again and it goes on where it stopped (finished steps
# are skipped). The output folder (without .work) is what goes onto the host.
set -u
if [ $# -lt 2 ]; then sed -n '2,12p' "$0"; exit 2; fi
SRC=$1; OUT=$2; shift 2
HERE="$(cd "$(dirname "$0")" && pwd)"
PY=${PYTHON:-python3}
"$PY" -c 'import sys; sys.exit(0 if sys.version_info >= (3, 8) else 1)' 2>/dev/null \
  || { echo "python3 (3.8 or newer) is needed"; exit 1; }
"$PY" -c 'import osmium, sys; sys.exit(0 if hasattr(osmium, "FileProcessor") else 1)' 2>/dev/null \
  || { echo "pyosmium 4 or newer is needed:  $PY -m pip install --user osmium"; exit 1; }
mkdir -p "$OUT" || exit 1
# Smallest first: a problem shows after a minute, not after an hour.
FILES=$(ls -Sr "$SRC"/*.osm.pbf 2>/dev/null)
[ -n "$FILES" ] || { echo "No *.osm.pbf in $SRC"; exit 1; }
EXTRA=""; [ -n "${NO_WALKS:-}" ] && EXTRA="--no-walks"
OK=0; BAD=""
for f in $FILES; do
  case "$f" in *.part) continue;; esac
  id=$(basename "$f" | sed -E 's/\.osm\.pbf$//; s/-(latest|[0-9]{6}|[0-9]{8})$//')
  if [ $# -gt 0 ]; then
    want=0; for r in "$@"; do [ "$r" = "$id" ] && want=1; done
    [ $want = 1 ] || continue
  fi
  echo "== $id  ($(du -h "$f" | cut -f1))  $(date +%H:%M:%S)"
  if "$PY" "$HERE/build_packs.py" --out "$OUT" $EXTRA "$f"; then OK=$((OK+1)); else BAD="$BAD $id"; fi
done
echo "Built: $OK.${BAD:+ Failed:$BAD (see $OUT/.work/<region>.log)}"
[ -z "$BAD" ]
