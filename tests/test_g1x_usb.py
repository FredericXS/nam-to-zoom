"""Test the G1X trial without opening any MIDI ports."""
import io
from contextlib import redirect_stdout
from pathlib import Path
import sys
import tempfile
import unittest
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "tools"))
import g1x_usb as usb
from test_catalogue_flags import catalogue

try:
    import mock_pedal as mock
except ModuleNotFoundError:
    mock = None


class WireTests(unittest.TestCase):
    def test_space_limits(self):
        self.assertEqual(usb.trial_size(3087950, 24540), 12000)
        self.assertEqual(usb.trial_size(3087950, 32719), 12000)
        self.assertEqual(usb.trial_size(3087950, 32720), 19657)
        for free in (-1, 24539, 3087951):
            with self.assertRaises(usb.fs.TransferError):
                usb.trial_size(3087950, free)

    def test_never_opens_catalogue_or_effect_for_writing(self):
        trial = usb.Trial(None)
        trial.armed = True
        for name in (usb.CAT, "N2ZBANK.ZD2", "OTHER.TMP"):
            for prefix in (bytes([96, 36]), bytes([96, 32, 1]) + bytes(9)):
                with self.assertRaises(usb.fs.TransferError):
                    trial._send(prefix + name.encode() + bytes(1))
        with self.assertRaises(usb.fs.TransferError):
            trial._send([96, 35])

    def test_ambiguous_port(self):
        with self.assertRaises(ValueError):
            usb.one_port(["ZOOM G Series 0", "ZOOM G Series 1"])


@unittest.skipIf(mock is None, "requires the Stomphacks development mock")
class TrialTests(unittest.TestCase):
    def run_trial(self, case):
        name = "ZTABC123.TMP"
        files = {usb.CAT: catalogue(8502), "EXISTING.ZD2": b"keep"}
        if case == "conflict":
            files[name] = b"keep"
        free = {"full": 24539, "short": 24540, "corrupt": 24540}.get(case, 65536)
        pedal = mock.MockPedal(files, disk_available=free)
        if case == "corrupt":
            pedal.fault = mock.Fault("corrupt_stored", name=name, block=4)
        if case == "disconnect":
            pedal.fault = mock.Fault("dead", sub=usb.fs.SUB_WRITE_BLOCK, name=name, block=2)
        pedal._emit(bytes.fromhex("7e 00 06 02 52 6e 00 0d 00") +
                    (b"2.01" if case == "wrong" else b"2.00"))
        with tempfile.TemporaryDirectory() as d, patch.object(
                usb.secrets, "token_hex", return_value="abc123"), redirect_stdout(io.StringIO()):
            if case in ("ok", "short"):
                usb.execute(pedal, d)
                self.assertEqual(next(Path(d).glob("*/" + usb.CAT)).read_bytes(), files[usb.CAT])
            else:
                with self.assertRaises(usb.fs.TransferError):
                    usb.execute(pedal, d)
        edits = [p for p in pedal.rx_log if p[3:5] in (b"\x60\x24", b"\x60\x23")
                 or p[3:6] == b"\x60\x20\x01"]
        if case in ("full", "conflict", "wrong"):
            self.assertEqual(edits, [])
        else:
            self.assertTrue(edits)
            if case in ("ok", "short"):
                total = sum(p[10] + 128*p[11] for p in edits if p[4] == 35)
                self.assertEqual(total, 12000 if case == "short" else 19657)
            for p in edits:
                if p[4] != 35:
                    self.assertTrue(p.endswith(name.encode()+b"\0"))
        if case == "disconnect":
            self.assertEqual(pedal.files[usb.CAT], files[usb.CAT])
            self.assertEqual(set(pedal.files) - set(files), {name})
        else:
            self.assertEqual(pedal.files, files)
            self.assertEqual(pedal.pcmode, 0)

    def test_wire(self):
        for case in ("ok", "short", "full", "wrong", "conflict", "corrupt", "disconnect"):
            with self.subTest(case=case):
                self.run_trial(case)
