from datetime import datetime, timezone, timedelta
from unittest.mock import AsyncMock, patch

import pytest
from src.daemon import NozzleGuardianDaemon, CURRENT_SCHEMA_VERSION
from src.printer import PrinterStatus, PurgeJobStatus


@pytest.fixture
def daemon_instance(tmp_path):
    daemon = NozzleGuardianDaemon(state_dir=str(tmp_path / "data"))
    return daemon


def test_daemon_defaults_to_auto_purge_disabled(daemon_instance):
    state = daemon_instance.load_state()
    assert state["auto_purge_enabled"] is False
    assert state["last_mono_pages"] is None
    assert state["last_color_pages"] is None


def test_atomic_state_save_and_load(daemon_instance):
    state = daemon_instance.load_state()
    state["auto_purge_enabled"] = True
    state["last_mono_pages"] = 120
    daemon_instance.save_state(state)

    # State file must exist and temp file must not remain
    assert daemon_instance.state_file.exists()
    assert not daemon_instance.state_file.with_suffix(".tmp").exists()

    loaded = daemon_instance.load_state()
    assert loaded["auto_purge_enabled"] is True
    assert loaded["last_mono_pages"] == 120


@pytest.mark.asyncio
async def test_unsupported_counters_inhibits_auto_purge(daemon_instance):
    """When printer only returns total pages without mono/color channels, auto-purge must NOT trigger."""
    state = daemon_instance.load_state()
    state["auto_purge_enabled"] = True
    # Make past activity appear old
    old_time = (datetime.now(timezone.utc) - timedelta(days=10)).isoformat()
    state["last_mono_activity"] = old_time
    state["last_color_activity"] = old_time
    daemon_instance.save_state(state)

    # Status with only total pages
    status_only_total = PrinterStatus(
        online=True,
        monochrome_pages=None,
        color_pages=None,
        total_pages=500,
        state="idle"
    )

    with patch.object(daemon_instance.printer_client, "get_status", AsyncMock(return_value=status_only_total)), \
         patch.object(daemon_instance, "_execute_purge", AsyncMock(return_value=True)) as mock_purge:
        
        await daemon_instance.evaluate_channels()
        mock_purge.assert_not_called()

    # Verify state reflects unsupported channels
    updated = daemon_instance.load_state()
    assert updated["mono_channel_supported"] is False
    assert updated["color_channel_supported"] is False


@pytest.mark.asyncio
async def test_decreasing_counters_handles_printer_reset_without_purge(daemon_instance):
    """If counter decreases (e.g. EEPROM replacement or reset), baseline resets without spurious purge."""
    state = daemon_instance.load_state()
    state["auto_purge_enabled"] = True
    state["last_mono_pages"] = 500
    state["last_color_pages"] = 300
    daemon_instance.save_state(state)

    status_reset = PrinterStatus(
        online=True,
        monochrome_pages=10,  # Decreased from 500
        color_pages=5,        # Decreased from 300
        total_pages=15,
        state="idle"
    )

    with patch.object(daemon_instance.printer_client, "get_status", AsyncMock(return_value=status_reset)), \
         patch.object(daemon_instance, "_execute_purge", AsyncMock(return_value=True)) as mock_purge:
        
        await daemon_instance.evaluate_channels()
        mock_purge.assert_not_called()

    updated = daemon_instance.load_state()
    assert updated["last_mono_pages"] == 10
    assert updated["last_color_pages"] == 5


@pytest.mark.asyncio
async def test_dormancy_purge_triggers_only_when_enabled_and_supported(daemon_instance):
    """When auto_purge_enabled is True and a channel is dormant beyond threshold, purge executes."""
    state = daemon_instance.load_state()
    state["auto_purge_enabled"] = True
    state["last_mono_pages"] = 100
    state["last_color_pages"] = 50
    # Black is dormant (10 days old), Color was active recently
    state["last_mono_activity"] = (datetime.now(timezone.utc) - timedelta(days=10)).isoformat()
    state["last_color_activity"] = datetime.now(timezone.utc).isoformat()
    daemon_instance.save_state(state)

    status_active = PrinterStatus(
        online=True,
        monochrome_pages=100,  # Unchanged
        color_pages=50,        # Unchanged
        total_pages=150,
        state="idle"
    )

    with patch.object(daemon_instance.printer_client, "get_status", AsyncMock(return_value=status_active)), \
         patch.object(daemon_instance, "_execute_purge", AsyncMock(return_value=True)) as mock_purge:
        
        await daemon_instance.evaluate_channels()
        mock_purge.assert_called_once_with("k")

    updated = daemon_instance.load_state()
    assert updated["last_mono_purge"] is not None
    assert updated["last_color_purge"] is None


@pytest.mark.asyncio
async def test_evaluate_channels_only_monochrome_triggers_k_only(daemon_instance):
    """When only monochrome counter is present and dormant, only K purge must trigger."""
    state = daemon_instance.load_state()
    state["auto_purge_enabled"] = True
    state["last_mono_pages"] = 200
    state["last_mono_activity"] = (datetime.now(timezone.utc) - timedelta(days=10)).isoformat()
    daemon_instance.save_state(state)

    status_only_mono = PrinterStatus(
        online=True,
        monochrome_pages=200,
        color_pages=None,  # Not supported
        total_pages=200,
        state="idle"
    )

    with patch.object(daemon_instance.printer_client, "get_status", AsyncMock(return_value=status_only_mono)), \
         patch.object(daemon_instance, "_execute_purge", AsyncMock(return_value=True)) as mock_purge:
        
        await daemon_instance.evaluate_channels()
        mock_purge.assert_called_once_with("k")

    updated = daemon_instance.load_state()
    assert updated["mono_channel_supported"] is True
    assert updated["color_channel_supported"] is False


@pytest.mark.asyncio
async def test_evaluate_channels_only_color_triggers_cmy_only(daemon_instance):
    """When only color counter is present and dormant, only CMY purge must trigger."""
    state = daemon_instance.load_state()
    state["auto_purge_enabled"] = True
    state["last_color_pages"] = 80
    state["last_color_activity"] = (datetime.now(timezone.utc) - timedelta(days=10)).isoformat()
    daemon_instance.save_state(state)

    status_only_color = PrinterStatus(
        online=True,
        monochrome_pages=None,  # Not supported
        color_pages=80,
        total_pages=80,
        state="idle"
    )

    with patch.object(daemon_instance.printer_client, "get_status", AsyncMock(return_value=status_only_color)), \
         patch.object(daemon_instance, "_execute_purge", AsyncMock(return_value=True)) as mock_purge:
        
        await daemon_instance.evaluate_channels()
        mock_purge.assert_called_once_with("cmy")

    updated = daemon_instance.load_state()
    assert updated["mono_channel_supported"] is False
    assert updated["color_channel_supported"] is True


@pytest.mark.asyncio
async def test_shared_client_lock_serializes_daemon_and_api(daemon_instance):
    """Verifies that the printer client lock prevents simultaneous job dispatches between daemon and API."""
    client = daemon_instance.printer_client
    assert not client.is_busy

    async with client._lock:
        assert client.is_busy
        # When lock is held, execute_purge_job must reject immediately with status BUSY
        job_res = await client.execute_purge_job(daemon_instance.state_file, mode="k")
        assert job_res.status == PurgeJobStatus.BUSY

    assert not client.is_busy


def test_legacy_state_schema_migration_resets_auto_purge(daemon_instance):
    """Verifies that an existing state file without schema_version or schema_version < 2
    resets auto_purge_enabled to False to mandate explicit opt-in confirmation."""
    legacy_v1_state = {
        "last_mono_pages": 500,
        "last_color_pages": 200,
        "last_mono_activity": datetime.now(timezone.utc).isoformat(),
        "last_color_activity": datetime.now(timezone.utc).isoformat(),
        "auto_purge_enabled": True  # Was enabled in v1
    }
    daemon_instance.save_state(legacy_v1_state)

    # Load through daemon logic
    migrated = daemon_instance.load_state()
    assert migrated["schema_version"] == CURRENT_SCHEMA_VERSION
    assert migrated["auto_purge_enabled"] is False  # Must be reset
    assert migrated["last_mono_pages"] == 500
    assert migrated["last_color_pages"] == 200


def test_fail_closed_api_key_generation(tmp_path, monkeypatch):
    """When API_KEY is not configured in env, a persistent 32-byte secret is created and enforced."""
    monkeypatch.delenv("API_KEY", raising=False)
    monkeypatch.delenv("ALLOW_UNAUTHENTICATED", raising=False)
    from src.config import Settings
    
    settings = Settings.load(config_path="nonexistent.yaml", data_dir=str(tmp_path))
    assert settings.api_key is not None
    assert len(settings.api_key) == 64  # 32 bytes hex
    assert (tmp_path / "api_key.secret").exists()
    assert (tmp_path / "api_key.secret").read_text(encoding="utf-8").strip() == settings.api_key


def test_record_status_observation_updates_total_only_activity(daemon_instance):
    """When only total_pages increases (e.g. Epson ET-2810), observation refreshes mono/color/total timestamps."""
    old_time = (datetime.now(timezone.utc) - timedelta(days=10)).isoformat()
    state = daemon_instance.load_state()
    state["last_total_pages"] = 2697
    state["last_total_activity"] = old_time
    state["last_mono_activity"] = old_time
    state["last_color_activity"] = old_time
    daemon_instance.save_state(state)

    status = PrinterStatus(
        online=True,
        monochrome_pages=None,
        color_pages=None,
        total_pages=2699,
        state="idle",
        make_and_model="EPSON ET-2810 Series",
    )
    daemon_instance.record_status_observation(status)

    updated = daemon_instance.load_state()
    assert updated["last_total_pages"] == 2699
    assert updated["total_channel_supported"] is True
    assert updated["last_total_activity"] != old_time
    assert updated["last_mono_activity"] != old_time
    assert updated["last_color_activity"] != old_time


def test_record_status_observation_preserves_dormant_color_when_split_counters_supported(daemon_instance):
    """When split mono/color counters exist, a B/W-only print must not reset color inactivity."""
    old_time = (datetime.now(timezone.utc) - timedelta(days=10)).isoformat()
    state = daemon_instance.load_state()
    state["last_mono_pages"] = 100
    state["last_color_pages"] = 50
    state["last_total_pages"] = 150
    state["last_mono_activity"] = old_time
    state["last_color_activity"] = old_time
    state["last_total_activity"] = old_time
    daemon_instance.save_state(state)

    status = PrinterStatus(
        online=True,
        monochrome_pages=101,
        color_pages=50,
        total_pages=151,
        state="idle",
    )
    daemon_instance.record_status_observation(status)

    updated = daemon_instance.load_state()
    assert updated["last_mono_pages"] == 101
    assert updated["last_mono_activity"] != old_time
    assert updated["last_color_activity"] == old_time


def test_history_log_and_report(tmp_path):
    from src.daemon import NozzleGuardianDaemon

    d = NozzleGuardianDaemon(state_dir=str(tmp_path), printer_host="192.0.2.1")
    d.record_event("counters", total_pages=100, mono_pages=None, color_pages=None)
    d.record_event("purge", mode="cmy", source="auto", status="accepted", ink_ml=0.005)
    d.record_event("purge", mode="k", source="manual", status="error", ink_ml=0.004)
    d.record_event("scan", health_pct=92.5, sheet_mode="cmyk", missing=[{"channel": "cyan", "step": 3}])
    d.record_event("counters", total_pages=130, mono_pages=None, color_pages=None)

    assert len(d.load_history(kind="purge")) == 2
    rep = d.history_report()
    assert rep["purges_ok"] == 1 and rep["purges_failed"] == 1
    assert rep["purges_by_mode"] == {"cmy": 1}
    assert rep["estimated_ink_ml"] == 0.005
    assert rep["scan_health_last_pct"] == 92.5
    assert rep["scans_with_missing_nozzles"] == 1
    assert rep["pages_printed_by_user"] == 30


def test_ink_estimate_is_small_and_channel_correct(tmp_path):
    from src.generator import PatternGenerator
    from src.ink_estimate import EPSON_103, estimate_ink_ml

    g = PatternGenerator(assets_dir=str(tmp_path), dpi=360, media_name="iso_a4_210x297mm")
    k = estimate_ink_ml(g.build_purge_image("k"), 360)
    cmy = estimate_ink_ml(g.build_purge_image("cmy"), 360)
    assert k["ml"]["cyan"] == 0 and k["ml"]["black"] > 0
    assert cmy["ml"]["cyan"] > 0 and cmy["ml"]["black"] < 0.0002
    assert 0.001 < estimate_ink_ml(g.build_purge_image("cmyk"), 360)["total_ml"] < 0.02
    assert 4.0 < EPSON_103.black_ml_per_m2 < 5.0
