# Nozzle Guardian — Audit & piano di pubblicazione (2026-12-08)

## 1. Stato attuale

| Componente | Stato | Note |
|---|---|---|
| Daemon Python (FastAPI) | ✅ 59 test verdi, lint `F,E9,B` pulito | Deploy live: `/opt/epson-guardian` (`:8086`) via `scripts/deploy_homeserver.sh` |
| Home Assistant package | ✅ live, autenticato con `!secret epson_guardian_api_key` | Il repo ora è allineato alla versione live |
| HA add-on | ✅ immagini 1.6.0 pubbliche su GHCR | Da provare l'installazione su HA OS/Supervised |
| Desktop (PyInstaller) | ✅ build CI su Win/macOS/Linux | Binari non firmati (SmartScreen/Gatekeeper) |
| Android | ⚠️ build CI ok, non pubblicabile | AAB firmato con chiave debug finché non si configurano i secret |

## 2. Risultati dell'audit e correzioni applicate

### Critico (corretto e già deployato sul server)
- **Fuga dell'API key dalla dashboard.** `GET /` (non autenticata) incorporava `settings.api_key` nell'HTML:
  qualsiasi client in LAN (o via Caddy) poteva leggerla e usare tutte le rotte protette, purge compresi.
  Ora la chiave viene inclusa solo per client loopback (app desktop) o HA ingress; gli altri client
  ricevono un prompt e la chiave resta nel `localStorage` del browser. Header `Cache-Control: no-store`.
  Test di regressione: `test_dashboard_does_not_leak_api_key_to_lan_clients`.
  ➜ Chiave ruotata (vedi sotto).

### Alto (corretto nel repo)
- **Add-on HA non installabile**: il Supervisor compila con contesto `ha-addon/`, ma il Dockerfile copiava
  `../src` e `requirements.txt` (inesistenti lì). Aggiunti workflow `build-ha-addon.yml` (immagini multi-arch
  su GHCR, contesto = root) e `image:` in `ha-addon/config.yaml`. Build e smoke test amd64 verificati in locale.
- **Package HA nel repo senza `X-API-Key`**: con l'autenticazione fail-closed i sensori rispondevano 401.
  Sincronizzato con la versione live (template più robusti, timeout 15 s).
- **Firma release Android**: `build.gradle.kts` ora legge il keystore da env (`NG_KEYSTORE_*`);
  il workflow decodifica `NG_KEYSTORE_BASE64` se presente, altrimenti emette un warning.

### Medio/basso (corretto)
- Closure con variabile di loop non legata in `printer.py` (EWS fetch), `zip(strict=True)`, `raise ... from e`.
- CI: lint esteso da `F` a `F,E9,B`.
- Dashboard: nomi/colori dei marker letti dalla stampante ora sono escapati prima di `innerHTML` (XSS da LAN).

### Fatto nella seconda passata (2026-12-08)
- **Chiave API ruotata** su daemon e `secrets.yaml` di HA (vecchia chiave → 401, HA riavviato e funzionante).
- **Versione unica 1.6.0** (`src/__init__.py` è la fonte; add-on, CITATION, Android `versionName`, `/openapi.json`),
  con test `tests/test_versions.py` che impedisce nuovi disallineamenti. Android `versionCode` 11.
- **Release guidate da tag**: niente più auto-tag a ogni push. `git tag vX.Y.Z && git push --tags` →
  `release.yml` verifica le versioni e crea la Release; Android, desktop e add-on allegano/pubblicano gli artefatti.
- **Deploy riproducibile**: `scripts/deploy_homeserver.sh` (test → backup in `/opt/epson-guardian/.deploy-backups` →
  sync di `src/` → rebuild → health check). I vecchi `.bak` sono stati tolti da `src/`.
- **Android targetSdk/compileSdk 36** con AGP 8.10.1 (build CI verde).
- **Release v1.6.0 pubblicata**: APK/AAB, binari desktop Win/macOS/Linux e immagini add-on
  `ghcr.io/umbette/nozzle-guardian-addon-{amd64,aarch64,armv7}:1.6.0` (pull anonimo verificato).
  Resta da provare l'installazione dell'add-on su un'istanza HA OS/Supervised.

### Fatto nella terza passata (2026-12-09) — v1.6.1
- **Upload key Play** generata (RSA 4096, alias `upload`) in `/opt/epson-guardian/signing/` (0600, nel backup restic);
  secret GitHub `NG_*` impostati → AAB release firmato con la upload key.
- **Build Play senza telemetria/sync** (`BuildConfig.SELF_HOSTED_SYNC=false` in release; attivi solo nella build debug/sideload).
  Rimane l'export JSON locale. Data Safety: "nessun dato raccolto".
- **GitHub Pages** attivo da `/docs`: privacy `https://umbette.github.io/nozzle-guardian/privacy/`, termini `/terms/`.
  Placeholder email sostituito con contatto via GitHub Issues / Security Advisories.

### Fatto nella quarta passata (2026-12-09) — v1.6.2
- **Build release R8 testata su emulatore Android 15 (Play Store image, KVM sul server)**: avvio senza crash,
  stampante reale Epson ET-2810 aggiunta via IP → stato ONLINE e contatori letti via IPPS.
  Installazione simulata da Play Store (`-i com.android.vending`): Play Billing inizializzato, nessun crash,
  piano Free. Corretti 3 testi della build Play che citavano sync/Pro Preview inesistenti.
  Verificato che la build debug/sideload mostra ancora telemetria e server personale.
- **Add-on HA testato con immagine GHCR 1.6.1** simulando il Supervisor (`/data/options.json`, `SUPERVISOR_TOKEN`,
  header ingress): legge le opzioni, vede la stampante reale, dashboard via ingress ok, accesso diretto → 401,
  stato persistito in `/data/nozzle-guardian`.
- **Screenshot per Play Store** (1080×1920) in `docs/play-store/`.
- Android SDK + emulatore installati in `~/android-sdk` (AVD `ngtest`) per test futuri.

### Fatto nella quinta passata (2026-12-09) — v1.6.3 (prodotto)
- **Bug: i promemoria gratuiti non partivano mai** (il controllo in background veniva pianificato solo con
  l'auto-spurgo Pro attivo). Ora il controllo gira per ogni stampante configurata. Gli utenti Free ricevono un
  promemoria di inattività al massimo ogni 20 h per stampante, con il pulsante **"Spurga ora"** nella notifica
  (receiver non esportato + `ManualPurgeWorker`).
  Verificato su emulatore con la ET-2810 reale: promemoria → tap → spurgo CMYK accettato dalla stampante.
- **Onboarding in un tocco**: al primo avvio senza stampanti parte subito la ricerca mDNS; ogni stampante
  trovata ha il pulsante **Proteggi**.
- **Affermazioni oneste**: stima dell'inchiostro per spurgo calcolata dal raster reale × rese ISO
  (`src/ink_estimate.py`, `docs/INK_ESTIMATE.md`: ≈0,004 ml nero, ≈0,005 ml colori, ≈0,008 ml CMYK).
  Rimossi da README, app (5 lingue) e scheda Play "0,006 ml" e "zero sprechi". Compatibilità divisa in
  ✅ Verificata / 🧪 Attesa.
- **Misura dell'efficacia** (daemon): registro `history.jsonl` di spurghi, scansioni ugelli e contatori.
  Endpoint `/history`, `/report` (spurghi, ml stimati, salute media ugelli) e `/ink/estimate`.
- **Traduzioni complete** de/fr/es (0 chiavi mancanti rispetto all'inglese).
- **Pulizia**: dashboard HTML estratta in `src/templates/dashboard.html` (`main.py` da 1150 a ~630 righe,
  inclusa nello spec PyInstaller).

### Fatto nella sesta passata (2026-12-09) — v1.6.4 (UI/UX)
- Barra di stato leggibile: le icone erano scure su fondo scuro.
- Nella scheda di ogni stampante ora si legge lo stato di protezione: "Ferma da N g • prossimo spurgo tra M g"
  oppure "Usata oggi • protetta". Il chip "Manual • 6d" diventa "Promemoria • ogni 6 g".
- I messaggi di successo e informativi spariscono da soli dopo 5 s; avvisi ed errori restano.
- Le stampanti già protette non compaiono più tra quelle trovate con "Proteggi".
- Il risparmio d'inchiostro è ora etichettato "Potenziale" e dichiarato come ipotesi, non come misura.
  Rimosso il testo duplicato nella sezione di spurgo.

### Fatto nella settima passata (2026-12-09) — v1.6.5 (UI/UX, seconda parte)
- Navigazione in tre schede: **Stampanti / Pro / Impostazioni**. "Pro & Info" mescolava piano, privacy,
  backup e informazioni sull'app.
- **Spurgo in un tocco**: il pattern parte dopo un conto alla rovescia di 5 s con **Annulla** (verificato).
- Porta, IPPS, formato, carta e serbatoi spostati in **Avanzate**. Il selettore della sede compare solo
  se ce n'è più di una.
- Riquadro "Sedi e stampanti" nascosto con una sola sede: resta il link "Sedi".
- Riepilogo in home: numero di spurghi, inchiostro stimato e data dell'ultimo spurgo.
- Gergo tolto dai testi visibili (mDNS, IPP/SNMP, PWG-Raster, "Per Model") in 5 lingue.

### Fatto nell'ottava passata (2026-12-09) — v1.6.6 (compatibilità marche e modelli)
- **Apple Raster (URF)**, il formato obbligatorio di AirPrint, in Kotlin e Python: copre le stampanti Wi-Fi
  che non dichiarano PWG-Raster e mantiene la risoluzione nativa (serve ai pattern per singolo ugello).
  Risoluzioni e spazi colore letti da `urf-supported` quando mancano quelli PWG.
- Ordine formati: PWG-Raster, URF, PDF, JPEG, PNG; ripiego finale JPEG (obbligatorio in AirPrint) invece di PNG.
- Ritentativo automatico in **IPP/1.1** quando il firmware risponde "versione non supportata" (0x0503).
- Scoperta: percorso IPP annunciato via mDNS (`rp`), percorso `/printer`, e su Android scansione della
  sottorete Wi-Fi sulla porta 631 quando mDNS non trova nulla.
- Classificazione unica e più ampia (`src/hardware.py` ↔ `IppCodec.classifyHardware`): Epson, Brother,
  Ricoh GelJet piezo; Canon, HP, Kodak termiche; laser di 12 marche riconosciute. I tipi di consumabile
  dichiarati dalla stampante prevalgono sul nome del modello. Badge marca per Lexmark, Kodak, Ricoh,
  Xerox, Kyocera, Samsung.
- Nell'app: **"Segnala come funziona con questa stampante"** apre un modulo GitHub precompilato
  (modello, formati, protocollo; niente IP). Modulo issue riscritto per tutte le marche.
- Verificato in emulatore: scoperta dell'ET-2810 reale, classificazione, apertura del modulo. Nessuno spurgo inviato.

### Marketing e prezzo (2026-12-09, dopo la v1.6.6)
- Modello confermato: freemium + Pro una tantum a **4,99 €** (mai sotto 3,99 €; 5,99–6,99 € dopo verifiche
  multi-marca e dati di efficacia). Scartati il pagamento anticipato e l'abbonamento.
- Scheda Play riscritta in 5 lingue (`docs/GOOGLE_PLAY_RELEASE_GUIDE.md`): niente promesse assolute, livelli
  d'inchiostro "quando la stampante li fornisce", auto-spurgo descritto per quello che fa, niente gergo,
  messaggio sulla protezione della testina invece che sul risparmio d'inchiostro.
- Testi Pro in app corretti in 5 lingue (niente "silenzioso", niente "ogni 12 h" come frequenza di stampa).

### v1.6.7 (2026-12-14) — nuovo pacchetto per Google Play
- Account sviluppatore Play creato: personale, nome pubblico **Bestagon Lab**, stato DSA "non commerciante".
- `applicationId` cambiato da `com.umbette.nozzleguardian` a **`com.bestagonlab.nozzleguardian`** prima del primo
  upload (il pacchetto su Play è permanente). Namespace e package Kotlin restano invariati.
- Chi ha l'APK di GitHub ≤ 1.6.6 deve disinstallarlo: la 1.6.7 si installa come app separata e le stampanti
  vanno ri-aggiunte con "Trova stampanti".
- Prima di attivare il Pro a pagamento: consulenza con un gestor (residenza in Spagna, lavoro dipendente,
  RETA/036, stato DSA).
- Tamponi d'inchiostro Epson (sola lettura): stato OK / quasi pieni / pieni dal blocco ST2 su tutte le
  Epson; percentuale esatta dove il firmware permette di leggere la EEPROM (tabella da epson_print_conf,
  EUPL-1.2). La ET-2810 rifiuta la lettura EEPROM via rete (`:NA;`): mostra solo lo stato. Il daemon
  avvisa quando lo stato peggiora e sospende gli spurghi automatici a tamponi pieni.

### v1.6.8 (2026-12-14) — Pro gratuito durante il test chiuso
- `PRO_FREE_DURING_TESTING=true` (BuildConfig): tutte le funzioni Pro sbloccate per tutti finché l'acquisto
  non è in vendita, così tester e revisori Google vedono l'intera app e la dichiarazione "Dettagli di accesso"
  (nessuna parte limitata) è vera. Quando si attiva `nozzle_guardian_pro_lifetime` (dopo il gestor):
  impostare `false`, nuova versione, e aggiornare la dichiarazione con le istruzioni per i revisori.

### v1.6.9 (2026-12-14) — Play Billing Library 8
- Play Console rifiuta i nuovi bundle con Billing 7.x: aggiornata a `billing-ktx` 8.0.0 (le 8.1+ richiedono Kotlin 2.2)
  (`queryProductDetailsAsync` ora restituisce `QueryProductDetailsResult`). Prima release caricata nel
  closed test (Alpha), 178 Paesi, tester via `nozzle-guardian-testers@googlegroups.com`; inviata in
  revisione il 2026-12-14 insieme a scheda (5 lingue) e contenuti app.

### v1.7.0 (2026-12-14) — Widget, soglia adattiva al clima, storico ugelli
- Widget Home (3×2): giorni di inattività della stampante attiva, prossimo spurgo, pulsante "Spurga ora"
  (stesso worker della notifica). Legge solo lo stato salvato, nessuna rete; aggiornamento orario e a ogni
  salvataggio del workspace.
- Soglia adattiva al clima (Pro, `ClimateEngine`): automatica per stagione (riscaldamento nov–mar ×0,7,
  estate giu–ago ×0,8, emisfero dal fuso orario), "stanza sempre secca" ×0,6 o fissa. Non allunga mai la soglia
  scelta. Nessun permesso di posizione, nessun dato in uscita: la scheda Sicurezza dei dati non cambia.
- Storico controllo ugelli (Pro): ogni scansione riuscita salvata per stampante (max 60), grafico della salute
  (scala 50–100%), ultimo esito e tendenza.

### v1.7.1 (2026-12-24) — Avviso SDK di Play
- `androidx.fragment:fragment-ktx` 1.8.9 esplicito: Billing 8.0.0 portava fragment 1.1.0, segnalato da Play
  Console come obsoleto sulla 1.6.9. Prima release caricata nel closed test dopo l'approvazione della 1.6.9
  (approvata e pubblicata il 2026-12-14 alle 20:08; al 2026-12-24 nessun tester iscritto).

### Aperto
- Daemon/HA: stessa soglia adattiva usando un sensore di umidità di Home Assistant.
- Rimandato (2026-12-14): umidità/temperatura da servizio meteo. Se si riprende: MET Norway
  (gratis anche per app a pagamento, CC BY 4.0; Open-Meteo gratuito solo non commerciale), umidità interna
  stimata dal punto di rugiada esterno, città da elenco offline, funzione facoltativa. Cambia la scheda
  "Sicurezza dei dati" (posizione approssimativa) e la frase "nessun dato raccolto".
- v1.8 "Manutenzione tamponi": guida alla sostituzione, serbatoio esterno, azzeramento dopo la
  sostituzione (solo modelli verificati, backup e rilettura). Sulla ET-2810 la EEPROM via rete e' bloccata:
  valutare il comando `rw` (azzeramento temporaneo, serve solo il numero di serie) o il collegamento USB.
- Link di affiliazione a kit tamponi e inchiostro: dopo l'approvazione Play e il parere del gestor.
- Raccogliere segnalazioni reali per Canon, HP e Brother (oggi solo Epson verificata).
- Test su telefono fisico (fotocamera/scanner ottico non verificabile in emulatore) e acquisto reale.
- Dividere `NozzleGuardianViewModel.kt` (bassa priorità).

## 3. Prossimi step — piano di visibilità (Android prima, iPhone rimandato)

Il collo di bottiglia è il closed test: 12 tester per 14 giorni consecutivi prima di poter pubblicare.
Le feste rallentano il reclutamento, quindi conviene partire subito. Post pronti in `docs/LAUNCH_KIT.md`.

### Fase 0 — Prerequisiti (tu, entro il 12 dicembre)
1. Copiare `/opt/epson-guardian/signing/` (upload key + password) in Bitwarden.
2. Account Google Play Console (25 $). La verifica dell'identità può richiedere alcuni giorni: è il primo passo.
3. Creare l'app `com.bestagonlab.nozzleguardian`, caricare l'AAB v1.6.7 nel track **Closed testing**, prodotto
   `nozzle_guardian_pro_lifetime` a 4,99 €, Data Safety "nessun dato raccolto", scheda nelle 5 lingue
   (`docs/GOOGLE_PLAY_RELEASE_GUIDE.md`), feature graphic `docs/play-store/feature-graphic.png` e screenshot.
4. Creare un Google Group per i tester e collegarlo al closed test; annotare i due link (gruppo e opt-in).

### Fase 1 — Reclutamento tester (12–19 dicembre)
- Obiettivo 20 tester, perché qualcuno abbandona. Ordine: amici e famiglia (messaggio in italiano),
  commento sul thread r/printers esistente, forum Home Assistant. Un canale al giorno, risposte entro 24 h.
- Rispondere alle issue #1 (ET-8550) e #2 (ET-4810, confermata) con le bozze del kit.

### Fase 2 — Closed test (circa 19 dicembre – 2 gennaio)
- 14 giorni consecutivi. Claude: correzioni dalle segnalazioni, `COMPATIBILITY.md`, aggiornamenti sul track closed.

### Fase 3 — Accesso alla produzione (circa 3–10 gennaio)
- Richiesta dalla Console con il resoconto del test; la revisione di Google può richiedere fino a una settimana.

### Fase 4 — Lancio pubblico (metà gennaio)
- Rollout 20% → 100%. Show HN, r/androidapps, aggiornamento sul forum HA, scheda su AlternativeTo.

### Fase 5 — Continuità
- Ogni segnalazione di compatibilità: ringraziare, segnare il modello come verificato, citarlo nelle note di rilascio.
- Dopo 30 giorni: chiedere recensioni ai tester soddisfatti. Prezzo a 5,99–6,99 € solo con Canon, HP e Brother verificate.

### In parallelo, senza urgenza
- **Home Assistant**: proporre l'add-on ai community add-on dopo qualche settimana stabile.
- **Immagine daemon su GHCR** per passare `/opt/epson-guardian` da `build:` a `image:`.
- **Desktop**: firma del codice (Windows Authenticode, notarizzazione Apple).
- **iPhone**: rimandato finché Android non mostra trazione.
