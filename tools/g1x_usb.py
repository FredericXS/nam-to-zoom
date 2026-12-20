"""One Windows USB transfer trial. Never installs, registers or executes DSP code."""
from pathlib import Path
import secrets
import sys
import tempfile

# Also works when downloaded separately into the extracted v1.2.3 directory.
ROOT = Path(__file__).resolve().parent
if ROOT.name.lower() == "tools" and not (ROOT / "runtime").is_dir():
    ROOT = ROOT.parent
sys.path.insert(0, str(ROOT / "tools"))
sys.path.insert(0, str(ROOT / ".tooling/stomphacks/tools-pedal"))

import file_session as fs
from msplus_protocol import IDENTITY_REQUEST, parse_identity
from nam2zoom.deploy import _flst

CAT = "FLST_SEQ.ZT2"
SIZE = 19657  # v1.2.3 Compact, one model
SHORT_SIZE = 12000
# G1X FOUR 2.00 uses 4096-byte pages with 6 bytes of file-chain metadata.
# Keep three payload pages free. This test never writes another index.
PAGE = 4090
RESERVE = 3 * PAGE


def trial_size(maximum, available):
    if not 0 <= available <= maximum or maximum <= 0:
        raise fs.TransferError("Leitura de espaco invalida")
    for size in (SIZE, SHORT_SIZE):
        pages = (size + PAGE - 1) // PAGE
        if available >= pages * PAGE + RESERVE:
            return size
    raise fs.TransferError(f"Teste USB requer {6 * PAGE} bytes livres. Disponivel {available}.")


class Trial(fs.FileSession):
    """Limit the actual wire commands, including any cleanup, to one random file."""
    def __init__(self, transport):
        super().__init__(transport)
        self.name = "ZT" + secrets.token_hex(3).upper() + ".TMP"
        self.armed = False
        self.writing = False
        self.started = False
        self.removed = False
        self.read_count = 0

    def _send(self, body):
        body = bytes(body)
        scratch = self.name.encode("ascii") + b"\0"
        if body in (b"\x52", b"\x53", b"\x60\x05\0", b"\x60\x09", b"\x60\x27",
                    b"\x60\x29" + bytes(5), b"\x60\x21\x40" + bytes(4)):
            if body[:2] in (b"\x60\x21", b"\x60\x09"):
                self.writing = False
        elif body == bytes.fromhex("60 22 14 2f 60 00 0c 00 04 00 00 00"):
            self.read_count += 1
            if self.read_count > 128:
                raise fs.TransferError("Leitura longa demais")
        elif body in (b"\x60\x25\0\0" + scratch, b"\x60\x25\0\0" + CAT.encode() + b"\0"):
            pass
        elif body in (b"\x60\x20\x02" + bytes(9) + name for name in (scratch, CAT.encode() + b"\0")):
            self.read_count = 0
            self.writing = False
        elif self.armed and body == b"\x60\x24" + scratch:
            self.started = True
            self.writing = False
        elif self.armed and body == b"\x60\x20\x01" + bytes(9) + scratch:
            self.writing = True
        elif self.armed and self.writing and body.startswith(b"\x60\x23"):
            pass
        else:
            raise fs.TransferError("Comando fora do teste USB")
        super()._send(body)

    def _recv60(self, what):
        reply = super()._recv60(what)
        if what == "disk usage" and bytes(reply[4:6]) != bytes((4, fs.SUB_DISK_USAGE)):
            raise fs.TransferError("Resposta de espaco invalida")
        return reply

    def fetch(self, name):
        data = self.download(name)
        self.close()
        return data

    def present(self, name):
        exists = self.file_check(name)
        self.close()
        return exists

    def run(self, folder):
        original = self.fetch(CAT)
        ok, _, rows = _flst().validate_flst(original)
        if not ok or len(original) != 8502 or not rows or original != self.fetch(CAT):
            raise fs.TransferError("Falha ao ler o indice da G1X")
        maximum, available = self.disk_usage()
        print(f"G1X FOUR 2.00 | Livre {available} de {maximum} bytes")
        size = trial_size(maximum, available)
        if not self.present(CAT) or self.present(self.name):
            raise fs.TransferError("Falha ao verificar o nome temporario")
        if any(row[1].upper() == self.name for row in rows):
            raise fs.TransferError("Nome reservado")
        backup = Path(tempfile.mkdtemp(dir=folder, prefix="G1X-read-")) / CAT
        backup.write_bytes(original)
        if backup.read_bytes() != original:
            raise OSError("Falha na copia local")
        print("Indice salvo em", backup)
        # The trial data cannot be interpreted as an effect. No private files needed.
        payload = b"USBTEST!" + bytes(range(256)) * (size // 256 + 1)
        print(f"Transferindo {self.name} ({size} bytes). Mantenha o USB e a alimentacao.")
        self.armed = True
        try:
            fs.verified_upload(self, self.name, payload[:size])
            self.delete(self.name)
            self.close()
        finally:
            self.armed = False
        if self.present(self.name) or not self.present(CAT):
            raise fs.TransferError("Nao foi possivel confirmar a remocao do temporario")
        self.removed = True
        if self.fetch(CAT) != original:
            raise fs.TransferError("Indice divergente")
        total_after, free_after = self.disk_usage()
        if (total_after, free_after) != (maximum, available):
            raise fs.TransferError(f"Espaco mudou de {available} para {free_after}. Nao repita o teste.")
        return size, free_after


def execute(transport, folder):
    transport.send(IDENTITY_REQUEST)
    reply = transport.recv(4)
    if reply is None:
        raise fs.TransferTimeout("Sem resposta MIDI")
    i = parse_identity(bytes(reply))
    if (i.device_id, i.family_code, i.model_number, i.version) != (0, 0x6E, 13, "2.00"):
        raise fs.TransferError(f"Modelo ou versao inesperados {i}")
    trial = Trial(transport)
    try:
        trial.pcmode_on()
        size, free = trial.run(folder)
    except BaseException:
        trial.armed = False
        if trial.abort():
            if trial.started and not trial.removed:
                try:
                    if trial.present(trial.name):
                        trial.armed = True
                        trial.delete(trial.name)
                        trial.close()
                        trial.armed = False
                    trial.removed = not trial.present(trial.name) and trial.present(CAT)
                except Exception:
                    trial.abort()
                finally:
                    trial.armed = False
            trial.pcmode_off()
        if trial.started and not trial.removed:
            print("Transferencia incompleta. Pode ter sobrado", trial.name)
        if not trial.started:
            print("Nenhum comando de gravacao foi enviado.")
        raise
    trial.pcmode_off()
    print(f"USB OK | {size} bytes verificados | temporario removido | indice intacto | livre {free}")


def one_port(names):
    ports = [name for name in names if "ZOOM G SERIES" in name.upper()]
    if len(ports) != 1:
        raise ValueError("Conecte apenas uma G1X FOUR em modo normal e feche o Guitar Lab e o nam2zoom")
    return ports[0]


def main():
    import mido
    _flst()
    inp, out = one_port(mido.get_input_names()), one_port(mido.get_output_names())
    print("Teste experimental de gravacao na memoria da G1X FOUR 2.00.")
    print("Cria, verifica e remove um arquivo .TMP. Nao instala o efeito nem grava patches ou o indice.")
    print("Nao desligue nem desconecte durante o teste. Uma falha pode deixar a sessao USB aberta.")
    if input("Digite TESTAR para autorizar ou Enter para sair: ").strip() != "TESTAR":
        print("Cancelado.")
        return
    with mido.open_input(inp) as midi_in, mido.open_output(out) as midi_out:
        execute(fs.MidoTransport(midi_in, midi_out), ROOT)


if __name__ == "__main__":
    try:
        main()
    except (Exception, KeyboardInterrupt) as error:
        print("TESTE INTERROMPIDO", type(error).__name__, str(error))
        print("Se a transferencia iniciou, mantenha a pedaleira ligada e conectada. Envie a mensagem completa.")
        sys.exit(1)
