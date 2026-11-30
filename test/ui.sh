#!/usr/bin/env bash
# Small UI helpers for testing on the emulator: ./test/ui.sh tap "Text" | dump | text
ADB="${ADB:-$HOME/Android/Sdk/platform-tools/adb}"
dump() { $ADB shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; $ADB shell cat /sdcard/ui.xml; }
case "$1" in
  dump) dump ;;
  text) dump | grep -oE '(text|content-desc)="[^"]+"' | sed 's/^[a-z-]*="//;s/"$//' | grep -v '^$' ;;
  tap)
    xml=$(dump)
    b=$(echo "$xml" | python3 -c "
import sys,re
x=sys.stdin.read(); want=sys.argv[1]
for m in re.finditer(r'<node [^>]*>', x):
    n=m.group(0)
    t=re.search(r' text=\"([^\"]*)\"',n); d=re.search(r'content-desc=\"([^\"]*)\"',n)
    if (t and t.group(1)==want) or (d and d.group(1)==want) or (t and want.startswith('~') and want[1:].lower() in t.group(1).lower()):
        b=re.search(r'bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]\"',n).groups()
        print((int(b[0])+int(b[2]))//2,(int(b[1])+int(b[3]))//2); break
" "$2")
    [ -z "$b" ] && { echo "not found: $2"; exit 1; }
    $ADB shell input tap $b; echo "tapped $2 at $b" ;;
esac
