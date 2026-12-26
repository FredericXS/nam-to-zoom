"""Host-only two-NAM callback test. Arguments: G1X amp build folder + two private 659-float files."""
from pathlib import Path
import subprocess
import struct
import sys
import tempfile

root=Path(__file__).resolve().parents[1]
build=Path(sys.argv[1]).resolve()
with tempfile.TemporaryDirectory() as tmp:
    d=Path(tmp)
    cc=['cc','-O2','-std=c11','-fno-strict-aliasing','-fno-pie','-no-pie',
        '-I'+str(build),'-I'+str(root/'dsp/nam_a2_compact')]
    objects=[]
    for name,path in zip(('drive','amp'),sys.argv[2:4]):
        data=Path(path).read_bytes()
        assert len(data)==659*4 and all(abs(x)<=16 for x in struct.unpack('<659f',data))
        unit=d/(name+'_unit.c')
        unit.write_text(f'''#include "sh_params.h"
#undef SH_AUDIO_FN
#define SH_AUDIO_FN {name}
#define compact_process_pair {name}_pair
#define N2ZBankWeights {name}_weights
#include "amp.c"
const uint32_t N2ZBankWeights[PAIR_WEIGHTS]={{
''' + ','.join(map(str,struct.unpack('<659I',data)))+'};\n')
        obj=d/(name+'.o')
        subprocess.run(cc+['-I'+str(root/'dsp/g1x_four'),'-c',unit,'-o',obj],check=True)
        objects.append(obj)
    exe=d/'dual'
    subprocess.run(cc+[root/'tests/dual_nam_probe.c',*objects,'-lm','-o',exe],check=True)
    subprocess.run([exe],check=True)
