# Design

## Context

- Das Backend ist fertig: `PUT /api/club/logo` (multipart, Feld `file`, nur ADMIN, prüft Magic Bytes und 2 MB, Fehler als Feldfehler `logo`), `DELETE /api/club/logo` (ADMIN), `GET /api/club/logo` (alle drei Rollen, `Cache-Control: no-cache`, 404 ohne Logo) und `GET /api/club/settings` mit `hasLogo`.
- Die App schickt bei jeder Anfrage `Authorization: Bearer …` und `X-Club-Id` mit (`src/api/client.ts`). Ein normales `<img src="…/api/club/logo">` kann diese Header nicht senden.
- `src/api/files.web.ts` zeigt schon das Muster für Web: per `fetch` mit `authHeaders()` laden und als Blob-URL verwenden. `expo-document-picker` wird für Datei-Uploads schon benutzt (`appendPickedFile`).
- Der Tab "Verein" (`src/app/(app)/club/index.tsx`) zeigt bisher nur Anmeldung, Rollen, Protokoll, Vereinswechsel und Abmelden. Einen Bildschirm für die Vereinseinstellungen gibt es noch nicht.
- Der Kopf der Startseite kommt aus `src/app/(app)/_layout.tsx` (`headerTitle: club?.name`).

## Goals / Non-Goals

**Goals:**
- Logo hochladen, ersetzen, entfernen und anzeigen nur mit dem, was im Web schon vorhanden ist, also ohne neue Pakete und ohne Änderung am Backend.
- Eine einzige Quelle für "Logo des aktiven Vereins", damit Startseite und Tab "Verein" nach Upload, Entfernen oder Vereinswechsel gleichzeitig aktualisiert werden.

**Non-Goals:**
- Kein Bildschirm für die übrigen Vereinseinstellungen (Name, Adresse, Rechnungstexte). Der Logo-Bereich ist aber so gebaut, dass er später in einen solchen Bildschirm umziehen kann.
- Kein Zuschneiden und kein Verkleinern im Browser.

## Decisions

### 1. Logo als Blob-URL über einen Provider `ClubLogoProvider`
Ein Provider unter `src/features/club/ClubLogoProvider.tsx` (eingehängt in `src/app/(app)/_layout.tsx`, nur auf Web aktiv) lädt das Logo mit `fetch(buildUrl('/api/club/logo'), { headers: authHeaders() })`, erzeugt mit `URL.createObjectURL` eine URL und stellt `{ uri, refresh, upload, remove }` per Hook `useClubLogo()` bereit. Bei 404 oder einem Netzwerkfehler ist `uri = null`, ohne Fehlermeldung (Spec: "nur der Vereinsname"). Abhängig von `clubId` wird neu geladen. Die alte Blob-URL wird bei jedem Wechsel und beim Unmount mit `revokeObjectURL` freigegeben, damit nach einem Vereinswechsel kein fremdes Logo stehen bleibt.
- *Alternative:* Token als Query-Parameter in `<img src>`. Verworfen, weil das Token dann in Logs und im Browserverlauf landet und das Backend angepasst werden müsste.
- *Alternative:* Zuerst `GET /api/club/settings` lesen und nur bei `hasLogo` das Logo laden. Verworfen, weil das eine zusätzliche Anfrage ist. Ein 404 ist billig und schon definiert.

### 2. Nur Web: Plattformweiche statt `.web.tsx`-Dateien
Die Komponenten prüfen `Platform.OS === 'web'` und rendern sonst `null` bzw. die bisherige Darstellung. Der Provider gibt auf nativen Plattformen konstant `uri = null` zurück und lädt nichts. So bleibt der native Code unverändert (Spec "Logos vorerst nur in der Web-Version"), und die Weiche lässt sich später an einer Stelle entfernen.
- *Alternative:* `ClubLogo.web.tsx` plus leere `ClubLogo.tsx`. Das ginge auch, verdoppelt aber die Dateien, und Jest testet standardmässig die native Variante.

### 3. Upload im Tab "Verein"
Neue Komponente `src/features/club/ClubLogoCard.tsx` auf `club/index.tsx`, ganz oben. Für alle Rollen zeigt sie das Logo mit Namen, für ADMIN zusätzlich "Logo hochladen" bzw. "Logo ersetzen" und "Logo entfernen". Die Datei wird mit `DocumentPicker.getDocumentAsync({ type: ['image/png', 'image/jpeg'] })` ausgewählt. Vor dem Senden prüft die App `asset.size <= 2 MB` und den MIME-Typ bzw. die Endung. Die Meldungstexte entsprechen denen des Backends (`error.logo.*`). Gesendet wird mit `api.upload('/api/club/logo', form, undefined, 'PUT')` und `appendPickedFile(form, 'file', asset)`. Danach folgt `refresh()`. Fehler des Servers (`fieldErrors.logo`) erscheinen unter dem Logo, und das bisherige Logo bleibt angezeigt. Vor dem Entfernen kommt `useConfirm()`, dann `api.delete('/api/club/logo')` und `refresh()`.
- Die Prüfung im Client dient nur der schnellen Rückmeldung. Massgeblich bleibt das Backend, z. B. bei falscher Endung.

### 4. Anzeige im Kopf der Startseite
`headerTitle` in `(app)/_layout.tsx` wird für den Tab `index` zur Komponente `ClubHeaderTitle`. Ganz links steht die ClubNesh-Bildmarke (32 × 32 px, `accessibilityLabel="ClubNesh"`, aus `clubnesh-mark-96.png`), danach das Vereinslogo (Höhe 32 px, `resizeMode="contain"`, Breite höchstens 120 px) plus Vereinsname. Ohne `uri` erscheinen nur Bildmarke und Name. Das Logo bekommt `accessibilityLabel` = "Logo von {Verein}".

### 5. Produktlogo von ClubNesh
- **Gestaltung:** Die Farben kommen aus dem PayNesh-Logo, damit beide Produkte als Familie erkennbar sind: Grün `#2BC48A` ist die Hauptfarbe, Petrol `#1C6585` die Nebenfarbe. Die Bildmarke ist ein abgerundetes Quadrat in Grün. Darin steht ein weisses, nach rechts offenes "C" (Club). Im Bogen sitzt eine weisse Münze mit einem "N" (Nesh) in Petrol, angelehnt an die Münze im PayNesh-Logo. Rechts daneben steht der Schriftzug "Club" in Petrol und "Nesh" in Grün, serifenlos und fett, als selbst gezeichnete Linien. Es gibt keine Fremdschriften und keine fremden Marken. Das Logo ist eine eigene Gestaltung.
- **Dateien** unter `app-expo/assets/brand/`: `clubnesh-mark.svg` (nur Bildmarke, quadratisch), `clubnesh-logo.svg` (Bildmarke mit Schriftzug, Schrift in Pfade umgewandelt, damit sie überall gleich aussieht), dazu `clubnesh-logo.png` (Höhe 96 px, für 2x-Displays), `clubnesh-mark-48.png` als Favicon und `clubnesh-mark-96.png` für den Kopf der Startseite. Die PNGs werden einmalig aus den SVGs erzeugt (z. B. mit `rsvg-convert` oder im Browser) und eingecheckt. Das Skript bzw. der Befehl kommt als Kommentar in eine `README.md` im Ordner.
- **Einbindung:** Komponente `src/ui/BrandLogo.tsx` rendert auf Web `<Image source={require('../../assets/brand/clubnesh-logo.png')} />` mit `accessibilityLabel="ClubNesh"` und sonst den bisherigen Text-Schriftzug (Login) bzw. nichts. Verwendet wird sie in `login.tsx` (statt `styles.brand`-Text), `forgot-password.tsx`, `token/[token].tsx` und `select-club.tsx`. Das Favicon wird in `app.json` unter `web.favicon` auf `./assets/brand/clubnesh-mark-48.png` gesetzt. `assets/favicon.png` bleibt als Datei liegen, damit native Konfigurationen unberührt bleiben.
- *Alternative:* SVG direkt über `react-native-svg` rendern. Verworfen, weil das ein neues natives Paket wäre und für eine statische Grafik das PNG reicht. Die SVGs bleiben die Quelle.

### 6. Texte
Die neuen Schlüssel kommen unter `club.logo.*` in `de.json` (Vorlage) und `en.json`: `title`, `upload`, `replace`, `remove`, `removeConfirm`, `saved`, `removed`, `tooLarge`, `wrongType`, `alt`. Der bestehende i18n-Test prüft, dass beide Sprachen dieselben Schlüssel haben.

### 7. Markenfarben im UI
Die App übernimmt die Logofarben zurückhaltend in `src/ui/theme.ts`, damit sie in allen Elementen vertreten sind, ohne laut zu wirken. Das gilt auf allen Plattformen, weil die Komponenten gemeinsam sind.
- **Petrol `#1C6585` ist `primary`:** Buttons, Links, ausgewählte Chips, aktiver Tab, Zurück-Pfeil. Weiss auf Petrol hat einen Kontrast von 6.5:1.
- **Grün `#2BC48A` ist `accent`, nur dekorativ:** oberer Rand der Karten (3 px), Markierung links an Seiten- und Abschnittstiteln, obere Linie der Tab-Leiste, untere Linie im Kopf der Startseite, Schalter, Ladeanzeige. Für Text ist das Grün zu hell (2.2:1 auf Weiss). Grüner Text nutzt deshalb `success` `#147352`.
- **Flächen:** `accentSoft` `#E6F6EE` für gedrückte Zeilen, den aktiven Tab und Erfolgsmeldungen, `selected` `#E3EEF3` (helles Petrol) für Infos, Hintergrund `#F3F7F6` leicht getönt.
- Die Stack-Navigatoren nutzen gemeinsame `stackScreenOptions` aus dem Theme statt eigener Farbangaben.

## Risks / Trade-offs

- [Blob-URLs belegen Speicher] → Die URL wird bei jedem Neuladen, Vereinswechsel und Unmount freigegeben, und es gibt immer höchstens eine aktive URL.
- [`DocumentPicker` mit `type`-Filter verhindert im Browser nur die Auswahl im Dialog, nicht "Alle Dateien"] → Die App prüft zusätzlich, und das Backend prüft am Ende.
- [Sehr breite oder sehr hohe Logos sehen im Kopf schlecht aus] → feste Höhe, maximale Breite, `contain`. Zuschneiden ist bewusst nicht vorgesehen (Non-Goal).
- [Logo lädt bei jedem Öffnen der App neu (`no-cache`)] → Das ist eine Anfrage pro Sitzung bzw. Vereinswechsel, also akzeptabel. Ein ETag kann später im Backend dazukommen.
- [Neue Farben ändern auch die nativen Apps] → Gewollt, weil das Theme gemeinsam ist. Logos bleiben trotzdem nur in der Web-Version.
- [Selbst gestaltetes Logo gefällt nicht] → Die SVG-Quellen sind klein und leicht änderbar, und die Abnahme steht als eigener Task.

## Migration Plan

Keine Datenmigration. Die Funktion ist nach dem Deployment der App sofort verfügbar. Bestehende Logos aus dem Backend erscheinen automatisch. Für ein Rollback genügt das vorherige App-Build, weil am Backend nichts geändert wird.
