# Proposal

## Why

Das Backend speichert das Vereinslogo bereits (`PUT/GET/DELETE /api/club/logo`, PNG oder JPG, max. 2 MB), aber in der App gibt es keine Oberfläche dafür. Der Vereinsadmin kann das Logo nicht hochladen, und Trainer und Kassiere sehen in der App nirgends, in welchem Verein sie arbeiten, ausser am Namen. ClubNesh selbst hat auch noch kein Logo. Die Login-Seite zeigt nur den Schriftzug, und als Favicon dient das Expo-Standardsymbol.

## What Changes

- In der Web-Version kann der Vereinsadmin im Tab "Verein" das Vereinslogo hochladen, ersetzen und entfernen. Es gibt eine Vorschau, und Dateityp (PNG/JPG) und Grösse (max. 2 MB) werden schon vor dem Senden geprüft. Das Backend prüft weiterhin selbst.
- In der Web-Version sehen alle angemeldeten Benutzer des Vereins (Vereinsadmin, Kassier, Trainer) das Vereinslogo im Kopf der Startseite neben dem Vereinsnamen und im Tab "Verein". Hat der Verein kein Logo, erscheint nur der Name.
- Neues Produktlogo für ClubNesh in den Farben von PayNesh (Grün als Haupt-, Petrol als Nebenfarbe, mit "C" und "N"; Bildmarke und Schriftzug als SVG, dazu PNG-Varianten). Es erscheint in der Web-Version auf den Seiten ohne Anmeldung (Login, Passwort vergessen, Einladungs- bzw. Reset-Link), bei der Vereinsauswahl, nach der Anmeldung oben links im Kopf der Startseite vor dem Vereinslogo und als Favicon.
- Android und iOS bleiben vorerst unverändert. Dort gibt es keinen Upload, kein Vereinslogo und kein neues Produktlogo. App-Icon und Splash-Screen bleiben, wie sie sind.

**Nicht Teil dieses Changes:** Logo auf den Rechnungs-PDFs (gehört zu Task 8.6 von `add-club-core-attendance-billing`), Logo in E-Mails, Vereinsfarben bzw. Theme pro Verein, native Apps, neue App-Icons für die Stores.

## Capabilities

### New Capabilities
- `app-branding`: Erscheinungsbild der App, also das Produktlogo von ClubNesh und das Logo des aktiven Vereins: wo sie erscheinen, wer sie sieht und wie der Vereinsadmin das Vereinslogo in der App pflegt.

### Modified Capabilities
- keine. Die Anforderung "Vereinseinstellungen" in `club-tenancy` (noch im Change `add-club-core-attendance-billing`, nicht archiviert) deckt das Speichern des Logos und die Regeln PNG/JPG bzw. max. 2 MB schon ab. Dieser Change nutzt diese API unverändert.

## Impact

- `app-expo/`: Upload und Anzeige im Tab "Verein" (`src/app/(app)/club/index.tsx`), Logo im Kopf der Startseite (`src/app/(app)/_layout.tsx`), Produktlogo auf `login`, `forgot-password`, `token/[token]` und `select-club`, neue Komponenten und Hooks unter `src/features/club/` bzw. `src/ui/`, neue Texte in `src/i18n/locales/de.json` und `en.json`, neue Assets unter `app-expo/assets/brand/`, Favicon in `app.json`.
- Backend: keine Änderung. Genutzt werden die bestehenden Endpunkte `GET /api/club/settings` (`hasLogo`) und `GET/PUT/DELETE /api/club/logo`.
- Abhängigkeiten: keine neuen. `expo-document-picker` ist schon installiert. Das Produktlogo wird als SVG-Datei mit PNG-Exporten eingebunden, `react-native-svg` braucht es dafür nicht.
