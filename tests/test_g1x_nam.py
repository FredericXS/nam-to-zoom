"""First installation and removal over a fake file protocol. No hardware."""
from contextlib import redirect_stdout
from pathlib import Path
import io
import os
import sys
import tempfile
import unittest
from unittest.mock import patch
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "tools"))
SDK = Path(os.environ.get("NAM2ZOOM_STOMPHACKS", ROOT / ".tooling/stomphacks"))
sys.path.insert(0, str(SDK / "tools-pedal"))
import g1x_nam as nam
from test_catalogue_flags import catalogue

try:
    import mock_pedal as mock
except ImportError:
    mock = None

APP = ROOT / "release/G1X-NAM.pyz"
BANK, CAT = nam.BANK_NAME, nam.CAT


class PackageTests(unittest.TestCase):
    def test_only_the_synthetic_amp_template(self):
        with ZipFile(APP) as z:
            self.assertEqual(set(z.namelist()), {"0.bin", "__main__.py", "nam2zoom/g1x.py", "nam2zoom/devices.py"})
            self.assertEqual(nam.digest(z.read("0.bin")), nam.BASE_SHA)
            self.assertNotEqual(nam.TESTED_SHA, nam.BASE_SHA)
            self.assertEqual(z.read("__main__.py"), (ROOT/"tools/g1x_nam.py").read_bytes())

    def test_unauthorized_command(self):
        sess = nam.Session(None)
        for message in (b"\x60\x24FLST_SEQ.ZT2\0", b"\x60\x23", b"\x60\x24N2ZCAB.ZD2\0", b"\x50"):
            with self.assertRaises(nam.fs.TransferError):
                sess._send(message)
        with self.assertRaises(nam.fs.TransferError):
            sess.upload(BANK, b"other")


@unittest.skipIf(mock is None, "requires Stomphacks development mock")
class WireTests(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.path = Path(temp.name)
        plan = os.environ.get("G1X_LOCAL_TRIAL_PLAN")
        if plan:
            self.parts = nam.load_plan(Path(plan), APP)
        else:
            old = catalogue(8502)
            with ZipFile(APP) as z:
                self.parts = old, nam._catalogue_plan(old)[0], z.read("0.bin")
            pin = patch.object(nam, "TESTED_SHA", nam.digest(self.parts[2]))
            pin.start()
            self.addCleanup(pin.stop)
        self.old, self.new, self.bank = self.parts
        self.files = {CAT: self.old, "OTHER.ZD2": b"untouched"}
        self.pedal = mock.MockPedal(self.files, disk_available=261760)
        emit = self.pedal._emit

        def respond(payload):
            if bytes(payload[3:6]) == bytes.fromhex("60 04 29"):
                payload[10:15] = [(nam.TOTAL >> i) & 127 for i in range(0, 35, 7)]
            emit(payload)
        self.pedal._emit = respond

    def run_trial(self, remove=False, version=b"2.00"):
        self.pedal._emit(bytes.fromhex("7e 00 06 02 52 6e 00 0d 00") + version)
        with redirect_stdout(io.StringIO()):
            nam.execute(self.pedal, self.path, self.parts, remove)

    def deletes(self):
        return [p[5:-1].decode() for p in self.pedal.rx_log if p[3:5] == bytes.fromhex("60 24")]

    def test_round_trip(self):
        self.run_trial()
        self.assertEqual(self.pedal.files, {**self.files, CAT: self.new, BANK: self.bank})
        self.assertEqual(next(self.path.glob("*/"+CAT)).read_bytes(), self.old)
        self.assertEqual(self.pedal.pcmode, 0)
        self.run_trial(remove=True)
        self.assertEqual(self.deletes(), [BANK, CAT, CAT, BANK])
        self.assertEqual(self.pedal.files, self.files)
        self.assertEqual(self.pedal.pcmode, 0)

    def test_no_writes(self):
        with self.assertRaises(ValueError):
            self.run_trial(version=b"2.01")
        self.pedal.files[CAT] = self.new
        with self.assertRaises(ValueError):
            self.run_trial()
        self.pedal.files[CAT] = self.old
        self.pedal.disk_available = 32720
        with self.assertRaises(ValueError):
            self.run_trial()
        self.pedal.disk_available = 261760
        self.pedal.files[BANK] = b"keep"
        with self.assertRaises(ValueError):
            self.run_trial()
        self.assertEqual(self.deletes(), [])

    def test_corrupt_bank(self):
        self.pedal.fault = mock.Fault("corrupt_stored", name=BANK, block=4)
        with self.assertRaises(nam.fs.TransferError):
            self.run_trial()
        self.assertEqual(self.pedal.files[CAT], self.old)
        self.assertEqual(self.deletes(), [BANK])

    def test_mid_upload_disconnect(self):
        self.pedal.fault = mock.Fault("dead", name=BANK, sub=nam.fs.SUB_WRITE_BLOCK, block=3)
        with self.assertRaises(nam.fs.TransferError):
            self.run_trial()
        self.assertEqual(self.pedal.files[CAT], self.old)
        self.assertEqual(self.deletes(), [BANK])

    def test_index_retry(self):
        self.pedal.fault = mock.Fault("corrupt_stored", name=CAT, block=3)
        self.run_trial()
        self.assertEqual(self.pedal.files[CAT], self.new)
        self.assertEqual(self.deletes(), [BANK, CAT, CAT])

    def test_lost_link_during_index(self):
        self.pedal.fault = mock.Fault("dead", name=CAT, sub=nam.fs.SUB_WRITE_BLOCK, block=3)
        with self.assertRaises(nam.fs.PedalUnresolved):
            self.run_trial()
        self.assertEqual(self.deletes(), [BANK, CAT])
        self.assertEqual(self.pedal.files[BANK], self.bank)
        self.assertFalse(any(p[3:] == b"\x53" for p in self.pedal.rx_log))

    def test_no_removal_after_bank_change(self):
        self.pedal.files.update({BANK: b"other", CAT: self.new})
        with self.assertRaises(ValueError):
            self.run_trial(remove=True)
        self.assertEqual(self.deletes(), [])
