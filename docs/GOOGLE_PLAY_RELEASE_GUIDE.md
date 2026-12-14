# Google Play Console Release & Launch Checklist (`com.bestagonlab.nozzleguardian`)

## 1. Build Artifacts & Signing
1. **Binary**: Download `NozzleGuardian-Android-PlayStore.aab` from the latest GitHub Release or GitHub Actions artifact (`Build Android App (APK & AAB)`).
2. **Play App Signing**:
   - `android/app/build.gradle.kts` reads the upload keystore from env (`NG_KEYSTORE_PATH`, `NG_KEYSTORE_PASSWORD`, `NG_KEY_ALIAS`, `NG_KEY_PASSWORD`). Without it, release bundles fall back to the debug key and **Play Console rejects them**.
   - **Done (2026-12-08):** upload key generated (RSA 4096, alias `upload`) and stored with its passwords in `/opt/epson-guardian/signing/` (0600, included in the restic off-site backup); GitHub Secrets `NG_KEYSTORE_BASE64`, `NG_KEYSTORE_PASSWORD`, `NG_KEY_ALIAS`, `NG_KEY_PASSWORD` set. Also copy both files into Vaultwarden.
   - Upload key SHA-256: `D4:B7:16:F4:C7:26:A0:17:E9:7D:C7:72:8B:69:FD:5F:D6:F5:0D:E2:80:C6:93:0E:EF:22:E5:BD:E0:B8:DB:17`.
   - Opt in to **Play App Signing** when creating the app in Play Console.
3. **Current Version**: `versionCode = 21`, `versionName = "1.7.0"`, `minSdk = 26`, `targetSdk = 36`.

---

## 2. Store Listing Copy (Ready to Paste)

Rules for this copy: no claim stated as a guaranteed result (clog prevention is the hypothesis the app's effectiveness log is testing), ink levels only "when the printer reports them", no protocol jargon, and the auto-purge described as what it does (a check every 12 h, a print only after N idle days). The message is protecting the print head, not saving ink: a purge costs fractions of a cent, a clogged head costs a new printer.

### English (en-US / Default)
- **App name**: `Nozzle Guardian`
- **Short description (<=80 chars)**:  
  `Help idle inkjet printers avoid clogs with tiny automatic purge stripes.`
- **Full description**:
  > Printer idle for weeks? Ink dries in the print head and clogs the nozzles. Fixing it means repeated head cleanings or, at worst, a new printer.
  >
  > **Nozzle Guardian** tracks how long your printer has been idle and, only when needed, prints a tiny stripe on the colours you haven't used (estimated ≤ 0.008 ml of ink, in the top margin of a reusable scrap sheet). It talks to the printer directly over your home Wi-Fi: no PC, no driver, no account.
  >
  > Printing a little on a regular basis is what printer makers recommend against clogs. Nozzle Guardian does it for you with as little ink as possible. It reduces the risk of clogs; it cannot rule them out.
  >
  > **Free forever:**
  > • Finds your printer on Wi-Fi automatically, or add it by IP address
  > • Black and colour page counters, and ink levels when the printer reports them (EcoTank models don't)
  > • Epson waste ink pad status: know before the printer stops with "service required"
  > • Idle-day reminders with a one-tap "Purge now" button, also on a home-screen widget
  > • Manual purge: black, colours or all, including 6-tank photo models
  > • Manual single-nozzle cleaning for missing nozzles
  > • Laser and LED printers are recognised and never purged
  >
  > **Pro — one-time purchase, no subscription:**
  > • Automatic purge when the printer has been idle too long (checked every 12 h while your phone is on home Wi-Fi). One phone protects the whole family's printer.
  > • Camera nozzle check: photograph the test sheet and the app finds the missing nozzles, with a history of the head's health
  > • Climate-aware threshold: shorter in the heating season and in summer, when ink dries faster
  > • Unlimited printers and locations (home, office, studio)
  > • Workspace backup
  >
  > **Compatibility:** Wi-Fi inkjet printers with AirPrint, Mopria or IPP Everywhere. Verified on Epson EcoTank ET-2810, ET-2814 and ET-4810; other Epson, Canon, HP and Brother models are expected to work. You can report your model from the app.
  >
  > **Privacy:** no account, no ads, no data collected. The app only talks to your printer on your local network. Open source.

### Italiano (it-IT)
- **Nome app**: `Nozzle Guardian`
- **Descrizione breve (<=80 car.)**:  
  `Aiuta a evitare ugelli secchi con micro-strisce di spurgo automatiche.`
- **Descrizione completa**:
  > La stampante resta ferma per settimane? L'inchiostro si secca nella testina e ostruisce gli ugelli. Per sbloccarli servono pulizie ripetute o, nel caso peggiore, una stampante nuova.
  >
  > **Nozzle Guardian** tiene conto di quanto la stampante resta inattiva e, solo quando serve, stampa una piccola striscia sui colori che non hai usato (stima ≤ 0,008 ml d'inchiostro, nel margine alto di un foglio di recupero riutilizzabile). Parla con la stampante direttamente dal Wi-Fi di casa: niente PC, niente driver, niente account.
  >
  > Stampare poco ma con regolarità è ciò che i produttori consigliano contro gli intasamenti. Nozzle Guardian lo fa al posto tuo, con il minimo inchiostro possibile. Riduce il rischio di intasamenti, non può escluderli.
  >
  > **Gratis per sempre:**
  > • Trova la stampante sul Wi-Fi in automatico, oppure aggiungila con l'indirizzo IP
  > • Contatori di pagine bianco/nero e colore, e livelli d'inchiostro quando la stampante li fornisce (le EcoTank non li forniscono)
  > • Stato dei tamponi d'inchiostro Epson: lo sai prima che la stampante si blocchi per manutenzione
  > • Promemoria di inattività con il pulsante "Spurga ora", anche in un widget sulla schermata Home
  > • Spurgo manuale: nero, colori o tutti, anche per i modelli fotografici a 6 serbatoi
  > • Pulizia manuale del singolo ugello mancante
  > • Stampanti laser e LED riconosciute e mai spurgate
  >
  > **Pro — acquisto unico, nessun abbonamento:**
  > • Spurgo automatico quando la stampante resta ferma troppo (controllo ogni 12 h mentre il telefono è sul Wi-Fi di casa). Un solo telefono protegge la stampante di tutta la famiglia.
  > • Verifica ugelli con la fotocamera: fotografi il foglio di prova e l'app trova gli ugelli mancanti, con lo storico della salute della testina
  > • Soglia adattiva al clima: più corta nella stagione del riscaldamento e d'estate, quando l'inchiostro secca prima
  > • Stampanti e luoghi illimitati (casa, ufficio, studio)
  > • Backup del workspace
  >
  > **Compatibilità:** stampanti inkjet Wi-Fi con AirPrint, Mopria o IPP Everywhere. Verificata su Epson EcoTank ET-2810, ET-2814 ed ET-4810; gli altri modelli Epson, Canon, HP e Brother dovrebbero funzionare. Puoi segnalare il tuo modello dall'app.
  >
  > **Privacy:** nessun account, nessuna pubblicità, nessun dato raccolto. L'app parla solo con la tua stampante sulla rete di casa. Open source.

### Deutsch (de-DE)
- **App-Name**: `Nozzle Guardian`
- **Kurzbeschreibung (<=80 Zeichen)**:  
  `Hilft gegen eingetrocknete Düsen mit winzigen automatischen Spülstreifen.`
- **Ausführliche Beschreibung**:
  > Steht Ihr Drucker wochenlang still? Die Tinte trocknet im Druckkopf ein und verstopft die Düsen. Dann helfen nur wiederholte Kopfreinigungen oder im schlimmsten Fall ein neuer Drucker.
  >
  > **Nozzle Guardian** verfolgt, wie lange der Drucker unbenutzt ist, und druckt nur bei Bedarf einen winzigen Streifen in den Farben, die Sie nicht verwendet haben (geschätzt ≤ 0,008 ml Tinte, am oberen Rand eines wiederverwendbaren Schmierblatts). Die App spricht direkt über Ihr Heim-WLAN mit dem Drucker: kein PC, kein Treiber, kein Konto.
  >
  > Regelmäßig ein wenig drucken empfehlen die Hersteller gegen verstopfte Düsen. Nozzle Guardian erledigt das für Sie mit so wenig Tinte wie möglich. Die App senkt das Risiko, ausschließen kann sie es nicht.
  >
  > **Dauerhaft kostenlos:**
  > • Findet den Drucker automatisch im WLAN, oder per IP-Adresse hinzufügen
  > • Seitenzähler für Schwarzweiß und Farbe, und Tintenstände, wenn der Drucker sie meldet (EcoTank-Modelle tun das nicht)
  > • Status der Epson-Resttintenpads: Sie wissen es, bevor der Drucker wegen Wartung stoppt
  > • Erinnerungen bei Inaktivität mit der Schaltfläche „Jetzt spülen“, auch als Widget auf dem Startbildschirm
  > • Manuelle Spülung: Schwarz, Farben oder alle, auch für Foto-Modelle mit 6 Tanks
  > • Manuelle Reinigung einzelner fehlender Düsen
  > • Laser- und LED-Drucker werden erkannt und nie gespült
  >
  > **Pro — Einmalkauf, kein Abo:**
  > • Automatische Spülung, wenn der Drucker zu lange unbenutzt ist (Prüfung alle 12 h, solange das Handy im Heim-WLAN ist). Ein Handy schützt den Drucker der ganzen Familie.
  > • Düsenprüfung per Kamera: Testblatt fotografieren, die App findet die fehlenden Düsen, mit Verlauf des Druckkopfzustands
  > • Klimaangepasste Schwelle: kürzer in der Heizperiode und im Sommer, wenn Tinte schneller eintrocknet
  > • Unbegrenzt Drucker und Orte (Zuhause, Büro, Studio)
  > • Workspace-Backup
  >
  > **Kompatibilität:** WLAN-Tintenstrahldrucker mit AirPrint, Mopria oder IPP Everywhere. Geprüft mit Epson EcoTank ET-2810, ET-2814 und ET-4810; andere Modelle von Epson, Canon, HP und Brother sollten funktionieren. Ihr Modell können Sie direkt aus der App melden.
  >
  > **Datenschutz:** kein Konto, keine Werbung, keine Datenerhebung. Die App spricht nur im Heimnetz mit Ihrem Drucker. Open Source.

### Français (fr-FR)
- **Nom de l'app**: `Nozzle Guardian`
- **Description courte (<=80 car.)**:  
  `Aide à éviter les buses bouchées avec de petites bandes de purge auto.`
- **Description complète**:
  > Votre imprimante reste inutilisée pendant des semaines ? L'encre sèche dans la tête d'impression et bouche les buses. Il faut alors des nettoyages répétés ou, au pire, une nouvelle imprimante.
  >
  > **Nozzle Guardian** suit depuis combien de temps l'imprimante est inactive et, seulement si nécessaire, imprime une petite bande sur les couleurs que vous n'avez pas utilisées (estimation ≤ 0,008 ml d'encre, dans la marge haute d'une feuille de brouillon réutilisable). L'app parle directement à l'imprimante par le Wi-Fi de la maison : ni PC, ni pilote, ni compte.
  >
  > Imprimer un peu régulièrement est ce que recommandent les fabricants contre les buses bouchées. Nozzle Guardian le fait pour vous, avec le moins d'encre possible. Il réduit le risque, il ne peut pas l'exclure.
  >
  > **Gratuit pour toujours :**
  > • Trouve l'imprimante automatiquement sur le Wi-Fi, ou ajoutez-la par son adresse IP
  > • Compteurs de pages noir et couleur, et niveaux d'encre quand l'imprimante les fournit (les EcoTank ne le font pas)
  > • État des tampons d'encre usagée Epson : vous le savez avant que l'imprimante ne s'arrête pour entretien
  > • Rappels d'inactivité avec le bouton « Purger maintenant », aussi dans un widget d'écran d'accueil
  > • Purge manuelle : noir, couleurs ou tout, y compris les modèles photo à 6 réservoirs
  > • Nettoyage manuel d'une buse manquante
  > • Imprimantes laser et LED reconnues et jamais purgées
  >
  > **Pro — achat unique, sans abonnement :**
  > • Purge automatique quand l'imprimante reste trop longtemps inactive (contrôle toutes les 12 h tant que le téléphone est sur le Wi-Fi de la maison). Un seul téléphone protège l'imprimante de toute la famille.
  > • Contrôle des buses par l'appareil photo : photographiez la feuille de test, l'app trouve les buses manquantes, avec l'historique de la santé de la tête
  > • Seuil adapté au climat : plus court pendant la saison de chauffage et en été, quand l'encre sèche plus vite
  > • Imprimantes et lieux illimités (maison, bureau, studio)
  > • Sauvegarde de l'espace de travail
  >
  > **Compatibilité :** imprimantes jet d'encre Wi-Fi avec AirPrint, Mopria ou IPP Everywhere. Vérifiée sur Epson EcoTank ET-2810, ET-2814 et ET-4810 ; les autres modèles Epson, Canon, HP et Brother devraient fonctionner. Vous pouvez signaler votre modèle depuis l'app.
  >
  > **Confidentialité :** aucun compte, aucune publicité, aucune donnée collectée. L'app ne parle qu'à votre imprimante sur le réseau local. Open source.

### Español (es-ES)
- **Nombre de la app**: `Nozzle Guardian`
- **Descripción breve (<=80 car.)**:  
  `Ayuda a evitar inyectores secos con pequeñas franjas de purga automáticas.`
- **Descripción completa**:
  > ¿Tu impresora pasa semanas parada? La tinta se seca en el cabezal y obstruye los inyectores. Arreglarlo exige limpiezas repetidas o, en el peor caso, una impresora nueva.
  >
  > **Nozzle Guardian** controla cuánto tiempo lleva parada la impresora y, solo cuando hace falta, imprime una pequeña franja en los colores que no has usado (estimación ≤ 0,008 ml de tinta, en el margen superior de una hoja reutilizable). Habla con la impresora directamente por el Wi-Fi de casa: sin PC, sin controlador, sin cuenta.
  >
  > Imprimir un poco con regularidad es lo que recomiendan los fabricantes contra las obstrucciones. Nozzle Guardian lo hace por ti con la menor cantidad de tinta posible. Reduce el riesgo, no puede descartarlo.
  >
  > **Gratis para siempre:**
  > • Encuentra la impresora en el Wi-Fi automáticamente, o añádela por su dirección IP
  > • Contadores de páginas en blanco y negro y en color, y niveles de tinta cuando la impresora los informa (las EcoTank no lo hacen)
  > • Estado de las almohadillas de tinta residual Epson: lo sabes antes de que la impresora se bloquee por mantenimiento
  > • Avisos de inactividad con el botón «Purgar ahora», también en un widget de la pantalla de inicio
  > • Purga manual: negro, colores o todo, también en modelos fotográficos de 6 tanques
  > • Limpieza manual de un inyector concreto
  > • Impresoras láser y LED reconocidas y nunca purgadas
  >
  > **Pro — pago único, sin suscripción:**
  > • Purga automática cuando la impresora lleva demasiado tiempo parada (comprobación cada 12 h mientras el móvil está en el Wi-Fi de casa). Un solo móvil protege la impresora de toda la familia.
  > • Comprobación de inyectores con la cámara: fotografía la hoja de prueba y la app encuentra los inyectores que faltan, con el historial de salud del cabezal
  > • Umbral adaptado al clima: más corto en la temporada de calefacción y en verano, cuando la tinta se seca antes
  > • Impresoras y ubicaciones ilimitadas (casa, oficina, estudio)
  > • Copia de seguridad del espacio de trabajo
  >
  > **Compatibilidad:** impresoras de inyección Wi-Fi con AirPrint, Mopria o IPP Everywhere. Verificada en Epson EcoTank ET-2810, ET-2814 y ET-4810; otros modelos de Epson, Canon, HP y Brother deberían funcionar. Puedes informar de tu modelo desde la app.
  >
  > **Privacidad:** sin cuenta, sin anuncios, sin datos recopilados. La app solo habla con tu impresora en la red local. Código abierto.

---

## 3. Monetization (Play Console → Products → In-app Products)
Model: **freemium with one Pro unlock, one-time purchase**. Not paid-upfront: users must be able to check for free that their printer is found and that a purge prints before they pay; compatibility is verified only on Epson so far. No subscription: the value is protection over time, not a recurring service.

Create **one managed one-time product** matching `EntitlementPolicy.SKU_PRO_LIFETIME`:
- **Product ID**: `nozzle_guardian_pro_lifetime`
- **Type**: Non-consumable One-Time Purchase (`INAPP`)
- **Reference price**: `€4.99` (Play converts it for other countries). Do not go below `€3.99`, not even as a launch promotion.
- **When to raise it to `€5.99–6.99`**: once Canon, HP and Brother models are verified by reports and the closed test gives first effectiveness data.
- Competitor anchors (Dec 2026): Printer Purge $20 one-time (desktop), Print Scheduler $8.99 paid upfront (iOS), Printer Maintainer €9.50/year (desktop).
- *(Optional legacy support)*: no need to publish recurring subscriptions unless migrating pre-existing subscribers.

---

## 4. App Content & Data Safety Form
1. **Privacy Policy URL**: `https://umbette.github.io/nozzle-guardian/privacy/` (GitHub Pages from `/docs`; terms at `/terms/`).
2. **Data Safety Declarations**:
   - *Does your app collect or share user data?* -> **No.** The Play (release) build is compiled with `SELF_HOSTED_SYNC=false`: telemetry and account sync are absent; only LAN printer traffic. Purchases are handled by Google Play Billing.
   - Purchase data is processed by Google Play itself and does not need to be declared by the app.
   - Printer data (page counters, ink levels, waste ink pad status) is read over the local network and stays on the device. The "Report how it works with this printer" button only opens a pre-filled message that the user chooses to send; it carries no IP address and no serial number.
3. **Permissions Justification (if prompted)**:
   - `POST_NOTIFICATIONS`: Local preventive purge & empty-tray alerts.
   - Camera / Photo picker (`FileProvider`): On-device optical analysis of user-captured nozzle test printouts.
4. **Personal Developer Account Closed Testing Rule**:
   - Note that new personal Google Play developer accounts require a **14-day closed test with at least 12 opted-in testers** before unlocking Production publishing.

---

## 5. Future Recommended Upgrades Before Scale
1. **Passwordless Independent Auth (Zero Google/Social SDK)**: Implement a lightweight `/auth/request-code` + `/auth/verify-code` (6-digit Email OTP / Magic Link) or device Pairing Token so accounts remain 100% independent from Google, Apple, or social OAuth providers (ensuring compatibility with de-Googled Android / F-Droid / sideload builds too).
2. **Production Sync & Telemetry Hosting**: Keep your Dell homelab for staging/self-hosting and deploy a small GDPR-compliant EU VPS / Cloudflare Worker (`https://api.nozzleguardian.app`) for Play Store users' `/telemetry` and `/sync/workspace` traffic.
