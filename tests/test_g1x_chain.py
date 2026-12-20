"""Combine the production Compact pair kernel and a separate cabinet in 16-frame calls."""
import ctypes as c
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "tools"))
from nam2zoom.ir import MAX_TAPS, load_ir

try:
    import numpy as np
    import soundfile as sf
except ImportError:
    np = None


class Cab(c.Structure):
    _fields_ = [("count", c.c_size_t), ("position", c.c_size_t),
                ("taps", c.c_float*MAX_TAPS), ("history", c.c_float*MAX_TAPS)]


@unittest.skipUnless(np is not None and shutil.which("cc") and sys.platform == "linux",
                     "Linux host reference requires cc and training audio dependencies")
class ChainTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        tmp = tempfile.TemporaryDirectory()
        cls.addClassCleanup(tmp.cleanup)
        cls.root = Path(tmp.name)
        lib = cls.root/"chain.so"
        subprocess.run(["cc", "-std=c99", "-O2", "-ffp-contract=off", "-shared", "-fPIC",
                        "dsp/standalone_ir/fir.c", "dsp/nam_a2_compact/compact_pair.c",
                        "-o", str(lib)], cwd=ROOT, check=True)
        cls.api = c.CDLL(str(lib))
        floats = np.ctypeslib.ndpointer(dtype=np.float32, flags="C_CONTIGUOUS")
        cab = c.POINTER(Cab)
        cls.api.n2z_cab_load.argtypes = [cab, floats, c.c_size_t]
        cls.api.n2z_cab_process.argtypes = [cab, floats, floats, c.c_size_t, c.c_int]
        cls.api.n2z_cab_process.restype = None
        cls.api.n2z_cab_reset.argtypes = [cab]
        cls.api.n2z_cab_reset.restype = None
        cls.api.compact_process_pair.argtypes = [floats, floats, c.POINTER(c.c_uint16),
                                                c.c_float, c.c_float, floats, floats]
        cls.api.compact_process_pair.restype = None

    def test_streaming_chain(self):
        rng = np.random.default_rng(84)
        weights = rng.uniform(-.12, .12, 659).astype("f")
        weights[-1] = 1
        original = weights.copy()
        dry = rng.uniform(-.8, .8, 4096).astype("f")
        path = self.root/"cab.wav"
        sf.write(path, [.65, -.22, .11, .05] + [0.0]*60 + [-.08], 48000, subtype="FLOAT")
        taps = load_ir(path)
        cab = Cab()
        self.assertTrue(self.api.n2z_cab_load(cab, taps, len(taps)))
        history = np.zeros(5019, "f")
        state = (c.c_uint16*15)()
        amp, wet = np.zeros_like(dry), np.zeros_like(dry)
        for i in range(0, len(dry), 16):
            for j in range(i, i+16, 2):
                self.api.compact_process_pair(weights, history, state, dry[j], dry[j+1],
                                              amp[j:j+1], amp[j+1:j+2])
            self.api.n2z_cab_process(cab, amp[i:i+16], wet[i:i+16], 16, 512 <= i < 1024)
        expected = np.convolve(amp.astype("d"), taps)[:len(amp)]
        expected[512:1024] = amp[512:1024]
        self.assertGreater(np.ptp(amp), 1e-6)
        np.testing.assert_allclose(wet, expected, atol=2e-6)
        np.testing.assert_array_equal(original, weights)
        np.testing.assert_array_equal(wet[512:1024], amp[512:1024])

    def test_ir_only_reload_and_reset(self):
        cab = Cab()
        for count in (1, 17, 128, 512, MAX_TAPS):
            taps = np.linspace(.5, -.1, count, dtype="f")
            self.assertTrue(self.api.n2z_cab_load(cab, taps, count))
            samples = np.zeros(count+17, "f")
            samples[0] = 1
            self.api.n2z_cab_process(cab, samples[:1], samples[:1], 1, 0)
            for bad in ([], [0], [np.nan], [np.inf], [1]*(MAX_TAPS+1)):
                self.assertFalse(self.api.n2z_cab_load(cab, np.array(bad, "f"), len(bad)))
            self.api.n2z_cab_process(cab, samples[1:], samples[1:], len(samples)-1, 0)
            np.testing.assert_array_equal(samples[:count], taps)
            np.testing.assert_array_equal(samples[count:], 0)
            self.api.n2z_cab_process(cab, samples[:1], samples[:1], 1, 0)
            self.api.n2z_cab_reset(cab)
            silence = np.zeros(32, "f")
            self.api.n2z_cab_process(cab, silence, silence, 32, 0)
            np.testing.assert_array_equal(silence, 0)
