# Nozzle Guardian - Hardware Compatibility Matrix

Status legend: ✅ **Verified** = tested on real hardware by the maintainer or a confirmed report ·
🧪 **Expected** = should work through standard IPP Everywhere / PWG-Raster, no hardware report yet ·
⚗️ **Experimental** = special code path, untested on hardware.

## What any printer needs

Nozzle Guardian talks to the printer directly, without drivers. A printer works if it meets one of these:

1. **Wi-Fi / Ethernet with AirPrint, Mopria or IPP Everywhere.** Practically every inkjet sold since about
   2014 by Epson, Canon, HP, Brother and Kodak. The purge sheet is sent, in order of preference, as
   PWG-Raster, **Apple Raster (URF, the AirPrint format)**, PDF, JPEG or PNG, at the printer's own resolution.
2. **USB with IPP-over-USB** (`ipp-usb` on Linux, port 60000), desktop app or Home Assistant add-on.
3. **USB only, with the vendor driver installed** on a Windows/macOS/Linux PC: desktop app through the OS
   print queue (`local://<queue>`).

Discovery tries the network announcement (mDNS/Bonjour) first and the IPP path the printer announces
(`rp`). If the router blocks it, the Android app scans the Wi-Fi subnet on port 631. Printers whose firmware
only speaks IPP/1.1 are retried automatically.

**Laser and LED printers** (toner) are recognised and never purged: they have no ink nozzles to keep wet.

## Head technology by brand

| Brand | Inkjet lines | Head | Safety profile |
|:---|:---|:---|:---|
| **Epson** | EcoTank ET / L, Expression XP, WorkForce WF, SureColor SC | Piezo | Full micro-bursts, 6-day default |
| **Brother** | MFC-J, DCP-J, DCP-T / MFC-T (InkBenefit / Inkvestment), HL-J | Piezo | Full micro-bursts, 6-day default |
| **Ricoh** | SG GelJet | Piezo | Full micro-bursts |
| **Canon** | PIXMA (TS, TR, MG, MX, iP, iX), MegaTank G, MAXIFY MB / GX, imagePROGRAF | Thermal | Duty-cycle limits, 4-day default |
| **HP** | DeskJet, ENVY, OfficeJet, Smart Tank, Ink Tank, PageWide, DesignJet | Thermal | Duty-cycle limits, 4-day default |
| **Kodak** | ESP, Hero, Verité | Thermal | Duty-cycle limits |
| Laser / LED | HP LaserJet, Brother HL-L / MFC-L / DCP-L, Canon i-SENSYS / imageCLASS / LBP, Kyocera, Xerox, Lexmark, Ricoh SP / IM, Samsung, OKI, Pantum, Sharp, Konica Minolta | — | Purge disabled |

Supply types reported by the printer (ink cartridge vs toner) take precedence over the model name.

## Page counters and ink levels by brand

Separate black-and-white and colour counters let the app tell which inks have been idle. Where the printer
only reports a total, the app falls back to it.

| Brand | Black-and-white / colour pages | Ink levels | Source |
|:---|:---|:---|:---|
| **Epson** | ✅ verified (ET-2810) | Shown when the model measures them. Basic EcoTanks such as the ET-2810 have no tank sensors, so none are shown | Epson status block over SNMP, read-only |
| **HP** | ✅ | ✅ | Web interface (`ProductUsageDyn.xml`) and IPP |
| **Brother** | 🧪 experimental | 🧪 experimental: many inkjets report a fixed 50 % over the standard MIB | Brother `brInfoCounter` / `brInfoMaintenance` over SNMP. A value is shown only if it passes sanity checks |
| **Canon** | Total only | When reported over IPP/SNMP | Canon publishes no per-colour counter for PIXMA |

🧪 = mapping taken from public reverse engineering, not yet confirmed on a tester's printer. The **Report
compatibility** button attaches the raw counter and ink blocks (no IP address, no serial number) so it can be
checked.

## Waste ink pads (Epson)

Every inkjet sends cleaning ink to absorbent pads and keeps a counter of it. When the counter reaches its limit the printer stops with a "parts inside your printer are at the end of their service life" error, even if the pads could simply be replaced. Nozzle Guardian shows where the pads stand so you can plan the replacement yourself. It only **reads**: nothing is written to the printer.

| Source | What you get | Models |
|---|---|---|
| Status block (ST2 field 0x37, error 0x10) | OK / nearly full / full | Epson inkjets that answer the ST2 status query (ET-2810 verified) |
| EEPROM, read-only | Exact percentage per counter | Models whose firmware still allows network reads (41 profiles, 113 model names) |

Recent firmware (ET-2800/2810/2814, ET-285x, L3250, ...) refuses EEPROM reads over the network (`:NA;`): for those the app shows the printer's own state and says that the percentage is not exposed. The home server daemon sends an alert when the state gets worse, and pauses automatic purges when the pads are full.

The read keys, counter addresses and dividers come from [epson_print_conf](https://github.com/Ircama/epson_print_conf) (Copyright (c) 2024-2025 Ircama, EUPL-1.2), redistributed under AGPL-3.0 through the EUPL-1.2 compatibility clause. Only the read-only subset is kept; `scripts/gen_epson_waste_models.py` regenerates it.

## Tested models

Status legend: ✅ **Verified** = tested on real hardware by the maintainer or a confirmed report ·
🧪 **Expected** = should work through standard IPP Everywhere / AirPrint, no hardware report yet ·
⚗️ **Experimental** = special code path, untested on hardware.

| Manufacturer | Family | Model | Connection | Protocol | Status | Notes |
|:---|:---|:---|:---|:---|:---|:---|
| **Epson** | EcoTank | **ET-2810** | Wi-Fi | IPPS (631, TLS) | ✅ Verified | Maintainer's printer, daemon running daily since Nov 2026. Reports total pages only; ink levels unknown (`-2`) |
| **Epson** | EcoTank | **ET-2814** | Wi-Fi / Ethernet | IPPS (631, TLS) | ✅ Verified | Driverless PWG-Raster (`iso_a4_210x297mm`) |
| **Epson** | EcoTank | **ET-4810** | Wi-Fi | IPPS (631, TLS) | ✅ Verified | User report ([#2](https://github.com/umbette/nozzle-guardian/issues/2), 2026-12-01): "Everything looks good now" after the v1.2 PWG-Raster fixes (purges had printed only black before) |
| **Epson** | EcoTank | ET-2820 / ET-2850 / ET-4800 / L3150 | Wi-Fi / Ethernet | IPPS (631) | 🧪 Expected | Same IPP Everywhere path; DPI (`300`/`360`) and `srgb_8`/PDF/JPEG fallbacks negotiated automatically |
| **Epson** | EcoTank Photo (6-tank) | ET-8550 / ET-8500 / L8180 | Wi-Fi / Ethernet | IPPS (631) | ⚗️ Experimental | `cmyk6` / `pb_gy` patterns and `media-type` routing for Photo Black & Gray |
| **Canon** | MegaTank | G3000 / G6000 series | Wi-Fi | IPP / AirPrint | 🧪 Expected | Thermal-head safety limits applied |
| **Canon** | MegaTank | PIXMA G2770 / G2010 / G1010 | USB only | OS print spooler (`local://<queue>`) | ⚗️ Experimental | Through the desktop app + Canon driver |
| **HP** | Smart Tank | 5000 / 7000 series | Wi-Fi | IPP / PWG-Raster | 🧪 Expected | Thermal-head safety limits applied |
| **Brother** | Inkvestment / InkBenefit | MFC-J / DCP-T | Wi-Fi | IPP / AirPrint | 🧪 Expected | Piezo profile |
| **Canon** | PIXMA | TS / TR / MG | Wi-Fi | IPP / AirPrint (URF) | 🧪 Expected | Thermal-head safety limits applied |
| **HP** | DeskJet / ENVY / OfficeJet | various | Wi-Fi | IPP / AirPrint | 🧪 Expected | Ink levels from the HP web page when IPP has none |

## Submitting a New Model

Tested another printer? In the Android app open the printer, **Settings → Advanced → Report how it works
with this printer**: it opens a GitHub form prefilled with the model and supported formats (no IP address).
Or open an issue with the
[Hardware Compatibility Report](https://github.com/umbette/nozzle-guardian/issues/new?template=hardware_report.yml)
template. Confirmed reports move a model to ✅.
