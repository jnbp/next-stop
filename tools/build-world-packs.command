#!/bin/bash
# Next Stop: baut die Stationspakete aller Länder, für die Transitous Fahrpläne hat
# (Liste: tools/world-packs.tsv), auf diesem Mac. Doppelklick im Finder genügt.
#
#   Ergebnis:  ../next-stop-analysis/packs-world/ neben dem Repository  (*.gz und manifest.json)
#   Protokoll: ../next-stop-analysis/packs-world/build-world.log
#
# Lädt einen Geofabrik-Auszug nach dem anderen, baut daraus die Pakete und löscht ihn wieder
# (höchstens etwa 6 GB auf einmal). Abbrechen mit Ctrl-C oder Fenster schließen; beim nächsten
# Start geht es dort weiter, Fertiges wird übersprungen. Es wird nichts hochgeladen.
# Braucht kein Homebrew: fehlt Python 3, lädt das Skript ein eigenes (python-build-standalone)
# in den Ordner .tools des Ergebnisordners, dazu pyosmium in eine eigene Umgebung (venv).
#
# Im Terminal geht auch:  tools/build-world-packs.command --only luxembourg --estimate
#   WORLD_PACKS_OUT=/anderer/ordner  tools/build-world-packs.command
#   tools/build-world-packs.command --local-osm ../next-stop-analysis/osm
set -u
HERE="$(cd "$(dirname "$0")" && pwd)"
# Default: next-stop-analysis/packs-world beside the repository (in the folder that holds it).
OUT="${WORLD_PACKS_OUT:-$(dirname "$(dirname "$HERE")")/next-stop-analysis/packs-world}"
TOOLS_DIR="$OUT/.tools"
PBS_TAG="20241016"
PBS_VERSION="3.12.7"

say() { printf '%s\n' "$*"; }
fail() { say ""; say "FEHLER: $*"; say ""; say "Das Fenster kann geschlossen werden."; exit 1; }

say "Next Stop · Stationspakete für die ganze Welt"
say "Ergebnis: $OUT"
say ""
mkdir -p "$TOOLS_DIR" || fail "Kann $TOOLS_DIR nicht anlegen."
command -v curl >/dev/null 2>&1 || fail "curl fehlt (gehört eigentlich zu macOS)."

python_ok() {  # $1: a python; true when it is 3.8 or newer and has venv
  "$1" -c 'import sys, venv; sys.exit(0 if sys.version_info >= (3, 8) else 1)' >/dev/null 2>&1
}

find_python() {
  local c
  for c in "${PYTHON:-}" "$TOOLS_DIR/python/bin/python3" python3.13 python3.12 python3.11 python3.10 python3.9 \
           /Library/Frameworks/Python.framework/Versions/Current/bin/python3 /usr/local/bin/python3 /opt/homebrew/bin/python3; do
    [ -n "$c" ] || continue
    c="$(command -v "$c" 2>/dev/null || true)"
    [ -n "$c" ] && python_ok "$c" && { echo "$c"; return 0; }
  done
  # Apple's /usr/bin/python3 only where the command line tools are there (else it asks to install them).
  if xcode-select -p >/dev/null 2>&1 && python_ok /usr/bin/python3; then echo /usr/bin/python3; return 0; fi
  return 1
}

install_python() {  # a standalone CPython into $TOOLS_DIR/python, checked against its .sha256
  local arch name url tmp want have
  case "$(uname -m)" in
    arm64) arch=aarch64 ;;
    x86_64) arch=x86_64 ;;
    *) fail "Unbekannter Prozessor $(uname -m)." ;;
  esac
  name="cpython-${PBS_VERSION}+${PBS_TAG}-${arch}-apple-darwin-install_only.tar.gz"
  url="https://github.com/astral-sh/python-build-standalone/releases/download/${PBS_TAG}/${name}"
  tmp="$TOOLS_DIR/$name"
  say "Python 3 fehlt: lade Python ${PBS_VERSION} (etwa 17 MB) von python-build-standalone ..."
  curl -fL --retry 3 -C - -o "$tmp" "$url" || fail "Python konnte nicht geladen werden ($url)."
  want="$(curl -fsSL --retry 3 "$url.sha256" | awk '{print $1}')"
  have="$(shasum -a 256 "$tmp" | awk '{print $1}')"
  [ -n "$want" ] && [ "$want" = "$have" ] || { rm -f "$tmp"; fail "Prüfsumme von Python passt nicht."; }
  rm -rf "$TOOLS_DIR/python" && tar -xzf "$tmp" -C "$TOOLS_DIR" && rm -f "$tmp" || fail "Python konnte nicht entpackt werden."
}

PY="$(find_python)" || { install_python; PY="$(find_python)" || fail "Python 3 lässt sich nicht starten."; }
say "Python: $PY ($("$PY" -c 'import sys; print(sys.version.split()[0])'))"

VENV="$TOOLS_DIR/venv"
has_osmium() { "$VENV/bin/python" -c 'import osmium, sys; sys.exit(0 if hasattr(osmium, "FileProcessor") else 1)' >/dev/null 2>&1; }
if ! has_osmium; then
  say "Richte pyosmium ein (einmalig, etwa 1 Minute) ..."
  rm -rf "$VENV"
  "$PY" -m venv "$VENV" || fail "Konnte keine Python-Umgebung anlegen."
  "$VENV/bin/python" -m pip install --quiet --upgrade pip >/dev/null 2>&1
  "$VENV/bin/python" -m pip install --quiet "osmium>=4" || fail "pyosmium ließ sich nicht installieren (siehe oben)."
  has_osmium || fail "pyosmium ist installiert, lässt sich aber nicht laden."
fi
say ""

# Keep the Mac awake while it builds (caffeinate is part of macOS; the screen may still go dark).
RUN=("$VENV/bin/python" "$HERE/build_world_packs.py" --out "$OUT" "$@")
command -v caffeinate >/dev/null 2>&1 && RUN=(caffeinate -i "${RUN[@]}")
"${RUN[@]}"
CODE=$?
say ""
if [ $CODE = 0 ]; then
  say "Fertig. Das Fenster kann geschlossen werden."
else
  say "Nicht alles hat geklappt (siehe oben und build-world.log). Einfach noch einmal starten."
fi
exit $CODE
