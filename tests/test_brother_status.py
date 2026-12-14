"""Brother brInfo* block decoding (layouts from public reverse engineering, not yet tester-verified)."""

from src.snmp import decode_brother_status, parse_brother_records


def rec(rid: int, value: int) -> bytes:
    return bytes([rid, 0x01, 0x04]) + value.to_bytes(4, "big")


def test_value_split_by_filler_is_rejoined():
    # Published example: drum count 8698 = 0x21FA written as 00 00 21 FF FF FF FA.
    block = bytes.fromhex("00010400 0021FFFFFFFA".replace(" ", "")) + b"\xff\xff\xff\xff"
    assert parse_brother_records(block) == {0x00: 8698}


def test_leading_filler_and_padding():
    block = b"\xff\xff\xff" + rec(0x01, 3626) + rec(0x02, 5072) + b"\xff\xff\xff\xff"
    assert parse_brother_records(block) == {0x01: 3626, 0x02: 5072}


def test_counters_kept_when_they_add_up_to_total():
    st = decode_brother_status(rec(0x01, 3626) + rec(0x02, 5072), b"", total_pages=8698)
    assert (st.monochrome_pages, st.color_pages) == (3626, 5072)


def test_counters_dropped_when_they_do_not_match_total():
    st = decode_brother_status(rec(0x01, 3626) + rec(0x02, 5072), b"", total_pages=20000)
    assert st.monochrome_pages is None and st.color_pages is None


def test_inkjet_levels_in_hundredths():
    # Forum example: 71 01 04 00 00 23 F0 = 9200 -> magenta 92 %.
    maint = rec(0x6F, 4500) + rec(0x70, 10000) + bytes.fromhex("7101040000 23F0".replace(" ", "")) + rec(0x72, 12000)
    st = decode_brother_status(b"", maint, total_pages=None, inkjet=True)
    assert [(i["name"], i["level"]) for i in st.inks] == [
        ("Black Ink", 45), ("Cyan Ink", 100), ("Magenta Ink", 92)  # 120 % is rejected
    ]


def test_laser_toner_in_percent():
    st = decode_brother_status(b"", rec(0x81, 80) + rec(0x82, 50), total_pages=None, inkjet=False)
    assert [(i["name"], i["level"]) for i in st.inks] == [("Black Toner", 80), ("Cyan Toner", 50)]


def test_garbage_is_ignored():
    assert parse_brother_records(b"\x10\x99\x04abcd") == {}
