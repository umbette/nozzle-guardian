# Nozzle Guardian - Hardware Compatibility Matrix

Status legend: ✅ **Verified** = tested on real hardware by the maintainer or a confirmed report ·
🧪 **Expected** = should work through standard IPP Everywhere / PWG-Raster, no hardware report yet ·
⚗️ **Experimental** = special code path, untested on hardware.

| Manufacturer | Family | Model | Connection | Protocol | Status | Notes |
|:---|:---|:---|:---|:---|:---|:---|
| **Epson** | EcoTank | **ET-2810** | Wi-Fi | IPPS (631, TLS) | ✅ Verified | Maintainer's printer, daemon running daily since Nov 2026. Reports total pages only; ink levels unknown (`-2`) |
| **Epson** | EcoTank | **ET-2814** | Wi-Fi / Ethernet | IPPS (631, TLS) | ✅ Verified | Driverless PWG-Raster (`iso_a4_210x297mm`) |
| **Epson** | EcoTank | ET-2820 / ET-2850 / ET-4800 / ET-4810 / L3150 | Wi-Fi / Ethernet | IPPS (631) | 🧪 Expected | Same IPP Everywhere path; DPI (`300`/`360`) and `srgb_8`/PDF/JPEG fallbacks negotiated automatically |
| **Epson** | EcoTank Photo (6-tank) | ET-8550 / ET-8500 / L8180 | Wi-Fi / Ethernet | IPPS (631) | ⚗️ Experimental | `cmyk6` / `pb_gy` patterns and `media-type` routing for Photo Black & Gray |
| **Canon** | MegaTank | G3000 / G6000 series | Wi-Fi | IPP / AirPrint | 🧪 Expected | Thermal-head safety limits applied |
| **Canon** | MegaTank | PIXMA G2770 / G2010 / G1010 | USB only | OS print spooler (`local://<queue>`) | ⚗️ Experimental | Through the desktop app + Canon driver |
| **HP** | Smart Tank | 5000 / 7000 series | Wi-Fi | IPP / PWG-Raster | 🧪 Expected | Thermal-head safety limits applied |
| **Brother** | Inkvestment / InkBenefit | various | Wi-Fi | IPP | 🧪 Expected | |

## Submitting a New Model

Tested another printer? Open an issue with the
[Hardware Compatibility Report](https://github.com/umbette/nozzle-guardian/issues/new?template=hardware_report.yml)
template. Confirmed reports move a model to ✅.
