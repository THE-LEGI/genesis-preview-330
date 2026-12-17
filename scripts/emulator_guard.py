#!/usr/bin/env python3
"""Emulator-only test guard.

The CI emulator image's own setup app (com.google.android.googlesdksetup) can show an
"isn't responding" dialog at any time. That system dialog takes input focus, so the test's
keystrokes and taps reach it instead of GENESIS. This closes such a dialog when it belongs to
another app. A GENESIS "isn't responding" dialog is never touched: that stays a test failure.
"""
import re, subprocess, sys, xml.etree.ElementTree as ET

ANR = re.compile(r"^(.+?) (?:isn't|is not) responding$")


def foreign_anr(root):
    """(app name, Close app node) for another app's not-responding dialog, else None."""
    name = None
    for n in root.iter('node'):
        m = ANR.match((n.get('text') or '').strip())
        if m:
            name = m.group(1)
    if not name or 'genesis' in name.casefold():
        return None
    for n in root.iter('node'):
        if (n.get('text') or '').strip().casefold() == 'close app' and re.fullmatch(r'\[\d+,\d+\]\[\d+,\d+\]', n.get('bounds', '')):
            return name, n
    return None


def close_foreign_anr(adb, root):
    """Taps Close app on another app's not-responding dialog. True if it did."""
    hit = foreign_anr(root)
    if not hit:
        return False
    name, node = hit
    x1, y1, x2, y2 = map(int, re.findall(r'\d+', node.get('bounds')))
    adb('shell', 'input', 'tap', str((x1 + x2) // 2), str((y1 + y2) // 2))
    print('Closed a not-responding dialog of another emulator app: ' + name[:80], flush=True)
    return True


if __name__ == '__main__':
    # Startup loop: check the screen dump it just saved.
    try:
        screen = ET.parse(sys.argv[1]).getroot()
    except (IndexError, OSError, ET.ParseError):
        sys.exit(0)
    try:
        close_foreign_anr(lambda *a: subprocess.check_output(['adb', *a], stderr=subprocess.STDOUT, timeout=30, text=True), screen)
    except subprocess.SubprocessError as e:
        print('Could not close a not-responding dialog: ' + type(e).__name__, flush=True)
