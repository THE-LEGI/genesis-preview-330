"""Structural checks on a real built APK, not a device test.

Usage: check-apk.py test|release APK BADGING
  test    debuggable emulator build: arm64-v8a and x86_64 native code
  release owner release: NOT debuggable, arm64-v8a only
"""
import sys, pathlib, zipfile, re
kind, apk, badging = sys.argv[1], pathlib.Path(sys.argv[2]), pathlib.Path(sys.argv[3])
if kind not in ('test', 'release'): raise SystemExit('Unknown APK kind')
abis = ('arm64-v8a', 'x86_64') if kind == 'test' else ('arm64-v8a',)
with zipfile.ZipFile(apk) as z:
    if z.testzip() is not None: raise ValueError('Corrupt APK member')
    names = set(z.namelist())
    needed = {'AndroidManifest.xml', 'classes.dex', 'assets/genesis_core.py'}
    for abi in abis: needed |= {f'lib/{abi}/libgenesis_native.so', f'lib/{abi}/libpython3.11.so'}
    if not needed <= names: raise ValueError(f'Missing APK entries: {needed-names}')
    if any(n.startswith('lib/') and not n.startswith(tuple(f'lib/{a}/' for a in abis)) for n in names): raise ValueError('Unexpected ABI')
    if not any(n.startswith('assets/chaquopy/') for n in names): raise ValueError('Missing Python assets')
    if any(n.startswith('assets/') and not n.startswith('assets/chaquopy/') and ('__pycache__' in n or n.endswith('.pyc')) for n in names): raise ValueError('Host bytecode cache packaged')
manifest = badging.read_text()
gradle=pathlib.Path('app/build.gradle').read_text()
version=re.search(r"(?m)^\s*versionName '([^']+)'$",gradle).group(1)
code=re.search(r"(?m)^\s*versionCode (\d+)$",gradle).group(1)
assert re.fullmatch(r'[1-9][0-9]{0,2}\.(0|[1-9][0-9]?)\.(0|[1-9][0-9]?)',version)
a,b,c=map(int,version.split('.'));assert int(code)==a*10000+b*100+c
if not re.search(r"^package: name='org\.genesis\.preview' versionCode='"+code+r"' versionName='"+re.escape(version)+r"'",manifest,re.M): raise ValueError('Unexpected APK identity')
if "sdkVersion:'24'" not in manifest or "targetSdkVersion:'35'" not in manifest: raise ValueError('Unexpected Android SDK versions')
debuggable = re.search(r'^application-debuggable', manifest, re.M) is not None
if kind == 'release' and debuggable: raise ValueError('Release APK must not be debuggable')
if kind == 'test' and not debuggable: raise ValueError('Emulator test APK must be debuggable for run-as fixtures')
print(f'{kind} APK layout, native libraries, debuggable={debuggable} and package identity checked.')
