"""Reproduce experimental FOUR files from a local read-only plan. No device access."""
import argparse
from hashlib import sha256
import json
import math
from pathlib import Path
import struct
import sys
import tempfile
import wave
from zipfile import ZipFile, BadZipFile, ZIP_DEFLATED

if __name__ == "__main__":
    here = Path(__file__).resolve().parent
    portable = here.parent / "tools"
    if not (portable / "nam2zoom/deploy.py").is_file():
        sys.exit("Coloque G1X-Offline.pyz ao lado de nam2zoom.exe da v1.2.3.")
    sys.path[:0] = [str(here), str(portable)]
    import nam2zoom
    nam2zoom.__path__.insert(0, str(here / "nam2zoom"))

from zd2 import parse_zd2_bytes, compute_checksum
from nam2zoom.g1x import TEMPLATE, TEMPLATE_HASH, LABELS, WEIGHTS, amp_icon
from nam2zoom.g1x_pair import catalogue_check, require


def digest(raw):
    return sha256(raw).hexdigest()


def read_plan(path):
    require(path.stat().st_size <= 256*1024, "Plano grande demais")
    with ZipFile(path) as archive:
        names = archive.namelist()
        require(len(set(names)) == len(names) and all(i.file_size <= 32768 for i in archive.infolist()),
                "Plano ambiguo ou invalido")
        meta = json.loads(archive.read("plan.json"))
        index = archive.read("original/index.bin")
        raw = archive.read("simulation/bank.bin")
    require(meta["format"] == "nam2zoom.g1x-plan.v1" and meta["device"] == "Zoom G1X FOUR"
            and meta["firmware"] == "2.00" and meta["installation_enabled"] is False
            and meta["hardware_writes"] == 0 and digest(index) == meta["initial_index_sha256"]
            and digest(raw) == meta["bank_preview_sha256"], "Plano incorreto")
    snapshot = catalogue_check(index)
    source = bytearray(TEMPLATE.read_bytes())
    require(digest(source) == TEMPLATE_HASH, "Versao de banco incorreta")
    old = parse_zd2_bytes(bytes(source)).chunks[0]
    preview = parse_zd2_bytes(raw)
    frame = preview.chunks[0]
    require(preview.checksum_valid and preview.target == 2 and frame.data == amp_icon()
            and frame.offset == old.offset, "Previa invalida")
    shift = frame.length-old.length
    require(len(raw) == len(source)+shift and raw[:8] == source[:8]
            and raw[16:132] == source[16:132]
            and raw[136+frame.length:WEIGHTS+shift] == source[136+old.length:WEIGHTS]
            and raw[WEIGHTS+659*4+shift:LABELS+shift] == source[WEIGHTS+659*4:LABELS]
            and raw[LABELS+16+shift:] == source[LABELS+16:], "Modelo Compact incorreto")
    source[WEIGHTS:LABELS+16] = raw[WEIGHTS+shift:LABELS+16+shift]
    struct.pack_into("<I", source, 8, compute_checksum(source))
    model = source[LABELS:LABELS+8].rstrip(b"\0").decode("ascii")
    require(model == meta["model"] and 1 <= len(model) <= 5 and model.isascii()
            and all(c.isalnum() or c in "_-" for c in model)
            and source[LABELS+8:LABELS+16] == b"EMPTY\0\0\0"
            and digest(source) == meta["source_sha256"], "Captura incorreta")
    weights = bytes(source[WEIGHTS:WEIGHTS+659*4])
    values = struct.unpack("<659f", weights)
    require(all(map(math.isfinite, values)) and any(values), "Pesos invalidos")
    free = meta["capacity"]["free_bytes"]
    require(type(free) is int and 0 <= free <= 3087950, "Espaco invalido")
    return model, weights, snapshot, free


def wav_data(path):
    with wave.open(str(path), "rb") as w:
        n = w.getnframes()
        require(w.getnchannels() == 1 and w.getsampwidth() == 2 and w.getframerate() == 44100
                and 0 < n <= 1536, "Use WAV mono PCM16 44100 Hz com ate 1536 amostras")
        values = struct.unpack(f"<{n}h", w.readframes(n))
    require(any(values), "IR silencioso")
    return struct.pack(f"<{n}f", *(x/32768 for x in values)).ljust(6144, b"\0"), n


def reproduce(plan, bundle, ir=None):
    model, weights, snapshot, free = read_plan(plan)
    taps, n = wav_data(ir) if ir else (None, 1536)
    output = {}
    stats = []
    with ZipFile(bundle) as package:
        layout = json.loads(package.read("layout.json"))
        for k, payload in enumerate((weights, taps)):
            data = bytearray(package.read(f"{k}.bin"))
            row = layout[k]
            info = row["stats"]
            require(digest(data) == info["sha256"], "Molde incorreto")
            if k == 0:
                label = ("NAM "+model).encode("ascii")
                off = row["display"]
                require(data[off:off+12] == b"NAM MODEL\0\0\0", "Nome inesperado")
                data[off:off+12] = label.ljust(12, b"\0")
                data[100:111] = label.ljust(11, b"\0")
            if payload is not None:
                start = row["offset"]
                require(digest(data[start:start+len(payload)]) == info["payload_sha256"],
                        "Dados do molde incorretos")
                data[start:start+len(payload)] = payload
                info["payload_sha256"] = digest(payload)
            struct.pack_into("<I", data, 8, compute_checksum(data))
            z = parse_zd2_bytes(bytes(data))
            require(z.checksum_valid and z.target == 2 and z.effect_id == int(info["effect_id"], 16)
                    and (k or z.name == "NAM "+model), "Falha ao validar ZD2")
            info["sha256"] = digest(data)
            stats.append(info)
            output[info["name"]] = bytes(data)
    minimum = sum((len(v)+4089)//4090*4090 for v in output.values()) + 4*4090
    report = dict(model=model, ir="WAV" if ir else "synthetic", ir_samples=n, modules=stats,
                  free_at_snapshot=free, minimum_with_reserve=minimum, storage_ok=free>=minimum,
                  **snapshot, installation_enabled=False, hardware_verified=False, hardware_writes=0)
    output["validation.json"] = json.dumps(report, indent=2).encode("ascii")
    output["LEIA-ME.txt"] = ("Ensaio offline. Nao envie estes modulos para a pedaleira. "
                             "RAM e tempo do DSP ainda nao validados. O plano original "
                             "nao autoriza estes arquivos.\n").encode("ascii")
    folder = Path(tempfile.mkdtemp(prefix="G1X-offline-", dir=plan.parent))
    destination = folder / "ensaio-offline.zip"
    with ZipFile(destination, "x", compression=ZIP_DEFLATED) as archive:
        for key, raw in output.items():
            archive.writestr(key, raw)
    with ZipFile(destination) as archive:
        require(all(archive.read(k) == v for k, v in output.items()), "Falha no arquivo final")
    return destination, report


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--plan", type=Path, required=True)
    parser.add_argument("--ir", type=Path, help="WAV mono PCM16, 44100 Hz, 1..1536 samples")
    args = parser.parse_args()
    dest, report = reproduce(args.plan.resolve(), Path(sys.argv[0]), args.ir)
    print("NAM", report["model"], "| IR", report["ir"], "|", dest)
    print("SOMENTE ENSAIO | gravacao bloqueada | nada instalado")


if __name__ == "__main__":
    try:
        main()
    except (OSError, ValueError, BadZipFile, KeyError, TypeError, struct.error, wave.Error, EOFError) as exc:
        sys.exit(f"Ensaio interrompido: {exc}")
