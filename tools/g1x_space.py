"""G1X FOUR 2.00 storage planning. No file API writes or patch access."""
import sys
from pathlib import Path

# The portable app's embedded Python does not always add the script directory.
if __name__ == "__main__":
    parent = Path(__file__).resolve().parent
    sys.path.insert(0, str(parent / "tools" if (parent / "tools").is_dir() else parent))

from msplus_midi import ReadOnlyMSPlus, list_ports, open_default_device
from msplus_protocol import zoom_command

PAGE = 4090   # 4096 bytes less the 6-byte chain record
PREVIEW_SIZE = 18698  # one v1.2.3 Compact model with a 302-byte BMP
INDEX_SIZE = 8502
MARGIN = 4096  # file_session.replace_flst checks this AFTER the bank upload
QUERY = zoom_command(0x60, 0x29, 0, 0, 0, 0, 0)
PREFIX = zoom_command(0x60, 4, 0x29)


def allocated(size):
    return ((size + PAGE - 1) // PAGE) * PAGE


def plan(free, size=PREVIEW_SIZE, margin=MARGIN):
    if free < 0 or size <= 0 or margin < 0:
        raise ValueError("Invalid storage values")
    bank = allocated(size)
    reserve = allocated(INDEX_SIZE + margin)
    minimum = bank + reserve
    return dict(free_bytes=free, bank_bytes=size, bank_allocation=bank,
                index_reserve=reserve, minimum_free=minimum,
                missing_bytes=max(0, minimum - free), space_ok=free >= minimum)


def read_space(transport):
    reply = transport.exchange(QUERY, lambda data: data.startswith(PREFIX))
    if len(reply) < 20 or not reply.startswith(PREFIX) or reply[8:10] != bytes((8, 0)):
        raise ValueError("Resposta de espaco incompleta ou inesperada")
    def number(start):
        data = reply[start:start + 5]
        if data[-1] > 15 or max(data) > 127:
            raise ValueError("Campo de espaco invalido")
        return sum(v << (7 * j) for j, v in enumerate(data))
    total, free = number(10), number(15)
    if not 0 < total or free > total or free % PAGE or total % PAGE:
        raise ValueError("Tamanho inconsistente para G1X FOUR 2.00")
    return dict(total_bytes=total, **plan(free))


def query():
    def one(names):
        matches = [s for s in names if "ZOOM G SERIES" in s.upper()]
        if len(matches) != 1:
            raise ValueError("Conecte uma G1X FOUR em modo normal e feche o Guitar Lab")
        return matches[0]

    with open_default_device(*map(one, list_ports()), timeout=4) as transport:
        with ReadOnlyMSPlus(transport) as pedal:
            i = pedal.identify()
            if (i.device_id, i.family_code, i.model_number, i.version) != (0, 0x6e, 13, "2.00"):
                raise ValueError(f"Esperada G1X FOUR 2.00, recebido {i}")
            pedal.enable_pc_mode()
            return read_space(transport)


if __name__ == "__main__":
    try:
        result = query()
        status = "ESPACO OK" if result["space_ok"] else f'Faltam {result["missing_bytes"]} bytes'
        print(f'G1X FOUR | Livre {result["free_bytes"]} | Minimo {result["minimum_free"]} | {status}')
        print("Somente consulta. Nenhum efeito instalado.")
    except Exception as error:
        sys.exit(f"Falha na consulta: {error}")
