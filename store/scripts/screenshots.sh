#!/usr/bin/env bash
# Takes the Play listing's phone screenshots on a connected phone, and writes them to
# store/screenshots/en-US/1.png to 4.png. store/README.md says what each one shows and what this does
# to the phone, which it puts back the way it was when it exits.
set -euo pipefail

here=$(cd "$(dirname "$0")" && pwd)
root=$(cd "$here/../.." && pwd)
out=${OUT:-$root/store/screenshots/en-US}
pkg=com.banasiak.android.simplenews.screenshots
apk=$root/build/screenshots/app/outputs/apk/release/app-release.apk

say() { echo "== $*" >&2; }
die() { echo "error: $*" >&2; exit 1; }
ui() { python3 -I "$here/ui.py" "$@"; }

command -v adb >/dev/null || die "adb isn't on the PATH"
command -v magick >/dev/null || die "ImageMagick's magick isn't on the PATH"
[ "$(adb get-state 2>/dev/null)" = device ] || die "no phone, or more than one: set ANDROID_SERIAL"

# --- put the phone back on the way out, however this ends --------------------------------------

work=$(mktemp -d)
night=$(adb shell cmd uimode night | awk '{print $3}')
demo_allowed=$(adb shell settings get global sysui_demo_allowed)
demo_on=$(adb shell settings get global sysui_tuner_demo_on)

restore_setting() { # name, then the value read before: "null" means it was never set
  if [ "$2" = "null" ]; then adb shell settings delete global "$1" >/dev/null
  else adb shell settings put global "$1" "$2"; fi
}

restore() {
  set +e
  say "putting the phone back"
  adb shell am broadcast -a com.android.systemui.demo -e command exit >/dev/null 2>&1
  restore_setting sysui_tuner_demo_on "$demo_on"
  restore_setting sysui_demo_allowed "$demo_allowed"
  case $night in yes | no | auto) adb shell cmd uimode night "$night" >/dev/null ;; esac
  adb uninstall "$pkg" >/dev/null 2>&1
  rm -rf "$work"
}
trap restore EXIT

# --- build and install the screenshot copy ------------------------------------------------------

say "building the screenshot copy"
(cd "$root" && ./gradlew -q -I "$here/screenshots.init.gradle" :app:assembleRelease)
adb uninstall "$pkg" >/dev/null 2>&1 || true
timeout -k 5 120 adb install "$apk" >/dev/null

# --- set the phone up ---------------------------------------------------------------------------

say "setting the phone up"
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
adb shell cmd uimode night yes >/dev/null
# System UI demo mode, the same two settings as Developer options' "Enable demo mode" and "Show
# demo mode"
adb shell settings put global sysui_demo_allowed 1
adb shell settings put global sysui_tuner_demo_on 1
demo() { adb shell am broadcast -a com.android.systemui.demo -e command "$@" >/dev/null; }
# the clock agrees with the times on the articles. The copy dates them relative to now, or to
# 10:30 AM once it's later than that (SHOT_TIME in DemoDates). Sent again before every shot, so a
# real battery update can't replace the demo one
demo_state() {
  local hhmm
  hhmm=$(adb shell date +%H%M | tr -d '\r')
  [ "$((10#$hhmm))" -gt 1030 ] && hhmm=1030
  demo clock -e hhmm "$hhmm"
  demo network -e wifi show -e level 4 -e fully true
  # defender is off too, or a phone held at 80% on a charger shows a green battery and a shield
  demo battery -e level 100 -e plugged false -e defender false
  demo notifications -e visible false
  demo status -e volume hide -e bluetooth hide -e location hide -e alarm hide -e zen hide -e mute hide \
    -e speakerphone hide -e sync hide -e cast hide -e hotspot hide -e managed_profile hide
}
demo enter

mkdir -p "$out"
shot() { # number
  demo_state
  sleep 1.5
  adb exec-out screencap -p > "$work/$1.png"
  # Play wants a 24-bit PNG with no alpha channel
  magick "$work/$1.png" -strip -alpha off "PNG24:$out/$1.png"
  say "took $1.png"
}

# --- the screens --------------------------------------------------------------------------------

adb shell am start -W -n "$pkg/com.banasiak.android.simplenews.MainActivity" >/dev/null
ui wait Yesterday 60
shot 1

# a short drag, so the header collapses and shows the hour
adb shell input swipe 540 1900 540 900 600
sleep 1
shot 2

# back to the top, where the header and its Settings button are
adb shell input swipe 540 700 540 2000 300
adb shell input swipe 540 700 540 2000 300
ui wait Settings
ui tap Settings
ui wait Feeds
# a short drag, so the About card and its Release badge fit below the Reading group
adb shell input swipe 540 1800 540 1550 800
sleep 1
shot 4
adb shell input swipe 540 700 540 2000 300
ui wait Feeds
ui tap Feeds
ui wait "Cesspool of Knowledge"
shot 3
