"""Install one independent WAV cabinet after the pinned FOUR VXTB3 trial."""
import argparse
from hashlib import sha256
import os
from pathlib import Path
import signal
import struct
import sys
import tempfile
from zipfile import ZipFile

if __name__ == "__main__":
    here = Path(__file__).resolve().parent
    app = here.parent
    pedal = app / ".tooling/stomphacks/tools-pedal"
    engine = pedal / "file_session.py"
    if (not engine.is_file() or sha256(engine.read_bytes()).hexdigest() !=
            "6642b61e3eabf963a08f8d70ce82ca2da1e306e3a346fd8e58cba58453502745"):
        sys.exit("Use G1X-IR.pyz ao lado de nam2zoom.exe na pasta original v1.2.3.")
    sys.path[:0] = [str(here), str(app / "tools"), str(pedal)]
    import nam2zoom
    nam2zoom.__path__.insert(0, str(here / "nam2zoom"))

import g1x_nam as nam
from g1x_nam import BANK_NAME, CAT, fs, check, digest
from nam2zoom.deploy import _flst
from nam2zoom.g1x import catalogue_entries
from nam2zoom.g1x_pair import CAB_NAME, CAB_ID
from zd2 import compute_checksum, parse_zd2_bytes

TEMPLATE_SHA = "3a459a32f7696da73c1161d6994d1656651a7e35a8c3a88d88e4201a202a57a5"
OFFSET, TAPS = 3086, 1536
MINIMUM = nam.RESERVE + 3 * nam.PAGE


def read_wav(path, trim=False):
    import math
    import numpy as np
    import soundfile as sf
    from scipy.signal import resample_poly

    check(path.suffix.lower() == ".wav" and path.stat().st_size <= 10*1024*1024,
          "Escolha um IR de gabinete WAV de ate 10 MiB")
    with sf.SoundFile(path) as w:
        rate = w.samplerate
        check(w.format in ("WAV", "WAVEX") and w.channels == 1,
              "Use a versao mono do IR WAV")
        check(rate in (44100, 48000, 88200, 96000) and 0 < len(w) <= rate//2,
              "Use WAV de ate 500 ms a 44.1, 48, 88.2 ou 96 kHz")
        samples = w.read(dtype="float64")
        check(len(samples) == len(w) and np.isfinite(samples).all(), "WAV invalido")
    div = math.gcd(rate, 44100)
    samples = resample_poly(samples, 44100//div, rate//div)
    peak = np.max(np.abs(samples))
    check(1e-7 <= peak <= 32, "IR silencioso ou nivel invalido")
    onset = int(np.argmax(np.abs(samples) >= peak*1e-4))
    check(onset <= 441, "Remova o silencio inicial acima de 10 ms")
    ir = samples[onset:]
    lost = np.sum(ir[TAPS:]**2) / np.sum(ir**2)
    if len(ir) > TAPS:
        print(f"Limite 34.83 ms | Energia apos o limite {lost*100:.3f}%", flush=True)
        check(lost <= .01 or trim, "Use um IR mais curto ou --trim para aceitar o corte com fade")
        ir = ir[:TAPS].copy()
        if lost > .01:
            ir[-64:] *= np.linspace(1., 0., 64)
    check(np.max(np.abs(ir)) >= 1e-7, "IR sem sinal util")
    # Reduce extreme boosts at Level 50. Never amplify a quiet file.
    gain = 1. / max(1., float(np.max(np.abs(np.fft.rfft(ir, 65536)))))
    print(f"IR CAB | {rate} -> 44100 Hz | inicio removido {onset} amostras | "
          f"{len(ir)} amostras | ajuste {20*math.log10(gain):.2f} dB", flush=True)
    return (ir*gain).astype("<f4").tobytes().ljust(TAPS*4, b"\0")


def make_cab(template, payload):
    import numpy as np
    check(digest(template) == TEMPLATE_SHA and len(payload) == TAPS*4, "Molde IR invalido")
    values = np.frombuffer(payload, dtype="<f4")
    check(np.isfinite(values).all() and np.any(values) and
          np.max(np.abs(np.fft.rfft(values.astype("d"), 65536))) <= 1.00001,
          "Coeficientes IR invalidos")
    raw = bytearray(template)
    raw[OFFSET:OFFSET+len(payload)] = payload
    struct.pack_into("<I", raw, 8, compute_checksum(raw))
    z = parse_zd2_bytes(bytes(raw))
    check(z.checksum_valid and z.effect_id == CAB_ID and z.target == 2 and z.version == "0.01"
          and z.group_name == "CABINET" and z.name == "IR CAB" and z.dspload == 120,
          "Modulo IR divergente")
    return bytes(raw)


def plan_cab(before):
    entries = catalogue_entries(before)
    check((4, BANK_NAME, "0.01", nam.BANK_ID, 1) in entries, "NAM ausente no plano")
    check(not any(r[1].upper() == CAB_NAME or r[3] == CAB_ID for r in entries),
          "Nome ou ID de gabinete em uso")
    grammar = _flst()
    parser = grammar.zoomzt2.zoomzt2()
    after = parser.add_effect(before, CAB_NAME, "0.01", CAB_ID)
    rows = catalogue_entries(after)
    added = (5, CAB_NAME, "0.01", CAB_ID, 1)
    check(rows.count(added) == 1 and [r for r in rows if r != added] == entries
          and grammar.expect_single_add(before, after, CAB_NAME)[0]
          and parser.remove_effect(after, CAB_NAME) == before, "Falha na simulacao do indice")
    return after


def prepare(plan, bundle, wav=None, removal=None, trim=False):
    _, before, bank = nam.load_plan(plan, bundle)
    after = plan_cab(before)
    with ZipFile(bundle) as z:
        template = z.read("1.bin")
    if removal is not None:
        check(removal.stat().st_size == len(template), "Copia do IR invalida")
        saved = removal.read_bytes()
        cab = make_cab(template, saved[OFFSET:OFFSET+4*TAPS])
        check(saved == cab, "Copia do IR alterada")
    else:
        cab = make_cab(template, read_wav(wav, trim))
    return before, after, bank, cab


class CabSession(nam.Session):
    def _send(self, body):
        body = bytes(body)
        if self.allowed and self.allowed[0] not in (CAB_NAME, CAT):
            raise fs.TransferError("Gravacao fora do escopo IR")
        # Extend the existing read allowlist. All write frames still pass
        # through the NAM session's byte-for-byte block and CRC checks.
        name = CAB_NAME.encode() + b"\0"
        if body == b"\x60\x20\x02"+bytes(9)+name:
            self.count = 0
            self.active = None
            return fs.FileSession._send(self, body)
        if body == b"\x60\x25\0\0"+name:
            return fs.FileSession._send(self, body)
        super()._send(body)

    def transfer(self, folder, parts, remove):
        old, new, bank, cab = parts
        before, after = (new, old) if remove else (old, new)
        check(digest(bank) == nam.TESTED_SHA and plan_cab(old) == new, "Plano divergente")
        check(self.fetch(CAT) == before and self.fetch(CAT) == before,
              "Catalogo diferente do plano. Nao reinstale o NAM.")
        check(self.fetch(BANK_NAME) == bank, "VXTB3 diferente do instalado pelo plano")
        _, free = self.disk_usage()
        check(remove or free >= MINIMUM, f"Necessarios {MINIMUM} bytes livres")
        check(self.present(CAT) and self.present(CAB_NAME) == remove and self.present(CAT),
              "IR ja instalado, ausente ou resposta inconsistente")
        if remove:
            check(self.fetch(CAB_NAME) == cab, "IR instalado mudou")
        dest = Path(tempfile.mkdtemp(dir=folder, prefix="G1X-IR-"))
        for name, raw in ((CAT, before), ("indice-previsto.bin", after), (CAB_NAME, cab)):
            path = dest / name
            with path.open("xb") as out:
                out.write(raw)
                out.flush()
                os.fsync(out.fileno())
            check(path.read_bytes() == raw, "Falha na copia local")
        print(f"VXTB3 OK | Livre {free} | Copia local {dest}", flush=True)
        if not remove:
            check(not self.present(CAB_NAME), "Nome ocupado")
            print("Gravando IR CAB. Mantenha USB e alimentacao.", flush=True)
            self.allowed = (CAB_NAME, cab)
            fs.verified_upload(self, CAB_NAME, cab)
            self.allowed = None
        check(self.fetch(BANK_NAME) == bank, "NAM mudou antes do registro")
        self.allowed = (CAT, after)
        retries = fs.replace_flst(self, before, after)
        self.allowed = None
        self.index_verified = True
        check(self.fetch(CAB_NAME) == cab, "IR divergente")
        check(self.fetch(BANK_NAME) == bank, "NAM divergente")
        check(self.fetch(CAT) == after, "Indice divergente")
        if remove:
            self.allowed = (CAB_NAME, None)
            self.delete(CAB_NAME)
            self.close()
            self.allowed = None
            check(not self.present(CAB_NAME) and self.fetch(CAT) == after, "Verifique a remocao")
        return retries


def execute(transport, folder, parts, remove=False):
    transport.send(nam.IDENTITY_REQUEST)
    reply = transport.recv(4)
    check(reply is not None, "Sem resposta MIDI")
    i = nam.parse_identity(bytes(reply))
    check((i.device_id, i.family_code, i.model_number, i.version) == (0, 0x6e, 13, "2.00"),
          "Conecte somente a G1X FOUR 2.00")
    session = CabSession(transport)
    try:
        session.pcmode_on()
        retries = session.transfer(folder, parts, remove)
    except BaseException as exc:
        session.allowed = session.active = None
        if not session.index_started:
            print("Indice intacto. Verifique o arquivo IR." if session.started
                  else "Nenhuma gravacao enviada.", flush=True)
            if session.abort():
                session.pcmode_off()
        elif not isinstance(exc, fs.PedalUnresolved):
            session.abort()
        raise
    session.pcmode_off()
    print("IR REMOVIDO" if remove else "IR INSTALADO",
          "| VXTB3 intacto | indice conferido | repeticoes", retries)


def main():
    cli = argparse.ArgumentParser(description=__doc__, allow_abbrev=False)
    cli.add_argument("--plan", required=True, type=Path)
    cli.add_argument("--ir", type=Path)
    cli.add_argument("--trim", action="store_true", help="Accept tail loss above 1 percent")
    action = cli.add_mutually_exclusive_group()
    action.add_argument("--install", action="store_true")
    action.add_argument("--remove", type=Path, metavar="SAVED_N2ZCAB.ZD2")
    args = cli.parse_args()
    plan = args.plan.resolve()
    if args.remove:
        check(not args.ir and not args.trim, "Use apenas a copia local para remover")
    elif not args.ir:
        args.ir = Path(input("Arraste o IR .wav aqui e pressione Enter: ").strip().strip('"').strip("'"))
    parts = prepare(plan, Path(sys.argv[0]), args.ir, args.remove, args.trim)
    print(f"IR CAB | {len(parts[3])} bytes | SHA256 {digest(parts[3])}", flush=True)
    if not args.install and not args.remove:
        print("PREPARADO | Somente verificacao local | nenhum acesso USB")
        return
    print("EXPERIMENTAL | Pode impedir a inicializacao, sem recuperacao garantida.")
    print("Feche Guitar Lab e nam2zoom. Nao desconecte nem desligue durante a gravacao.")
    if args.remove:
        print("Remova antes o IR de todos os patches salvos.")
    phrase = "REMOVER IR" if args.remove else "INSTALAR IR"
    if input(f"Digite {phrase} para autorizar ou Enter para cancelar: ").strip() != phrase:
        print("Cancelado sem acesso USB.")
        return
    import mido
    source = nam.one_port(mido.get_input_names())
    target = nam.one_port(mido.get_output_names())
    with mido.open_input(source) as inp, mido.open_output(target) as out:
        for sig in (signal.SIGINT, getattr(signal, "SIGBREAK", None)):
            if sig is not None:
                signal.signal(sig, signal.SIG_IGN)
        execute(fs.MidoTransport(inp, out), plan.parent, parts, bool(args.remove))


if __name__ == "__main__":
    try:
        main()
    except (Exception, KeyboardInterrupt) as exc:
        print("INTERROMPIDO", type(exc).__name__, str(exc))
        print("Se iniciou acesso USB, mantenha alimentacao e USB. Nao reinicie nem repita. Envie a saida.")
        sys.exit(1)
