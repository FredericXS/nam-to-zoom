"""Reproduce stock.tsv from Zoom's public G1X FOUR catalogue and archives.
Run with an optional local directory containing AllZDL3.lst and the 148 ZIPs.
Only metadata goes into the app. Never commit the archives.
"""
import hashlib
import io
import json
import re
import sys
import zlib
from pathlib import Path
from urllib.request import urlopen
from zipfile import ZipFile

def read(name):
    if len(sys.argv) == 2:
        return (Path(sys.argv[1]) / name).read_bytes()
    prefix = 'https://www.zoom.co.jp/archive/ZDLM/'
    with urlopen(prefix + ('ZDLF3/' if name.endswith('.zip') else '') + name, timeout=30) as f:
        return f.read(1024 * 1024)

model, = [m for m in json.loads(read('AllZDL3.lst'))['models']
          if m['modelName'] == 'G1X FOUR' and m['modelId'] == '0x6E000D00']
rows = {}
for e in model['effects']:
    archive = e['fileName']
    assert re.fullmatch(r'[A-Z0-9_-]{1,8}\.zip', archive)
    file = archive[:-4]+'.ZD2'
    key = int(e['type'], 16)
    if key in rows:
        assert (file, e['version']) == rows[key][:2]
        continue
    with ZipFile(io.BytesIO(read(archive))) as z:
        assert z.namelist() == [file] and z.getinfo(file).file_size <= 65536
        d = z.read(file)
    assert d[:4] == b'ZDLF' and d[12] & 2 and d[96:100] == key.to_bytes(4,'little')
    assert d[89:93].decode() == e['version']
    assert zlib.crc32(d[12:-16]) ^ 0xffffffff == int.from_bytes(d[8:12], 'little')
    title = d[100:111].split(b'\0')[0].decode('ascii')
    assert title.isprintable() and title
    rows[key] = file, e['version'], str(len(d)), hashlib.sha256(d).hexdigest(), title
assert len(rows) == len({r[0] for r in rows.values()}) == 148
for key, row in sorted(rows.items()):
    print(f'{key:08x}', *row, sep='\t')
