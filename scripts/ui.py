#!/usr/bin/env python3
"""Tiny emulator driver: tap/find views by text or content-description via uiautomator.

  ui.py tap "Search"            tap first node whose text/desc equals (or contains, with ~) the label
  ui.py tap "~Random"           substring match
  ui.py find "Library"          print bounds
  ui.py dump                    list visible labels
  ui.py text "hello"            type text
  ui.py key ENTER|BACK
  ui.py shot name               screenshot to $SHOTS/name.png
  ui.py swipe up|down [n]
"""
import os, re, subprocess, sys, time, xml.etree.ElementTree as ET
ADB = os.path.expanduser('~/Android/Sdk/platform-tools/adb')
SHOTS = os.environ.get('SHOTS', '/tmp/shots')

def adb(*a, out=False):
    r = subprocess.run([ADB, *a], capture_output=True)
    return r.stdout if out else None

def nodes():
    for _ in range(3):
        adb('shell', 'uiautomator', 'dump', '/sdcard/ui.xml')
        x = adb('exec-out', 'cat', '/sdcard/ui.xml', out=True)
        try:
            root = ET.fromstring(x)
            break
        except ET.ParseError:
            time.sleep(0.5)
    else:
        return []
    out = []
    for n in root.iter('node'):
        label = n.get('text') or n.get('content-desc') or ''
        b = re.findall(r'\d+', n.get('bounds', ''))
        if label and len(b) == 4:
            x1, y1, x2, y2 = map(int, b)
            out.append((label, (x1 + x2) // 2, (y1 + y2) // 2, (x1, y1, x2, y2)))
    return out

def find(label, nth=0):
    sub = label.startswith('~')
    key = label[1:] if sub else label
    hits = [n for n in nodes() if (key.lower() in n[0].lower() if sub else n[0] == key)]
    return hits[nth] if len(hits) > nth else None

cmd = sys.argv[1]
if cmd == 'tap':
    nth = int(sys.argv[3]) if len(sys.argv) > 3 else 0
    n = None
    for _ in range(6):
        n = find(sys.argv[2], nth)
        if n: break
        time.sleep(0.7)
    if not n: print('NOT FOUND', sys.argv[2]); sys.exit(1)
    adb('shell', 'input', 'tap', str(n[1]), str(n[2])); print('tapped', n[0][:60], n[1], n[2])
elif cmd == 'find':
    n = find(sys.argv[2]); print(n if n else 'NOT FOUND')
elif cmd == 'dump':
    for n in nodes(): print(repr(n[0][:70]), n[3])
elif cmd == 'text':
    adb('shell', 'input', 'text', sys.argv[2].replace(' ', '%s'))
elif cmd == 'key':
    adb('shell', 'input', 'keyevent', 'KEYCODE_' + sys.argv[2])
elif cmd == 'shot':
    os.makedirs(SHOTS, exist_ok=True)
    open(os.path.join(SHOTS, sys.argv[2] + '.png'), 'wb').write(adb('exec-out', 'screencap', '-p', out=True))
elif cmd == 'swipe':
    n = int(sys.argv[3]) if len(sys.argv) > 3 else 1
    size = adb('shell', 'wm', 'size', out=True).decode()
    w, h = map(int, re.findall(r'(\d+)x(\d+)', size)[-1])
    for _ in range(n):
        if sys.argv[2] == 'up': adb('shell', 'input', 'swipe', str(w//2), str(int(h*.75)), str(w//2), str(int(h*.25)), '250')
        else: adb('shell', 'input', 'swipe', str(w//2), str(int(h*.3)), str(w//2), str(int(h*.8)), '250')
