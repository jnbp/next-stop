#!/bin/bash
# Next Stop: UI-Rundgang der Uhr-App mit Handy (docs/ui-walkthrough.md, Teil "Watch", Schicht 2).
# Vorher beide Emulatoren starten und koppeln (Pairing Assistant von Android Studio). Der
# Handy-Emulator startet seine simulierte Live-Fahrt (Entwickler-Build mit TripSimulation), die Uhr
# muss sie zeigen. Fehlt die Simulation auf dem Handy, wird der Schritt übersprungen, nicht rot.
exec "$(cd "$(dirname "$0")" && pwd)/watch-walkthrough.command" --paired "$@"
