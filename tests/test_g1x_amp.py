"""Offline single-capture G1X amp preparation and host replay."""
import json
import os
from pathlib import Path
import random
import shutil
import struct
import subprocess
import sys
import tempfile
import unittest
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "tools"))
from nam2zoom.g1x import LABELS, TEMPLATE, WEIGHTS
from nam2zoom.g1x_amp import prepare_amp
from zd2 import compute_checksum

STOMP = Path(os.environ.get("NAM2ZOOM_STOMPHACKS", ROOT / ".tooling/stomphacks"))


def sample_bank(folder):
    bank = folder / "N2ZBANK.ZD2"
    data = bytearray(TEMPLATE.read_bytes())
    rng = random.Random(57)
    struct.pack_into("<659f", data, WEIGHTS, *[rng.uniform(-.14, .14) for _ in range(658)], 1.)
    struct.pack_into("8s8s", data, LABELS, b"AMP1", b"EMPTY")
    struct.pack_into("<I", data, 8, compute_checksum(data))
    bank.write_bytes(data)
    shutil.copyfile(TEMPLATE.with_name("N2ZBANK.ZIC"), bank.with_suffix(".ZIC"))
    return bank


class G1XAmpTests(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root = Path(tmp.name)
        self.out = self.root / "private"
        self.bank = sample_bank(self.root)

    def test_private_single_capture(self):
        raw = self.bank.read_bytes()
        manifest = prepare_amp(self.bank, self.out)
        spec = json.loads(manifest.read_text())
        self.assertEqual([p["name"] for p in spec["params"]], ["Input","Bass","Treb","Vol"])
        self.assertEqual(spec["g1x"]["history_bytes"], 20076)
        self.assertFalse(spec["g1x"]["installation_enabled"])
        self.assertFalse(spec["g1x"]["hardware_verified"])
        self.assertEqual((self.out / "weights.f32").read_bytes(), raw[WEIGHTS:WEIGHTS+659*4])
        self.assertFalse(list(self.out.glob("*.ZD2")))
        with self.assertRaises(FileExistsError):
            prepare_amp(self.bank, self.out)
        self.assertEqual(self.bank.read_bytes(), raw)

    def test_invalid_plan_no_output(self):
        path = self.root / "wrong.zip"
        with ZipFile(path, "w") as archive:
            archive.writestr("plan.json", "{}")
        with self.assertRaises(ValueError):
            prepare_amp(self.bank, self.out, path)
        self.assertFalse(self.out.exists())

    @unittest.skipUnless(os.environ.get("G1X_TI_CGT"), "optional TI C6000 toolchain")
    def test_c674x_objects(self):
        import wave
        wav = self.root / "cab.wav"
        with wave.open(str(wav), "wb") as stream:
            stream.setparams((1, 2, 44100, 0, "NONE", ""))
            stream.writeframes(struct.pack("<3h", 8192, -4096, 2048))
        subprocess.run([sys.executable, ROOT / "tools/build_g1x_objects.py", self.bank, wav,
                        "--output", self.out, "--ti", os.environ["G1X_TI_CGT"]], check=True)
        report = json.loads((self.out / "objects.json").read_text())
        self.assertEqual(report["cab_history_bytes"], 12)
        self.assertEqual(report["amp_history_bytes"], 20076)
        self.assertFalse(report["installation_enabled"])
        self.assertFalse(report["hardware_verified"])
        self.assertFalse(list(self.out.glob("*.ZD2")))
        amp = (self.out / "amp.obj").read_bytes()
        cab = (self.out / "cab.obj").read_bytes()
        self.assertIn(b"N2ZBankWeights", amp)
        self.assertNotIn(b"N2ZBankWeights", cab)
        self.assertIn(b"G1XCabCoefficients", cab)
        self.assertNotIn(b"G1XCabCoefficients", amp)

    @unittest.skipUnless(sys.platform == "linux" and (STOMP/"tools/zd2_make_effect.py").is_file(),
                         "requires Linux and the patched Stomphacks development tools")
    def test_callback(self):
        sys.path.insert(0, str(STOMP / "tools"))
        self.addCleanup(sys.path.remove, str(STOMP / "tools"))
        import zd2_make_effect as sdk
        bank = Path(os.environ.get("G1X_AMP_BANK", self.bank))
        plan = os.environ.get("G1X_AMP_PLAN")
        spec = prepare_amp(bank, self.out, Path(plan) if plan else None)
        cfg = sdk.load_manifest(spec)
        (self.out/"sh_params.h").write_text(sdk.gen_params_header(cfg))
        raw = (self.out/"weights.f32").read_bytes()
        words = ",".join(f"0x{x:08x}u" for x in struct.unpack("<659I", raw))
        (self.out/"test_weights.h").write_text("const uint32_t N2ZBankWeights[659]={" + words + "};")
        cab = ROOT / "dsp/standalone_ir"
        exe = self.out / "probe.exe"
        compiler = os.environ.get("G1X_AMP_CC", "cc")
        flags = (["-m32", "-msse2", "-mfpmath=sse"] if os.environ.get("G1X_AMP_32") == "1"
                 else ["-fno-pie", "-no-pie"])
        subprocess.run([compiler, *flags, "-std=c99", "-O2", "-fno-strict-aliasing", "-ffp-contract=off",
                        "-Wno-unknown-pragmas", "-I", self.out, "-I", cab,
                        "-I", ROOT/"dsp/g1x_four",
                        ROOT/"tests/g1x_amp_probe.c", cab/"fir.c", "-lm", "-o", exe], check=True)
        runner = os.environ.get("G1X_AMP_RUNNER")
        subprocess.run([runner, exe] if runner else [exe], check=True, timeout=45)


if __name__ == "__main__":
    unittest.main()
