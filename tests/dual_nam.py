"""Host-only two-NAM callback test. Arguments: G1X amp build folder + DRIVE (328 or 659 floats) + AMP (659 floats)."""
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
        count=len(data)//4
        assert count in ((328,659) if name=='drive' else (659,))
        assert all(abs(x)<=16 for x in struct.unpack(f'<{count}f',data))
        if count==328: cc.append('-DTEST_DRIVE328')
        define='#define G1X_DRIVE328' if count==328 else f'#define compact_process_pair {name}_pair'
        unit=d/(name+'_unit.c')
        unit.write_text(f'''#include "sh_params.h"
#undef SH_AUDIO_FN
#define SH_AUDIO_FN {name}
{define}
#define N2ZBankWeights {name}_weights
#include "amp.c"
const uint32_t N2ZBankWeights[NET_WORDS]={{
''' + ','.join(map(str,struct.unpack(f'<{count}I',data)))+'};\n')
        obj=d/(name+'.o')
        subprocess.run(cc+['-I'+str(root/'dsp/g1x_four'),'-c',unit,'-o',obj],check=True)
        objects.append(obj)
    exe=d/'dual'
    subprocess.run(cc+[root/'tests/dual_nam_probe.c',root/'dsp/nam_a2_compact/compact_kernel.c',*objects,'-lm','-o',exe],check=True)
    subprocess.run([exe],check=True)
