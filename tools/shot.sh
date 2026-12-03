#!/bin/bash
# Saves a screenshot of the phone to the given path (default: screen.png). Use sparingly:
# tools/ui.sh is enough to find and check text; screenshots are for how things look.
export MSYS_NO_PATHCONV=1
adb exec-out screencap -p > "${1:-screen.png}"
