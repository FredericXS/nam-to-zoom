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
from nam2zoom.g1x_pair import LITE_NAME,LITE_ID

CAT,BANK,CAB = ir.CAT,ir.BANK_NAME,ir.CAB_NAME
with tempfile.TemporaryDirectory() as tmp:
    d=Path(tmp)
    subprocess.run(['javac','-encoding','UTF-8','-d',tmp,
                    *(str(APP/'src'/f'{x}.java') for x in ('Cab','Install','Four','Discovery','Nam','Rack','PatchUse','Stock')),
                    str(APP/'tests/Trial.java')],check=True)
    cmd=['java','-cp',tmp,'io.github.fredericxs.neuralfour.Trial',tmp]
    app=ROOT/'release/G1X-IR.pyz'
    with zipfile.ZipFile(app) as z:
        template=z.read('1.bin')
    subprocess.run([sys.executable,str(ROOT/'release/empty_cab_templates.py'),tmp],check=True)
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
    (d/'installed.bin').write_bytes(cab)
    baseline,extended,full=old,new,cab
    with_lite=ir._flst().zoomzt2.zoomzt2().add_effect(extended,LITE_NAME,'0.01',LITE_ID)
    success={'ok','retry','other_marker','other_shape'}
    standard=['ok','nam','catalogue','occupied','storage','corrupt','lost','retry','index_lost',
                 'other_marker','other_shape','ref_present','short','unexpected_code','late_change',
                 'occupied_other_marker','catalogue_error','all_zero']
    for slot,mode in ([(0,m) for m in standard]+[(1,m) for m in standard+['changed_source']]
                     +[(2,m) for m in standard+['duplicate','collision','occupied_id']]
                     +[(3,'duplicate_amp'),(3,'ok'),(4,'ok'),(5,'ok')]):
        lite=slot>=1
        amp=slot>=2
        old,new,CAB=(extended,with_lite,LITE_NAME) if lite else (baseline,extended,ir.CAB_NAME)
        checked=None
        checks=0
        files={CAT:old,BANK:bank}
        if lite: files[ir.CAB_NAME]=full if mode!='changed_source' else bytes(len(full))
        if amp:
            files[LITE_NAME]=(d/'prepared.bin').read_bytes()
            old=with_lite
            for prev in range(2,slot):
                name=f'N2ZAM{prev}.ZD2'
                old=ir._flst().zoomzt2.zoomzt2().add_effect(old,name,'0.01',0x04001787+(prev<<8))
                files[name]=(d/name).read_bytes()
            CAB=f'N2ZAM{slot}.ZD2'
            amp_id=0x04001787+(slot<<8)
            if mode in ('collision','occupied_id'):
                name='n2zam2.ZD2' if mode=='collision' else 'OTHER.ZD2'
                old=ir._flst().zoomzt2.zoomzt2().add_effect(old,name,'0.01',amp_id+(1 if mode=='collision' else 0))
            files[CAT]=old
            new=None if mode in ('collision','occupied_id') else ir._flst().zoomzt2.zoomzt2().add_effect(old,CAB,'0.01',amp_id)
            weights=bytearray(bank[12334:12334+659*4])
            if mode!='duplicate':
                if len(sys.argv)>2:
                    weights[:]=Path(sys.argv[2]).read_bytes()
                if slot!=2 or len(sys.argv)==2:
                    weights[0]^=2 if mode=='duplicate_amp' else slot
                if mode=='duplicate_amp':
                    weights[:]=files['N2ZAM2.ZD2'][12334:12334+659*4]
            (d/'weights.bin').write_bytes(weights)
        if mode=='nam': files[BANK]=bytes(len(bank))
        if mode in ('occupied','occupied_other_marker'): files[CAB]=b'reserved'
        if mode=='ref_present': files['NFCK021.ZD2']=b'reserved'
        pedal=MockPedal(files,disk_available=20450 if mode=='storage' else 241310)
        if mode in ('corrupt','retry'):
            pedal.fault=Fault('corrupt_stored',name=CAT if mode=='retry' else CAB,block=3)
        if mode in ('index_lost','lost'):
            pedal.fault=Fault('dead',name=CAT if mode=='index_lost' else CAB,sub=ir.fs.SUB_WRITE_BLOCK,block=2)
        sha='invalid' if mode=='catalogue' else hashlib.sha256(old).hexdigest()
        proc=subprocess.Popen(cmd+['ok' if mode in success else mode,sha]+(['lite'] if lite else [])+([str(slot)] if amp else []),stdin=subprocess.PIPE,stdout=subprocess.PIPE)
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
                    if lite and mode=='ok':
                        # Presence messages observed via USB on G1X FOUR 2.00.
                        b=b[:4]+bytes([3])+(bytes(5) if checked==CAT else bytes([122,127,127,127,15]))
                    elif mode in ('other_marker','occupied_other_marker'):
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
        if lite:
            assert pedal.files[ir.CAB_NAME]==files[ir.CAB_NAME]
            cab=(d/'prepared.bin').read_bytes()
            z=parse_zd2_bytes(cab)
            assert z.checksum_valid and z.effect_id==LITE_ID and z.dspload==48 and z.name=='IR Lite'
            assert len(cab)==7382 and np.frombuffer(cab,dtype='<f4',count=512,offset=3078)[0]==.5
        if amp:
            assert pedal.files[LITE_NAME]==files[LITE_NAME]
            if mode in success:
                cab=pedal.files[CAB]
                z=parse_zd2_bytes(cab)
                assert len(cab)==18560 and z.checksum_valid and z.effect_id==amp_id and z.dspload==150
                assert z.name==f'N{slot} TEST' and cab[12334:12334+659*4]==weights
                assert cab[11590:11602]==z.name.encode().ljust(12,b'\0')
                for i,(a,b) in enumerate(zip(bank,cab)):
                    assert a==b or 8<=i<12 or 96<=i<111 or 11590<=i<11602 or 12334<=i<14970
                (d/CAB).write_bytes(cab)
        if mode in success:
            assert checks==3
            assert pedal.files=={**files,CAT:new,CAB:cab} and pedal.pcmode==0
            assert deleted==[CAB,CAT]+([CAT] if mode=='retry' else [])
        elif mode=='index_lost':
            assert deleted==[CAB,CAT] and not any(p[3:]==b'\x53' for p in pedal.rx_log)
        elif mode in ('corrupt','lost'):
            assert deleted==[CAB] and pedal.files[CAT]==old
        else:
            assert not deleted and pedal.files==files and pedal.pcmode==0
            assert not any(p[3:5]==bytes.fromhex('6023') for p in pedal.rx_log)
            if mode=='late_change': assert checks==3
        print('MIDI simulation',CAB,mode,'OK')

    # Validate batch planning and ordering against an independent catalogue writer.
    amp2='N2ZAM2.ZD2'
    populated=ir._flst().zoomzt2.zoomzt2().add_effect(with_lite,amp2,'0.01',0x04001987)
    allfiles={CAT:populated,BANK:bank,ir.CAB_NAME:full,LITE_NAME:(d/'prepared.bin').read_bytes(),amp2:(d/amp2).read_bytes()}
    (d/'weights.bin').write_bytes(allfiles[amp2][12334:12334+2636])
    empty={CAT:baseline,BANK:bank}
    for mode in ('preview','remove','restore','add','mixed','in_use','bypassed','bad_crc','bad_addr','bad_count',
                 'bad_module','storage','occupied','index_lost','failed_delete'):
        files=dict(empty if mode in ('restore','add','occupied') else allfiles)
        if mode=='bad_module':
            data=bytearray(files[amp2]); data[525]^=1; files[amp2]=bytes(data)
        if mode=='occupied': files[amp2]=b'unknown'
        pedal=MockPedal(files,disk_available=12270 if mode=='storage' else 220860)
        if mode=='index_lost':
            pedal.fault=Fault('dead',name=CAT,sub=ir.fs.SUB_WRITE_BLOCK,block=2)
        proc=subprocess.Popen(cmd+['manager',mode],stdin=subprocess.PIPE,stdout=subprocess.PIPE)
        patches=0
        while True:
            hdr=proc.stdout.read(4)
            if not hdr: break
            wire=proc.stdout.read(struct.unpack('>I',hdr)[0])
            assert wire[0]==240 and wire[-1]==247 and max(wire[1:-1])<128
            msg=wire[1:-1]
            if msg==IDENTITY_REQUEST: b=bytes.fromhex('7e000602526e000d00322e3030')
            elif msg==bytes.fromhex('52006e44'):
                b=bytes.fromhex('52006e43')+bytes([40 if mode=='bad_count' else 50,0,0,4,0,0,10,0])
            elif msg[:4]==bytes.fromhex('52006e46'):
                assert len(msg)==10 and msg[6]*10+msg[8]==patches
                patches+=1
                data=bytearray(512)
                struct.pack_into('<4sIII',data,0,b'PTCF',184,1,5)
                struct.pack_into('<4sI',data,56,b'EDTB',120)
                if mode=='in_use' and patches==50: struct.pack_into('<I',data,52,LITE_ID)
                if mode=='bypassed' and patches==41: struct.pack_into('<I',data,64,0x04001987<<1)
                crc=bytearray(ir.fs.crc32_tail(data))
                if mode=='bad_crc': crc[2]^=1
                b=bytes.fromhex('52006e45')+msg[4:10]+bytes([0,4])+bytes(ir.fs.pack7(data))+crc
                if mode=='bad_addr': b=b[:6]+bytes([1])+b[7:]
            elif mode=='failed_delete' and msg[3:5]==bytes.fromhex('6024') and msg[5:-1].decode()==ir.CAB_NAME:
                b=None
            else:
                assert msg[3] in (0x52,0x53,0x60)
                if msg[3:5]==bytes.fromhex('6024') and msg[5:-1].decode() in files and msg[5:-1].decode()!=CAT:
                    assert patches==50 and msg[5:-1] not in pedal.files[CAT]
                pedal.send(list(msg))
                b=pedal.recv(1)
                if b and b[3:6]==bytes.fromhex('600429'):
                    b=b[:10]+bytes((ir.nam.TOTAL>>i)&127 for i in range(0,35,7))+b[15:]
            proc.stdin.write(struct.pack('>i',len(b) if b else -1)+(b or b''))
            proc.stdin.flush()
        assert proc.wait(timeout=5)==0,mode
        assert pedal.files[BANK]==bank
        deleted=[p[5:-1].decode() for p in pedal.rx_log if p[3:5]==bytes.fromhex('6024')]
        if mode=='remove':
            assert pedal.files==empty and deleted==[CAT,ir.CAB_NAME,LITE_NAME,amp2]
        elif mode=='restore':
            assert pedal.files==allfiles and deleted[-1]==CAT
        elif mode=='add':
            assert pedal.files[amp2]==allfiles[amp2] and deleted==[amp2,CAT]
        elif mode=='mixed':
            assert deleted==['N2ZAM3.ZD2',CAT,ir.CAB_NAME] and ir.CAB_NAME not in pedal.files
            assert pedal.files[amp2]==allfiles[amp2] and pedal.files[LITE_NAME]==allfiles[LITE_NAME]
        elif mode in ('index_lost','failed_delete'):
            assert deleted==[CAT] and all(pedal.files[name]==val for name,val in files.items() if name!=CAT)
        else:
            if mode=='preview': assert patches==50
            assert not deleted and files==pedal.files and pedal.pcmode==0,mode
        print('Manager',mode,'OK')
