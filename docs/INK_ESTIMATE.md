# How much ink does a purge use? (method and limits)

Tank printers such as the Epson EcoTank **do not report ink levels**: on the
maintainer's ET-2810 IPP `marker-levels` returns `-2` (unknown) and the embedded
web page shows no gauge. Consumption therefore cannot be read back from the
printer, and we **estimate** it from the pattern we send.

## Method

1. Render the exact purge raster (360 dpi, A4) and measure the inked area per
   channel (naive RGB→CMYK split; anti-aliased edges count proportionally).
2. Convert area to volume with an ink-per-area factor derived from the
   manufacturer's ISO/IEC 24711 page yield:

   `ml/m² = bottle_ml / (iso_pages × 5 % × A4 area)`

   Epson 103 bottles (65 ml; 4,500 black pages / 7,500 colour pages) give
   **≈ 4.6 ml/m² black** and **≈ 2.8 ml/m² per colour**.

ISO yields include the ink the printer itself spends on maintenance, so these
factors are an **upper bound** for the ink laid on paper.

Code: `src/ink_estimate.py`. Live values: `GET /ink/estimate?mode=cmyk`.

## Results (v1.6.3 patterns)

| Pattern | Inked area per channel | Estimated ink |
|---|---|---|
| `k` (black) | ~808 mm² | **≈ 0.004 ml** |
| `cmy` (colours) | ~610–720 mm² | **≈ 0.005 ml** |
| `cmyk` (all) | ~570–740 mm² | **≈ 0.008 ml** |
| Surgical, 1 nozzle step, 5 bursts | ~200 mm² | **≈ 0.001 ml** |

## What we do *not* claim

- **Head-cleaning volumes** (≈ 2–4 ml standard, ≈ 8–15 ml "power" cleaning) are
  community estimates, not manufacturer figures.
- **Waste pad wear is not zero.** The printer still runs its own periodic and
  per-job maintenance (flushing). A purge sent by Nozzle Guardian is a normal
  print job and does not trigger a cleaning cycle by itself.
- **That purges prevent clogs** better than other routines is the hypothesis
  under test: the daemon logs every purge, nozzle-check scan and counter change
  in `data/history.jsonl` and summarises it at `GET /report`
  (purges, estimated ink, scan health trend, missing nozzles).
