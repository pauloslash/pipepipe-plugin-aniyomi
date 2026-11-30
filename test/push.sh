#!/usr/bin/env bash
# Dev only: replaces the installed package of a debug build with the freshly built one and restarts.
A="${ADB:-$HOME/Android/Sdk/platform-tools/adb}"; P=InfinityLoop1309.NewPipeEnhanced.debug
cd "$(dirname "$0")/.."
ppp=$(ls -t build/repo/*.ppp | head -1); [ -n "$ppp" ] || { echo "no package"; exit 1; }
name=$($A shell run-as $P ls files/plugins | tr -d '\r' | grep aniyomi | head -1)
$A push "$ppp" /data/local/tmp/a.ppp >/dev/null
$A shell run-as $P sh -c "'chmod 600 files/plugins/$name; cat /data/local/tmp/a.ppp > files/plugins/$name'"
$A shell am force-stop $P
$A shell monkey -p $P -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1
echo "pushed $ppp as $name"
