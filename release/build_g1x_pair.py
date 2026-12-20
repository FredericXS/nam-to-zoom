"""Build a Windows zipapp from synthetic inputs only. No personal capture or snapshot."""
from pathlib import Path
import io
import json
import os
import struct
import sys
from tempfile import TemporaryDirectory
from zipfile import ZipFile, ZipInfo, ZIP_DEFLATED

HERE = Path(__file__).resolve().parent
TOOLS = HERE.parent / "tools"
sys.path.insert(0, str(TOOLS))
from build_g1x_pair import sources, compile_module, STOMPHACKS, TOOLCHAIN
from nam2zoom.g1x import TEMPLATE, LABELS, WEIGHTS
from nam2zoom.g1x_pair import module, require
from zd2 import compute_checksum, parse_zd2_bytes


def build(destination, root):
    import numpy as np
    import soundfile as sf
    from elftools.elf.elffile import ELFFile
    data = bytearray(TEMPLATE.read_bytes())
    data[WEIGHTS:WEIGHTS+659*4] = bytes(658*4) + struct.pack("<f", 1)
    struct.pack_into("8s8s", data, LABELS, b"MODEL", b"EMPTY")
    struct.pack_into("<I", data, 8, compute_checksum(data))
    bank = root / "N2ZBANK.ZD2"
    bank.write_bytes(data)
    bank.with_suffix(".ZIC").write_bytes(TEMPLATE.with_name("N2ZBANK.ZIC").read_bytes())
    wave = root / "test.wav"
    noise = np.random.default_rng(4).normal(0, .04, 1536)
    taps = (np.exp(-np.arange(1536)/210.) * noise).astype("f")
    taps[0] = .7
    sf.write(wave, taps, 44100, subtype="FLOAT")
    sdk = Path(os.environ.get("NAM2ZOOM_STOMPHACKS", STOMPHACKS))
    ti = Path(os.environ.get("G1X_TI_CGT", TOOLCHAIN))
    assets = {"__main__.py": (TOOLS / "g1x_offline.py").read_bytes()}
    for f in ("g1x", "devices", "g1x_pair"):
        key = f"nam2zoom/{f}.py"
        assets[key] = (TOOLS / key).read_bytes()
    layout = []
    for index, spec in enumerate(sources(bank, wave, root / "build")):
        compile_module(spec, sdk, ti)
        raw, stats = module(spec)
        z = parse_zd2_bytes(raw)
        elf = ELFFile(io.BytesIO(z.data_chunk.data))
        const = elf.get_section_by_name(".const")
        start = z.data_chunk.offset + 8 + const["sh_offset"]
        symbol = "N2ZBankWeights" if index == 0 else "G1XCabCoefficients"
        offset = start + elf.get_section_by_name(".dynsym").get_symbol_by_name(symbol)[0]["st_value"] - const["sh_addr"]
        if index == 0:
            require(raw[offset:offset+659*4] == data[WEIGHTS:WEIGHTS+659*4], "Bank template mismatch")
        else:
            require(raw[offset:offset+1536*4] == taps.astype("<f4").tobytes(), "IR template mismatch")
        assets[f"{index}.bin"] = raw
        layout.append(dict(offset=offset, display=start+56, stats=stats))
    assets["layout.json"] = json.dumps(layout, sort_keys=True).encode("ascii")
    with ZipFile(destination, "w") as archive:
        for key, raw in assets.items():
            info = ZipInfo(key)
            info.create_system = 3
            info.external_attr = 0o100644 << 16
            archive.writestr(info, raw, compress_type=ZIP_DEFLATED, compresslevel=9)


if __name__ == "__main__":
    with TemporaryDirectory() as tmp:
        build(HERE / "G1X-Offline.pyz", Path(tmp))
