"""Ink consumption estimate for purge patterns, derived from the rendered raster.

Tank printers such as the Epson EcoTank report no ink levels (IPP `marker-levels`
is -2 / unknown and the EWS shows no gauge), so consumption cannot be read back
from the printer. Instead we measure the inked area of each channel in the
pattern we send and convert it with an ink-per-area factor derived from the
manufacturer's ISO/IEC 24711 page yields:

    ml_per_m2 = bottle_ml / (iso_pages * 0.05 * A4_area_m2)

Defaults use Epson 103 bottles (65 ml; 4,500 black / 7,500 colour ISO pages).
ISO yields include the printer's own maintenance ink, so the factor is an upper
bound for the ink actually laid on paper. See docs/INK_ESTIMATE.md.
"""

from dataclasses import dataclass
from typing import Dict

from PIL import Image, ImageChops

A4_AREA_M2 = 0.210 * 0.297
ISO_COVERAGE = 0.05


@dataclass(frozen=True)
class YieldProfile:
    name: str
    black_ml: float
    black_pages: int
    color_ml: float
    color_pages: int

    @property
    def black_ml_per_m2(self) -> float:
        return self.black_ml / (self.black_pages * ISO_COVERAGE * A4_AREA_M2)

    @property
    def color_ml_per_m2(self) -> float:
        return self.color_ml / (self.color_pages * ISO_COVERAGE * A4_AREA_M2)


EPSON_103 = YieldProfile("Epson 103 (ET-2810/2814/2820/...)", 65.0, 4500, 65.0, 7500)


def channel_areas_mm2(image: Image.Image, dpi: int) -> Dict[str, float]:
    """Returns the ink-equivalent area (mm²) per channel using a naive RGB→CMYK split."""
    r, g, b = image.convert("RGB").split()
    mx = ImageChops.lighter(ImageChops.lighter(r, g), b)
    px_mm2 = (25.4 / dpi) ** 2

    def total(ch: Image.Image) -> float:
        return sum(i * n for i, n in enumerate(ch.histogram())) / 255.0 * px_mm2

    return {
        "cyan": total(ImageChops.subtract(mx, r)),
        "magenta": total(ImageChops.subtract(mx, g)),
        "yellow": total(ImageChops.subtract(mx, b)),
        "black": total(ImageChops.invert(mx)),
    }


def estimate_ink_ml(image: Image.Image, dpi: int, profile: YieldProfile = EPSON_103) -> Dict[str, object]:
    areas = channel_areas_mm2(image, dpi)
    per_channel = {}
    for ch, mm2 in areas.items():
        factor = profile.black_ml_per_m2 if ch == "black" else profile.color_ml_per_m2
        per_channel[ch] = round(mm2 / 1_000_000 * factor, 5)
    return {
        "profile": profile.name,
        "area_mm2": {k: round(v, 1) for k, v in areas.items()},
        "ml": per_channel,
        "total_ml": round(sum(per_channel.values()), 5),
        "method": "raster area x ISO/IEC 24711 yield-derived ml/m2 (upper bound)",
    }
