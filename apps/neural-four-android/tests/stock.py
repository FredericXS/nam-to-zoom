"""Offline stock USB trials. Inputs: G1X FLST_SEQ.ZT2 and local Zoom ZIP directory."""
from pathlib import Path
import struct
import subprocess
import sys
import tempfile
import zipfile
import os
import mock_pedal as mock
from msplus_protocol import IDENTITY_REQUEST
from mock_pedal import fs

APP = Path(__file__).resolve().parents[1]
data = bytearray(Path(sys.argv[1]).read_bytes())
archives = Path(sys.argv[2]).resolve()
os.chdir(APP)
CAT = 'FLST_SEQ.ZT2'
# Simulate saved custom entries too, independent of the input's installation flags.
for group, name, ident in [(4,'N2ZBANK.ZD2',0x04001787),(5,'N2ZLIT.ZD2',0x05001887)]:
    if name.encode() not in data:
        pos = data.index(b'<<<\0'+bytes([group]))
        data[pos:pos] = struct.pack('<13s5sBI3x',name.encode(),b'0.01',1,ident)
        del data[-26:]
def original(name):
    with zipfile.ZipFile(archives/name.replace('.ZD2','.zip')) as z:
        return z.read(name)
A,B,C='COMP.ZD2','MUTESW.ZD2','SUPERCHO.ZD2'
L=max((int(row[3]),row[1]) for row in (line.split('\t') for line in Path('stock.tsv').read_text().splitlines()))[1]
with tempfile.TemporaryDirectory() as tmp:
    subprocess.run(['javac','-encoding','UTF-8','-d',tmp,
        *['src/'+x+'.java' for x in ('Cab','Four','Nam','Rack','Install','PatchUse','Stock','Discovery')],
        'tests/Trial.java','tests/StockTrial.java'],check=True)
    cmd=['java','-cp',tmp,'io.github.fredericxs.neuralfour.StockTrial',tmp,str(archives)]
    subprocess.run(cmd+['archives'],check=True)
    print('148 original ZIPs verified, 148 mutations rejected')
    for mode in ('map','preview','add','remove','restore','mixed','upgrade','large','occupied','unexpected',
                 'storage','corrupt','in_use','bypassed','patch_crc','unknown','stale','bad_cache',
                 'index_lost','delete_failure'):
        edits = [A] if mode not in ('add','upgrade','large','mixed','occupied','bad_cache') else {
            'add':[B],'upgrade':[C],'large':[L],'mixed':[A,B],'occupied':[B],'bad_cache':[B]}[mode]
        cat=bytearray(data)
        files={'N2ZBANK.ZD2':b'preserve amplifier','N2ZLIT.ZD2':b'preserve IR'}
        for name in edits:
            installed=(name==A and mode!='restore')
            cat[cat.index(name.encode())+18]=installed
            if installed: files[name]=original(name)
        if mode=='unknown': cat[cat.index(A.encode())+13:cat.index(A.encode())+17]=b'9.99'
        if mode=='occupied': files[B]=b'do not overwrite'
        if mode=='corrupt': files[A]=files[A][:-1]+bytes([files[A][-1]^1])
        if mode in ('remove','bad_cache'):
            import hashlib
            key=hashlib.sha256(original(edits[0])).hexdigest()
            (Path(tmp)/'zoom-originals'/key).write_bytes(b'broken')
        files[CAT]=bytes(cat)
        expected=dict(files)
        for name in edits:
            pos=cat.index(name.encode())
            cat[pos+18]^=1
            if cat[pos+18]:
                expected[name]=original(name)
                cat[pos+13:pos+17]=expected[name][89:93]
            else: del expected[name]
        expected[CAT]=bytes(cat)
        mock.ERR_NOT_FOUND=16 if mode=='unexpected' else 0xfffffffa
        pedal=mock.MockPedal(files,disk_available=12270 if mode=='storage' else 220860)
        if mode=='index_lost': pedal.fault=mock.Fault('dead',name=CAT,sub=fs.SUB_WRITE_BLOCK,block=2)
        if mode=='delete_failure': pedal.fault=mock.Fault('delete_ineffective',name=A,sub=fs.SUB_DELETE)
        proc=subprocess.Popen(cmd+[mode,*edits],stdin=subprocess.PIPE,stdout=subprocess.PIPE)
        patches=opens=0
        while True:
            hdr=proc.stdout.read(4)
            if not hdr: break
            wire=proc.stdout.read(struct.unpack('>I',hdr)[0])
            msg=wire[1:-1]
            assert wire[0]==240 and wire[-1]==247 and max(msg)<128
            if msg==IDENTITY_REQUEST: b=bytes.fromhex('7e000602526e000d00322e3030')
            elif msg==bytes.fromhex('52006e44'):
                b=bytes.fromhex('52006e43')+bytes([50,0,0,4,0,0,10,0])
            elif msg[:4]==bytes.fromhex('52006e46'):
                assert msg[6]*10+msg[8]==patches
                patches+=1
                raw=bytearray(512)
                struct.pack_into('<4sIII',raw,0,b'PTCF',184,1,5)
                struct.pack_into('<4sI',raw,56,b'EDTB',120)
                if mode in ('map','in_use') and patches==50: struct.pack_into('<I',raw,52,0x01000010)
                if mode in ('map','bypassed') and patches==33: struct.pack_into('<I',raw,64,0x01000010<<1)
                crc=bytearray(fs.crc32_tail(raw))
                if mode=='patch_crc': crc[2]^=1
                b=bytes.fromhex('52006e45')+msg[4:10]+bytes([0,4])+bytes(fs.pack7(raw))+crc
            else:
                assert msg[3] in (0x52,0x53,0x60)
                if msg[3:6]==b'\x60\x20\x02' and msg[15:-1]==CAT.encode():
                    opens+=1
                    if opens==5 and mode=='stale':
                        changed=bytearray(files[CAT]); changed[changed.index(B.encode())+18]^=1
                        pedal.files[CAT]=bytes(changed)
                if msg[3:5]==b'\x60\x24' and msg[5:-1]==A.encode() and A in files:
                    assert patches==50 and pedal.files[CAT]==expected[CAT]
                    assert any(f.read_bytes()==original(A) for f in Path(tmp).glob('ZOOM-*/'+A))
                pedal.send(list(msg)); b=pedal.recv(1)
                if b and b[3:6]==bytes.fromhex('600429'):
                    b=b[:10]+bytes((3087950>>i)&127 for i in range(0,35,7))+b[15:]
                if b and b[:5]==bytes.fromhex('52006e6001') and len(b)==13:
                    b=b[:4]+b'\x03'+b[-5:]
            proc.stdin.write(struct.pack('>i',len(b) if b else -1)+(b or b''))
            proc.stdin.flush()
        assert proc.wait(timeout=5)==0,mode
        if mode in ('add','remove','restore','mixed','upgrade','large'):
            assert pedal.files==expected and pedal.pcmode==0,mode
        elif mode in ('index_lost','delete_failure'):
            assert pedal.files[A]==files[A]
        else:
            assert not any(p[3:5] in (b'\x60\x23',b'\x60\x24') for p in pedal.rx_log)
            if mode!='stale': assert pedal.files==files
            if mode=='preview': assert patches==50
        print('Stock',mode,'OK')
