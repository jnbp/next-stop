#!/bin/sh
# Runs the UI walkthrough (docs/ui-walkthrough.md) on the running phone emulator and says where
# its results are. Never on a real device or a watch unless ANDROID_SERIAL names one: the run
# removes the app from the device afterwards, and its data with it.
set -eu
cd "$(dirname "$0")/.."

# Gradle needs a JDK to start; the one of Android Studio where none is set.
STUDIO_JDK="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
if [ -z "${JAVA_HOME:-}" ] && [ -d "$STUDIO_JDK" ]; then
    export JAVA_HOME="$STUDIO_JDK"
fi

# adb of the SDK the project builds with.
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [ -z "$SDK" ] && [ -f local.properties ]; then
    SDK=$(sed -n 's/^sdk\.dir=//p' local.properties | tail -1)
fi
ADB="$SDK/platform-tools/adb"
[ -x "$ADB" ] || ADB=adb

# The first running emulator that is not a watch.
if [ -z "${ANDROID_SERIAL:-}" ]; then
    for serial in $("$ADB" devices | awk '$2 == "device" && $1 ~ /^emulator-/ { print $1 }'); do
        case "$("$ADB" -s "$serial" shell getprop ro.build.characteristics | tr -d '\r')" in
            *watch*) ;;
            *)
                ANDROID_SERIAL=$serial
                break
                ;;
        esac
    done
fi
if [ -z "${ANDROID_SERIAL:-}" ]; then
    echo "No running phone emulator found. Start one in the Device Manager of Android Studio and run this again."
    exit 1
fi
export ANDROID_SERIAL
echo "UI walkthrough on $ANDROID_SERIAL"

status=0
./gradlew :app:uiWalkthrough "$@" || status=$?
echo
echo "Results: $(pwd)/app/build/ui-walkthrough (report.md, report.json, screenshots)"
exit $status
