# Nozzle Guardian — Audit & piano di pubblicazione (2026-12-08)

## 1. Stato attuale

| Componente | Stato | Note |
|---|---|---|
| Daemon Python (FastAPI) | ✅ 59 test verdi, lint `F,E9,B` pulito | Deploy live: `/opt/epson-guardian` (`:8086`) via `scripts/deploy_homeserver.sh` |
| Home Assistant package | ✅ live, autenticato con `!secret epson_guardian_api_key` | Il repo ora è allineato alla versione live |
| HA add-on | ⚠️ prima non compilabile, ora corretto | Richiede la prima esecuzione del workflow e package GHCR pubblici |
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
- **Android targetSdk/compileSdk 36** con AGP 8.10.1 (verificato solo in CI: nessun Android SDK sul server).

### Aperto
- **Sync/telemetria Android senza backend**: l'app invia a un URL configurato dall'utente, ma il daemon
  non espone `/telemetry` né `/sync/workspace`. Per il Play Store: nascondere la funzione o implementare il server.
- **README**: "Zero Cloud / no telemetry" va precisato (telemetria opt-in nell'app Android).
- `main.py` da ~1100 righe con l'HTML inline: spostare il template in un file statico.
- L'APK sideload allegato alle release è la variante debug (la release R8 non è mai stata testata su device).

## 3. Prossimi step

### Azioni manuali (solo tu puoi farle)
1. **GHCR**: dopo la prima release, rendere pubblici i package `nozzle-guardian-addon-{amd64,aarch64,armv7}`
   (GitHub → Packages → Package settings → Change visibility) e provare l'installazione dell'add-on.
2. **Keystore Play**: `keytool -genkeypair -v -keystore upload.jks -keyalg RSA -keysize 4096 -validity 10000 -alias upload`,
   backup in Vaultwarden, poi secret GitHub `NG_KEYSTORE_BASE64` (`base64 -w0 upload.jks`), `NG_KEYSTORE_PASSWORD`,
   `NG_KEY_ALIAS`, `NG_KEY_PASSWORD`.
3. **GitHub Pages** (Settings → Pages, branch `main`, cartella `/docs`) per la privacy policy.
4. **Account Google Play Console** (25 $) e reclutamento di ≥12 tester.

### Fase 2 — Google Play (2–4 settimane, il collo di bottiglia è il closed test)
1. Decidere su sync/telemetria (nascondere per la v1 è la scelta più semplice per Data Safety).
2. Testare su un device la variante release (R8) e allegarla al posto della debug.
3. Play Console: scheda (testi già pronti in `GOOGLE_PLAY_RELEASE_GUIDE.md`), prodotto `nozzle_guardian_pro_lifetime`,
   modulo Data Safety, screenshot.
4. **Closed test 14 giorni con ≥12 tester** (obbligatorio per account personali nuovi): reclutare da r/printers / r/EcoTank
   (bozze in `REDDIT_UPDATE_POSTS.md`) usando anche l'APK sideload.
5. Produzione con rollout graduale (20% → 100%).

### Fase 3 — Altri canali (in parallelo)
- **Home Assistant**: dopo qualche settimana stabile, proporre l'add-on ai community add-on.
- **Immagine daemon su GHCR** per passare `/opt/epson-guardian` da `build:` a `image:`.
- **F-Droid**: possibile solo con una build flavour senza Play Billing.
- **Desktop**: firma del codice (Windows Authenticode, notarizzazione Apple) per evitare gli avvisi di sicurezza.
- **Compatibilità**: raccogliere report tramite l'issue template `hardware_report` e aggiornare `COMPATIBILITY.md`.
