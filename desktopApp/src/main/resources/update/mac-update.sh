#!/bin/sh
# Replaces the installed MediaSync.app with the downloaded copy once MediaSync has quit, then opens it.
# Started by MediaSync's in-app update (docs/adr/0011-in-app-updates.md). Arguments, in this order:
#   PID of the MediaSync that is quitting, the installed app, the downloaded app, the staging folder.
# Paths are arguments only, never part of this script's text, so spaces and quotes in them are safe.

pid=$1
app=$2
new=$3
staging=$4
previous="$staging/previous.app"

waited=0
while kill -0 "$pid" 2>/dev/null; do
  if [ "$waited" -ge 60 ]; then
    echo "MediaSync ($pid) is still running after 60 s: the update is not installed"
    rm -rf "$staging"
    exit 1
  fi
  sleep 1
  waited=$((waited + 1))
done

keep_staging=
if mv "$app" "$previous"; then
  if mv "$new" "$app"; then
    echo "updated $app"
  else
    echo "the new app could not be put in place: the previous one comes back"
    if ! mv "$previous" "$app"; then
      # The previous app exists only in the staging folder now: it must stay there.
      echo "the previous app could not be restored: it is still in $staging, keep it"
      keep_staging=1
    fi
  fi
else
  echo "the installed app could not be moved aside: nothing changed"
fi

if [ -z "$keep_staging" ]; then
  open "$app"
  rm -rf "$staging"
fi
