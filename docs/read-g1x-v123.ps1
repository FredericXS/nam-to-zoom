@'
import sys, hashlib, tempfile
from pathlib import Path
sys.path.insert(0, "tools")
import msplus_midi as m
from nam2zoom.deploy import _flst
def port(names):
    matches = [n for n in names if "ZOOM G SERIES" in n.upper()]
    if len(matches) != 1:
        raise SystemExit("Confira as portas MIDI: " + str(names))
    return matches[0]
with m.open_default_device(*map(port, m.list_ports()), timeout=4) as usb:
    with m.ReadOnlyMSPlus(usb) as p:
        i = p.identify()
        if (i.device_id, i.family_code, i.model_number, i.version) != (0,0x6e,0x0d,"2.00"):
            raise SystemExit(str(i))
        p.enable_pc_mode()
        a = p.download_file("FLST_SEQ.ZT2")
        b = p.download_file("FLST_SEQ.ZT2")
if a != b or len(a) != 8502:
    raise SystemExit(f"Conferir leituras: {len(a)}, {len(b)}, iguais={a==b}")
ok, erros, itens = _flst().validate_flst(a)
if not ok:
    raise SystemExit(str(erros))
f = Path(tempfile.mkdtemp(dir=".", prefix="G1X-")) / "FLST_SEQ.ZT2"
f.write_bytes(a)
print("Catalogo:", len(itens), "Instalados:", sum(e[4] for e in itens))
print("SHA256:", hashlib.sha256(a).hexdigest())
print("Arquivo:", f.resolve())
'@ | .\runtime\python\python.exe -B -
