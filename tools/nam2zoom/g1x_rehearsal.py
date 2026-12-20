"""Run the bundled transfer engine against RAM only. No MIDI backend."""
from pathlib import Path
import hashlib
import sys

from .deploy import BANK_NAME, STOMP, _flst
from .g1x import _catalogue_plan, _preview


class MemorySession:
    """File-level model. Does not emulate SysEx transport, flash or DSP."""
    def __init__(self, catalogue):
        self.files = {"FLST_SEQ.ZT2": catalogue}
        self.events = []

    def download(self, name):
        self.events.append(("read", name))
        return self.files[name]

    def upload(self, name, data):
        self.events.append(("write", name))
        self.files[name] = bytes(data)

    def delete(self, name):
        self.events.append(("delete", name))
        del self.files[name]

    def file_check(self, name):
        return name in self.files

    def disk_usage(self):
        size = 1024 * 1024
        return size, size - sum(map(len, self.files.values()))

    def abort(self):
        return True

    def close(self):
        pass

    def log(self, message):
        pass


def rehearse(bank: Path, catalogue: Path):
    source = catalogue.read_bytes()
    planned, summary = _catalogue_plan(source)
    candidate, report = _preview(bank)
    if str(STOMP / "tools-pedal") not in sys.path:
        sys.path.insert(0, str(STOMP / "tools-pedal"))
    import file_session as engine
    session = MemorySession(source)
    initial = session.files.copy()
    # G1X stock effects carry their icon inside the ZD2. A separate ZIC
    # remains a PC-side validation input, not a file in this simulation.
    engine.install_effect(session, [(BANK_NAME, candidate.data)], source, planned)
    if session.files != {engine.FLST_NAME: planned, BANK_NAME: candidate.data}:
        raise ValueError("Simulated install differs from plan")
    # Derive the removal from the simulated live list, never substitute a
    # factory baseline. All original installed flags must survive the round trip.
    active = session.download(engine.FLST_NAME)
    session.close()
    grammar = _flst()
    restored = grammar.zoomzt2.zoomzt2().remove_effect(active, BANK_NAME)
    ok, problems = grammar.expect_single_remove(active, restored, BANK_NAME)
    if not ok or restored != source:
        raise ValueError(f"Removal would change the original catalogue: {problems}")
    engine.uninstall_effect(session, [BANK_NAME], active, restored)
    if session.files != initial:
        raise ValueError("Simulated removal did not restore original files")
    return dict(**report, **summary, catalogue_sha256=hashlib.sha256(source).hexdigest(),
                simulated_installed=summary["installed"] + 1,
                restored_sha256=hashlib.sha256(session.files[engine.FLST_NAME]).hexdigest(),
                original_entries_preserved=True, storage="RAM only", events=session.events)
