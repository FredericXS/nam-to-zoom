"""Build and audit an empty Android IR Lite template for G1X FOUR."""
from pathlib import Path
from io import BytesIO
import sys
import os
import json
import numpy as np
from elftools.elf.elffile import ELFFile

ROOT=Path(__file__).resolve().parents[1]
sys.path.insert(0,str(ROOT/'tools'))
from build_g1x_pair import cabinet,compile_module
from nam2zoom.g1x_pair import module,require
from zd2 import parse_zd2_bytes


def build(folder):
    taps=np.zeros(512,dtype='<f4')
    spec=cabinet(folder,taps,lite=True)
    compile_module(spec,Path(os.environ['NAM2ZOOM_STOMPHACKS']),Path(os.environ['G1X_TI_CGT']))
    raw,stats=module(spec)
    z=parse_zd2_bytes(raw)
    elf=ELFFile(BytesIO(z.data_chunk.data))
    const=elf.get_section_by_name('.const')
    coeff=elf.get_section_by_name('.dynsym').get_symbol_by_name('G1XCabCoefficients')[0]
    pos=z.data_chunk.offset+8+const['sh_offset']+coeff['st_value']-const['sh_addr']
    require(raw[pos:pos+2048]==taps.tobytes() and stats['history_bytes']==2048
            and stats['local_frame_bytes']==0, 'IR Lite coefficient or stack mismatch')
    print(json.dumps(dict(offset=pos,**stats),indent=2))
    (ROOT/'release/g1x-ir-lite.bin').write_bytes(raw)


if __name__=='__main__':
    build(Path(sys.argv[1]).resolve())
