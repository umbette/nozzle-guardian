---
title: Nozzle Guardian — helps idle inkjet printers avoid clogs
description: Tiny automatic purge stripes over Wi-Fi keep print heads wet when your printer sits idle. Android app, desktop app and Home Assistant add-on. No PC, no driver, no account.
---

<p align="center"><img src="assets/logo.svg" alt="Nozzle Guardian logo" width="84"></p>

# Nozzle Guardian

**Your printer sits idle for weeks, the ink dries in the print head and the nozzles clog.** Fixing it means
repeated head cleanings or, at worst, a new printer. Nozzle Guardian keeps track of how long the printer has been
idle and, only when needed, prints a tiny stripe on the colours you haven't used.

[Download for Android](https://github.com/umbette/nozzle-guardian/releases/latest) ·
[Desktop and Home Assistant](https://github.com/umbette/nozzle-guardian#readme) ·
[Is my printer supported?](https://github.com/umbette/nozzle-guardian/blob/main/COMPATIBILITY.md)

Google Play release: in closed testing. Free, with an optional one-time Pro unlock.

## How it works

1. The app finds your printer on your home Wi-Fi. No PC, no driver, no cloud account.
2. It reads the printer's page counters to know which colours have been idle and for how long. On Epson
   printers it also shows how full the waste ink pads are, so a "service required" stop never comes as a surprise.
3. After the number of idle days you choose, it prints a 3 mm stripe in the top margin of a scrap sheet,
   only on the idle colours. Estimated ink: at most 0.008 ml per purge ([method](https://github.com/umbette/nozzle-guardian/blob/main/docs/INK_ESTIMATE.md)).
4. Under the stripe, a nozzle-check ladder shows at a glance whether every nozzle fires. Photograph it and the
   app points out the missing nozzles, then cleans just those.

<p align="center"><img src="assets/nozzle-pattern-render.png" alt="Purge stripes and nozzle-check ladders for 4-tank, 6-tank, black-only and single-nozzle modes" width="760"></p>

Printing a little on a regular basis is what printer makers recommend against clogs. Nozzle Guardian does it
for you, with as little ink as possible. It reduces the risk of clogs; it cannot rule them out. Every purge
is logged so you can judge the result on your own printer.

## What you get

| | Free | Pro (one-time) |
|:---|:---:|:---:|
| Automatic printer discovery, page counters | ✓ | ✓ |
| Black/colour counters and ink levels (where the printer reports them) | ✓ | ✓ |
| Waste ink pad status (Epson): know before the printer stops | ✓ | ✓ |
| Idle reminders with a one-tap "Purge now" | ✓ | ✓ |
| Manual purge: black, colours, all, 6-tank photo models | ✓ | ✓ |
| Manual single-nozzle cleaning | ✓ | ✓ |
| Automatic purge after N idle days | | ✓ |
| Camera nozzle check | | ✓ |
| Unlimited printers and locations | 1 | ✓ |

## Printers

Wi-Fi inkjet printers with AirPrint, Mopria or IPP Everywhere: most Epson, Canon, HP and Brother inkjets sold in
the last ten years. Verified so far on Epson EcoTank ET-2810, ET-2814 and ET-4810. Laser and LED printers are
recognised and never purged. USB-only printers work through the desktop app.

Tried it on another model? Open the printer in the app, **Settings → Advanced → Report how it works with this
printer**, or [send a report](https://github.com/umbette/nozzle-guardian/issues/new?template=hardware_report.yml).
Each report moves a model from "expected" to "verified".

## Privacy

No account, no ads, no data collected. The app only talks to your printer on your local network.
The code is open source (AGPL-3.0). Made by Bestagon Lab.

- [Privacy Policy](./privacy/)
- [Terms of Service](./terms/)
- [Source code and releases](https://github.com/umbette/nozzle-guardian)
- [Questions and ideas](https://github.com/umbette/nozzle-guardian/discussions)
