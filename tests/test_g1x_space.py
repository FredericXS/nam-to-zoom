"""G1X storage limits and the read-only MIDI command sequence."""
from contextlib import nullcontext
from pathlib import Path
import sys
import unittest
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "tools"))
from msplus_protocol import IDENTITY_REQUEST, zoom_command
import g1x_space as space


def response(total, available):
    def field(n):
        return bytes((n >> k) & 127 for k in (0, 7, 14, 21, 28))
    return space.PREFIX + bytes([1, 0, 8, 0]) + field(total) + field(available) + bytes(5)


class SpaceTests(unittest.TestCase):
    def test_pages(self):
        self.assertEqual(space.plan(24540)["missing_bytes"], 12270)
        self.assertEqual(space.plan(24540)["bank_allocation"], 20450)
        self.assertFalse(space.plan(36809)["space_ok"])
        self.assertTrue(space.plan(36810)["space_ok"])
        self.assertFalse(space.plan(36810, 20451)["space_ok"])
        with self.assertRaises(ValueError):
            space.plan(-1)

    def read(self, reply, version=b"2.00"):
        self.sent = []
        def exchange(packet, accept):
            self.sent.append(packet)
            if packet == IDENTITY_REQUEST:
                result = bytes.fromhex("7e 00 06 02 52 6e 00 0d 00") + version
            elif packet == space.QUERY:
                result = reply
            else:
                result = packet
            self.assertTrue(accept(result))
            return result
        port = ["ZOOM G Series"]
        with patch.object(space, "list_ports", return_value=(port, port)), patch.object(
                space, "open_default_device", return_value=nullcontext(self)):
            self.exchange = exchange
            return space.query()

    def test_only_identity_mode_and_disk_query(self):
        result = self.read(response(3087950, 24540))
        self.assertEqual(result["free_bytes"], 24540)
        self.assertFalse(result["space_ok"])
        self.assertEqual(self.sent, [IDENTITY_REQUEST, zoom_command(0x52),
                                     zoom_command(0x60, 0x29, 0, 0, 0, 0, 0), zoom_command(0x53)])

    def test_invalid_device_or_reply(self):
        with self.assertRaises(ValueError):
            self.read(b"", b"2.01")
        self.assertEqual(self.sent, [IDENTITY_REQUEST])
        for reply in [space.PREFIX, response(0, 0), response(4090, 8180), response(3087950, 24541)]:
            with self.assertRaises(ValueError):
                self.read(reply)
            self.assertEqual(self.sent[-1], zoom_command(0x53))
