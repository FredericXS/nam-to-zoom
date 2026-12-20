"""Read-only compatibility report for the v1.2.3 single-model Compact bank."""
import hashlib
import math
from pathlib import Path
import struct

from zd2 import compute_checksum, parse_zd2_bytes
from offline_effect_audit import audit_bytes
from .deploy import BANK_NAME, BANK_ID
from .devices import G1X_FOUR

ROOT = Path(__file__).resolve().parents[2]
# The portable ZIP relocates the tracked Compact assets into release/templates.
# Never substitute another template if the portable one fails its hash check.
TEMPLATE = ROOT / "release/templates/bank-1.ZD2"
if not TEMPLATE.parent.exists() and not (ROOT / "runtime/portable.marker").exists():
    TEMPLATE = ROOT / "release/precompiled/compact/bank-1.ZD2"
TEMPLATE_HASH = "94a02cf32aa61eb8fddbe8e99c4b15949b2627f955e3416923b59720cf9a88c8"
ICON_HASH = "5a8e36db1d3dcd2d49ce7b77e30c362017b6856fb3cd0284b2c2f6afa516baf8"
# Constant offsets bound to the exact template above.
WEIGHTS, LABELS = 12267, 14907


def amp_icon():
    """Original NAM faceplate, 47 x 30, 1-bit BMP for a FOUR amp slot."""
    glyphs = ((17, 25, 21, 19, 17, 17, 17),
              (14, 17, 17, 31, 17, 17, 17),
              (17, 27, 21, 21, 17, 17, 17))
    rows = []
    for y in range(30):
        bits = 0
        for x in range(47):
            black = (x in (1, 45) and 1 <= y <= 28 or
                     y in (1, 8, 28) and 1 <= x <= 45 or
                     4 <= y <= 5 and 4 <= x <= 42 and x % 6 in (1, 2, 3))
            if 11 <= y < 25 and 6 <= x < 42:
                letter, col = divmod(x - 6, 12)
                black = (glyphs[letter][(y - 11) // 2] << (col // 2)) & 16
            if not black:
                bits |= 1 << (63 - x)
        rows.append(bits.to_bytes(8, "big"))
    pixels = b"".join(reversed(rows))
    header = struct.pack("<2sIII", b"BM", 62 + len(pixels), 0, 62)
    dib = struct.pack("<IiiHHIIiiII", 40, 47, 30, 1, 1, 0, len(pixels), 2835, 2835, 0, 0)
    return header + dib + bytes.fromhex("00000000 ffffff00") + pixels


def _preview(path: Path):
    """Confine the candidate to memory. No portable module or hardware output."""
    template = TEMPLATE.read_bytes()
    if hashlib.sha256(template).hexdigest() != TEMPLATE_HASH:
        raise ValueError("Unexpected Compact template")
    if path.stat().st_size != len(template):
        raise ValueError("Expected a single-model v1.2.3 Compact bank")
    raw = path.read_bytes()
    if len(raw) != len(template) or compute_checksum(raw) != int.from_bytes(raw[8:12], "little"):
        raise ValueError("Invalid bank length or CRC")
    icon = path.with_suffix(".ZIC").read_bytes()
    if hashlib.sha256(icon).hexdigest() != ICON_HASH:
        raise ValueError("Unexpected bank icon")
    # Compare every byte outside the CRC, selector and weight arrays.
    for start, end in ((0, 8), (12, WEIGHTS), (WEIGHTS + 659*4, LABELS),
                       (LABELS + 16, len(raw))):
        if raw[start:end] != template[start:end]:
            raise ValueError("Unexpected data outside model fields")
    weights = struct.unpack_from("<659f", raw, WEIGHTS)
    if not all(map(math.isfinite, weights)) or not any(weights):
        raise ValueError("Invalid or empty model")
    labels = []
    for offset in (LABELS, LABELS + 8):
        label = raw[offset:offset+8].rstrip(b"\0")
        if not 1 <= len(label) <= 5 or any(c not in b"ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789_-" for c in label):
            raise ValueError("Invalid selector")
        labels.append(label.decode())
    if labels[1] != "EMPTY":
        raise ValueError("Expected a single model")
    errors = audit_bytes(raw, icon, {})
    if errors:
        raise ValueError("Bank audit failed: " + ", ".join(errors))
    original = parse_zd2_bytes(raw)
    frame = original.chunks[0]
    if frame.tag != "ICON" or frame.offset != 128 or frame.length != 1261:
        raise ValueError("Unexpected MS Plus icon layout")
    bmp = amp_icon()
    suffix = raw[frame.offset + 8 + frame.length:]
    preview = bytearray(raw[:frame.offset + 4] + struct.pack("<I", len(bmp)) + bmp + suffix)
    struct.pack_into("<I", preview, 12, 2)
    struct.pack_into("<I", preview, 8, compute_checksum(preview))
    candidate = parse_zd2_bytes(bytes(preview))
    if (not candidate.checksum_valid or candidate.target != 2 or
            candidate.effect_id != BANK_ID or candidate.dspload != 150 or
            candidate.version != "0.01" or raw[:8] != preview[:8] or raw[16:132] != preview[16:132]
            or candidate.chunks[0].data != bmp or preview[136 + len(bmp):] != suffix
            or candidate.data_chunk.data != original.data_chunk.data):
        raise ValueError("Unexpected changes in the G1X preview")
    return candidate, dict(device=G1X_FOUR.name, firmware=G1X_FOUR.firmware,
                sha256=hashlib.sha256(raw).hexdigest(), labels=labels,
                source_target=hex(raw[12]), proposed_target="0x02",
                proposed_crc32=hex(candidate.checksum), dsp_reserved=candidate.dspload,
                preview_sha256=hashlib.sha256(preview).hexdigest(),
                preview_bytes=len(preview), preview_icon="BMP 47x30 1bpp",
                installation_enabled=False, hardware_verified=False)


def inspect_bank(path: Path):
    return _preview(path)[1]


def catalogue_entries(data: bytes):
    """Use only the parser in the portable runtime. No MIDI session."""
    from .deploy import _flst
    grammar = _flst()
    if len(data) != grammar.FLST_SIZE:
        raise ValueError("Unexpected G1X catalogue size")
    ok, errors, entries = grammar.validate_flst(data)
    if not ok or not any(row[0] == 4 for row in entries):
        raise ValueError(f"Invalid G1X catalogue {errors}")
    if (len({e[1].upper() for e in entries}) != len(entries)
            or len({e[3] for e in entries}) != len(entries)
            or any(e[4] not in (0, 1) for e in entries)):
        raise ValueError("Duplicate filename, duplicate effect ID or unknown installed flag")
    return entries


def _catalogue_plan(data: bytes):
    from .deploy import _flst
    entries = catalogue_entries(data)
    grammar = _flst()
    name, eid = BANK_NAME, BANK_ID
    if any(row[1].upper() == name or row[3] == eid for row in entries):
        raise ValueError("Bank name or ID already exists")
    parser = grammar.zoomzt2.zoomzt2()
    simulated = parser.add_effect(data, name, "0.01", eid)
    ok, errors = grammar.expect_single_add(data, simulated, name)
    if not ok:
        raise ValueError(f"Unexpected catalogue changes {errors}")
    # A filename-only diff would also accept an inactive or misidentified bank.
    after = catalogue_entries(simulated)
    expected = (eid >> 24, name, "0.01", eid, 1)
    if after.count(expected) != 1 or [e for e in after if e != expected] != entries:
        raise ValueError("Expected one active Compact bank and unchanged original entries in order")
    restored = parser.remove_effect(simulated, name)
    if restored != data:
        raise ValueError("Catalogue did not round-trip exactly")
    return simulated, dict(entries=len(entries), installed=sum(e[4] for e in entries),
                           simulated_entries=len(entries)+1, exact_restore=True)


def simulate_catalogue(data: bytes):
    return _catalogue_plan(data)[1]


def compare_catalogues(reference: bytes, current: bytes):
    """Compare two local snapshots by effect ID, independent of row order."""
    def index(data):
        return {eid: dict(filename=name, version=version, installed=bool(flag))
                for _, name, version, eid, flag in catalogue_entries(data)}

    old, new = index(reference), index(current)
    common = old.keys() & new.keys()

    def rows(table, ids):
        return {f"0x{eid:08x}": table[eid] for eid in sorted(ids)}

    def summary(data, table):
        return dict(sha256=hashlib.sha256(data).hexdigest(), entries=len(table),
                    installed=sum(row["installed"] for row in table.values()))

    changes = {}
    for eid in sorted(common):
        before, after = old[eid], new[eid]
        if before != after:
            changes[f"0x{eid:08x}"] = dict(before=before, after=after)
    return dict(reference=summary(reference, old), current=summary(current, new),
                identical=reference == current,
                order_changed=([k for k in old if k in common] !=
                               [k for k in new if k in common]),
                added=rows(new, new.keys() - old.keys()),
                removed=rows(old, old.keys() - new.keys()), changed=changes,
                bank_conflicts=rows(new, {eid for eid, row in new.items()
                                          if eid == BANK_ID or row["filename"].upper() == BANK_NAME}))
