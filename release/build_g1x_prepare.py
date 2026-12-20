"""Package the read-only G1X preparation command next to the v1.2.3 executable."""
from pathlib import Path
from zipfile import ZipFile, ZipInfo, ZIP_DEFLATED

HERE = Path(__file__).resolve().parent
TOOLS = HERE.parent / "tools"
SOURCES = ("g1x_prepare.py", "g1x_space.py", "msplus_midi.py", "msplus_protocol.py", "nam2zoom/devices.py",
           "nam2zoom/g1x.py", "nam2zoom/g1x_reader.py", "nam2zoom/g1x_rehearsal.py")


def build(destination):
    with ZipFile(destination, "w") as archive:
        for path in SOURCES:
            name = "__main__.py" if path == "g1x_prepare.py" else path
            info = ZipInfo(name)
            info.create_system = 3
            info.external_attr = 0o100644 << 16
            archive.writestr(info, (TOOLS / path).read_text(encoding="utf-8").encode("utf-8"),
                             compress_type=ZIP_DEFLATED, compresslevel=9)


if __name__ == "__main__":
    build(HERE / "G1X-Preparar.pyz")
