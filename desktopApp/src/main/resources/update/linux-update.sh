#!/bin/sh
# Starts the installed MediaSync again once the package has been installed and MediaSync has quit.
# Started by MediaSync's in-app update (docs/adr/0011-in-app-updates.md). Arguments, in this order:
#   PID of the MediaSync that is quitting, its launcher.
# Paths are arguments only, never part of this script's text.

pid=$1
launcher=$2

waited=0
while kill -0 "$pid" 2>/dev/null; do
  if [ "$waited" -ge 60 ]; then
    echo "MediaSync ($pid) is still running after 60 s: not started again"
    exit 1
  fi
  sleep 1
  waited=$((waited + 1))
done

nohup "$launcher" >/dev/null 2>&1 &
