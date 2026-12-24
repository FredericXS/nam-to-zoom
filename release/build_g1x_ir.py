"""Package an independent cabinet installer without any user's model, IR or index."""
from pathlib import Path
from zipfile import ZipFile, ZipInfo, ZIP_DEFLATED

HERE = Path(__file__).resolve().parent
TOOLS = HERE.parent / "tools"


def build(destination):
    with ZipFile(HERE / "G1X-Offline.pyz") as z:
        assets = {k: z.read(k) for k in ("0.bin", "1.bin")}
    assets["__main__.py"] = (TOOLS / "g1x_ir.py").read_bytes()
    for file in ("g1x_nam.py", "nam2zoom/devices.py", "nam2zoom/g1x.py", "nam2zoom/g1x_pair.py"):
        assets[file] = (TOOLS / file).read_bytes()
    with ZipFile(destination, "w") as archive:
        for name, data in assets.items():
            info = ZipInfo(name)
            info.create_system = 3
            info.external_attr = 0o100644 << 16
            archive.writestr(info, data, compress_type=ZIP_DEFLATED, compresslevel=9)


if __name__ == "__main__":
    build(HERE / "G1X-IR.pyz")
