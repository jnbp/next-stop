#!/usr/bin/env bash
# Runs ./gradlew with the given arguments up to 4 times, but tries again only when the build
# failed on a download (a plugin or library the repositories did not deliver this time), never
# on a real build error.
set -uo pipefail
attempts=4
for n in $(seq 1 "$attempts"); do
  log=$(mktemp)
  ./gradlew "$@" 2>&1 | tee "$log"
  status=${PIPESTATUS[0]}
  [ "$status" -eq 0 ] && { rm -f "$log"; exit 0; }
  if [ "$n" -lt "$attempts" ] && grep -qE "could not resolve|Could not resolve|Could not GET|Could not HEAD|was not found in any of the following sources|Connection reset|Read timed out|connect timed out|Remote host terminated|502 Bad Gateway|503 Service Unavailable" "$log"; then
    rm -f "$log"
    echo "::warning::Gradle failed on a download (attempt $n of $attempts); trying again in $((n * 20)) s"
    sleep $((n * 20))
    continue
  fi
  rm -f "$log"
  exit "$status"
done
