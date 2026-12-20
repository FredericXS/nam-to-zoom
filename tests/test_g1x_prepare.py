"""Windows preparation must not contain a hardware write path."""
from contextlib import nullcontext, redirect_stdout
from pathlib import Path
from tempfile import TemporaryDirectory
from unittest.mock import patch
from zipfile import ZipFile
import io
import json
import struct
import sys
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "tools"))
from g1x_prepare import prepare, digest
from g1x_space import QUERY
from msplus_protocol import IDENTITY_REQUEST, zoom_command
from nam2zoom import g1x_reader as reader
from nam2zoom.g1x import TEMPLATE, LABELS, WEIGHTS, catalogue_entries
from test_catalogue_flags import catalogue
from test_g1x_session import FakeTransport, PAIR
from test_g1x_space import response
from zd2 import compute_checksum, parse_zd2_bytes


class Hardware(FakeTransport):
    def __init__(self, source, free):
        super().__init__([source, source])
        self.free = free

    def exchange(self, request, accept):
        if request == QUERY:
            self.trace.append(request)
            reply = response(3087950, self.free)
            assert accept(reply)
            return reply
        return super().exchange(request, accept)


class PrepareTests(unittest.TestCase):
    def setUp(self):
        temp = TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name)
        self.bank = self.root / "N2ZBANK.ZD2"
        data = bytearray(TEMPLATE.read_bytes())
        data[LABELS:LABELS+16] = struct.pack("8s8s", b"DEMO", b"EMPTY")
        struct.pack_into("<659f", data, WEIGHTS, *([0.125] * 659))
        struct.pack_into("<I", data, 8, compute_checksum(data))
        self.bank.write_bytes(data)
        self.bank.with_suffix(".ZIC").write_bytes(TEMPLATE.with_name("N2ZBANK.ZIC").read_bytes())
        self.original = catalogue(8502)
        self.usb = Hardware(self.original, 36810)

    def run_plan(self, label="DEMO"):
        with patch.object(reader, "list_ports", return_value=PAIR), patch.object(
                reader, "open_default_device", return_value=nullcontext(self.usb)), redirect_stdout(io.StringIO()):
            return prepare(self.bank, self.root, label)

    def test_local_package(self):
        archive = self.run_plan()
        self.assertEqual(self.usb.trace[:3], [IDENTITY_REQUEST, zoom_command(0x52), QUERY])
        self.assertEqual(self.usb.trace[-1], zoom_command(0x53))
        self.assertTrue(set(self.usb.trace) <= reader.READ_COMMANDS)
        self.assertEqual((archive.parent / reader.FILENAME).read_bytes(), self.original)
        with ZipFile(archive) as z:
            report = json.loads(z.read("plan.json"))
            self.assertEqual(z.read("original/index.bin"), self.original)
            self.assertFalse(report["installation_enabled"])
            self.assertEqual(report["hardware_writes"], 0)
            self.assertEqual(report["rollback"]["restored_index_sha256"], digest(self.original))
            self.assertEqual(len(catalogue_entries(z.read("simulation/index.bin"))),
                             len(catalogue_entries(self.original)) + 1)
            bank = parse_zd2_bytes(z.read("simulation/bank.bin"))
            self.assertEqual(bank.data_chunk.data, parse_zd2_bytes(self.bank.read_bytes()).data_chunk.data)
            self.assertTrue(bank.checksum_valid)

    def test_four_controls_use_unchanged_plan(self):
        from nam2zoom.g1x_amp import prepare_amp
        archive = self.run_plan()
        original = archive.read_bytes()
        calls = self.usb.trace.copy()
        spec = prepare_amp(self.bank, self.root / "source", archive)
        self.assertEqual(json.loads(spec.read_text())["g1x"]["snapshot_sha256"], digest(self.original))
        self.assertEqual(archive.read_bytes(), original)
        self.assertEqual(self.usb.trace, calls)
        altered = self.root / "modified.zip"
        with ZipFile(archive) as src, ZipFile(altered, "w") as dst:
            for name in src.namelist():
                data = src.read(name)
                if name == "simulation/bank.bin":
                    data = data[:-1] + bytes([data[-1] ^ 1])
                dst.writestr(name, data)
        with self.assertRaisesRegex(ValueError, "does not match"):
            prepare_amp(self.bank, self.root / "bad", altered)
        self.assertFalse((self.root / "bad").exists())

    def test_two_offline_modules_from_plan(self):
        import wave
        from g1x_offline import reproduce
        from nam2zoom.deploy import _flst
        from nam2zoom.g1x_pair import CAB_ID, CAB_NAME, catalogue_check
        parser = _flst().zoomzt2.zoomzt2()
        self.original = parser.add_effect(self.original, "CAB1.ZD2", "1.00", 0x05000001)
        self.usb = Hardware(self.original, 49080)
        archive = self.run_plan()
        trace = self.usb.trace.copy()
        before = archive.read_bytes()
        app = Path(__file__).resolve().parents[1] / "release/G1X-Offline.pyz"
        path, report = reproduce(archive, app)
        self.assertTrue(report["storage_ok"])
        self.assertEqual(report["minimum_with_reserve"], 49080)
        self.assertFalse(report["installation_enabled"])
        self.assertEqual(report["hardware_writes"], 0)
        self.assertEqual(report["ir"], "synthetic")
        with ZipFile(path) as z:
            self.assertEqual(set(z.namelist()), {"N2ZBANK.ZD2", CAB_NAME, "validation.json", "LEIA-ME.txt"})
            amp = parse_zd2_bytes(z.read("N2ZBANK.ZD2"))
            cab = parse_zd2_bytes(z.read(CAB_NAME))
        self.assertEqual((amp.name, amp.group_name, amp.effect_id), ("NAM DEMO", "AMP", 0x04001787))
        self.assertEqual((cab.name, cab.group_name, cab.effect_id), ("IR CAB", "CABINET", CAB_ID))
        self.assertIn(struct.pack("<659f", *([0.125]*659)), amp.data_chunk.data)
        for z, size in ((amp, (47, 30)), (cab, (24, 30))):
            self.assertTrue(z.checksum_valid)
            self.assertEqual(z.target, 2)
            self.assertEqual(struct.unpack_from("<ii", z.chunks[0].data, 18), size)
        wav = self.root / "test.wav"
        with wave.open(str(wav), "wb") as f:
            f.setparams((1, 2, 44100, 0, "NONE", ""))
            f.writeframes(struct.pack("<3h", 16384, -8192, 4096))
        custom, info = reproduce(archive, app, wav)
        self.assertEqual(info["ir_samples"], 3)
        with ZipFile(custom) as z:
            self.assertEqual(amp.data, z.read("N2ZBANK.ZD2"))
            new = parse_zd2_bytes(z.read(CAB_NAME))
            self.assertTrue(new.checksum_valid)
            self.assertIn(struct.pack("<3f", .5, -.25, .125) + bytes(1533*4), new.data_chunk.data)
        self.assertEqual(self.usb.trace, trace)
        self.assertEqual(archive.read_bytes(), before)
        with self.assertRaisesRegex(ValueError, "in use"):
            catalogue_check(parser.add_effect(self.original, CAB_NAME, "0.01", CAB_ID))

    def test_low_space_keeps_only_snapshot(self):
        self.usb.free = 24540
        with self.assertRaisesRegex(ValueError, "12270"):
            self.run_plan()
        self.assertEqual(self.usb.trace[-1], zoom_command(0x53))
        self.assertFalse(list(self.root.rglob("*.zip")))

    def test_wrong_bank_before_usb(self):
        with self.assertRaisesRegex(ValueError, "Esperado"):
            self.run_plan("OTHER")
        self.assertFalse(self.usb.trace)

    def test_invalid_space_ends_mode(self):
        self.usb.free = 1
        with self.assertRaises(ValueError):
            self.run_plan()
        self.assertEqual(self.usb.trace[-1], zoom_command(0x53))
        self.assertFalse(list(self.root.rglob("*.zip")))
