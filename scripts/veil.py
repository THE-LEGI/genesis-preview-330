#!/usr/bin/env python3
"""Reads and writes the veiled strings used by Veil.java.

  python3 scripts/veil.py hide "some text"        -> hex for Veil.text("…")
  python3 scripts/veil.py hide-list "a" "b" "c"   -> hex for Veil.list("…")
  python3 scripts/veil.py show <hex>              -> the text
  python3 scripts/veil.py show-file <File.java>   -> the file with every veiled value shown in clear
"""
import re
import sys

KEY = b'GENESIS-veil-34'


def hide(text):
    data = text.encode('utf-8')
    return bytes(b ^ KEY[i % len(KEY)] for i, b in enumerate(data)).hex()


def show(value):
    data = bytes.fromhex(value)
    return bytes(b ^ KEY[i % len(KEY)] for i, b in enumerate(data)).decode('utf-8')


def main(argv):
    if len(argv) < 3:
        print(__doc__)
        return 2
    mode, rest = argv[1], argv[2:]
    if mode == 'hide':
        print(hide(rest[0]))
    elif mode == 'hide-list':
        print(hide('\n'.join(rest)))
    elif mode == 'show':
        print(show(rest[0]))
    elif mode == 'show-file':
        source = open(rest[0], encoding='utf-8').read()
        print(re.sub(r'Veil\.(text|list)\("([0-9a-f]*)"\)', lambda m: 'Veil.%s(%r)' % (m.group(1), show(m.group(2))), source))
    else:
        print(__doc__)
        return 2
    return 0


if __name__ == '__main__':
    sys.exit(main(sys.argv))
