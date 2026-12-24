"""First FOUR trial. One pinned Compact amplifier only. Defaults to local checks."""
import argparse
from hashlib import sha256
import json
import os
from pathlib import Path
import signal
import struct
import sys
import tempfile
from zipfile import ZipFile

ENGINE_SHA = "6642b61e3eabf963a08f8d70ce82ca2da1e306e3a346fd8e58cba58453502745"
TESTED_SHA = "b94e94df38159ac8d37ad4b182c74ce58e8aea65ca4237da56210c24130367bf"
BASE_SHA = "87d76210f8c3e8d737e3bb8faec3a8268ed5d2b9726081482eba60da53559c97"


def digest(raw):
    return sha256(raw).hexdigest()


def check(ok, why):
    if not ok:
        raise ValueError(why)


if __name__ == "__main__":
    here = Path(__file__).resolve().parent
    app = here.parent
    pedal = app / ".tooling/stomphacks/tools-pedal"
    if not (pedal / "file_session.py").is_file() or digest((pedal / "file_session.py").read_bytes()) != ENGINE_SHA:
        sys.exit("Use G1X-NAM.pyz ao lado de nam2zoom.exe no pacote original v1.2.3.")
    sys.path[:0] = [str(here), str(app / "tools"), str(pedal)]
    import nam2zoom
    nam2zoom.__path__.insert(0, str(here / "nam2zoom"))

import file_session as fs
from msplus_protocol import IDENTITY_REQUEST, parse_identity
from zd2 import compute_checksum, parse_zd2_bytes
from nam2zoom.deploy import BANK_NAME, BANK_ID
from nam2zoom.g1x import _catalogue_plan, amp_icon, WEIGHTS

CAT = "FLST_SEQ.ZT2"
TOTAL = 3087950
PAGE = 4090
RESERVE = 4 * PAGE


def load_plan(plan, bundle):
    check(plan.stat().st_size <= 256 * 1024, "Plano grande demais")
    with ZipFile(plan) as z:
        check(len(z.namelist()) == len(set(z.namelist())) and
              all(i.file_size <= 32768 for i in z.infolist()), "Arquivo ambiguo ou invalido")
        meta = json.loads(z.read("plan.json"))
        old = z.read("original/index.bin")
        preview = z.read("simulation/bank.bin")
        proposed = z.read("simulation/index.bin")
    new, _ = _catalogue_plan(old)
    check(len(old) == len(new) == 8502 and new == proposed and
          meta["format"] == "nam2zoom.g1x-plan.v1" and meta["device"] == "Zoom G1X FOUR"
          and meta["firmware"] == "2.00" and meta["effect"] == BANK_NAME
          and meta["effect_id"] == hex(BANK_ID) and meta["installation_enabled"] is False
          and meta["hardware_writes"] == 0 and meta["initial_index_sha256"] == digest(old)
          and meta["planned_index_sha256"] == digest(new)
          and meta["bank_preview_sha256"] == digest(preview), "Plano inconsistente")
    source = parse_zd2_bytes(preview)
    check(source.checksum_valid and len(preview) == 18698 and source.target == 2
          and source.effect_id == BANK_ID and source.chunks[0].data == amp_icon(),
          "Previa Compact invalida")
    # No executable code or filenames from the supplied ZIP enter the module.
    with ZipFile(bundle) as package:
        raw = bytearray(package.read("0.bin"))
    check(digest(raw) == BASE_SHA, "Molde NAM invalido")
    start = WEIGHTS - 1261 + len(amp_icon())
    label = ("NAM " + meta["model"]).encode("ascii")
    check(5 <= len(label) <= 9, "Nome invalido")
    raw[100:111] = label.ljust(11, b"\0")
    raw[11590:11602] = label.ljust(12, b"\0")
    raw[12334:12334+659*4] = preview[start:start+659*4]
    struct.pack_into("<I", raw, 8, compute_checksum(raw))
    check(digest(raw) == TESTED_SHA, "Esta captura nao corresponde ao unico NAM autorizado")
    return old, new, bytes(raw)


class Session(fs.FileSession):
    """Only permit writes of the exact bytes authorized for the current phase."""
    active = None
    allowed = None
    sent = 0
    count = 0
    started = False
    index_started = False
    index_verified = False

    def _send(self, body):
        body = bytes(body)
        names = (CAT.encode()+b"\0", BANK_NAME.encode()+b"\0")
        if body in (b"\x52", b"\x53", b"\x60\x05\0", b"\x60\x27", b"\x60\x29"+bytes(5)):
            pass
        elif body in (b"\x60\x09", b"\x60\x21\x40"+bytes(4)):
            self.active = None
        elif body == bytes.fromhex("60 22 14 2f 60 00 0c 00 04 00 00 00"):
            self.count += 1
            if self.count > 128:
                raise fs.TransferError("Leitura longa demais")
        elif body in (b"\x60\x25\0\0"+name for name in names):
            pass
        elif body in (b"\x60\x20\x02"+bytes(9)+name for name in names):
            self.count = 0
            self.active = None
        elif self.allowed and body == b"\x60\x24"+self.allowed[0].encode()+b"\0":
            self.started = True
            self.index_started |= self.allowed[0] == CAT
            self.active = None
        elif (self.allowed and self.allowed[1] and
              body == b"\x60\x20\x01"+bytes(9)+self.allowed[0].encode()+b"\0"):
            self.active = self.allowed[1]
            self.sent = 0
        elif self.active and self.allowed and body[:2] == b"\x60\x23":
            block = self.active[self.sent:self.sent+fs.BLOCK]
            expected = (b"\x60\x23\x40"+bytes(4)+bytes((len(block)&127, len(block)>>7))+bytes(3)
                        +bytes(fs.pack7(block))+bytes(fs.crc32_tail(block)))
            if not block or body != expected:
                raise fs.TransferError("Bloco fora do plano")
            self.sent += len(block)
        else:
            raise fs.TransferError("Comando bloqueado")
        super()._send(body)

    def upload(self, name, data):
        if self.allowed != (name, bytes(data)) or not data:
            raise fs.TransferError("Arquivo fora do plano")
        super().upload(name, data)

    def abort(self):
        ack = super().abort()
        if not ack and self.index_started and not self.index_verified:
            raise fs.PedalUnresolved("Conexao perdida durante a gravacao do indice")
        return ack

    def _recv60(self, what):
        reply = super()._recv60(what)
        if what == "disk usage" and (bytes(reply[4:6]) != b"\x04\x29" or bytes(reply[8:10]) != b"\x08\0"):
            raise fs.TransferError("Resposta de espaco invalida")
        return reply

    def disk_usage(self):
        total, free = super().disk_usage()
        if total != TOTAL or not 0 <= free <= total or free % PAGE or free < RESERVE:
            raise fs.TransferError(f"Memoria inesperada ou insuficiente {free} de {total}")
        return total, free

    def fetch(self, name):
        data = self.download(name)
        self.close()
        return data

    def present(self, name):
        exists = self.file_check(name)
        self.close()
        return exists

    def run(self, folder, old, new, bank, remove):
        check(digest(bank) == TESTED_SHA and _catalogue_plan(old)[0] == new, "Plano divergente")
        before, after = (new, old) if remove else (old, new)
        check(self.fetch(CAT) == before and self.fetch(CAT) == before,
              "O catalogo atual difere do plano. Nenhuma alteracao iniciada.")
        _, free = self.disk_usage()
        check(remove or free >= RESERVE + 5*PAGE, "Necessarios 36810 bytes livres")
        check(self.present(CAT) and self.present(BANK_NAME) == remove and self.present(CAT),
              "Nome ocupado, banco ausente ou consulta inconsistente")
        if remove:
            check(self.fetch(BANK_NAME) == bank, "O banco instalado mudou")
        dest = Path(tempfile.mkdtemp(dir=folder, prefix="G1X-NAM-"))
        for name, data in ((CAT, before), ("indice-previsto.bin", after)):
            path = dest / name
            with path.open("xb") as out:
                out.write(data)
                out.flush()
                os.fsync(out.fileno())
            check(path.read_bytes() == data, "Falha ao salvar a copia local")
        print(f"G1X FOUR 2.00 | Livre {free} | Copia local {dest}", flush=True)
        if not remove:
            check(not self.present(BANK_NAME), "Banco ja presente")
            print("Gravando apenas o NAM. Mantenha USB e alimentacao.", flush=True)
            self.allowed = (BANK_NAME, bank)
            fs.verified_upload(self, BANK_NAME, bank)
            self.allowed = None
            print("NAM verificado. Conferindo o indice antes do registro.", flush=True)
        # replace_flst re-reads the live baseline and checks available space
        # immediately before replacing it. It verifies every byte afterwards.
        self.allowed = (CAT, after)
        retries = fs.replace_flst(self, before, after)
        self.allowed = None
        self.index_verified = True
        if remove:
            check(self.fetch(BANK_NAME) == bank, "Banco mudou apos a retirada do indice")
            self.allowed = (BANK_NAME, None)
            self.delete(BANK_NAME)
            self.close()
            self.allowed = None
            check(not self.present(BANK_NAME), "Arquivo residual")
        else:
            check(self.fetch(BANK_NAME) == bank, "Falha na leitura final do NAM")
        check(self.fetch(CAT) == after, "Falha na leitura final do indice")
        return retries


def execute(transport, folder, parts, remove=False):
    transport.send(IDENTITY_REQUEST)
    reply = transport.recv(4)
    check(reply is not None, "Sem resposta MIDI")
    i = parse_identity(bytes(reply))
    check((i.device_id, i.family_code, i.model_number, i.version) == (0, 0x6e, 13, "2.00"),
          "Conecte somente a G1X FOUR 2.00 em modo normal")
    session = Session(transport)
    try:
        session.pcmode_on()
        retries = session.run(folder, *parts, remove)
    except BaseException as exc:
        session.allowed = session.active = None
        if not session.started:
            print("Nenhuma gravacao enviada.", flush=True)
        elif session.index_started:
            print("Houve gravacao do indice. Nao reinicie nem repita o comando.", flush=True)
        else:
            print("Indice nao gravado. Pode haver um arquivo NAM sem registro.", flush=True)
        # Failed index verification must not trigger PC-mode exit or file
        # deletion. The transfer engine already closed on protocol errors.
        if not session.index_started:
            if session.abort():
                session.pcmode_off()
        elif not isinstance(exc, fs.PedalUnresolved):
            try:
                session.abort()
            except Exception:
                print("Nao foi possivel confirmar o encerramento da transferencia.", flush=True)
        raise
    session.pcmode_off()
    print("REMOVIDO" if remove else "INSTALADO", "| NAM e indice conferidos | repeticoes", retries)


def one_port(names):
    ports = [p for p in names if "ZOOM G SERIES" in p.upper()]
    check(len(ports) == 1, "Conecte uma unica G1X FOUR e feche Guitar Lab e nam2zoom")
    return ports[0]


def main():
    cli = argparse.ArgumentParser(description=__doc__, allow_abbrev=False)
    cli.add_argument("--plan", required=True, type=Path)
    action = cli.add_mutually_exclusive_group()
    action.add_argument("--install", action="store_true")
    action.add_argument("--remove", action="store_true")
    args = cli.parse_args()
    plan = args.plan.resolve()
    parts = load_plan(plan, Path(sys.argv[0]))
    print(parse_zd2_bytes(parts[2]).name, "|", len(parts[2]), "bytes | SHA256 OK")
    if not args.install and not args.remove:
        print("Somente verificacao local. Nenhum acesso USB.")
        return
    import mido
    source = one_port(mido.get_input_names())
    target = one_port(mido.get_output_names())
    print("EXPERIMENTAL | Pode impedir a inicializacao. Nao desconecte nem desligue.", flush=True)
    with mido.open_input(source) as inp, mido.open_output(target) as out:
        # An interrupt between delete and close can leave the boot list missing.
        for sig in (signal.SIGINT, getattr(signal, "SIGBREAK", None)):
            if sig is not None:
                signal.signal(sig, signal.SIG_IGN)
        execute(fs.MidoTransport(inp, out), plan.parent, parts, args.remove)


if __name__ == "__main__":
    try:
        main()
    except (Exception, KeyboardInterrupt) as error:
        print("INTERROMPIDO", type(error).__name__, str(error))
        print("Se houve acesso USB, mantenha a pedaleira ligada e conectada. Envie a saida completa.")
        sys.exit(1)
