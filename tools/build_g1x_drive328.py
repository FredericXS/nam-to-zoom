"""Build the empty G1X DRIVE 328 template with the TI SDK. No captures, USB or index."""
from pathlib import Path
import argparse
import io
import os
import json
import shutil
import struct

from elftools.elf.elffile import ELFFile
from build_g1x_pair import compile_module, ROOT, STOMPHACKS, TOOLCHAIN
from nam2zoom.g1x_amp import PARAMS
from nam2zoom.g1x_pair import module, require, DRIVE_NAME, DRIVE_ID
from zd2 import parse_zd2_bytes


def build(out,ti,sdk):
    out.mkdir(mode=0o700,parents=True)
    for name in ('drive_pair.c','drive_pair.h','compact_pair.h','compact_kernel.h'):
        shutil.copyfile(ROOT/'dsp/nam_a2_compact'/name,out/name)
    shutil.copyfile(ROOT/'dsp/g1x_four/amp.c',out/'amp.c')
    (out/'drive.c').write_text('#define G1X_DRIVE328 1\n#include "amp.c"\n')
    (out/'weights.f32').write_bytes(bytes(328*4))
    cfg=dict(name='DRV MODEL',filename=Path(DRIVE_NAME).stem,id=f'{DRIVE_ID:08x}',version='0.01',
             allow_any_id=True,scaffold='cleanroom',kernel_section='text',state_bytes=128,
             pic_geometry=[23,30],kernel='drive.c',description='Two-channel drive, 328 weights.',
             opt_level=3,opt_for_space=None,allow_stack=True,kernel_cflags=['--keep_asm'],
             dspload=90,const_blob=dict(symbol='N2ZBankWeights',words=328,init='weights.f32'),
             params=[dict(name=n,slot=s,max=100,default=50) for n,s in PARAMS],
             g1x=dict(display='L1 DRIVE'))
    spec=out/'drive.json'
    spec.write_text(json.dumps(cfg,indent=2))
    compile_module(spec,sdk,ti)
    raw,stats=module(spec)
    data=parse_zd2_bytes(raw).data_chunk.data
    elf=ELFFile(io.BytesIO(data))
    const=elf.get_section_by_name('.const')
    base=raw.index(data)+const['sh_offset']
    syms={s.name:s['st_value'] for s in elf.get_section_by_name('.dynsym').iter_symbols()}
    offset=base+syms['N2ZBankWeights']-const['sh_addr']
    require(raw[offset:offset+1312]==bytes(1312) and raw[base+56:base+64]==b'L1 DRIVE','template')
    stats.update(name_offset=base+56,weights_offset=offset)
    (out/'drive328.bin').write_bytes(raw)
    print(json.dumps(stats,indent=2))


if __name__=='__main__':
    cli=argparse.ArgumentParser(description=__doc__)
    cli.add_argument('out',type=Path)
    cli.add_argument('--ti',type=Path,default=TOOLCHAIN)
    cli.add_argument('--sdk',type=Path,default=Path(os.getenv('NAM2ZOOM_STOMPHACKS',STOMPHACKS)))
    args=cli.parse_args()
    build(args.out.resolve(),args.ti,args.sdk)
