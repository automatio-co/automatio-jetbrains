#!/usr/bin/env bash
# Types and clicks in the real IDE on a virtual screen, and takes pictures.
set -u
mkdir -p pictures
shot() { import -window root "pictures/$1.png"; }
command_() { # opens Find Action and runs the first hit
  xdotool key --clearmodifiers ctrl+shift+a; sleep 3
  xdotool type --delay 40 "$1"; sleep 5
  shot "find-$2"
  xdotool key Return; sleep 4
}
for _ in $(seq 1 90); do
  xdotool search --name 'desk-notes' >/dev/null 2>&1 && break
  sleep 5
done
sleep 60; shot 1-open
xdotool search --name 'desk-notes' windowactivate --sync windowfocus windowsize 1400 860 windowmove 0 0; sleep 5
xdotool key Escape; sleep 1
command_ 'Set Automatio API Key' key
shot 2-key
xdotool type --delay 40 'test-key'; xdotool key Return; sleep 8
shot 3-key-saved
command_ 'Run Automatio Task' run
xdotool type --delay 20 'Compare the prices and heights of three standing desks'; sleep 2
shot 4-typed
xdotool key ctrl+Return; sleep 7
shot 5-working
sleep 16
shot 6-done
xdotool mousemove 1020 249 click --repeat 2 --delay 80 1; sleep 8
shot 7-result
