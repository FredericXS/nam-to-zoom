"""Build an offline plan from one Compact bank and the live G1X FOUR catalogue.

The only hardware operation is g1x_reader.snapshot. The MIDI ports are closed
before planning. No mode of this command writes a file to the device.
"""
import argparse
import hashlib
import json
from pathlib import Path
import sys
from zipfile import ZipFile, ZIP_DEFLATED

# Windows portable distribution: load the fork's read-only modules from a
# separate directory without replacing the app's modules or its assets.
if __name__ == "__main__":
    here = Path(__file__).resolve().parent
    portable = here.parent / "tools"
    if not (portable / "nam2zoom/deploy.py").is_file():
        sys.exit("Coloque G1X-Preparar.pyz ao lado de nam2zoom.exe da v1.2.3.")
    sys.path[:0] = [str(here), str(portable)]
    import nam2zoom
    if here != portable:
        nam2zoom.__path__.insert(0, str(here / "nam2zoom"))

from nam2zoom.deploy import BANK_ID, BANK_NAME, ROOT
from nam2zoom.g1x import _preview, _catalogue_plan
from nam2zoom.g1x_reader import snapshot, FILENAME
from nam2zoom.g1x_rehearsal import rehearse


def digest(data):
    return hashlib.sha256(data).hexdigest()


def prepare(bank, parent, label=None):
    candidate, info = _preview(bank)
    model = info["labels"][0]
    if label and label != model:
        raise ValueError(f"Esperado {label}, recebido {model}. Confira o banco escolhido.")
    print(f"Banco {model} | G1X FOUR 2.00 | somente leitura", flush=True)
    current = snapshot(parent, with_space=True)
    folder = Path(current["directory"])
    source = folder / FILENAME
    print("Copia local do indice atual:", source, flush=True)
    original = source.read_bytes()
    cap = current["capacity"]
    print(f'Livre {cap["free_bytes"]} | Minimo {cap["minimum_free"]} bytes', flush=True)
    if not cap["space_ok"]:
        raise ValueError(f'Faltam {cap["missing_bytes"]} bytes. Nenhuma gravacao na pedaleira.')
    if digest(original) != current["catalogue_sha256"]:
        raise ValueError("A copia local do indice mudou")
    planned, _ = _catalogue_plan(original)
    result = rehearse(bank, source, free_bytes=cap["free_bytes"])
    if (result.get("blocked") or not result["exact_restore"] or result["installation_enabled"]
            or result["catalogue_sha256"] != digest(original)
            or result["restored_sha256"] != digest(original)
            or result["preview_sha256"] != digest(candidate.data)
            or result["sha256"] != info["sha256"] or source.read_bytes() != original):
        raise ValueError("Dados inconsistentes durante o ensaio. Plano cancelado.")
    report = dict(format="nam2zoom.g1x-plan.v1", device=current["device"],
                  firmware=current["firmware"], model=model, source_sha256=info["sha256"],
                  effect=BANK_NAME, effect_id=hex(BANK_ID), capacity=result["capacity"],
                  original_entries=current["entries"], original_installed=current["installed"],
                  simulated_installed=result["simulated_installed"],
                  installation_enabled=False, dsp_verified=False, hardware_writes=0,
                  bank_preview_sha256=digest(candidate.data),
                  initial_index_sha256=digest(original),
                  planned_index_sha256=digest(planned),
                  rollback=dict(simulated_only=True, expected_index_sha256=digest(planned),
                                remove_only=BANK_NAME, restored_index_sha256=result["restored_sha256"],
                                refuse_if_changed=True))
    files = {
        "plan.json": (json.dumps(report, indent=2) + "\n").encode(),
        "original/index.bin": original,
        "simulation/index.bin": planned,
        "simulation/bank.bin": bytes(candidate.data),
        "LEIA-ME.txt": (
            "Plano local de simulacao. Nao envie estes arquivos para a pedaleira.\n"
            "A gravacao esta bloqueada. O DSP da G1X FOUR ainda nao foi validado.\n"
            "A reversao em memoria retirou apenas o banco e recuperou o indice original.\n"
            "Se a lista mudar no Guitar Lab, gere outro plano. Nao restaure indices antigos.\n"
        ).encode("ascii"),
    }
    # Do not emit a loose installable ZD2 or an edited ZT2.
    temp = folder / "plano.partial"
    archive = folder / "plano-g1x.zip"
    with ZipFile(temp, "x", compression=ZIP_DEFLATED) as z:
        for key, contents in files.items():
            z.writestr(key, contents)
    with ZipFile(temp) as z:
        if set(z.namelist()) != set(files) or any(z.read(k) != v for k, v in files.items()):
            raise OSError("Falha ao conferir o plano local")
    temp.rename(archive)
    print("Plano local:", archive)
    print(f"PREPARADO | {model} | reversao simulada OK | gravacao bloqueada | nada instalado")
    return archive


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--bank", type=Path, help="N2ZBANK.ZD2 next to its .ZIC")
    parser.add_argument("--label", help="Require this exact model label")
    args = parser.parse_args()
    bank = args.bank
    if not bank:
        raw = input("Arraste N2ZBANK.ZD2 para esta janela e pressione Enter: ").strip()
        if raw.startswith("& "):
            raw = raw[2:].strip()
        bank = Path(raw.strip("\"'"))
    if not bank.is_file() or bank.suffix.upper() != ".ZD2" or not bank.with_suffix(".ZIC").is_file():
        raise ValueError("Selecione o .ZD2 original com o .ZIC correspondente na mesma pasta.")
    prepare(bank, ROOT, args.label)


if __name__ == "__main__":
    try:
        main()
    except (Exception, KeyboardInterrupt) as exc:
        sys.exit(f"Preparo interrompido. Nenhuma gravacao na pedaleira. {exc}")
