"""Prepare a private four-control source tree. No MIDI connection or ZD2 output."""
from hashlib import sha256
import json
from pathlib import Path
import shutil
from zipfile import BadZipFile, ZipFile

from .bank import KERNEL, ROOT, WORDS_PER_MODEL
from .compact import pair_history_bytes
from .deploy import BANK_ID, BANK_NAME
from .g1x import WEIGHTS, _preview, _catalogue_plan

PARAMS = (("Input", 3), ("Bass", 5), ("Treb", 6), ("Vol", 7))


def verify_plan(path, candidate, report):
    """Check the saved plan without extracting any files or trusting paths in it."""
    if path.stat().st_size > 256 * 1024:
        raise ValueError("Oversized G1X plan")
    try:
        with ZipFile(path) as archive:
            names = archive.namelist()
            if len(names) != len(set(names)) or any(i.file_size > 32768 for i in archive.infolist()):
                raise ValueError("Ambiguous or oversized G1X plan entry")
            info = json.loads(archive.read("plan.json"))
            before = archive.read("original/index.bin")
            after = archive.read("simulation/index.bin")
            preview = archive.read("simulation/bank.bin")
    except (BadZipFile, KeyError, NotImplementedError, RuntimeError) as exc:
        raise ValueError("Invalid G1X plan") from exc
    expected = {
        "format": "nam2zoom.g1x-plan.v1", "device": report["device"], "firmware": report["firmware"],
        "model": report["labels"][0], "source_sha256": report["sha256"],
        "bank_preview_sha256": report["preview_sha256"],
        "initial_index_sha256": sha256(before).hexdigest(), "planned_index_sha256": sha256(after).hexdigest(),
        "effect": BANK_NAME, "effect_id": hex(BANK_ID),
        "rollback": {"simulated_only": True, "expected_index_sha256": sha256(after).hexdigest(),
                     "remove_only": BANK_NAME, "restored_index_sha256": sha256(before).hexdigest(),
                     "refuse_if_changed": True},
    }
    if (not isinstance(info, dict) or any(info.get(k) != v for k, v in expected.items())
            or info.get("installation_enabled") is not False or info.get("hardware_writes") != 0
            or candidate.data != preview or _catalogue_plan(before)[0] != after):
        raise ValueError("Plan does not match this bank and catalogue")
    return expected["initial_index_sha256"]


def prepare_amp(bank: Path, output: Path, plan: Path | None = None):
    if output.exists():
        raise FileExistsError(f"Choose a new private source folder: {output}")
    candidate, report = _preview(bank)
    # WEIGHTS refers to the validated source, before the BMP changes the file size.
    raw = bank.read_bytes()
    if sha256(raw).hexdigest() != report["sha256"]:
        raise ValueError("Input changed during preparation")
    weights = raw[WEIGHTS:WEIGHTS + 4 * WORDS_PER_MODEL]
    label = report["labels"][0]
    index = verify_plan(plan, candidate, report) if plan else None
    spec = {
        "name": "NAM " + label, "filename": Path(BANK_NAME).stem,
        "id": f"{BANK_ID:08x}", "version": "0.01", "allow_any_id": True,
        "description": "Single Compact amp. Cabinet is a separate effect.",
        "kernel": "amp.c", "kernel_section": "text", "scaffold": "cleanroom",
        "state_bytes": 128, "opt_level": 3, "opt_for_space": None, "allow_stack": True,
        "dspload": report["dsp_reserved"],
        "const_blob": {"symbol": "N2ZBankWeights", "words": WORDS_PER_MODEL, "init": "weights.f32"},
        "params": [{"name": name, "slot": slot, "max": 100, "default": 50} for name, slot in PARAMS],
        "g1x": {"format": "nam2zoom.g1x-source.v1", "installation_enabled": False,
                "hardware_verified": False, "source_sha256": report["sha256"],
                "snapshot_sha256": index, "weights_sha256": sha256(weights).hexdigest(),
                "history_bytes": pair_history_bytes("compact"), "mid": 50, "mix": 100},
    }
    output.mkdir(parents=True)
    # Never mark this as a normal MS Plus bank or pass it to build_bank.
    (output / ".gitignore").write_text("*\n", encoding="ascii")
    for name in ("compact_pair.c", "compact_pair.h", "compact_kernel.h"):
        shutil.copyfile(KERNEL / name, output / name)
    shutil.copyfile(ROOT / "dsp/g1x_four/amp.c", output / "amp.c")
    (output / "weights.f32").write_bytes(weights)
    (output / "amp-source.json").write_text(json.dumps(spec, indent=2) + "\n", encoding="ascii")
    return output / "amp-source.json"
