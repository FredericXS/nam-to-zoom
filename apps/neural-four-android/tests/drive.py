"""Offline simulation. Args: stock catalogue, verified VXTB3 ZD2, a different Compact .nam, android-json.jar, optional DRIVE 328 .nam."""
from pathlib import Path
import struct
import subprocess
import sys
import tempfile
import os
from mock_pedal import MockPedal,fs
from msplus_protocol import IDENTITY_REQUEST

app=Path(__file__).resolve().parents[1]
sys.path.insert(0,str(app.parents[1]/'tools'))
from zd2 import parse_zd2_bytes
stock,vx,compact,jar=map(lambda s:Path(s).resolve(),sys.argv[1:5])
light=Path(sys.argv[5]).resolve() if len(sys.argv)>5 else None
os.chdir(app)
CAT,BANK,DRIVE='FLST_SEQ.ZT2','N2ZBANK.ZD2','N2ZDR1.ZD2'
if light: DRIVE='N2ZLT1.ZD2'
drive_id=0x03002187 if light else 0x03001d87
def add(data,name,ident):
    pos=data.index(b'<<<\0'+bytes([ident>>24]))
    row=struct.pack('<13s5sBI3x',name.encode(),b'0.01',1,ident)
    return data[:pos]+row+data[pos:-26]
before=add(stock.read_bytes(),BANK,0x04001787)
base={CAT:before,BANK:vx.read_bytes()}
with tempfile.TemporaryDirectory() as tmp:
    subprocess.run(['javac','-encoding','UTF-8','-cp',jar,'-d',tmp,
        *['src/'+x+'.java' for x in ('Cab','Four','Nam','Install','PatchUse','Rack','Stock','Discovery',
                                       'Converter','Library','ImportNam')],
        'tests/Trial.java','tests/DriveTest.java'],check=True)
    cmd=['java','-cp',tmp+os.pathsep+str(jar),'io.github.fredericxs.neuralfour.DriveTest',tmp,compact]
    subprocess.run(cmd+['library'],check=True)
    print('Metadata, category override, export, legacy library and all modes OK')
    if light:
        cmd[-1]=light
        template=Path('../../release/g1x-drive328.bin').read_bytes()
    for mode in ('add','next','mixed','full','duplicateAmp','occupied','storage','damaged','patch','remove','restore','wrongGroup'):
        files=dict(added if mode in ('duplicateAmp','damaged','patch','remove') else base)
        if mode=='occupied': files[DRIVE]=b'unknown'
        if mode=='next': files=dict(added)
        if mode=='wrongGroup':
            files[CAT]=before.replace(b'<<<\0\x03',b'<<<\0\x0a')
        if mode=='damaged':
            d=bytearray(files[DRIVE]); d[670]^=1; files[DRIVE]=bytes(d)
        pedal=MockPedal(files,disk_available=12270 if mode=='storage' else 220860)
        proc=subprocess.Popen(cmd+[mode,compact],stdin=subprocess.PIPE,stdout=subprocess.PIPE)
        patches=0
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
                if mode=='patch' and patches==49: struct.pack_into('<I',raw,64,drive_id<<1)
                b=bytes.fromhex('52006e45')+msg[4:10]+bytes([0,4])+bytes(fs.pack7(raw))+bytes(fs.crc32_tail(raw))
            else:
                assert msg[3] in (0x52,0x53,0x60)
                if msg[3:5]==b'\x60\x24' and msg[5:-1]==DRIVE.encode() and DRIVE in files:
                    assert patches==50 and pedal.files[CAT]==before
                pedal.send(list(msg)); b=pedal.recv(1)
                if b and b[3:6]==bytes.fromhex('600429'):
                    b=b[:10]+bytes((3087950>>i)&127 for i in range(0,35,7))+b[15:]
            proc.stdin.write(struct.pack('>i',len(b) if b else -1)+(b or b''))
            proc.stdin.flush()
        assert proc.wait(timeout=5)==0,mode
        assert pedal.files[BANK]==base[BANK]
        if mode=='add': added=dict(pedal.files)
        if mode in ('add','mixed','full','next','restore'):
            expected=files[CAT]
            for name in sorted(set(pedal.files)-set(files)):
                dr=name.startswith(('N2ZDR','N2ZLT'))
                n=int(name[5])
                ident=(drive_id-256 if dr else 0x04001787)+(n<<8)
                expected=add(expected,name,ident)
                raw=pedal.files[name]; z=parse_zd2_bytes(raw)
                assert z.checksum_valid and z.effect_id==ident and z.group==ident>>24
                if light and dr:
                    assert z.dspload==90 and z.group_name=='DRIVE' and z.name=='L%d PEDAL'%n
                    assert z.target==2 and len(raw)==13485 and raw[8618:9930]!=bytes(1312)
                    assert raw[7874:7886].rstrip(b'\0')==z.name.encode()
                    for lo,hi in [(12,96),(111,7874),(7886,8618),(9930,len(raw))]:
                        assert raw[lo:hi]==template[lo:hi]
                    continue
                assert z.dspload==150 and z.group_name==('DRIVE' if dr else 'AMP')
                assert z.name==('D%d PEDAL'%n if dr else 'N%d TEST'%n)
                assert raw[566:578].rstrip(b'\0')==(b'DRVDRIVE' if dr else b'AMPAMP')
                for lo,hi in [(590,11590),(11602,12334),(14970,len(raw))]:
                    assert raw[lo:hi]==base[BANK][lo:hi]
            assert pedal.files[CAT]==expected and len(pedal.files)-len(files)==dict(mixed=2,full=8).get(mode,1)
            if mode=='restore': assert pedal.files==added
        elif mode=='remove': assert pedal.files==base and patches==50
        else:
            assert files==pedal.files and not any(m[3:5] in (b'\x60\x23',b'\x60\x24') for m in pedal.rx_log)
        print('Drive',mode,'OK')
