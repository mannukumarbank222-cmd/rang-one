#!/usr/bin/env python3
"""Tiny UI driver for the emulator: python3 ci/ui.py tap REGEX [timeout_s] | has REGEX [timeout_s] | dump FILE
Matches the regex (case-insensitive, full text) against node text / content-desc from `uiautomator dump`."""
import re, subprocess, sys, time

def dump():
    for _ in range(3):
        subprocess.run(["adb", "shell", "uiautomator", "dump", "/sdcard/ui.xml"], capture_output=True, timeout=40)
        r = subprocess.run(["adb", "shell", "cat", "/sdcard/ui.xml"], capture_output=True, timeout=20)
        s = r.stdout.decode("utf8", "replace")
        if "<hierarchy" in s:
            return s
        time.sleep(1)
    return ""

def find(rx, s):
    p = re.compile(rx, re.I | re.S)
    for m in re.finditer(r'<node [^>]*>', s):
        n = m.group(0)
        t = re.search(r' text="([^"]*)"', n)
        d = re.search(r' content-desc="([^"]*)"', n)
        b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', n)
        for v in (t.group(1) if t else "", d.group(1) if d else ""):
            v = v.replace("&#10;", "\n").replace("&amp;", "&").replace("&quot;", '"')
            if v and p.fullmatch(v) and b:
                x1, y1, x2, y2 = map(int, b.groups())
                return (x1 + x2) // 2, (y1 + y2) // 2, v
    return None

def main():
    cmd, arg = sys.argv[1], sys.argv[2]
    to = float(sys.argv[3]) if len(sys.argv) > 3 else 20
    if cmd == "dump":
        open(arg, "w").write(dump()); return 0
    end = time.time() + to
    while True:
        s = dump()
        f = find(arg, s)
        if f:
            if cmd == "tap":
                subprocess.run(["adb", "shell", "input", "tap", str(f[0]), str(f[1])])
            print("%s ok: %r at %d,%d" % (cmd, f[2], f[0], f[1]))
            return 0
        if time.time() > end:
            texts = re.findall(r' text="([^"]+)"', s)
            print("%s FAILED for %r; visible: %s" % (cmd, arg, texts[:40]))
            return 1
        time.sleep(1.5)

sys.exit(main())
