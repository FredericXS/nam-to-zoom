"""Compile two private, relocatable C674x objects. No ZD2 packaging or USB."""
import argparse
import json
import os
from pathlib import Path
import shutil
import struct
import subprocess
import sys

from nam2zoom.bank import ROOT, STOMPHACKS, TOOLCHAIN, WORDS_PER_MODEL
from nam2zoom.g1x_amp import prepare_amp
from nam2zoom.ir import load_ir


def compile_object(ti, directory, name, symbol):
    suffix = ".exe" if os.name == "nt" else ""
    compiler = ti / "bin" / ("cl6x" + suffix)
    nm = ti / "bin" / ("nm6x" + suffix)
    obj = name + ".obj"
    subprocess.run([compiler, "--c99", "--opt_level=3", "--silicon_version=6740",
                    "--abi=eabi", "--endian=little", "--object_format=elf",
                    "--symdebug:none", "--mem_model:const=data", "--mem_model:data=far_aggregates",
                    f"--include_path={ti / 'include'}", "-k", "-c", name + "_unit.c",
                    "--output_file=" + obj], cwd=directory, check=True)
    raw = (directory / obj).read_bytes()
    if raw[:6] != b"\x7fELF\x01\x01" or struct.unpack_from("<HH", raw, 16) != (1, 140):
        raise ValueError(f"Unexpected C6000 object format: {obj}")
    symbols = subprocess.check_output([nm, obj], cwd=directory, text=True).splitlines()
    entries = [line.split() for line in symbols]
    missing = [row[-1] for row in entries if len(row) == 3 and row[1] == "U"]
    if missing or not any(row[1:] == ["T", symbol] for row in entries):
        raise ValueError(f"Invalid exports or unresolved symbols for {obj}: {missing}")
    print(f"{obj} | {symbol} | ELF32 C6000 | no undefined symbols")


def build(bank, ir, output, ti, plan=None):
    import zd2_make_effect as sdk
    taps = load_ir(ir)
    spec = prepare_amp(bank, output, plan)
    cfg = sdk.load_manifest(spec)
    (output / "sh_params.h").write_text(sdk.gen_params_header(cfg), encoding="utf-8")
    raw = (output / "weights.f32").read_bytes()
    words = struct.unpack(f"<{WORDS_PER_MODEL}I", raw)
    (output / "amp_unit.c").write_text(
        '#include "amp.c"\nconst uint32_t N2ZBankWeights[PAIR_WEIGHTS] = {\n' +
        ",\n".join(f"0x{w:08x}u" for w in words) + "\n};\n", encoding="ascii")
    shutil.copyfile(ROOT / "dsp/g1x_four/cab.c", output / "cab.c")
    shutil.copyfile(ROOT / "dsp/standalone_ir/fir.h", output / "fir.h")
    (output / "cab_unit.c").write_text(
        f'#define G1X_CAB_TAPS {len(taps)}\n#include "cab.c"\n'
        'const float G1XCabCoefficients[G1X_CAB_TAPS] = {\n' +
        ",\n".join(f"{float(t):.9e}f" for t in taps) + "\n};\n", encoding="ascii")
    compile_object(ti, output, "amp", "Fx_SFX_" + cfg["sym"])
    compile_object(ti, output, "cab", "n2z_g1x_cab")
    report = {"target": "C6740", "type": "relocatable", "installation_enabled": False,
              "hardware_verified": False, "cab_taps": len(taps), "cab_history_bytes": 4 * len(taps),
              "amp_history_bytes": json.loads(spec.read_text())["g1x"]["history_bytes"]}
    (output / "objects.json").write_text(json.dumps(report, indent=2) + "\n", encoding="ascii")
    print("Offline objects only. No effect package or device write.")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("bank", type=Path)
    parser.add_argument("ir", type=Path, help="separate mono cabinet WAV")
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--plan", type=Path)
    parser.add_argument("--ti", type=Path, default=TOOLCHAIN)
    args = parser.parse_args()
    sys.path.insert(0, str(Path(os.environ.get("NAM2ZOOM_STOMPHACKS", STOMPHACKS)) / "tools"))
    build(args.bank, args.ir, args.output, args.ti.resolve(), args.plan)
