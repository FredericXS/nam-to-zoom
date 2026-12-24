"""WAV to cabinet, followed by an in-memory FOUR install and removal."""
from contextlib import redirect_stdout
import io
import os
from pathlib import Path
import sys
import tempfile
import unittest
from unittest.mock import patch
from zipfile import ZipFile

from test_g1x_nam import ROOT, mock, nam, catalogue, BANK, CAT
import g1x_ir as ir

try:
    import numpy as np
    import scipy.signal
    import soundfile as sf
except ImportError:
    np = None

APP = ROOT / "release/G1X-IR.pyz"
CAB = ir.CAB_NAME


@unittest.skipIf(np is None, "needs portable audio dependencies")
class WaveTests(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.wav = Path(tmp.name) / "gabinete a.wav"

    def test_assets_and_taps(self):
        with ZipFile(APP) as z:
            template = z.read("1.bin")
            self.assertEqual(z.read("__main__.py"), (ROOT / "tools/g1x_ir.py").read_bytes())
            self.assertEqual(z.read("g1x_nam.py"), (ROOT / "tools/g1x_nam.py").read_bytes())
            self.assertEqual(ir.digest(z.read("0.bin")), nam.BASE_SHA)
        sf.write(self.wav, [0., .5, -.125, .0625], 44100, subtype="PCM_24")
        payload = ir.read_wav(self.wav)
        raw = ir.make_cab(template, payload)
        self.assertEqual(len(raw), 11479)
        self.assertEqual(raw[:8], template[:8])
        self.assertEqual(raw[12:ir.OFFSET], template[12:ir.OFFSET])
        self.assertEqual(raw[ir.OFFSET+6144:], template[ir.OFFSET+6144:])
        taps = np.frombuffer(raw, "<f4", ir.TAPS, ir.OFFSET)
        np.testing.assert_array_equal(taps[:3], [.5, -.125, .0625])
        self.assertFalse(taps[3:].any())
        for bad in (bytes(6144), b"", np.full(ir.TAPS, np.nan, "<f4").tobytes()):
            with self.assertRaises(ValueError):
                ir.make_cab(template, bad)

    def test_conversion_and_gain(self):
        for rate in (44100, 48000, 88200, 96000):
            sf.write(self.wav, [1., 1., 1., 0.] + [0.]*32, rate, subtype="FLOAT")
            taps = np.frombuffer(ir.read_wav(self.wav), "<f4")
            self.assertAlmostEqual(float(max(abs(np.fft.rfft(taps, 65536)))), 1., places=5)

    def test_tail_and_invalid_files(self):
        for data in (np.zeros(100), np.ones((40, 2)), [np.nan], np.ones(25000),
                     np.ones(1900), np.r_[np.zeros(500), .25]):
            sf.write(self.wav, data, 44100, subtype="FLOAT")
            with self.assertRaises(ValueError):
                ir.read_wav(self.wav)
        sf.write(self.wav, np.ones(1900), 44100, subtype="FLOAT")
        self.assertEqual(np.frombuffer(ir.read_wav(self.wav, True), "<f4")[-1], 0)


@unittest.skipIf(mock is None or np is None, "needs mock pedal and audio dependencies")
class WireTests(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.folder = Path(tmp.name)
        self.plan = os.environ.get("G1X_LOCAL_TRIAL_PLAN")
        if self.plan:
            wav = self.folder / "test.wav"
            sf.write(wav, [.5, -.25, .1] + [0.]*24, 48000, subtype="PCM_24")
            self.parts = ir.prepare(Path(self.plan), APP, wav)
        else:
            base = ir._flst().zoomzt2.zoomzt2().add_effect(catalogue(8502), "STOCK.ZD2", "1.00", 0x05000011)
            old = nam._catalogue_plan(base)[0]
            with ZipFile(APP) as z:
                bank = z.read("0.bin")
                cab = ir.make_cab(z.read("1.bin"), np.array([.5]+[0.]*1535, "<f4").tobytes())
            pin = patch.object(nam, "TESTED_SHA", nam.digest(bank))
            pin.start()
            self.addCleanup(pin.stop)
            self.parts = old, ir.plan_cab(old), bank, cab
        self.old, self.new, self.bank, self.cab = self.parts
        self.files = {CAT: self.old, BANK: self.bank, "OTHER.ZD2": b"unchanged"}
        self.pedal = mock.MockPedal(self.files, disk_available=241310)
        emit = self.pedal._emit

        def respond(payload):
            if bytes(payload[3:6]) == bytes.fromhex("60 04 29"):
                payload[10:15] = [(nam.TOTAL >> i) & 127 for i in range(0, 35, 7)]
            emit(payload)
        self.pedal._emit = respond

    def run_ir(self, remove=False, version=b"2.00"):
        self.pedal._emit(bytes.fromhex("7e 00 06 02 52 6e 00 0d 00") + version)
        with redirect_stdout(io.StringIO()):
            ir.execute(self.pedal, self.folder, self.parts, remove)

    def deletes(self):
        return [p[5:-1].decode() for p in self.pedal.rx_log if p[3:5] == bytes.fromhex("60 24")]

    def test_install_and_remove(self):
        self.run_ir()
        self.assertEqual(self.pedal.files, {**self.files, CAB: self.cab, CAT: self.new})
        saved = next(self.folder.glob("*/"+CAB))
        self.assertEqual(saved.read_bytes(), self.cab)
        self.assertEqual(saved.with_name(CAT).read_bytes(), self.old)
        if self.plan:
            self.assertEqual(ir.prepare(Path(self.plan), APP, removal=saved), self.parts)
            saved.write_bytes(b"X"+self.cab[1:])
            with self.assertRaises(ValueError):
                ir.prepare(Path(self.plan), APP, removal=saved)
        self.run_ir(True)
        self.assertEqual(self.pedal.files, self.files)
        self.assertEqual(self.deletes(), [CAB, CAT, CAT, CAB])
        self.assertEqual(self.pedal.pcmode, 0)

    def test_refuses_changes_before_writing(self):
        with self.assertRaises(ValueError):
            self.run_ir(version=b"2.01")
        for k, v in ((BANK, b"other"), (CAT, self.new), (CAB, b"occupied")):
            self.pedal.files[k] = v
            with self.assertRaises(ValueError):
                self.run_ir()
            self.pedal.files = self.files.copy()
        self.pedal.disk_available = ir.MINIMUM - nam.PAGE
        with self.assertRaises(ValueError):
            self.run_ir()
        self.assertEqual(self.deletes(), [])

    def test_nam_forbidden(self):
        sess = ir.CabSession(self.pedal)
        sess.allowed = BANK, self.bank
        with self.assertRaises(nam.fs.TransferError):
            sess.upload(BANK, self.bank)
        self.assertEqual(self.deletes(), [])

    def test_bad_cab(self):
        self.pedal.fault = mock.Fault("corrupt_stored", name=CAB, block=3)
        with self.assertRaises(nam.fs.TransferError):
            self.run_ir()
        self.assertEqual(self.deletes(), [CAB])
        self.assertEqual(self.pedal.files[CAT], self.old)
        self.assertEqual(self.pedal.files[BANK], self.bank)

    def test_index_retry(self):
        self.pedal.fault = mock.Fault("corrupt_stored", name=CAT, block=3)
        self.run_ir()
        self.assertEqual(self.pedal.files[CAT], self.new)
        self.assertEqual(self.deletes(), [CAB, CAT, CAT])

    def test_disconnect(self):
        self.pedal.fault = mock.Fault("dead", name=CAT, sub=nam.fs.SUB_WRITE_BLOCK, block=2)
        with self.assertRaises(nam.fs.PedalUnresolved):
            self.run_ir()
        self.assertEqual(self.deletes(), [CAB, CAT])
        self.assertEqual(self.pedal.files[BANK], self.bank)
        self.assertFalse(any(p[3:] == b"\x53" for p in self.pedal.rx_log))

    def test_removal_requires_same_ir(self):
        self.pedal.files.update({CAT: self.new, CAB: b"different"})
        with self.assertRaises(ValueError):
            self.run_ir(True)
        self.assertEqual(self.deletes(), [])
