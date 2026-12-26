"""Package a private pair for offline testing. No device transport or catalogue output."""
from hashlib import sha256
import io
import json
import re
import struct

from zd2 import parse_zd2_bytes, compute_checksum
from .compact import pair_history_bytes
from .deploy import BANK_NAME, BANK_ID, _flst
from .g1x import amp_icon, catalogue_entries

CAB_NAME, CAB_ID = "N2ZCAB.ZD2", 0x05001787
LITE_NAME, LITE_ID = "N2ZLIT.ZD2", 0x05001887
# FOUR group name, opaque group tag and INFO category fields.
DRIVE_NAME, DRIVE_ID = "N2ZLT1.ZD2", 0x03002187
GROUPS = {3: (b"DRIVE", bytes.fromhex("ae0158"), b"DRVDRIVE"),
          4: (b"AMP", bytes.fromhex("f80040"), b"AMPAMP"),
          5: (b"CABINET", bytes.fromhex("ff4000"), b"CABCAB.")}
TARGET = 2  # FOUR only. Do not advertise compatibility with other devices.


def require(condition, message):
    if not condition:
        raise ValueError(message)


def picture(amp, lite=False):
    """Total-display image, vertical strips of eight pixels per byte."""
    width = 23 if amp else 24

    def ink(x, y):
        if x in (0, width-1) or y in (0, 29):
            return True
        if amp:
            return (y in (2, 9, 27) or (4 <= y <= 6 and x % 5 in (1, 2))
                    or (12 <= y <= 24 and 3 <= x <= 19 and (x+y) % 4 == 0))
        if lite and 1 <= x <= 10 and 1 <= y <= 12:
            return (3 <= x <= 4 and 3 <= y <= 10) or (3 <= x <= 8 and 9 <= y <= 10)
        r2 = (2*x-23)**2 + (2*y-29)**2
        return 260 <= r2 <= 360 or r2 < 38 or (y in (2, 27) and 2 < x < 21)

    return bytes(sum(1 << j for j in range(8) if y+j < 30 and ink(x, y+j))
                 for y in range(0, 30, 8) for x in range(width))


def cabinet_icon(lite=False):
    bits = picture(False, lite)
    rows = []
    for y in reversed(range(30)):
        row = sum((1 << (31-x)) for x in range(24)
                  if not bits[(y//8)*24+x] & (1 << (y%8)))
        rows.append(row.to_bytes(4, "big"))
    head = bytearray(amp_icon()[:62])
    struct.pack_into("<I", head, 2, 182)
    struct.pack_into("<I", head, 18, 24)
    struct.pack_into("<I", head, 34, 120)
    return bytes(head) + b"".join(rows)


def catalogue_check(data):
    """Add the two entries in RAM, then remove both in reverse order."""
    grammar = _flst()
    parser = grammar.zoomzt2.zoomzt2()
    current = data
    names = [(BANK_NAME, BANK_ID), (CAB_NAME, CAB_ID)]
    for name, eid in names:
        old = catalogue_entries(current)
        require(not any(r[1].upper() == name or r[3] == eid for r in old), "Name or ID in use")
        changed = parser.add_effect(current, name, "0.01", eid)
        entries = catalogue_entries(changed)
        row = (eid >> 24, name, "0.01", eid, 1)
        require(entries.count(row) == 1 and [e for e in entries if e != row] == old
                and grammar.expect_single_add(current, changed, name)[0], "Unexpected index diff")
        current = changed
    for name, _ in reversed(names):
        current = parser.remove_effect(current, name)
    require(data == current, "Catalogue restoration mismatch")
    return {"snapshot_sha256": sha256(data).hexdigest(), "simulated_restore": True}


def module(manifest):
    from elftools.elf.elffile import ELFFile
    cfg = json.loads(manifest.read_text())
    build = manifest.parent / "build"
    filename = cfg["filename"] + ".ZD2"
    original = parse_zd2_bytes((build / filename).read_bytes())
    drive = filename == DRIVE_NAME
    amp = drive or filename == BANK_NAME
    lite = filename == LITE_NAME
    group = 3 if drive else 4 if amp else 5
    require(original.checksum_valid and original.target == 0x90 and original.version == "0.01"
            and original.group == group and original.effect_id == (DRIVE_ID if drive else BANK_ID if amp else LITE_ID if lite else CAB_ID)
            and original.dspload == (90 if drive else 150 if amp else 48 if lite else 120)
            and (not lite or (original.name == "IR Lite" and cfg["const_blob"]["words"] == 512))
            and (not drive or (cfg["name"]=="DRV MODEL" and cfg["const_blob"]["words"]==328))
            and filename == (DRIVE_NAME if drive else BANK_NAME if amp else LITE_NAME if lite else CAB_NAME), "Unexpected intermediate module")
    blob = bytearray(original.data_chunk.data)
    elf = ELFFile(io.BytesIO(blob))
    text = elf.get_section_by_name(".text")
    const = elf.get_section_by_name(".const")
    require(elf.elfclass == 32 and elf.little_endian and elf["e_machine"] == "EM_TI_C6000"
            and elf["e_type"] == "ET_DYN" and text["sh_addr"] == 0
            and elf["e_entry"] < text.data_size <= 0x7800
            and const["sh_addr"] == 0x80000000
            and {s.name for s in elf.iter_sections() if s["sh_flags"] & 2 and s.data_size}
            == {".text", ".const"}, "Unexpected DSP memory layout")
    symbols = {s.name: s["st_value"] for s in elf.get_section_by_name(".dynsym").iter_symbols()}
    base = const["sh_addr"]
    sym = re.sub("[^a-zA-Z0-9]", "", cfg["name"])
    callback = "Fx_SFX_" + sym
    table = const.data()
    require(symbols[sym] == base and struct.unpack_from("<II", table, 56+28)
            == (symbols[callback+"_init"], symbols[callback]), "Bad callback table")
    data = (manifest.parent / cfg["const_blob"]["init"]).read_bytes()
    offset = symbols[cfg["const_blob"]["symbol"]] - base
    require(len(data) == cfg["const_blob"]["words"] * 4 and table[offset:offset+len(data)] == data,
            "Embedded weights or IR differ")
    pic = picture(amp, lite)
    at = symbols["picEffectType_" + sym] - base
    info = symbols["effectTypeImageInfo"] - base
    require(struct.unpack_from("<III", table, info) == (*cfg["pic_geometry"], base+at)
            and at == info+304 and at+len(pic) <= symbols["_"+callback+"_Coe"] - base
            and table[at:at+len(pic)] == bytes(len(pic)), "Unexpected display layout")
    # A 24 x 32 reservation holds the full 4 pages of a 24 x 30 display.
    data_start = const["sh_offset"]
    struct.pack_into("<I", blob, data_start+info+4, 30)
    blob[data_start+at:data_start+at+len(pic)] = pic

    category, opaque, code = GROUPS[group]
    raw = bytearray(original.data[:128])
    struct.pack_into("<I", raw, 12, TARGET)
    if amp:
        display = cfg["g1x"]["display"].encode("ascii")
        require((display == b"L1 DRIVE" if drive else re.fullmatch(rb"NAM [A-Za-z0-9_-]{1,5}", display)), "Invalid NAM name")
        raw[100:111] = display.ljust(11, b"\0")
        blob[data_start+56:data_start+68] = display.ljust(12, b"\0")
    raw[111:122] = category.ljust(11, b"\0")
    raw[122:125] = opaque
    for chunk in original.chunks:
        content = chunk.data
        if chunk.tag == "ICON":
            content = amp_icon() if amp else cabinet_icon(lite)
        elif chunk.tag == "INFO":
            require(len(content) == 20, "Unexpected INFO")
            content = content[:4] + code.ljust(12, b"\0") + content[16:]
        elif chunk.tag == "DATA":
            content = blob
        raw += chunk.tag.encode("ascii") + struct.pack("<I", len(content)) + content
    raw += original.data[-16:]
    struct.pack_into("<I", raw, 8, compute_checksum(raw))
    result = parse_zd2_bytes(bytes(raw))
    final = ELFFile(io.BytesIO(result.data_chunk.data))
    controls = json.loads(next(c.data for c in result.chunks if c.tag == "PRME"))["Parameters"]
    names = [p["name"] for p in controls]
    require(result.checksum_valid and result.target == TARGET and result.group_name == category.decode()
            and result.effect_id == original.effect_id and result.unknown4 == opaque
            and result.dspload == original.dspload and final.get_section_by_name(".text").data() == text.data()
            and final.get_section_by_name(".const").data()[offset:offset+len(data)] == data
            and names == (["Input", "Bass", "Treb", "Vol"] if amp else ["Level"]),
            "Invalid final FOUR module")
    asm = (build / cfg["kernel"].replace(".c", ".asm")).read_text()
    body = asm.split("FUNCTION NAME: "+callback)[1].split("FUNCTION NAME:")[0]
    stack = int(re.search(r"Local Frame Size\s*:.*?=\s*(\d+) byte", body)[1])
    intervals = [int(v) for v in re.findall(r"ii =\s*(\d+)\s+Schedule found", body)]
    require("CALL" not in (build / (cfg["filename"] + ".audio.dis")).read_text(), "Non-leaf callback")
    if amp:
        require(result.name == display.decode() and final.get_section_by_name(".const").data()[56:68]
                == display.ljust(12, b"\0"), "NAM display mismatch")
    stats = dict(name=filename, effect_id=hex(result.effect_id), controls=names,
                 sha256=sha256(raw).hexdigest(), file_bytes=len(raw), text_bytes=text.data_size,
                 constants_bytes=const.data_size, local_frame_bytes=stack,
                 state_with_guard_bytes=132, coefficient_table_bytes=64,
                 history_bytes=13384 if drive else pair_history_bytes("compact") if amp else len(data),
                 declared_load=result.dspload, loop_intervals=intervals,
                 payload_sha256=sha256(data).hexdigest())
    return bytes(raw), stats


def finish(manifests, catalogue, free):
    from g1x_space import allocated, INDEX_SIZE, MARGIN
    require(free >= 0, "Invalid free space")
    snapshot = catalogue_check(catalogue)
    model = json.loads(manifests[0].read_text())
    require(model["g1x"]["snapshot_sha256"] in (None, snapshot["snapshot_sha256"]),
            "Plan and catalogue snapshots differ")
    pair = [module(path) for path in manifests]
    stats = [s for raw, s in pair]
    require([s["name"] for s in stats] == [BANK_NAME, CAB_NAME], "Expected amp then cabinet")
    minimum = sum(allocated(s["file_bytes"]) for s in stats) + allocated(INDEX_SIZE + MARGIN)
    report = dict(format="nam2zoom.g1x-pair.v1", firmware="2.00", modules=stats, **snapshot,
                  supplied_free=free, minimum_with_reserve=minimum, storage_ok=free >= minimum,
                  combined_history=sum(s["history_bytes"] for s in stats),
                  declared_load_sum=sum(s["declared_load"] for s in stats),
                  sample_rate=44100, frames=16, deadline_us=round(16e6/44100, 3),
                  fir_products_per_block=16 * stats[1]["history_bytes"]//4,
                  hardware_timing_verified=False, hardware_ram_verified=False,
                  installation_enabled=False, hardware_writes=0)
    folder = manifests[0].parent.parent / "offline"
    folder.mkdir(mode=0o700)
    for raw, meta in pair:
        (folder / meta["name"]).write_bytes(raw)
    (folder / "validation.json").write_text(json.dumps(report, indent=2)+"\n", encoding="ascii")
    print(f"Offline only | {folder} | storage {minimum} | install blocked")
    return report
