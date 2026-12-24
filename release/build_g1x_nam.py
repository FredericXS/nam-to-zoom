"""Build an amp-only, opt-in trial. The synthetic template contains no user weights."""
from pathlib import Path
from zipfile import ZipFile, ZipInfo, ZIP_DEFLATED

HERE = Path(__file__).resolve().parent
TOOLS = HERE.parent / "tools"


def build(destination):
    with ZipFile(HERE / "G1X-Offline.pyz") as source:
        assets = {"0.bin": source.read("0.bin")}
    assets["__main__.py"] = (TOOLS / "g1x_nam.py").read_bytes()
    for filename in ("nam2zoom/devices.py", "nam2zoom/g1x.py"):
        assets[filename] = (TOOLS / filename).read_bytes()
    with ZipFile(destination, "w") as archive:
        for name, data in assets.items():
            info = ZipInfo(name)
            info.create_system = 3
            info.external_attr = 0o100644 << 16
            archive.writestr(info, data, compress_type=ZIP_DEFLATED, compresslevel=9)


if __name__ == "__main__":
    build(HERE / "G1X-NAM.pyz")
