"""Multi-brand compatibility: Apple Raster (URF), format negotiation, IPP/1.1 fallback, classification."""

import asyncio
import struct

import httpx
import pytest
from PIL import Image

from src import ipp
from src.hardware import classify_hardware, detect_brand
from src.printer import UniversalPrinterClient
from src.pwg import decode_urf, encode_image_for_format, encode_urf, parse_urf_resolutions, urf_types_as_pwg


def test_urf_gray_roundtrip():
    img = Image.new("L", (64, 40), 255)
    for x in range(10, 50):
        img.putpixel((x, 20), 0)
    data = encode_urf(img, dpi=600)
    assert data[:8] == b"UNIRAST\x00"
    assert struct.unpack(">I", data[8:12])[0] == 1
    meta, pixels = decode_urf(data)
    assert meta["bpp"] == 8 and meta["colorspace"] == 0
    assert (meta["width"], meta["height"], meta["dpi"]) == (64, 40, 600)
    assert meta["duplex"] == 1 and meta["quality"] == 4
    assert pixels == img.tobytes()


def test_urf_rgb_roundtrip_via_format_dispatch():
    img = Image.new("RGB", (33, 17), (255, 255, 255))
    for y in range(17):
        img.putpixel((y, y), (0, 255, 255))
    data = encode_image_for_format(img, "image/urf", dpi=300)
    meta, pixels = decode_urf(data)
    assert meta["bpp"] == 24 and meta["colorspace"] == 1
    assert pixels == img.tobytes()


def test_urf_supported_parsing():
    tokens = ["CP1", "IS1", "MT1-3-4-5-8", "OB10", "PQ4", "RS300-600", "SRGB24", "V1.4", "W8", "DM1"]
    assert parse_urf_resolutions(tokens) == [300, 600]
    assert urf_types_as_pwg(tokens) == ["sgray_8", "srgb_8"]
    assert urf_types_as_pwg(["SRGB24", "RS360"]) == ["srgb_8"]


def test_format_negotiation_prefers_native_raster():
    client = UniversalPrinterClient(host="127.0.0.1", preferred_format="auto")
    airprint_only = ["application/octet-stream", "image/urf", "image/jpeg", "application/pdf"]
    assert client.negotiate_format(airprint_only) == "image/urf"
    assert client.get_fallback_formats("image/urf", airprint_only) == ["application/pdf", "image/jpeg"]
    assert client.negotiate_format(["image/pwg-raster", "image/urf"]) == "image/pwg-raster"
    assert client.negotiate_format(["application/vnd.hp-pcl"]) == "image/jpeg"


@pytest.mark.parametrize(
    "model,expected",
    [
        ("EPSON ET-2810 Series", ("inkjet", "piezo")),
        ("EPSON L3150 Series", ("inkjet", "piezo")),
        ("EPSON WF-C5790 Series", ("inkjet", "piezo")),
        ("Canon G3010 series", ("inkjet", "thermal")),
        ("Canon TS5150 series", ("inkjet", "thermal")),
        ("Canon MAXIFY MB2150", ("inkjet", "thermal")),
        ("Canon i-SENSYS MF645C", ("laser", "laser")),
        ("HP Smart Tank 7300", ("inkjet", "thermal")),
        ("HP PageWide Pro 477dw", ("inkjet", "thermal")),
        ("HP Color LaserJet MFP M479fdw", ("laser", "laser")),
        ("HP Laser 107w", ("laser", "laser")),
        ("Brother MFC-J5340DW", ("inkjet", "piezo")),
        ("Brother DCP-T520W", ("inkjet", "piezo")),
        ("Brother HL-L2350DW series", ("laser", "laser")),
        ("Kyocera ECOSYS P5026cdw", ("laser", "laser")),
        ("Xerox VersaLink C405", ("laser", "laser")),
        ("Lexmark MC3326adwe", ("laser", "laser")),
        ("Ricoh SG 3110DN", ("inkjet", "piezo")),
        ("Pantum P2500W", ("laser", "laser")),
        ("Kodak ESP 3.2", ("inkjet", "thermal")),
        ("Unknown IPP Printer", ("inkjet", "piezo")),
    ],
)
def test_classification_across_brands(model, expected):
    assert classify_hardware(model) == expected


def test_marker_types_override_model_name():
    assert classify_hardware("Mystery MFP", ["toner", "waste-toner", "opc"]) == ("laser", "laser")
    assert classify_hardware("Lexmark Pro715", ["ink-cartridge"]) == ("inkjet", "thermal")
    assert detect_brand("Brother DCP-T520W") == "brother"


def _ipp_response(status: int, version: bytes = b"\x02\x00") -> bytes:
    body = bytearray(version)
    body.extend(struct.pack(">HI", status, 1))
    body.append(ipp.TAG_OPERATION_ATTRIBUTES)
    body.extend(ipp._encode_attr(ipp.TAG_CHARSET, "attributes-charset", b"utf-8"))
    if status < 0x0400:
        body.append(ipp.TAG_PRINTER_ATTRIBUTES)
        body.extend(ipp._encode_attr(ipp.TAG_TEXT_WITHOUT_LANG, "printer-make-and-model", b"Old Inkjet 1.1"))
        body.extend(ipp._encode_attr(ipp.TAG_KEYWORD, "urf-supported", b"RS300"))
    body.append(ipp.TAG_END_OF_ATTRIBUTES)
    return bytes(body)


def test_ipp11_fallback_on_version_not_supported():
    seen_versions = []

    def handler(request: httpx.Request) -> httpx.Response:
        version = request.content[:2]
        seen_versions.append(version)
        if version == b"\x02\x00":
            return httpx.Response(200, content=_ipp_response(0x0503))
        return httpx.Response(200, content=_ipp_response(0x0000, b"\x01\x01"))

    async def run():
        async with httpx.AsyncClient(transport=httpx.MockTransport(handler)) as client:
            res = await ipp.query_ipp_attributes("printer.local", port=631, use_tls=False, client=client)
            ok, msg = await ipp.send_ipp_print_job(
                "printer.local", 631, b"payload", doc_format="image/urf", use_tls=False, client=client
            )
            return res, ok, msg

    res, ok, msg = asyncio.run(run())
    assert res.success and res.attributes["printer-make-and-model"] == "Old Inkjet 1.1"
    assert ok, msg
    assert seen_versions == [b"\x02\x00", b"\x01\x01", b"\x02\x00", b"\x01\x01"]
