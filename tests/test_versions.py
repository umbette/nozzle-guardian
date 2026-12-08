import re
from pathlib import Path

from src import __version__

ROOT = Path(__file__).resolve().parent.parent


def _grab(path: str, pattern: str) -> str:
    match = re.search(pattern, (ROOT / path).read_text(encoding="utf-8"), re.M)
    assert match, f"version not found in {path}"
    return match.group(1)


def test_all_components_share_one_version():
    assert _grab("ha-addon/config.yaml", r'^version: "([^"]+)"') == __version__
    assert _grab("CITATION.cff", r'^version: "([^"]+)"') == __version__
    assert _grab("android/app/build.gradle.kts", r'versionName = "([^"]+)"') == __version__


def test_api_reports_package_version():
    from src.main import app

    assert app.version == __version__
