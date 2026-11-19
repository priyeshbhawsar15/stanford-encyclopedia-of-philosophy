#!/usr/bin/env python3
"""Prints a compact summary of Gradle JUnit XML results."""
import glob, re, sys
tot = fail = 0
for f in sorted(glob.glob('app/build/test-results/*/*.xml')):
    s = open(f).read()
    for m in re.finditer(r'<testcase name="([^"]+)" classname="([^"]+)"[^>]*?(/>|>(.*?)</testcase>)', s, re.S):
        tot += 1
        body = m.group(4) or ''
        if '<failure' in body or '<error' in body:
            fail += 1
            msg = re.search(r'message="([^"]*)"', body)
            print('FAIL', m.group(2).split('.')[-1], m.group(1), (msg.group(1) if msg else '')[:300])
        elif '<skipped' in body:
            print('SKIP', m.group(2).split('.')[-1], m.group(1))
print(f'{tot} tests, {fail} failed')
sys.exit(1 if fail else 0)
