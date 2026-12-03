#!/bin/bash
# Lists the texts on the phone's screen with the point to tap for each: "x,y | text".
# Much cheaper to read than a screenshot. Set ANDROID_SERIAL first when adb lists the phone twice.
# Usage: tools/ui.sh            then: adb shell input tap x y
export MSYS_NO_PATHCONV=1
adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
adb exec-out cat /sdcard/ui.xml | grep -oE '<node [^>]*>' | while read -r node; do
  text=$(echo "$node" | grep -oE ' text="[^"]*"' | sed 's/ text="//;s/"$//')
  desc=$(echo "$node" | grep -oE 'content-desc="[^"]*"' | sed 's/content-desc="//;s/"$//')
  [ -z "$text$desc" ] && continue
  set -- $(echo "$node" | grep -oE 'bounds="[^"]*"' | grep -oE '[0-9]+')
  echo "$(( ($1 + $3) / 2 )),$(( ($2 + $4) / 2 )) | $text $desc"
done
