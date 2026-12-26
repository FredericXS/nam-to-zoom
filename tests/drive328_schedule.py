"""Check the TI 8.3.1 assembly used for DRIVE 328 and VXTB3.
Compares steady-state residual loops, not elapsed DSP cycles. Deliberately
rejects a new schedule: re-check control flow before updating the labels.
"""
from pathlib import Path
import re
import sys


def packets(asm):
    count=0
    labels,branches={},{}
    for line in asm.splitlines():
        if match:=re.match(r'^\$C\$L(\d+):',line):
            labels[int(match[1])]=count
        if match:=re.search(r'BRANCHCC OCCURS \{\$C\$L(\d+)\}',line):
            branches[int(match[1])]=count
        code=line.split(';')[0].strip()
        # || continues the same execution packet. Count explicit NOP waits.
        if re.match(r'^(?:\[.*?\]\s+)?[A-Z]+\s',code):
            wait=re.search(r'NOP\s+(\d+)',code)
            count+=int(wait[1]) if wait else 1
    return labels,branches


def compare(amp,drive):
    old=amp.split('FUNCTION NAME: Fx_SFX_NAMMODEL')[1]
    new=drive.split('FUNCTION NAME: Fx_SFX_DRVMODEL')[1]
    a,back=packets(old)
    d,_=packets(new)
    # L31 has an inner L32 loop of three output channels. Its first
    # iteration is already counted in the outer label-to-backedge span.
    inner=back[32]-a[32]
    outer=back[31]-a[31]
    assert (outer,inner)==(129,53)
    amp_body=14*(outer+2*inner)
    # L28 is software-pipelined, so include both fill and drain and
    # conservatively charge the entire kernel once for each layer.
    assert re.search(r'ii =\s*58 Schedule found',new)
    assert d[29]-d[28]==58
    drive_body=d[30]-d[27]+13*(d[29]-d[28])
    print('Residual loop packet estimate per two samples:',amp_body,drive_body)
    print('Excluded: controls, output head, cache stalls, firmware and allocation.')


if __name__=='__main__':
    compare(Path(sys.argv[1]).read_text(),Path(sys.argv[2]).read_text())
