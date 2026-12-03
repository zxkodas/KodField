#!/bin/bash
# Cuts or restores Kod Field's network access only. Airplane mode would also drop wireless adb.
# Unlike airplane mode, this doesn't fire Android's "network available" callback, so the app
# reconnects on its retry timers.
# Usage: tools/offline.sh on|off
export MSYS_NO_PATHCONV=1
case "$1" in
  on)
    adb shell cmd connectivity set-chain3-enabled true
    adb shell cmd connectivity set-package-networking-enabled false app.kod.field ;;
  off)
    adb shell cmd connectivity set-package-networking-enabled true app.kod.field
    adb shell cmd connectivity set-chain3-enabled false ;;
  *) echo "Usage: $0 on|off" >&2; exit 1 ;;
esac
