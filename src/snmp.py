"""
Pure-Python Async SNMPv1 Printer Telemetry Client (RFC 3805 Printer-MIB)
========================================================================
Zero-dependency ASN.1 BER + UDP SNMPv1 reader for total page counters
(``prtMarkerLifeCount``) and ink supply telemetry (``prtMarkerSupplies``) when
IPPS or vendor EWS HTML omits counters (e.g., Epson EcoTank Series).
"""

import asyncio
from dataclasses import dataclass, field
import json
import logging
from pathlib import Path
import re
import socket
from typing import Any, Dict, List, Optional, Tuple

logger = logging.getLogger("nozzle_guardian.snmp")

OID_PRT_MARKER_LIFE_COUNT_PREFIX = "1.3.6.1.2.1.43.10.2.1.4"
OID_PRT_MARKER_SUPPLIES_START = "1.3.6.1.2.1.43.11.1.1.6"
OID_PRT_MARKER_SUPPLIES_DESC = "1.3.6.1.2.1.43.11.1.1.6."
OID_PRT_MARKER_SUPPLIES_MAX = "1.3.6.1.2.1.43.11.1.1.8."
OID_PRT_MARKER_SUPPLIES_LEVEL = "1.3.6.1.2.1.43.11.1.1.9."

SNMP_GET_REQUEST = 0xA0
SNMP_GET_NEXT_REQUEST = 0xA1


@dataclass
class SnmpPrinterTelemetry:
    reachable: bool = False
    total_pages: Optional[int] = None
    markers: List[Dict[str, Any]] = field(default_factory=list)


def _encode_ber_length(length: int) -> bytes:
    if length < 0x80:
        return bytes([length])
    chunks: List[int] = []
    n = length
    while n:
        chunks.append(n & 0xFF)
        n >>= 8
    chunks.reverse()
    return bytes([0x80 | len(chunks)]) + bytes(chunks)


def _encode_tlv(tag: int, value: bytes) -> bytes:
    return bytes([tag]) + _encode_ber_length(len(value)) + value


def _encode_oid(oid_str: str) -> bytes:
    parts = [int(x) for x in oid_str.strip(".").split(".") if x != ""]
    if len(parts) < 2:
        raise ValueError(f"Invalid OID: {oid_str}")
    body = bytearray([parts[0] * 40 + parts[1]])
    for arc in parts[2:]:
        if arc == 0:
            body.append(0)
        else:
            sub: List[int] = []
            v = arc
            while v:
                sub.append(v & 0x7F)
                v >>= 7
            sub.reverse()
            for i in range(len(sub) - 1):
                body.append(sub[i] | 0x80)
            body.append(sub[-1])
    return _encode_tlv(0x06, bytes(body))


def _encode_int(value: int) -> bytes:
    if value == 0:
        return _encode_tlv(0x02, b"\x00")
    bit_len = value.bit_length()
    byte_len = (bit_len + 8) // 8
    raw = value.to_bytes(byte_len, "big", signed=True)
    return _encode_tlv(0x02, raw)


def build_snmpv1_request(pdu_tag: int, oid: str, community: str = "public", request_id: int = 1) -> bytes:
    """Builds an RFC 1157 SNMPv1 GetRequest or GetNextRequest packet."""
    varbind = _encode_tlv(0x30, _encode_oid(oid) + b"\x05\x00")
    varbind_list = _encode_tlv(0x30, varbind)
    pdu = _encode_tlv(pdu_tag, _encode_int(request_id) + _encode_int(0) + _encode_int(0) + varbind_list)
    return _encode_tlv(0x30, _encode_int(0) + _encode_tlv(0x04, community.encode("ascii")) + pdu)


def _read_tlv(buf: bytes, offset: int) -> Optional[Tuple[int, bytes, int]]:
    if offset + 2 > len(buf):
        return None
    tag = buf[offset]
    len_byte = buf[offset + 1]
    pos = offset + 2
    if len_byte < 0x80:
        length = len_byte
    else:
        num_octets = len_byte & 0x7F
        if num_octets == 0 or pos + num_octets > len(buf):
            return None
        length = int.from_bytes(buf[pos:pos + num_octets], "big")
        pos += num_octets
    if pos + length > len(buf):
        return None
    return tag, buf[pos:pos + length], pos + length


def _decode_oid(raw: bytes) -> str:
    if not raw:
        return ""
    parts = [raw[0] // 40, raw[0] % 40]
    acc = 0
    for b in raw[1:]:
        acc = (acc << 7) | (b & 0x7F)
        if not (b & 0x80):
            parts.append(acc)
            acc = 0
    return ".".join(str(p) for p in parts)


def _decode_value(tag: int, raw: bytes) -> Any:
    if tag == 0x02:
        return int.from_bytes(raw, "big", signed=True)
    if tag in (0x41, 0x42, 0x43):
        return int.from_bytes(raw, "big", signed=False)
    if tag == 0x04:
        try:
            return raw.decode("utf-8", errors="replace").strip("\x00 ")
        except Exception:
            return raw.hex()
    if tag == 0x06:
        return _decode_oid(raw)
    if tag == 0x05:
        return None
    return raw


def parse_snmpv1_response(packet: bytes) -> Optional[Tuple[int, int, str, Any]]:
    """Decodes an SNMPv1 GetResponse into (request_id, error_status, oid, value)."""
    outer = _read_tlv(packet, 0)
    if not outer or outer[0] != 0x30:
        return None
    msg = outer[1]
    ver = _read_tlv(msg, 0)
    if not ver:
        return None
    comm = _read_tlv(msg, ver[2])
    if not comm:
        return None
    pdu = _read_tlv(msg, comm[2])
    if not pdu or pdu[0] != 0xA2:
        return None
    pbuf = pdu[1]
    req = _read_tlv(pbuf, 0)
    if not req:
        return None
    err = _read_tlv(pbuf, req[2])
    if not err:
        return None
    err_idx = _read_tlv(pbuf, err[2])
    if not err_idx:
        return None
    vbl = _read_tlv(pbuf, err_idx[2])
    if not vbl or vbl[0] != 0x30:
        return None
    vb = _read_tlv(vbl[1], 0)
    if not vb or vb[0] != 0x30:
        return None
    oid_tlv = _read_tlv(vb[1], 0)
    if not oid_tlv or oid_tlv[0] != 0x06:
        return None
    val_tlv = _read_tlv(vb[1], oid_tlv[2])
    if not val_tlv:
        return None
    return (
        int.from_bytes(req[1], "big", signed=True),
        int.from_bytes(err[1], "big", signed=False),
        _decode_oid(oid_tlv[1]),
        _decode_value(val_tlv[0], val_tlv[1]),
    )


def _infer_marker_color(name: str) -> str:
    low = name.lower()
    if "cyan" in low or "ciano" in low:
        return "#00b7eb"
    if "magenta" in low:
        return "#ff0090"
    if "yellow" in low or "giallo" in low:
        return "#ffd700"
    if "black" in low or "nero" in low or low.strip() == "bk":
        return "#1a1a1a"
    return ""


class _SnmpUdpProtocol(asyncio.DatagramProtocol):
    def __init__(self) -> None:
        self.transport: Optional[asyncio.DatagramTransport] = None
        self.waiters: Dict[int, asyncio.Future] = {}

    def connection_made(self, transport: asyncio.BaseTransport) -> None:
        self.transport = transport  # type: ignore[assignment]

    def datagram_received(self, data: bytes, addr: Tuple[str, int]) -> None:
        parsed = parse_snmpv1_response(data)
        if not parsed:
            return
        req_id = parsed[0]
        fut = self.waiters.pop(req_id, None)
        if fut and not fut.done():
            fut.set_result(parsed)

    def error_received(self, exc: Exception) -> None:
        for fut in list(self.waiters.values()):
            if not fut.done():
                fut.set_exception(exc)
        self.waiters.clear()


async def _snmp_exchange(
    transport: asyncio.DatagramTransport,
    proto: _SnmpUdpProtocol,
    host: str,
    port: int,
    pdu_tag: int,
    oid: str,
    community: str,
    req_id: int,
    timeout_sec: float,
    retries: int = 1,
) -> Optional[Tuple[int, int, str, Any]]:
    loop = asyncio.get_running_loop()
    pkt = build_snmpv1_request(pdu_tag, oid, community=community, request_id=req_id)
    for attempt in range(retries + 1):
        fut: asyncio.Future = loop.create_future()
        proto.waiters[req_id] = fut
        transport.sendto(pkt, (host, port))
        try:
            return await asyncio.wait_for(fut, timeout=timeout_sec)
        except Exception:
            proto.waiters.pop(req_id, None)
            if attempt >= retries:
                return None
    return None


async def query_snmp_printer_telemetry(
    host: str,
    port: int = 161,
    community: str = "public",
    timeout_sec: float = 1.2,
) -> SnmpPrinterTelemetry:
    """Queries RFC 3805 total page count and ink bottle/cartridge supplies over SNMPv1."""
    telemetry = SnmpPrinterTelemetry()
    if not host:
        return telemetry

    loop = asyncio.get_running_loop()
    transport: Optional[asyncio.DatagramTransport] = None
    try:
        family = socket.AF_INET6 if ":" in host else socket.AF_INET
        transport, protocol = await loop.create_datagram_endpoint(
            _SnmpUdpProtocol,
            family=family,
        )
        proto = protocol  # type: ignore[assignment]
        req_id = 1

        res = await _snmp_exchange(
            transport, proto, host, port, SNMP_GET_NEXT_REQUEST, OID_PRT_MARKER_LIFE_COUNT_PREFIX, community, req_id, timeout_sec
        )
        req_id += 1
        if not res:
            return telemetry

        telemetry.reachable = True
        _, err_status, life_oid, val = res
        if err_status == 0 and life_oid.startswith(OID_PRT_MARKER_LIFE_COUNT_PREFIX + ".") and isinstance(val, int) and val >= 0:
            telemetry.total_pages = val

        descs: Dict[str, str] = {}
        max_caps: Dict[str, int] = {}
        levels: Dict[str, int] = {}
        cur_oid = OID_PRT_MARKER_SUPPLIES_START
        for _ in range(48):
            nxt = await _snmp_exchange(
                transport, proto, host, port, SNMP_GET_NEXT_REQUEST, cur_oid, community, req_id, timeout_sec
            )
            req_id += 1
            if not nxt:
                break
            _, n_err, n_oid, n_val = nxt
            if n_err != 0 or not n_oid.startswith("1.3.6.1.2.1.43.11.1.1."):
                break
            suffix_parts = n_oid[len("1.3.6.1.2.1.43.11.1.1."):].split(".", 1)
            if not suffix_parts or not suffix_parts[0].isdigit() or int(suffix_parts[0]) > 9:
                break
            if n_oid.startswith(OID_PRT_MARKER_SUPPLIES_DESC) and isinstance(n_val, str):
                descs[n_oid[len(OID_PRT_MARKER_SUPPLIES_DESC):]] = n_val
            elif n_oid.startswith(OID_PRT_MARKER_SUPPLIES_MAX) and isinstance(n_val, int):
                max_caps[n_oid[len(OID_PRT_MARKER_SUPPLIES_MAX):]] = n_val
            elif n_oid.startswith(OID_PRT_MARKER_SUPPLIES_LEVEL) and isinstance(n_val, int):
                levels[n_oid[len(OID_PRT_MARKER_SUPPLIES_LEVEL):]] = n_val
            cur_oid = n_oid

        for idx, name in sorted(descs.items(), key=lambda kv: [int(x) for x in kv[0].split(".") if x.isdigit()]):
            raw_lvl = levels.get(idx, -2)
            max_cap = max_caps.get(idx, -2)
            if raw_lvl >= 0 and max_cap > 0:
                pct = min(100, round(raw_lvl * 100 / max_cap))
            elif raw_lvl >= 0 and max_cap <= 0:
                pct = min(100, raw_lvl) if raw_lvl <= 100 else -2
            else:
                pct = raw_lvl
            telemetry.markers.append({
                "name": name,
                "level": pct,
                "type": "ink",
                "color": _infer_marker_color(name),
            })
    except Exception as e:
        logger.debug(f"SNMP query failed for {host}:{port}: {e}")
    finally:
        if transport is not None:
            transport.close()

    return telemetry


# ---------------------------------------------------------------------------
# Epson private status ("@BDC ST2" over SNMP, read-only)
# ---------------------------------------------------------------------------
# Epson inkjets answer a GET on this OID with the same binary status block their
# own utilities read. The OID suffix encodes the command "st" + length 1 + 0x01.
# It never changes printer state. Field 0x36 carries the colour and monochrome
# page counters that the web page and the standard Printer-MIB do not expose.
EPSON_ST2_OID = "1.3.6.1.4.1.1248.1.2.2.44.1.1.2.1.115.116.1.0.1"
EPSON_INK_COLOURS = {
    0x00: ("Black", "#1a1a1a"),
    0x01: ("Cyan", "#00b7eb"),
    0x02: ("Magenta", "#ff0090"),
    0x03: ("Yellow", "#ffd700"),
    0x04: ("Light Cyan", "#7fdbff"),
    0x05: ("Light Magenta", "#ff80c8"),
    0x07: ("Grey", "#8a8a8a"),
    0x08: ("Light Black", "#555555"),
    0x09: ("Red", "#e53935"),
    0x0A: ("Blue", "#1e40af"),
    0x0C: ("Light Grey", "#bdbdbd"),
    0x0D: ("Orange", "#ff8f00"),
    0x10: ("Photo Black", "#202020"),
}


@dataclass
class EpsonStatus:
    color_pages: Optional[int] = None
    monochrome_pages: Optional[int] = None
    # One entry per ink: level is 0-100, or -2 when the printer has no level sensor.
    inks: List[Dict[str, Any]] = field(default_factory=list)
    # Field 0x37, one entry per waste counter: 0 not full, 1 near full, 2 full.
    waste_states: List[int] = field(default_factory=list)
    # Field 0x02 error 0x10: "waste ink pad counter overflow" (the printer has stopped).
    waste_overflow: bool = False


def _le_counter(raw: bytes, start: int) -> Optional[int]:
    if len(raw) < start + 4:
        return None
    val = int.from_bytes(raw[start:start + 4], "little", signed=True)
    return val if val >= 0 else None


def parse_epson_st2(payload: bytes) -> Optional[EpsonStatus]:
    """Decodes an Epson "@BDC ST2" status block (as found anywhere inside a reply packet)."""
    head = payload.find(b"@BDC ST2\r\n")
    if head < 0:
        return None
    pos = head + len(b"@BDC ST2\r\n")
    if len(payload) < pos + 2:
        return None
    end = min(len(payload), pos + 2 + int.from_bytes(payload[pos:pos + 2], "little"))
    pos += 2
    status = EpsonStatus()
    while pos + 2 <= end:
        ftype, flen = payload[pos], payload[pos + 1]
        item = payload[pos + 2:pos + 2 + flen]
        pos += 2 + flen
        if ftype == 0x0F and item:
            step = item[0] or 3
            for off in range(1, len(item) - step + 1, step):
                colour_code, level = item[off + 1], item[off + 2]
                name, hex_colour = EPSON_INK_COLOURS.get(colour_code, (f"Ink {colour_code}", ""))
                status.inks.append({
                    "name": name,
                    "level": level if level <= 100 else -2,
                    "type": "ink",
                    "color": hex_colour,
                })
        elif ftype == 0x02 and item:
            status.waste_overflow = 0x10 in item
        elif ftype == 0x37 and len(item) >= 2 and item[0] in (1, 2):
            status.waste_states = [item[i] for i in range(1, len(item), item[0])]
        elif ftype == 0x36 and len(item) >= 16:
            # [0:4] normal paper, [4:8] page, [8:12] colour, [12:16] monochrome (-1 = not counted)
            status.color_pages = _le_counter(item, 8)
            status.monochrome_pages = _le_counter(item, 12)
    return status


def _blocking_epson_query(host: str, port: int, community: str, timeout_sec: float) -> Optional[EpsonStatus]:
    family = socket.AF_INET6 if ":" in host else socket.AF_INET
    pkt = build_snmpv1_request(SNMP_GET_REQUEST, EPSON_ST2_OID, community=community, request_id=0x5354)
    with socket.socket(family, socket.SOCK_DGRAM) as sock:
        sock.settimeout(timeout_sec)
        for _ in range(2):
            try:
                sock.sendto(pkt, (host, port))
                data, _ = sock.recvfrom(65535)
            except OSError:
                continue
            parsed = parse_epson_st2(data)
            if parsed is not None:
                return parsed
    return None


async def query_epson_status(
    host: str,
    port: int = 161,
    community: str = "public",
    timeout_sec: float = 1.5,
) -> Optional[EpsonStatus]:
    """Reads Epson colour/mono page counters and ink levels; None when the printer does not answer."""
    if not host:
        return None
    try:
        return await asyncio.get_running_loop().run_in_executor(
            None, _blocking_epson_query, host, port, community, timeout_sec
        )
    except Exception as e:
        logger.debug(f"Epson status query failed for {host}:{port}: {e}")
        return None


# ---------------------------------------------------------------------------
# Epson waste ink pads (read-only)
# ---------------------------------------------------------------------------
# Every Epson inkjet keeps a counter of the ink sent to its waste pads and stops
# printing when it reaches the limit. The ST2 block above reports a coarse state
# (not full / near full / full); the exact percentage sits in the EEPROM, which
# older firmware lets us *read* over SNMP with a per-model key. Recent firmware
# (ET-2800/2810/2814, L3250, ...) refuses it with ":NA;". Nothing here writes.
EPSON_CTRL_OID = "1.3.6.1.4.1.1248.1.2.2.44.1.1.2.1"
_EE_REPLY = re.compile(rb"EE:([0-9A-Fa-f]{4})([0-9A-Fa-f]{2})")
_WASTE_TABLE_PATH = Path(__file__).resolve().parent / "tables" / "epson_waste_models.json"
_waste_table: Optional[Dict[str, Any]] = None


def epson_waste_models() -> Dict[str, Any]:
    global _waste_table
    if _waste_table is None:
        try:
            _waste_table = json.loads(_WASTE_TABLE_PATH.read_text())["models"]
        except (OSError, ValueError, KeyError) as e:
            logger.warning(f"Epson waste table unavailable: {e}")
            _waste_table = {}
    return _waste_table


def epson_waste_profile(make_and_model: Optional[str]) -> Optional[Dict[str, Any]]:
    """Finds the read profile for a model string such as "EPSON ET-2810 Series" (longest name wins)."""
    if not make_and_model:
        return None
    text = make_and_model.upper()
    best, best_len = None, 0
    for name, profile in epson_waste_models().items():
        for candidate in [name, *profile.get("aliases", [])]:
            c = candidate.upper()
            if len(c) > best_len and re.search(rf"(?<![A-Z0-9]){re.escape(c)}(?![A-Z0-9])", text):
                best, best_len = profile, len(c)
    return best


def epson_eeprom_read_oid(address: int, read_key: List[int]) -> str:
    payload = [read_key[0], read_key[1], 0x41, 0xBE, 0xA0, address & 0xFF, address >> 8]
    cmd = [0x7C, 0x7C, len(payload), 0] + payload  # "||" = EEPROM, length little endian
    return EPSON_CTRL_OID + "." + ".".join(str(b) for b in cmd)


class EpsonEepromLocked(Exception):
    """The firmware refuses EEPROM access over the network."""


def parse_epson_eeprom_reply(payload: bytes, address: int) -> Optional[int]:
    """Value of one EEPROM byte from an "||" reply; raises EpsonEepromLocked on ":NA;"."""
    m = _EE_REPLY.search(payload)
    if m:
        return int(m.group(2), 16) if int(m.group(1), 16) == address else None
    if b":NA;" in payload:
        raise EpsonEepromLocked()
    return None


def epson_waste_percentages(profile: Dict[str, Any], read_byte) -> Optional[List[Dict[str, Any]]]:
    """Reads each counter of the profile with read_byte(address) -> Optional[int]."""
    out = []
    for counter in profile["counters"]:
        raw = [read_byte(a) for a in counter["addresses"]]
        if any(b is None for b in raw):
            return None
        value = int.from_bytes(bytes(raw), "little")
        out.append({"name": counter["name"], "percent": round(value / counter["divider"], 1)})
    return out


def summarize_waste(st2: Optional["EpsonStatus"], counters: Optional[List[Dict[str, Any]]],
                    eeprom_locked: bool = False) -> Optional[Dict[str, Any]]:
    """Combines the ST2 state and the EEPROM percentages into one report for the UI."""
    states = list(st2.waste_states) if st2 else []
    overflow = bool(st2 and st2.waste_overflow)
    if not states and not counters and not overflow:
        return None
    percent = max((c["percent"] for c in counters), default=None) if counters else None
    if overflow or 2 in states or (percent is not None and percent >= 100):
        state = "full"
    elif 1 in states or (percent is not None and percent >= 90):
        state = "near_full"
    elif percent is not None and percent >= 75:
        state = "attention"
    else:
        state = "ok"
    return {
        "state": state,
        "percent": percent,
        "counters": counters or [],
        "source": "eeprom" if counters else "status",
        "eeprom_locked": eeprom_locked,
    }


def _blocking_epson_waste_read(host: str, port: int, community: str, timeout_sec: float,
                               profile: Dict[str, Any]) -> Tuple[Optional[List[Dict[str, Any]]], bool]:
    family = socket.AF_INET6 if ":" in host else socket.AF_INET
    with socket.socket(family, socket.SOCK_DGRAM) as sock:
        sock.settimeout(timeout_sec)
        cache: Dict[int, Optional[int]] = {}

        def read_byte(address: int) -> Optional[int]:
            if address not in cache:
                oid = epson_eeprom_read_oid(address, profile["read_key"])
                cache[address] = parse_epson_eeprom_reply(
                    _snmp_get_octets(sock, host, port, oid, community, 0x4545 + address), address)
            return cache[address]

        try:
            return epson_waste_percentages(profile, read_byte), False
        except EpsonEepromLocked:
            return None, True
        except OSError:
            return None, False


async def query_epson_waste(
    host: str,
    profile: Dict[str, Any],
    port: int = 161,
    community: str = "public",
    timeout_sec: float = 1.5,
) -> Tuple[Optional[List[Dict[str, Any]]], bool]:
    """Reads the waste counters in percent. Returns (counters or None, eeprom_locked)."""
    if not host or not profile:
        return None, False
    try:
        return await asyncio.get_running_loop().run_in_executor(
            None, _blocking_epson_waste_read, host, port, community, timeout_sec, profile
        )
    except Exception as e:
        logger.debug(f"Epson waste read failed for {host}:{port}: {e}")
        return None, False


# ---------------------------------------------------------------------------
# Brother private information blocks (BROTHER-MIB brInfo*, read-only)
# ---------------------------------------------------------------------------
# Brother keeps page counters and consumable levels in OctetString blocks of
# records: <id> <flag 01> <len> <big-endian value>. Some firmware splits a value
# with FF FF FF filler and pads the block end with FF FF FF FF.
# Mappings come from public reverse engineering (a colour laser and two inkjets)
# and are NOT yet verified on our testers' printers, hence the sanity checks.
BROTHER_COUNTER_OID = "1.3.6.1.4.1.2435.2.3.9.4.2.1.5.5.10.0"      # brInfoCounter
BROTHER_MAINTENANCE_OID = "1.3.6.1.4.1.2435.2.3.9.4.2.1.5.5.8.0"   # brInfoMaintenance
BROTHER_MONO_PAGES_ID = 0x01
BROTHER_COLOR_PAGES_ID = 0x02
# Inkjets: remaining ink in 0.01 % units (MFC-J5945DW / MFC-J6520DW reports).
BROTHER_INKJET_INK_IDS = {0x6F: "Black", 0x70: "Cyan", 0x71: "Magenta", 0x72: "Yellow"}
# Colour lasers: remaining toner in 1 % units (MFC-L8650CDW report).
BROTHER_LASER_TONER_IDS = {0x81: "Black", 0x82: "Cyan", 0x83: "Magenta", 0x84: "Yellow"}
_BROTHER_COLOURS = {"Black": "#1a1a1a", "Cyan": "#00b7eb", "Magenta": "#ff0090", "Yellow": "#ffd700"}


@dataclass
class BrotherStatus:
    color_pages: Optional[int] = None
    monochrome_pages: Optional[int] = None
    inks: List[Dict[str, Any]] = field(default_factory=list)
    raw_counter: bytes = b""
    raw_maintenance: bytes = b""


def parse_brother_records(block: bytes) -> Dict[int, int]:
    """Splits a Brother brInfo* OctetString into {record id: value}."""
    out: Dict[int, int] = {}
    pos, n = 0, len(block)
    while pos < n:
        if block[pos:pos + 3] == b"\xff\xff\xff":   # leading filler or end padding
            pos += 3
            while pos < n and block[pos] == 0xFF:
                pos += 1
            continue
        if pos + 3 > n:
            break
        rid, flag, length = block[pos], block[pos + 1], block[pos + 2]
        if flag != 0x01 or length not in (1, 2, 4):
            break
        pos += 3
        value = bytearray()
        while len(value) < length and pos < n:
            # Filler can split a value after its 2nd or 3rd byte.
            if value and block[pos:pos + 3] == b"\xff\xff\xff" and pos + 3 < n:
                pos += 3
                continue
            value.append(block[pos])
            pos += 1
        if len(value) < length:
            break
        out[rid] = int.from_bytes(value, "big")
    return out


def decode_brother_status(counter_block: bytes, maintenance_block: bytes, total_pages: Optional[int],
                          inkjet: bool = True) -> BrotherStatus:
    """Turns Brother blocks into counters/levels, keeping only values that pass sanity checks."""
    st = BrotherStatus(raw_counter=counter_block, raw_maintenance=maintenance_block)
    counters = parse_brother_records(counter_block)
    mono, color = counters.get(BROTHER_MONO_PAGES_ID), counters.get(BROTHER_COLOR_PAGES_ID)
    if mono is not None and color is not None:
        # Accept only if the split adds up to the printer's own total (±2 % for blank/test pages).
        if total_pages is None or abs((mono + color) - total_pages) <= max(5, total_pages * 0.02):
            st.monochrome_pages, st.color_pages = mono, color
    levels = parse_brother_records(maintenance_block)
    ids, scale = (BROTHER_INKJET_INK_IDS, 100) if inkjet else (BROTHER_LASER_TONER_IDS, 1)
    for rid, name in ids.items():
        if rid not in levels:
            continue
        pct = levels[rid] / scale
        if 0 <= pct <= 100:
            st.inks.append({"name": f"{name} {'Ink' if inkjet else 'Toner'}", "level": round(pct),
                            "type": "ink" if inkjet else "toner", "color": _BROTHER_COLOURS[name]})
    return st


def _snmp_get_octets(sock: socket.socket, host: str, port: int, oid: str, community: str, req_id: int) -> bytes:
    """GET one OID and return its OctetString value as raw bytes (b"" if absent)."""
    sock.sendto(build_snmpv1_request(SNMP_GET_REQUEST, oid, community=community, request_id=req_id), (host, port))
    data, _ = sock.recvfrom(65535)
    node = _read_tlv(data, 0)
    if not node or node[0] != 0x30:
        return b""
    body = node[1]
    pos = 0
    for _ in range(2):                     # version, community
        t = _read_tlv(body, pos)
        if not t:
            return b""
        pos = t[2]
    pdu = _read_tlv(body, pos)
    if not pdu or pdu[0] != 0xA2:
        return b""
    pbody, pos = pdu[1], 0
    for _ in range(3):                     # request-id, error-status, error-index
        t = _read_tlv(pbody, pos)
        if not t:
            return b""
        pos = t[2]
    vbl = _read_tlv(pbody, pos)
    vb = _read_tlv(vbl[1], 0) if vbl else None
    oid_tlv = _read_tlv(vb[1], 0) if vb else None
    val = _read_tlv(vb[1], oid_tlv[2]) if oid_tlv else None
    return val[1] if val and val[0] == 0x04 else b""


def _blocking_brother_query(host: str, port: int, community: str, timeout_sec: float,
                            total_pages: Optional[int], inkjet: bool) -> Optional[BrotherStatus]:
    family = socket.AF_INET6 if ":" in host else socket.AF_INET
    with socket.socket(family, socket.SOCK_DGRAM) as sock:
        sock.settimeout(timeout_sec)
        try:
            counter = _snmp_get_octets(sock, host, port, BROTHER_COUNTER_OID, community, 0x4252)
            maint = _snmp_get_octets(sock, host, port, BROTHER_MAINTENANCE_OID, community, 0x4253)
        except OSError:
            return None
    if not counter and not maint:
        return None
    return decode_brother_status(counter, maint, total_pages, inkjet)


async def query_brother_status(host: str, port: int = 161, community: str = "public", timeout_sec: float = 1.5,
                               total_pages: Optional[int] = None, inkjet: bool = True) -> Optional[BrotherStatus]:
    """Reads Brother page counters and ink/toner levels; None when the blocks are not exposed."""
    if not host:
        return None
    try:
        return await asyncio.get_running_loop().run_in_executor(
            None, _blocking_brother_query, host, port, community, timeout_sec, total_pages, inkjet
        )
    except Exception as e:
        logger.debug(f"Brother status query failed for {host}:{port}: {e}")
        return None
