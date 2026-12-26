"""Prepare Android DSP executables with silent placeholder arrays only. No WAV input."""
import hashlib
from pathlib import Path
import struct
import sys
import zlib
from zipfile import ZipFile

HERE=Path(__file__).resolve().parent


def prepare(out):
    with ZipFile(HERE/'G1X-IR.pyz') as z:
        full=bytearray(z.read('1.bin'))
    if hashlib.sha256(full).hexdigest()!='3a459a32f7696da73c1161d6994d1656651a7e35a8c3a88d88e4201a202a57a5':
        raise ValueError('Unexpected stock synthetic template')
    full[3086:3086+6144]=bytes(6144)
    struct.pack_into('<I',full,8,zlib.crc32(full[12:-16])^0xffffffff)
    lite=(HERE/'g1x-ir-lite.bin').read_bytes()
    if (hashlib.sha256(lite).hexdigest()!='2313593728ee584eebdfe99087ffe19c3be126aa16900d367ea8ed22218ef97d'
            or lite[3078:3078+2048]!=bytes(2048)):
        raise ValueError('IR Lite must use the empty template')
    (out/'cab.bin').write_bytes(full)
    (out/'lite.bin').write_bytes(lite)


if __name__=='__main__':
    prepare(Path(sys.argv[1]))
