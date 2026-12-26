"""Build and audit two experimental FOUR modules offline. No transport or index writer."""
import argparse
from pathlib import Path
import json
import os
import shutil
import subprocess
import sys

from nam2zoom.bank import ROOT, STOMPHACKS, TOOLCHAIN
from nam2zoom.g1x_amp import prepare_amp
from nam2zoom.g1x_pair import CAB_ID, finish
from nam2zoom.ir import load_ir


def sources(bank, ir, folder, plan=None):
    folder.mkdir(mode=0o700, parents=True)
    (folder / ".gitignore").write_text("*\n", encoding="ascii")
    taps = load_ir(ir)
    amp = prepare_amp(bank, folder / "amp", plan)
    model = json.loads(amp.read_text())
    # Keep internal ELF symbol names independent of the private capture.
    model["g1x"]["display"] = model["name"]
    model.update(name="NAM MODEL", pic_geometry=[23, 30], kernel_cflags=["--keep_asm"])
    amp.write_text(json.dumps(model, indent=2), encoding="ascii")
    return amp, cabinet(folder / "cab", taps)


def cabinet(cab, taps, lite=False):
    cab.mkdir()
    (cab / "ir.f32").write_bytes(taps.astype("<f4").tobytes())
    shutil.copyfile(ROOT / "dsp/g1x_four/cab.c", cab / "cab.c")
    shutil.copyfile(ROOT / "dsp/standalone_ir/fir.h", cab / "fir.h")
    (cab / "kernel.c").write_text(
        '#include "sh_params.h"\n'
        '#if SH_PARAM_LEVEL != 3 || SH_COEFF_BYPASS != 0 || SH_FRAMES != 16 || SH_CH_B_OFFSET != 16 || SH_CTX_EFF != 1 || SH_STATE_GUARD_WORD != 32 || SH_STATE_GUARD != 0x57464731u\n'
        '#error Cabinet interface mismatch\n#endif\n'
        '#define n2z_g1x_cab SH_AUDIO_FN\n'
        f'#define G1X_CAB_TAPS {len(taps)}\n#include "cab.c"\n', encoding="ascii")
    spec = dict(name="IR CAB", filename="N2ZCAB", id=f"{CAB_ID:08x}", version="0.01",
                allow_any_id=True, scaffold="cleanroom", kernel_section="text",
                state_bytes=128, pic_geometry=[24, 32], kernel="kernel.c",
                description="Mono IR cabinet. Level 50 is unity. Experimental.",
                opt_level=3, opt_for_space=None, allow_stack=True, kernel_cflags=["--keep_asm"],
                dspload=120, const_blob=dict(symbol="G1XCabCoefficients", words=len(taps), init="ir.f32"),
                params=[dict(name="Level", slot=3, max=100, default=50)])
    if lite:
        from nam2zoom.g1x_pair import LITE_ID, LITE_NAME
        if len(taps)!=512:
            raise ValueError("IR Lite requires exactly 512 taps")
        spec.update(name="IR Lite", filename=Path(LITE_NAME).stem, id=f"{LITE_ID:08x}",
                    description="Mono IR 512. Level 50 is unity. Experimental.", dspload=48)
    manifest = cab / "cab-source.json"
    manifest.write_text(json.dumps(spec, indent=2), encoding="ascii")
    return manifest


def compile_module(manifest, sdk, ti):
    env = dict(os.environ, ZOOM_TI_CGT=str(ti.resolve()))
    env.pop("PYTHONOPTIMIZE", None)  # SDK verification uses assertions
    with (manifest.parent / "compiler.log").open("w", encoding="utf-8") as log:
        subprocess.run([sys.executable, sdk / "tools/zd2_make_effect.py", manifest],
                       env=env, stdout=log, stderr=subprocess.STDOUT, check=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("bank", type=Path)
    parser.add_argument("ir", type=Path)
    parser.add_argument("--output", required=True, type=Path)
    parser.add_argument("--ti", type=Path, default=TOOLCHAIN)
    parser.add_argument("--plan", type=Path)
    parser.add_argument("--catalogue", type=Path, required=True)
    parser.add_argument("--free", required=True, type=int)
    args = parser.parse_args()
    sdk = Path(os.environ.get("NAM2ZOOM_STOMPHACKS", STOMPHACKS))
    manifests = sources(args.bank, args.ir, args.output, args.plan)
    for manifest in manifests:
        compile_module(manifest, sdk, args.ti)
    finish(manifests, args.catalogue.read_bytes(), args.free)
