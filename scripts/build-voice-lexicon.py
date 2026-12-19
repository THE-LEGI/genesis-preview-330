#!/usr/bin/env python3
"""Builds app/src/main/assets/voice/lexicon.tsv from the two pronunciation dictionaries of the
Misaki project (hexgrad/misaki, Apache-2.0): us_gold.json and us_silver.json.

Only needed when the dictionaries change; the built file is kept in the repository.
Usage: python3 scripts/build-voice-lexicon.py <us_gold.json> <us_silver.json>

Line format (sorted by the UTF-8 bytes of the word, so the app can search it without loading a map):
    word <TAB> G|S <TAB> sounds            one pronunciation
    word <TAB> G <TAB> DEFAULT=..;VERB=..  several, chosen by the role of the word in the sentence
"""
import json, sys, os

def value(v):
    if isinstance(v, str):
        return v
    return ';'.join('%s=%s' % (k, p) for k, p in sorted(v.items()) if p is not None)

def main():
    gold = json.load(open(sys.argv[1], encoding='utf-8'))
    silver = json.load(open(sys.argv[2], encoding='utf-8'))
    rows = {}
    for src, flag in ((silver, 'S'), (gold, 'G')):
        for k, v in src.items():
            if not k or '\t' in k or '\n' in k:
                continue
            text = value(v)
            if not text or '\t' in text or '\n' in text:
                continue
            rows[k] = flag + '\t' + text
    out = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'app', 'src', 'main', 'assets', 'voice', 'lexicon.tsv')
    with open(out, 'wb') as f:
        for k in sorted(rows, key=lambda s: s.encode('utf-8')):
            f.write((k + '\t' + rows[k] + '\n').encode('utf-8'))
    print(len(rows), 'words ->', os.path.normpath(out))

if __name__ == '__main__':
    main()
