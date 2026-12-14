"""Epson waste ink pads: ST2 state, read-only EEPROM percentages, model lookup."""

import pytest

from src.snmp import (
    EpsonEepromLocked,
    epson_eeprom_read_oid,
    epson_waste_percentages,
    epson_waste_profile,
    parse_epson_eeprom_reply,
    parse_epson_st2,
    summarize_waste,
)
from tests.test_epson_status import FIELDS, REPLY


def _st2(fields: bytes) -> bytes:
    return b"@BDC ST2\r\n" + len(fields).to_bytes(2, "little") + fields


def test_real_et2810_reports_two_counters_not_full():
    st = parse_epson_st2(REPLY)
    assert st.waste_states == [0, 0]
    assert st.waste_overflow is False
    assert summarize_waste(st, None, eeprom_locked=True) == {
        "state": "ok", "percent": None, "counters": [], "source": "status", "eeprom_locked": True,
    }


def test_near_full_and_overflow_states():
    near = parse_epson_st2(_st2(FIELDS.replace(bytes.fromhex("37050200000000"), bytes.fromhex("37050201000000"))))
    assert summarize_waste(near, None)["state"] == "near_full"
    overflow = parse_epson_st2(_st2(bytes.fromhex("010100" "020110")))
    assert overflow.waste_overflow is True
    assert summarize_waste(overflow, None)["state"] == "full"


def test_no_waste_data_gives_none():
    assert summarize_waste(parse_epson_st2(_st2(bytes.fromhex("010104"))), None) is None
    assert summarize_waste(None, None) is None


def test_model_lookup_uses_aliases_and_whole_names():
    profile = epson_waste_profile("EPSON ET-2810 Series")
    assert profile is not None and profile["read_key"] == [74, 54]
    assert [c["name"] for c in profile["counters"]] == ["main", "borderless", "third"]
    assert epson_waste_profile("EPSON ET-28100") is None
    assert epson_waste_profile("HP OfficeJet 8010") is None
    assert epson_waste_profile(None) is None


def test_read_oid_matches_epson_ctrl_encoding():
    assert epson_eeprom_read_oid(48, [74, 54]).endswith(".124.124.7.0.74.54.65.190.160.48.0")
    assert epson_eeprom_read_oid(0x100, [74, 54]).endswith(".160.0.1")


def test_eeprom_reply_parsing():
    assert parse_epson_eeprom_reply(b"\x00@BDC PS\r\nEE:00302A;\x0c", 48) == 0x2A
    assert parse_epson_eeprom_reply(b"@BDC PS\r\nEE:00312A;", 48) is None  # wrong address
    with pytest.raises(EpsonEepromLocked):
        parse_epson_eeprom_reply(b"\x00||:41:NA;\x0c", 48)  # real ET-2810 answer


def test_percentages_from_little_endian_bytes():
    profile = epson_waste_profile("ET-2812")
    eeprom = {48: 0x10, 49: 0x27, 47: 0x00, 50: 0xE8, 51: 0x03, 252: 0, 253: 0, 254: 0}
    counters = epson_waste_percentages(profile, eeprom.get)
    assert counters == [
        {"name": "main", "percent": round(0x2710 / 63.46, 1)},        # 10000 -> 157.6 %
        {"name": "borderless", "percent": round(0x03E8 / 34.16, 1)},  # 1000 -> 29.3 %
        {"name": "third", "percent": 0.0},
    ]
    report = summarize_waste(None, counters)
    assert report["state"] == "full" and report["source"] == "eeprom"
    assert epson_waste_percentages(profile, {}.get) is None


def test_attention_threshold():
    counters = [{"name": "main", "percent": 80.0}]
    assert summarize_waste(None, counters)["state"] == "attention"
