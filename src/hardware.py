"""
Printer hardware classification shared by the IPP discovery and the printer client.
===================================================================================
Maps a make-and-model string plus RFC 3805 / IPP marker types onto:
  - brand            (epson, canon, hp, brother, lexmark, kodak, ricoh, ...)
  - printer_kind     ("inkjet" or "laser")
  - head_technology  ("piezo", "thermal" or "laser")

Marker types reported by the printer win over model-name heuristics; the model
rules only decide when the printer does not expose supply information.
The same rules live in the Android app (IppCodec.classifyHardware): keep them in step.
"""

import re
from typing import Iterable, Tuple

# Order matters: the first brand whose pattern matches wins.
BRAND_PATTERNS = [
    ("epson", r"\bepson\b|\becotank\b|\bworkforce\b|\bsurecolor\b|\bexpression\b"),
    ("canon", r"\bcanon\b|\bpixma\b|\bmaxify\b|\bmegatank\b|\bimageprograf\b|\bi-sensys\b|\bimageclass\b|\bimagerunner\b|\bsatera\b"),
    ("hp", r"\bhp\b|hewlett|\bdeskjet\b|\bofficejet\b|\blaserjet\b|\bpagewide\b|\bsmart tank\b|\benvy\b|\bdesignjet\b"),
    ("brother", r"\bbrother\b|\b(mfc|dcp|hl)-[a-z]?\d"),
    ("lexmark", r"\blexmark\b"),
    ("kodak", r"\bkodak\b"),
    ("ricoh", r"\bricoh\b|\baficio\b|\bnashuatec\b|\bgestetner\b"),
    ("xerox", r"\bxerox\b|\bversalink\b|\baltalink\b|\bphaser\b|\bworkcentre\b|\bapeos\b"),
    ("kyocera", r"\bkyocera\b|\becosys\b|\btaskalfa\b"),
    ("samsung", r"\bsamsung\b|\bxpress\b"),
    ("sharp", r"\bsharp\b"),
    ("konica", r"\bkonica\b|\bminolta\b|\bbizhub\b|\bineo\b"),
    ("oki", r"\boki\b|\bokidata\b"),
    ("pantum", r"\bpantum\b"),
    ("dell", r"\bdell\b"),
    ("toshiba", r"\btoshiba\b|\be-studio\b"),
]

# Inkjet lines that must never be mistaken for lasers (checked before LASER_MODEL_PATTERN).
INKJET_MODEL_PATTERN = re.compile(
    r"\b(mfc|dcp|hl)-[jt]\d"              # Brother inkjet (MFC-J, DCP-T, HL-J ...)
    r"|(?<![\w-])(et|l|xp|wf|px|ew|ep|sc)-?\d"  # Epson EcoTank / L / Expression / WorkForce / Colorio / SureColor
    r"|\bwf-[cm]\d"
    r"|\bpixma\b|\bmaxify\b|\bmegatank\b|\bimageprograf\b"
    r"|\b(ts|tr|mg|mx|ip|ix|ib|mb|gm)\d{3,4}\b"   # Canon PIXMA / MAXIFY
    r"|(?<![\w-])g\d{3,4}\b"                    # Canon MegaTank G-series
    r"|\bdeskjet\b|\bofficejet\b|\benvy\b|\bsmart tank\b|\bink tank\b|\bpagewide\b|\bdesignjet\b"
    r"|\bgeljet\b|\bricoh sg\b|\bsg \d{4}"
    r"|\bkodak (esp|hero|verite)\b",
    re.IGNORECASE,
)

LASER_MODEL_PATTERN = re.compile(
    r"laser|\blaserjet\b|\bneverstop\b"
    r"|\b(mfc|dcp|hl)-(l|\d)"            # Brother mono/colour lasers
    r"|\becosys\b|\btaskalfa\b|\bkyocera\b"
    r"|\bphaser\b|\bversalink\b|\baltalink\b|\bworkcentre\b|\bxerox\b|\bapeos\b"
    r"|\bi-sensys\b|\bimageclass\b|\bimagerunner\b|\bsatera\b|\blbp\d|\bmf\d{3,4}"
    r"|\bbizhub\b|\bineo\b|\bkonica\b|\bpantum\b|\bxpress\b|\bsamsung\b"
    r"|\bsharp\b|\bmx-\d|\boki\b|\bokidata\b|\bmc\d{3}|\bc\d{3}dn\b"
    r"|\bricoh\b|\baficio\b|\bim c?\d|\bsp \d"
    r"|\be-studio\b|\btoshiba\b",
    re.IGNORECASE,
)

THERMAL_BRANDS = {"canon", "hp", "lexmark", "kodak"}
LASER_ONLY_BRANDS = {"xerox", "kyocera", "samsung", "sharp", "konica", "oki", "pantum", "toshiba"}

_INK_MARKERS = ("ink", "ink-cartridge", "inkcartridge", "waste-ink", "wasteink")
_TONER_MARKERS = ("toner", "opc", "developer", "fuser", "drum", "waste-toner", "wastetoner")


def detect_brand(model: str) -> str:
    low = (model or "").lower()
    for brand, pattern in BRAND_PATTERNS:
        if re.search(pattern, low):
            return brand
    return "other"


def _marker_kinds(marker_types: Iterable) -> Tuple[bool, bool]:
    types = [str(m).lower().strip() for m in (marker_types or [])]
    has_toner = any(any(tok in t for tok in _TONER_MARKERS) for t in types)
    has_ink = any(t in _INK_MARKERS or (t.startswith("ink") and "ribbon" not in t) or t == "waste-ink" for t in types)
    return has_ink, has_toner


def classify_hardware(model: str, marker_types: Iterable = ()) -> Tuple[str, str]:
    """Returns (printer_kind, head_technology) for any brand and model."""
    low = (model or "").lower()
    brand = detect_brand(low)
    has_ink, has_toner = _marker_kinds(marker_types)

    if has_toner and not has_ink:
        return "laser", "laser"

    is_inkjet = has_ink or bool(INKJET_MODEL_PATTERN.search(low))
    if not is_inkjet:
        if brand in LASER_ONLY_BRANDS or LASER_MODEL_PATTERN.search(low):
            return "laser", "laser"
        if brand == "lexmark":  # Lexmark left inkjets in 2013: assume laser unless ink markers say otherwise
            return "laser", "laser"
        if "productusagedyn" in low:  # HP EWS fallback text
            return "inkjet", "thermal"

    if brand in THERMAL_BRANDS:
        return "inkjet", "thermal"
    return "inkjet", "piezo"


SIX_TANK_MODELS = (
    "et-8550", "et-8500", "l8180", "l8160", "l8050", "l18050",
    "xp-15000", "xp-15100", "xp-8700", "xp-8600", "xp-8500",
    "xp-970", "xp-960", "xp-950", "xp-860", "xp-850",
)
