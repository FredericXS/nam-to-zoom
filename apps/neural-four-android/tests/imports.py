"""JVM checks for the Android parser. Supply an Android-compatible org.json JAR."""
from pathlib import Path
import copy
import hashlib
import json
import os
import struct
import subprocess
import sys
import tempfile
import zlib

APP = Path(__file__).resolve().parents[1]
ROOT = APP.parents[1]
sys.path.insert(0, str(ROOT/'tests'))
from test_compact_shape import model

with tempfile.TemporaryDirectory() as tmp:
    d = Path(tmp)
    jar = sys.argv[1]
    subprocess.run(['javac','-encoding','UTF-8','-d',tmp,'-cp',jar,
        *(str(APP/'src'/f'{x}.java') for x in ('Four','Cab','Nam','ImportNam')),
        str(APP/'tests/ImportTest.java')],check=True)
    item = model(3)
    weights = [0.125]*658+[0.01]
    item['config']['submodels'][0]['model']['weights'] = weights
    raw = struct.pack('<659f', *weights)
    (d/'valid.nam').write_text(json.dumps(item))
    for i,key in enumerate(['rate','channels','nan','dilation','film','head','scale','zero','count','nested','slope']):
        candidate = copy.deepcopy(item)
        network = candidate['config']['submodels'][0]['model']
        layer = network['config']['layers'][0]
        if key=='rate': candidate['sample_rate']=48000
        if key=='channels': layer['channels']=2
        if key=='nan': network['weights'][0]=float('nan')
        if key=='dilation': layer['dilations'][-1]=238
        if key=='film': layer['conv_pre_film']={'active':True}
        if key=='head': layer['head']['bias']=False
        if key=='scale': network['weights'][-1]=20
        if key=='zero': network['weights'][:658]=[0]*658
        if key=='count': network['weights'].pop()
        if key=='nested': candidate['config']['submodels']*=2
        if key=='slope': layer['activation'][0]['negative_slope']=0.2
        (d/f'bad-{key}.nam').write_text(json.dumps(candidate))
    b = bytearray((ROOT/'release/precompiled/compact/bank-1.ZD2').read_bytes())
    b[12267:14903]=raw
    b[14907:14923]=b'VALID\0\0\0EMPTY\0\0\0'
    def checksum():
        struct.pack_into('<I',b,8,zlib.crc32(b[12:-16])^0xffffffff)
    checksum()
    (d/'valid.ZD2').write_bytes(b)
    b[1024]^=1
    (d/'bad-crc.ZD2').write_bytes(b)
    checksum()
    (d/'bad-code.ZD2').write_bytes(b)
    result=subprocess.check_output(['java','-cp',tmp+os.pathsep+jar,
        'io.github.fredericxs.neuralfour.ImportTest', *map(str,d.glob('*.*'))],text=True)
    assert result.count('VALID '+hashlib.sha256(raw).hexdigest())==2
    assert result.count('Rejected ')==13
    print("Compact import OK, 2 accepted and 13 rejected")
