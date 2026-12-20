"""Read the G1X FOUR factory-format effect list. No patch or pedal write API."""
import hashlib
import json
from pathlib import Path
import tempfile

from msplus_midi import ReadOnlyMSPlus, list_ports, open_default_device
from msplus_protocol import IDENTITY_REQUEST, filename_request, zoom_command
from .devices import G1X_FOUR
from .deploy import _flst
from .g1x import catalogue_entries

FILENAME = "FLST_SEQ.ZT2"
SIZE = 8502
# Limit the generic transport to identity, temporary PC mode and one file read.
READ_COMMANDS = frozenset((
    IDENTITY_REQUEST, zoom_command(0x52), zoom_command(0x53),
    filename_request(0x20, FILENAME, 2, *([0] * 9)),
    zoom_command(0x60, 5, 0),
    zoom_command(0x60, 0x22, 0x14, 0x2f, 0x60, 0, 0x0c, 0, 4, 0, 0, 0),
    zoom_command(0x60, 0x21, 0x40, 0, 0, 0, 0), zoom_command(0x60, 9)
))


class ReadChannel:
    def __init__(self, transport):
        self.transport = transport

    def exchange(self, payload, accept):
        if payload not in READ_COMMANDS:
            raise ValueError("Not a G1X catalogue read command")
        return self.transport.exchange(payload, accept)


def _one_port(names):
    matches = [n for n in names if "ZOOM G SERIES" in n.upper()]
    if len(matches) != 1:
        raise ValueError("Connect one ZOOM G Series pedal in normal mode")
    return matches[0]


def read_catalogue():
    inputs, outputs = list_ports()
    with open_default_device(_one_port(inputs), _one_port(outputs), timeout=3) as transport:
        with ReadOnlyMSPlus(ReadChannel(transport)) as pedal:
            identity = pedal.identify()
            if (identity.family_code, identity.model_number, identity.version) != G1X_FOUR.identity:
                raise ValueError(f"Expected G1X FOUR 2.00 in normal mode, received {identity}")
            pedal.enable_pc_mode()
            first = pedal.download_file(FILENAME, expected_size=SIZE)
            second = pedal.download_file(FILENAME, expected_size=SIZE)
            if first != second:
                raise ValueError("Catalogue reads disagree")
    return first


def snapshot(parent: Path):
    if not parent.is_dir():
        raise ValueError("Choose an existing directory")
    # A source checkout may lack the portable catalogue parser. Fail before MIDI.
    try:
        _flst()
    except ImportError as exc:
        raise RuntimeError("Missing catalogue dependency. Use the complete v1.2.3 portable package.") from exc
    data = read_catalogue()
    entries = catalogue_entries(data)
    report = dict(device=G1X_FOUR.name, firmware=G1X_FOUR.firmware,
                  catalogue_sha256=hashlib.sha256(data).hexdigest(),
                  matched_reads=2, entries=len(entries), installed=sum(e[4] for e in entries))
    dest = Path(tempfile.mkdtemp(prefix="G1X-read-", dir=parent))
    target = dest / FILENAME
    target.write_bytes(data)
    if target.read_bytes() != data:
        raise OSError("Local catalogue verification failed")
    (dest / "report.json").write_text(json.dumps(report, indent=2), encoding="utf-8")
    return dict(directory=str(dest), **report)
