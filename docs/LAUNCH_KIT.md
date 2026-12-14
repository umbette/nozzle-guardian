# Launch kit — ready-to-paste posts (v1.6.7, December 2026)

Every post is written to be published from your own account. Rules that apply everywhere:

- Say you are the developer, in the first lines. Most subreddits remove undisclosed self-promotion.
- Read each community's self-promotion rules before posting; post at most one community a day.
- Reply to every comment in the first 24 hours: that is what keeps a post visible.
- Never claim the app prevents clogs: "reduces the risk", "keeps the heads exercised".
- Tester links: group https://groups.google.com/g/nozzle-guardian-testers, Play opt-in
  https://play.google.com/apps/testing/com.bestagonlab.nozzleguardian (works once Google approves the
  closed-test release).

Images to attach: `docs/assets/nozzle-pattern-render.png` (the printed sheet),
`docs/play-store/01-printer-status.png` and `02-pro-and-savings.png` (app screens).

---

## Phase 1 — Recruiting closed-test testers

Google requires at least 12 testers opted in for 14 consecutive days before a new developer account can publish.
Aim for 20: some people drop out. Testers join a Google Group, then opt in from the Play link.

### 1. r/printers — comment on your existing thread

```markdown
Update from the developer: Nozzle Guardian is now an Android app (v1.6.7) and I'm looking for **testers for the
Google Play closed test**.

What it does: when your printer sits idle for N days, it prints a 3 mm stripe on the idle colours only
(estimated ≤ 0.008 ml of ink) in the top margin of a scrap sheet, over Wi-Fi, no PC or driver.
Under the stripe there's a nozzle-check ladder; photograph it and the app shows the missing nozzles.

New since the last update:
- AirPrint format support, so most Wi-Fi Canon, HP and Brother inkjets should work, not just Epson
- Laser printers recognised and never purged; safety limits for Canon/HP thermal heads
- One-tap "report how it works with my printer" from the app (model and formats only, no IP)
- Black and colour page counters on Epson EcoTanks, and the waste ink pad status (OK / nearly full / full),
  so the "service required" stop doesn't come as a surprise

Verified so far on ET-2810, ET-2814 and ET-4810 (the last one confirmed by a user on GitHub).
I especially need **Canon, HP and Brother** owners.

How to join (2 minutes): join https://groups.google.com/g/nozzle-guardian-testers, then opt in at https://play.google.com/apps/testing/com.bestagonlab.nozzleguardian and keep the app
installed for 14 days.

Code and desktop/Home Assistant versions: https://github.com/umbette/nozzle-guardian
```

### 2. r/printers or r/Epson — standalone post

**Title:** `I built a free Android app that prints a tiny purge stripe when your inkjet sits idle — looking for 15 testers (Epson/Canon/HP/Brother)`

**Body:** the comment above, starting from "What it does". Attach the sheet render as the first image.

### 3. Home Assistant community forum ("Share your Projects") and r/homeassistant

**Title:** `Nozzle Guardian: keep idle inkjet print heads wet from Home Assistant (add-on + Android app)`

```markdown
Hi all, I'm the developer. Nozzle Guardian is an open-source add-on (and now an Android app) that watches your
inkjet's page counters over IPP/SNMP and, after N idle days, prints a tiny purge stripe on the idle colours only.

Why HA users may like it:
- Actionable notifications: [Purge colours] [Purge black] [Snooze 24h]
- A REST status sensor with printer state, page counters and Epson waste ink pad status (example package included)
- An alert when the waste ink pads are nearly full; automatic purges pause when they are full
- Driverless: no CUPS, no vendor driver; works over Wi-Fi or ipp-usb
- Everything local, no cloud, AGPL

Add-on repository: https://github.com/umbette/nozzle-guardian (one-click badge in the README)

I'm also running the Google Play closed test for the Android app and need testers with Canon, HP or Brother
inkjets: https://groups.google.com/g/nozzle-guardian-testers then https://play.google.com/apps/testing/com.bestagonlab.nozzleguardian.
```

### 4. Friends, family, colleagues (Italian, WhatsApp / email)

```text
Ciao! Ho sviluppato un'app Android gratuita, Nozzle Guardian: quando la stampante a getto d'inchiostro resta
ferma per giorni, stampa una piccolissima striscia per non far seccare la testina.

Per pubblicarla su Google Play mi servono almeno 12 tester per 14 giorni. Ti chiedo 2 minuti:
1. entra nel gruppo https://groups.google.com/g/nozzle-guardian-testers (con l'account Google del telefono)
2. apri https://play.google.com/apps/testing/com.bestagonlab.nozzleguardian e installa l'app
3. lasciala installata per 14 giorni

Se hai una stampante inkjet Wi-Fi (Epson, Canon, HP, Brother) provala pure: dall'app c'è un pulsante per
dirmi se funziona. Se non ce l'hai, basta tenerla installata. Grazie!
```

### Fallback if you are short of testers

Communities such as r/AndroidClosedTesting and r/TestersCommunity exchange testers between developers.
They fill the count but their testers have no printer: use them only for the last few places, and keep testing
with them for real (open the app a few times), because Google reviews tester engagement before granting
production access.

---

## Phase 2 — Public launch (after production access)

### Show HN

**Title:** `Show HN: Nozzle Guardian – keep idle inkjet heads from drying out, driverless over IPP`

```markdown
Inkjet print heads clog when a printer sits idle for weeks; the printer's own cleaning then pumps millilitres
of ink into the waste pad. Nozzle Guardian reads the printer's page counters (IPP, SNMP, the vendor web page)
and, only after N idle days, prints a 3 mm stripe on the idle channels.

Technical bits: pure-Python and pure-Kotlin IPP (RFC 8011) clients, PWG-Raster and Apple Raster (URF) encoders
written from the specs, no CUPS or vendor driver; mDNS discovery with a subnet-scan fallback; per-brand safety
(thermal vs piezo heads, lasers excluded). There's an optical scanner that finds missing nozzles from a photo of
the check ladder.

Honest caveat: whether light, regular purges actually reduce clogs is the hypothesis. Every purge and nozzle
check is logged so it can be measured; I'd love data from more printers.

Android app (free, one-time Pro), desktop app, Home Assistant add-on: https://github.com/umbette/nozzle-guardian
```

### r/androidapps (check the weekly self-promotion thread rules)

**Title:** `[DEV] Nozzle Guardian — stops your inkjet from drying out when you don't print (free, no ads, no account)`

Body: the "What it does" paragraph, the Free/Pro list from the Play listing, the Play link.

### Directories (one-off, 10 minutes each)

- AlternativeTo: add as an alternative to "Printer Purge" and "Printer Maintainer".
- F-Droid is not possible while the Play build includes Google Play Billing; the GitHub APK covers that audience.

---

## Phase 3 — Keep it moving

- Every compatibility report: thank the reporter, move the model to ✅ in COMPATIBILITY.md, mention it in the
  next release notes.
- One short post per release in the HA forum thread and the r/printers thread, not new threads.
- After 30 days on Play: ask happy testers for a review (in person, not in the app).

---

## GitHub issues

Replies posted on 2026-12-09: #2 (ET-4810, confirmed working) answered and closed; #1 (ET-8550) follow-up
asking for a `cmyk6` test. When the Play test link exists, add it to the #1 thread.
