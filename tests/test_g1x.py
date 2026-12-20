from pathlib import Path
import struct
import sys
import unittest
from unittest.mock import MagicMock, patch

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "tools"))
import msplus
from msplus_protocol import IDENTITY_REQUEST
from nam2zoom.devices import require_supported_device
from nam2zoom.g1x import TEMPLATE, LABELS, WEIGHTS, inspect_bank
from zd2 import compute_checksum


class G1XTests(unittest.TestCase):
    def test_probe_only(self):
        transport = MagicMock()
        transport.__enter__.return_value = transport
        ports = (["ZOOM G Series"], ["ZOOM G Series"])
        with patch.object(msplus, "list_ports", return_value=ports), patch.object(
                msplus, "open_default_device", return_value=transport):
            for version, status in [(b"2.00", "read_only"), (b"1.00", "unsupported")]:
                transport.exchange.reset_mock()
                # Model the four decoded fields reported by the Windows v1.2.3
                # identify command. The user did not capture raw SysEx packets.
                transport.exchange.return_value = bytes.fromhex("7e 00 06 02 52 6e 00 0d 00") + version
                self.assertEqual(msplus.probe_device()["status"], status)
                self.assertEqual(transport.exchange.call_count, 1)
                self.assertEqual(transport.exchange.call_args.args[0], IDENTITY_REQUEST)
        with self.assertRaises(ValueError):
            require_supported_device(0x6e, 13, "2.00")

    @unittest.skipUnless(TEMPLATE.exists(), "requires official v1.2.3 portable templates")
    def test_simulation(self):
        bank = MagicMock()
        buf = bytearray(TEMPLATE.read_bytes())
        bank.stat.return_value.st_size = len(buf)
        bank.with_suffix.return_value.read_bytes.return_value = TEMPLATE.with_name("N2ZBANK.ZIC").read_bytes()
        buf[LABELS:LABELS+16] = struct.pack("8s8s", b"Amp", b"EMPTY")
        for mode in ("zero", "ok", "corrupt", "nan", "code", "icon"):
            struct.pack_into("<f", buf, WEIGHTS, {"zero":0, "nan":float("nan")}.get(mode, 1))
            if mode == "code":
                buf[9000] ^= 1
            if mode == "icon":
                buf[9000] ^= 1
                bank.with_suffix.return_value.read_bytes.return_value = b""
            struct.pack_into("<I", buf, 8, compute_checksum(buf) ^ int(mode=="corrupt"))
            bank.read_bytes.return_value = bytes(buf)
            if mode == "ok":
                result = inspect_bank(bank)
                self.assertFalse(result["installation_enabled"])
                self.assertEqual(result["source_target"], "0x90")
            else:
                with self.assertRaises(ValueError, msg=mode):
                    inspect_bank(bank)
            bank.write_bytes.assert_not_called()


class CatalogueTests(unittest.TestCase):
    def test_stock_roundtrip(self):
        import os
        from nam2zoom.g1x import simulate_catalogue
        source = os.getenv("G1X_STOCK_CATALOGUE")
        if not source:
            self.skipTest("set G1X_STOCK_CATALOGUE to the factory 2.00 FLST_SEQ.ZT2")
        data = Path(source).read_bytes()
        self.assertEqual(simulate_catalogue(data), dict(entries=148, installed=84,
                                                        simulated_entries=149, exact_restore=True))
        for broken in (data[:-1], bytes(len(data)), data.replace(b"MS4X12GB.ZD2", b"N2ZBANK.ZD2\0")):
            with self.assertRaises(ValueError):
                simulate_catalogue(broken)

    def test_diff_tracks_reorder_and_version_separately_from_status(self):
        import os
        from nam2zoom.deploy import _flst
        from nam2zoom.g1x import compare_catalogues
        source = os.getenv("G1X_STOCK_CATALOGUE")
        if not source:
            self.skipTest("requires stock catalogue")
        stock = Path(source).read_bytes()
        codec = _flst().zoomzt2.ZT2
        table = codec.parse(stock)
        rows = table[1][0].effects
        rows[0].installed = 0
        rows[1].version = "9.99"
        rows[0], rows[1] = rows[1], rows[0]
        diff = compare_catalogues(stock, codec.build(table))
        self.assertEqual(diff["current"]["installed"], 83)
        self.assertEqual(len(diff["changed"]), 2)
        self.assertTrue(diff["order_changed"])
        self.assertFalse(diff["added"] or diff["removed"] or diff["bank_conflicts"])
        self.assertFalse(diff["changed"][f"0x{rows[1].id:08x}"]["after"]["installed"])
        self.assertEqual(diff["changed"][f"0x{rows[0].id:08x}"]["after"]["version"], "9.99")

    def test_diff_reports_added_bank_and_existing_id_conflict(self):
        import os
        from nam2zoom.g1x import _catalogue_plan, compare_catalogues
        source = os.getenv("G1X_STOCK_CATALOGUE")
        if not source:
            self.skipTest("requires stock catalogue")
        stock = Path(source).read_bytes()
        planned, _ = _catalogue_plan(stock)
        diff = compare_catalogues(stock, planned)
        self.assertFalse(diff["changed"] or diff["removed"] or diff["order_changed"])
        self.assertEqual(diff["added"]["0x04001787"]["filename"], "N2ZBANK.ZD2")
        self.assertEqual(diff["added"], diff["bank_conflicts"])
        self.assertEqual(compare_catalogues(planned, stock)["removed"], diff["added"])
        with self.assertRaises(ValueError):
            compare_catalogues(stock, stock[:-1])
