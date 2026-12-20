"""Offline hardware boundary tests for the G1X FOUR fork."""
from contextlib import nullcontext, redirect_stdout
import io
import os
from pathlib import Path
import struct
import sys
import tempfile
import unittest
from unittest.mock import MagicMock, patch
import zlib

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "tools"))
from msplus_protocol import IDENTITY_REQUEST, pack_7bit, zoom_command
from nam2zoom import g1x_reader as reader
from nam2zoom.g1x import _preview, TEMPLATE, WEIGHTS, LABELS
from nam2zoom.g1x_rehearsal import rehearse, MemorySession
from zd2 import compute_checksum

STOCK = os.getenv("G1X_STOCK_CATALOGUE")
PAIR = (["ZOOM G Series 0"], ["ZOOM G Series 1"])


def local_catalogue():
    if STOCK:
        return Path(STOCK).read_bytes()
    from test_catalogue_flags import catalogue
    return catalogue(size=reader.SIZE)


class FakeTransport:
    def __init__(self, files, firmware=b"2.00", corrupt=False):
        self.files = iter(files)
        self.version = firmware
        self.corrupt = corrupt
        self.trace = []
        self.pending = False

    def exchange(self, request, accept):
        self.trace.append(request)
        ack = bytes.fromhex("52 00 6e 60 00")
        if request == IDENTITY_REQUEST:
            reply = bytes.fromhex("7e 00 06 02 52 6e 00 0d 00") + self.version
        elif request in (zoom_command(0x52), zoom_command(0x53)):
            reply = request
        elif request[4] == 0x20:
            assert request[5] == 2 and request[15:] == b"FLST_SEQ.ZT2\0"
            if len(self.trace) < 2 or self.trace[-2] != request:
                self.stream = io.BytesIO(next(self.files))
            reply = ack
        elif request[4] == 0x22:
            self.pending = True
            reply = ack
        elif request[4] == 5 and self.pending:
            self.pending = False
            block = self.stream.read(512)
            crc = (zlib.crc32(block) ^ 0xffffffff) ^ int(self.corrupt)
            reply = (bytes.fromhex("52 00 6e 60 04 00 00 00") +
                     bytes([len(block) & 127, len(block) >> 7]) +
                     pack_7bit(block) + bytes((crc >> n) & 127 for n in range(0, 32, 7)))
        else:
            assert request[4] in (5, 0x21, 9)
            reply = ack
        assert accept(reply)
        return reply


class G1XReaderTests(unittest.TestCase):
    def read(self, transport, callback=reader.read_catalogue):
        with patch.object(reader, "list_ports", return_value=PAIR), patch.object(
                reader, "open_default_device", return_value=nullcontext(transport)):
            return callback()

    def test_unknown_identity_no_session(self):
        for version in (b"1.00", b"2.01", b"2000"):
            t = FakeTransport([], version)
            with self.assertRaises(ValueError):
                self.read(t)
            self.assertEqual(t.trace, [IDENTITY_REQUEST])

    def test_ambiguous_ports(self):
        with patch.object(reader, "list_ports", return_value=(PAIR[0]*2, PAIR[1])), patch.object(
                reader, "open_default_device") as op:
            with self.assertRaises(ValueError):
                reader.read_catalogue()
            op.assert_not_called()

    def test_blocks_write_commands(self):
        channel = reader.ReadChannel(None)
        for op in [(0x20, 1), (0x23,), (0x24,), (0x30,)]:
            with self.assertRaises(ValueError):
                channel.exchange(zoom_command(0x60, *op), None)

    def test_bad_reads_exit_pc_mode(self):
        data = bytes(8502)
        for files, corrupt in [([data], True), ([data[:-1]], False),
                               ([data+b"x"], False), ([data, b"x"+data[1:]], False)]:
            t = FakeTransport(files, corrupt=corrupt)
            with self.assertRaises(ValueError):
                self.read(t)
            self.assertEqual(t.trace[-2:], [zoom_command(0x60,9), zoom_command(0x53)])

    def test_read_timeout_closes_session(self):
        t = FakeTransport([])
        exchange = t.exchange
        def timeout(request, accept):
            if request.startswith(zoom_command(0x60, 0x20)):
                raise TimeoutError
            return exchange(request, accept)
        t.exchange = timeout
        with self.assertRaises(TimeoutError):
            self.read(t)
        self.assertEqual(t.trace[-2:], [zoom_command(0x60,9), zoom_command(0x53)])

    def test_missing_parser_does_not_open_midi(self):
        with tempfile.TemporaryDirectory() as folder, patch.object(
                reader, "_flst", side_effect=ImportError), patch.object(reader, "list_ports") as ports:
            with self.assertRaisesRegex(RuntimeError, "Missing catalogue dependency"):
                reader.snapshot(Path(folder))
            ports.assert_not_called()

    def test_two_reads_no_overwrite(self):
        original = local_catalogue()
        with tempfile.TemporaryDirectory() as folder:
            def capture():
                return reader.snapshot(Path(folder))
            for _ in range(2):
                t = FakeTransport([original, original])
                result = self.read(t, capture)
                self.assertEqual(result["matched_reads"], 2)
                self.assertEqual((Path(result["directory"]) / reader.FILENAME).read_bytes(), original)
                self.assertEqual(t.trace.count(zoom_command(0x52)), 1)
                self.assertEqual(t.trace.count(zoom_command(0x53)), 1)
            self.assertEqual(len(list(Path(folder).iterdir())), 2)


class RehearsalTests(unittest.TestCase):
    def setUp(self):
        self.old = local_catalogue()
        import_path = str(ROOT / ".tooling/stomphacks/tools-pedal")
        if import_path not in sys.path:
            sys.path.insert(0, import_path)
        import file_session
        self.fs = file_session

    def test_existing_bank_allows_snapshot_but_not_replacement(self):
        from nam2zoom.g1x import _catalogue_plan, catalogue_entries
        installed, _ = _catalogue_plan(self.old)
        self.assertEqual(len(catalogue_entries(installed)), len(catalogue_entries(self.old)) + 1)
        with self.assertRaisesRegex(ValueError, "already exists"):
            _catalogue_plan(installed)

    def test_reject_inactive_or_misidentified_bank(self):
        from nam2zoom.deploy import _flst, BANK_ID, BANK_NAME
        from nam2zoom.g1x import _catalogue_plan
        parser = _flst().zoomzt2.zoomzt2
        for version, eid, active in (("0.01", BANK_ID, False), ("0.02", BANK_ID, True),
                                     ("0.01", BANK_ID+1, True)):
            invalid = parser().add_effect(self.old, BANK_NAME, version, eid, active)
            with patch.object(parser, "add_effect", return_value=invalid):
                with self.assertRaisesRegex(ValueError, "active Compact bank"):
                    _catalogue_plan(self.old)

    def test_in_memory_roundtrip(self):
        buf = bytearray(TEMPLATE.read_bytes())
        buf[LABELS:LABELS+16] = struct.pack("8s8s", b"DEMO", b"EMPTY")
        struct.pack_into("<659f", buf, WEIGHTS, *([0.01]*659))
        struct.pack_into("<I", buf, 8, compute_checksum(buf))
        icon = TEMPLATE.with_name("N2ZBANK.ZIC").read_bytes()
        source = MagicMock()
        source.stat.return_value.st_size = len(buf)
        source.read_bytes.return_value = bytes(buf)
        source.with_suffix.return_value.read_bytes.return_value = icon
        candidate, _ = _preview(source)
        self.assertEqual(candidate.target, 2)
        self.assertTrue(candidate.checksum_valid)
        self.assertEqual(candidate.data[16:132], buf[16:132])
        self.assertEqual(candidate.data[136+302:], buf[136+1261:])
        bmp = candidate.chunks[0].data
        self.assertEqual(len(bmp), 302)
        self.assertEqual(bmp[:2], b"BM")
        self.assertEqual(struct.unpack_from("<iiHH", bmp, 18), (47, 30, 1, 1))
        with tempfile.TemporaryDirectory() as folder:
            saved = Path(folder) / reader.FILENAME
            saved.write_bytes(self.old)
            blocked = rehearse(source, saved, free_bytes=24540)
            self.assertEqual(blocked["blocked"], "insufficient_storage")
            self.assertEqual(blocked["capacity"]["missing_bytes"], 12270)
            self.assertEqual(blocked["events"], [])
            self.assertFalse(blocked["installation_enabled"])
            result = rehearse(source, saved, free_bytes=36810)
            self.assertTrue(result["capacity"]["space_ok"])
            self.assertFalse(result["installation_enabled"])
            self.assertEqual(result["preview_bytes"], 18698)
            self.assertEqual(saved.read_bytes(), self.old)
        self.assertEqual(result["catalogue_sha256"], result["restored_sha256"])
        self.assertTrue(result["original_entries_preserved"])
        self.assertEqual(result["simulated_installed"], result["installed"] + 1)
        self.assertEqual([op for op in result["events"] if op[0] != "read"],
                         [("write", "N2ZBANK.ZD2"), ("write", reader.FILENAME),
                          ("write", reader.FILENAME), ("delete", "N2ZBANK.ZD2")])
        source.write_bytes.assert_not_called()

    def test_abort_before_catalogue_change(self):
        for fault in ("space", "readback", "conflict", "exists"):
            ram = MemorySession(self.old)
            if fault == "space":
                ram.disk_usage = lambda: (10000, 1)
            if fault == "readback":
                ram.download = lambda name: ram.files[name] if name == reader.FILENAME else b"bad"
            if fault == "conflict":
                ram.files[reader.FILENAME] = b"other version"
            if fault == "exists":
                ram.files["bank"] = b"existing"
            before = ram.files.copy()
            with self.assertRaises(self.fs.TransferAborted):
                self.fs.install_effect(ram, [("bank", b"mock")], self.old, b"new")
            self.assertEqual(before, ram.files)
            self.assertNotIn(("write", reader.FILENAME), ram.events)

    def test_retry_or_unresolved(self):
        for fail_count in (1, self.fs.FLST_WRITE_ATTEMPTS):
            ram = MemorySession(self.old)
            def upload(name, data):
                ram.events.append(("write", name))
                n = ram.events.count(("write", name))
                ram.files[name] = data[:-1] if n <= fail_count else data
            ram.upload = upload
            if fail_count == 1:
                self.assertEqual(self.fs.replace_flst(ram, self.old, b"test"), 1)
                self.assertEqual(ram.files[reader.FILENAME], b"test")
            else:
                with redirect_stdout(io.StringIO()), self.assertRaises(self.fs.PedalUnresolved):
                    self.fs.replace_flst(ram, self.old, b"test")
