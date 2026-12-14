#!/bin/bash
# Next Stop: die Bilder von Liste, Optionen, Sonnenseite, Einsteigen und Wegekarte nachholen (rv180). Doppelklick genügt.
exec "$(cd "$(dirname "$0")" && pwd)/store-shots.command" --features
