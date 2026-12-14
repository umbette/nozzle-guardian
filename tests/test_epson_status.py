"""Epson private "@BDC ST2" status decoding (captured from a real ET-2810)."""

from src.snmp import parse_epson_st2

# Field list as returned by an ET-2810 (firmware 05.22.XF26P8), wrapped like an SNMP reply.
FIELDS = bytes.fromhex(
    "010104" "06020100" "0a03110004"
    "0f0d03010069050369040269030169"
    "1003010a4e" "130101"
    "190c0000000000756e6b6e6f776e"
    "2804ff010000"
    "3620ffffffffffffffffb70700001503000011000000ffffffff1e00000000000000"
    "37050200000000"
    "400a5841484a313331353333"
    "480602ffff0c0301" "4b0123"
)
REPLY = b"\x30\x81\x9a garbage before" + b"@BDC ST2\r\n" + len(FIELDS).to_bytes(2, "little") + FIELDS


def test_counters_split_colour_and_mono():
    st = parse_epson_st2(REPLY)
    assert st is not None
    assert st.color_pages == 1975
    assert st.monochrome_pages == 789
    assert st.color_pages + st.monochrome_pages == 2764  # the printer's total impression counter


def test_ink_levels_without_sensor_are_unknown():
    st = parse_epson_st2(REPLY)
    assert [i["name"] for i in st.inks] == ["Black", "Yellow", "Magenta", "Cyan"]
    assert all(i["level"] == -2 for i in st.inks)  # 105 = no level sensor on this EcoTank


def test_real_levels_are_kept():
    fields = bytes.fromhex("0f0d03" "010040" "050355" "040210" "030164")
    st = parse_epson_st2(b"@BDC ST2\r\n" + len(fields).to_bytes(2, "little") + fields)
    assert [(i["name"], i["level"]) for i in st.inks] == [
        ("Black", 64), ("Yellow", 85), ("Magenta", 16), ("Cyan", 100)
    ]
    assert st.color_pages is None and st.monochrome_pages is None


def test_not_an_epson_reply():
    assert parse_epson_st2(b"\x30\x10 nothing here") is None
