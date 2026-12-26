"""Compare Android cabinet output and file sessions with the desktop implementation."""
import hashlib
from pathlib import Path
import subprocess
import sys
import tempfile
import struct
import zipfile
import numpy as np
import soundfile as sf

APP = Path(__file__).resolve().parents[1]
ROOT = APP.parents[1]
sys.path.insert(0,str(ROOT/'tools'))
import g1x_ir as ir
from mock_pedal import MockPedal, Fault
from msplus_protocol import IDENTITY_REQUEST
from zd2 import parse_zd2_bytes

CAT,BANK,CAB = ir.CAT,ir.BANK_NAME,ir.CAB_NAME
with tempfile.TemporaryDirectory() as tmp:
    d=Path(tmp)
    subprocess.run(['javac','-encoding','UTF-8','-d',tmp,
                    *(str(APP/'src'/f'{x}.java') for x in ('Cab','Install','Four','Discovery')),
                    str(APP/'tests/Trial.java')],check=True)
    cmd=['java','-cp',tmp,'io.github.fredericxs.neuralfour.Trial',tmp]
    app=ROOT/'release/G1X-IR.pyz'
    with zipfile.ZipFile(app) as z:
        template=z.read('1.bin')
    (d/'cab.bin').write_bytes(template)
    for rate in (44100,48000,88200,96000):
        for t in ('PCM_16','PCM_24','PCM_32','FLOAT'):
            sf.write(d/f'{rate}-{t}.wav',[0.,.9,-.55,.1,.05]+[0.]*20,rate,subtype=t)
    for i,data in enumerate((np.zeros(12),np.ones((32,2)),[np.nan],np.ones(2000),np.ones(44100))):
        sf.write(d/f'bad{i}.wav',data,44100,subtype='FLOAT')
    sf.write(d/'test.wav',[.5,-.125,.015625],44100,subtype='PCM_24')
    subprocess.run(cmd+['convert'],check=True)
    for f in d.glob('*.wav.bin'):
        raw=f.read_bytes()
        assert len(raw)==11479 and parse_zd2_bytes(raw).checksum_valid
        if f.name.startswith('44100') or f.name.startswith('test'):
            assert raw==ir.make_cab(template,ir.read_wav(f.with_suffix('')))
        coefs=np.frombuffer(raw,dtype='<f4',count=1536,offset=3086)
        assert .01 < np.max(np.abs(np.fft.rfft(coefs.astype('d'),65536)))<=1.00001
    assert len(list(d.glob('*.wav.bin')))==17
    if len(sys.argv)<2:
        print("WAV OK. Supply a private VXTB3 plan for MIDI tests.")
        sys.exit(0)
    old,new,bank,cab=ir.prepare(Path(sys.argv[1]),app,d/'test.wav')
    success={'ok','retry','other_marker','other_shape'}
    for mode in ['ok','nam','catalogue','occupied','storage','corrupt','lost','retry','index_lost',
                 'other_marker','other_shape','ref_present','short','unexpected_code','late_change',
                 'occupied_other_marker','catalogue_error','all_zero']:
        checked=None
        checks=0
        files={CAT:old,BANK:bank}
        if mode=='nam': files[BANK]=bytes(len(bank))
        if mode in ('occupied','occupied_other_marker'): files[CAB]=b'reserved'
        if mode=='ref_present': files['NFCK021.ZD2']=b'reserved'
        pedal=MockPedal(files,disk_available=20450 if mode=='storage' else 241310)
        if mode in ('corrupt','retry'):
            pedal.fault=Fault('corrupt_stored',name=CAT if mode=='retry' else CAB,block=3)
        if mode in ('index_lost','lost'):
            pedal.fault=Fault('dead',name=CAT if mode=='index_lost' else CAB,sub=ir.fs.SUB_WRITE_BLOCK,block=2)
        sha='invalid' if mode=='catalogue' else hashlib.sha256(old).hexdigest()
        proc=subprocess.Popen(cmd+['ok' if mode in success else mode,sha],stdin=subprocess.PIPE,stdout=subprocess.PIPE)
        while True:
            n=proc.stdout.read(4)
            if not n: break
            wire=proc.stdout.read(struct.unpack('>I',n)[0])
            assert wire[0]==240 and wire[-1]==247 and max(wire[1:-1])<128
            msg=wire[1:-1]
            if msg==IDENTITY_REQUEST:
                b=bytes.fromhex('7e000602526e000d00322e3030')
            else:
                pedal.send(list(msg))
                b=pedal.recv(1)
                if msg[3:5]==bytes.fromhex('6025'):
                    checked=msg[7:-1].decode()
                    assert checked in (CAT,CAB,'NFCK021.ZD2')
                elif checked is not None and msg[3:5]==bytes.fromhex('6005'):
                    # Synthetic variations for the same status word. No hardware dump assumed.
                    if checked==CAB: checks+=1
                    if mode in ('other_marker','occupied_other_marker'):
                        b=b[:4]+b'\x04'+b[5:]
                    elif mode=='other_shape':
                        b=b[:4]+b'\x02'+b[-5:]
                    elif mode=='short':
                        b=b[:9]
                    elif mode=='all_zero':
                        b=b[:4]+b'\x04'+b[5:-5]+bytes(5)
                    elif ((mode=='unexpected_code' and checked==CAB) or
                          (mode=='catalogue_error' and checked==CAT) or
                          (mode=='late_change' and checked==CAB and checks==3)):
                        b=b[:-5]+bytes([9,0,0,0,0])
                    checked=None
                if b and b[3:6]==bytes.fromhex('600429'):
                    b=b[:10]+bytes((ir.nam.TOTAL>>i)&127 for i in range(0,35,7))+b[15:]
            proc.stdin.write(struct.pack('>i',len(b) if b else -1)+(b or b''))
            proc.stdin.flush()
        assert proc.wait(timeout=5)==0
        deleted=[p[5:-1].decode() for p in pedal.rx_log if p[3:5]==bytes.fromhex('6024')]
        assert pedal.files[BANK]==files[BANK]
        if mode in success:
            assert checks==3
            assert pedal.files=={CAT:new,BANK:bank,CAB:cab} and pedal.pcmode==0
            assert deleted==[CAB,CAT]+([CAT] if mode=='retry' else [])
        elif mode=='index_lost':
            assert deleted==[CAB,CAT] and not any(p[3:]==b'\x53' for p in pedal.rx_log)
        elif mode in ('corrupt','lost'):
            assert deleted==[CAB] and pedal.files[CAT]==old
        else:
            assert not deleted and pedal.files==files and pedal.pcmode==0
            assert not any(p[3:5]==bytes.fromhex('6023') for p in pedal.rx_log)
            if mode=='late_change': assert checks==3
        print('MIDI simulation',mode,'OK')
