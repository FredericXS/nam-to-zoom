"""Replay the Windows reader against the Java reader with a local index. No MIDI."""
import hashlib
from pathlib import Path
import subprocess
import sys
import tempfile

APP = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(APP.parents[1] / 'tools'))
from nam2zoom.g1x import _catalogue_plan, catalogue_entries
from nam2zoom.g1x_reader import ReadChannel, FILENAME
from nam2zoom.g1x_pair import CAB_ID, CAB_NAME
from nam2zoom.deploy import _flst
from msplus_midi import ReadOnlyMSPlus
from msplus_protocol import IDENTITY_REQUEST
from g1x_space import read_space
from mock_pedal import MockPedal


def replay(root, index, nam, cab):
    rows = []
    files={FILENAME:index}
    if cab: files[CAB_NAME]=bytes(11479)
    class Wire:
        def __init__(self):
            self.mock = MockPedal(files, disk_available=241310)

        def exchange(self, payload, accept):
            if payload == IDENTITY_REQUEST:
                b = bytes.fromhex('7e000602526e000d00322e3030')
            else:
                self.mock.send(list(payload))
                b = bytes(self.mock.recv(1))
                if b[3:6] == bytes.fromhex('600429'):
                    b = b[:10]+bytes((3087950 >> i) & 127 for i in range(0,35,7))+b[15:]
            assert accept(b)
            rows.append(payload.hex()+' '+b.hex())
            return b

    wire = Wire()
    channel = ReadChannel(wire)
    with ReadOnlyMSPlus(channel) as pedal:
        pedal.identify()
        pedal.enable_pc_mode()
        read_space(channel)
        for _ in range(2):
            assert pedal.download_file(FILENAME,expected_size=8502)==index
        if cab:
            # The desktop read-only channel restricts filenames to FLST.
            ReadOnlyMSPlus(wire).download_file(CAB_NAME,expected_size=11479)
    assert wire.mock.pcmode == 0 and wire.mock.files == files
    path = root/'trace.txt'
    path.write_text('\n'.join(rows))
    effects = catalogue_entries(index)
    subprocess.run(['java','-cp',str(root),'io.github.fredericxs.neuralfour.Replay',str(path),
                    hashlib.sha256(index).hexdigest(),str(len(effects)),str(sum(e[4] for e in effects)),
                    str(nam),str(cab)], check=True)


with tempfile.TemporaryDirectory() as tmp:
    root = Path(tmp)
    subprocess.run(['javac','-encoding','UTF-8','-d',tmp,str(APP/'src/Four.java'),
                    str(APP/'tests/Replay.java')], check=True)
    data = Path(sys.argv[1]).read_bytes()
    replay(root,data,False,False)
    added = _catalogue_plan(data)[0]
    replay(root,added,True,False)
    pair = _flst().zoomzt2.zoomzt2().add_effect(added, CAB_NAME, "0.01", CAB_ID)
    replay(root,pair,True,True)
