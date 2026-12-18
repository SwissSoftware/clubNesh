# Tasks

## 1. Produktlogo von ClubNesh

- [ ] 1.1 Bildmarke `app-expo/assets/brand/clubnesh-mark.svg` und Logo mit Schriftzug `clubnesh-logo.svg` nach design.md, Entscheidung 5, gestalten (Primärblau `#1F5FAD`, weisses "C", Nest in `#E3ECF8` mit grünem Punkt `#1E7D3A`, "Club" dunkel, "Nesh" blau, Schrift als Pfade). Prüfen: Beide SVGs sind gültig (`rsvg-convert` gibt keinen Fehler aus), enthalten keine `<text>`-Elemente und keine externen Verweise, und das gerenderte PNG wird vom Benutzer abgenommen.
- [ ] 1.2 PNG-Exporte mit `rsvg-convert` erzeugen (`clubnesh-logo.png` mit 96 px Höhe, `clubnesh-mark-48.png` mit 48×48 px) und den Befehl in `app-expo/assets/brand/README.md` dokumentieren. Prüfen: Der dokumentierte Befehl erzeugt die eingecheckten PNGs neu, und `file` meldet die erwarteten Abmessungen.
- [ ] 1.3 `src/ui/BrandLogo.tsx` umsetzen (Web: Bild mit `accessibilityLabel="ClubNesh"`; nativ: bisheriger Schriftzug bzw. nichts) und aus `src/ui/index.ts` exportieren. In `login.tsx`, `forgot-password.tsx`, `token/[token].tsx` und `select-club.tsx` einsetzen. Prüfen: Ein Jest-Test mit `Platform.OS = 'web'` findet auf Login und Vereinsauswahl das Bild "ClubNesh". Mit der Standardplattform zeigt der Login weiter den Text-Schriftzug, und die bestehenden Tests `login.test.tsx` und `selectClub.test.tsx` bleiben grün.
- [ ] 1.4 `web.favicon` in `app.json` auf `./assets/brand/clubnesh-mark-48.png` setzen. Prüfen: `npm run build:web` gelingt, und `dist/` enthält das neue Favicon. Im Browser (`npm run web`) zeigt der Tab die Bildmarke.

## 2. Vereinslogo laden und anzeigen

- [ ] 2.1 `src/features/club/ClubLogoProvider.tsx` mit Hook `useClubLogo()` nach design.md, Entscheidung 1, umsetzen: Laden per `fetch` mit `authHeaders()`, Blob-URL, `uri = null` bei 404 oder Netzwerkfehler, Neuladen bei Wechsel von `clubId`, `revokeObjectURL` beim Wechsel und beim Unmount. Auf nativen Plattformen wird nichts geladen. Im `(app)/_layout.tsx` einhängen. Prüfen: Jest-Tests mit `mockFetch` (Web) für "Logo vorhanden" (uri gesetzt), "kein Logo" (404 ergibt uri null, kein Fehler), "Vereinswechsel" (alte URL freigegeben, neue Anfrage mit neuem `X-Club-Id`) und "nativ" (keine Anfrage).
- [ ] 2.2 `ClubHeaderTitle` (Logo 32 px hoch, max. 120 px breit, `contain`, `accessibilityLabel` "Logo von {Verein}", daneben der Name) als `headerTitle` des Start-Tabs in `(app)/_layout.tsx` einsetzen. Prüfen: Ein Jest-Test (Web) zeigt Logo und Namen bei vorhandenem Logo und nur den Namen ohne Logo. Im Browser zeigt der Kopf der Startseite das Logo eines Testvereins.
- [ ] 2.3 Texte `club.logo.*` (siehe design.md, Entscheidung 6) in `src/i18n/locales/de.json` und `en.json` ergänzen. Prüfen: `__tests__/i18n.test.ts` ist grün.

## 3. Vereinslogo pflegen (Tab "Verein")

- [ ] 3.1 `src/features/club/ClubLogoCard.tsx` mit Anzeige für alle Rollen bauen und oben in `src/app/(app)/club/index.tsx` einsetzen. Hochladen, Ersetzen und Entfernen gibt es nur für ADMIN. Nativ wird die Karte nicht gerendert. Prüfen: Jest-Tests (Web) zeigen für ADMIN die Schaltflächen und für TRAINER bzw. TREASURER nur das Logo. Mit der Standardplattform erscheint die Karte nicht.
- [ ] 3.2 Upload umsetzen: `DocumentPicker` mit `type: ['image/png', 'image/jpeg']`, Prüfung im Client (max. 2 MB, PNG/JPG), `api.upload('/api/club/logo', form, undefined, 'PUT')`, danach `refresh()` und Erfolgsmeldung. Serverfehler `fieldErrors.logo` erscheinen beim Logo, und das alte Logo bleibt. Prüfen: Jest-Tests für die Szenarien "Erstes Logo hochladen", "Logo ersetzen", "Datei zu gross" (keine Anfrage), "Falscher Dateityp" (keine Anfrage) und "Endung passt nicht zum Inhalt" (400 vom Server mit Meldung). Dabei ist geprüft, dass `PUT /api/club/logo` als multipart mit Feld `file` gesendet wird.
- [ ] 3.3 Entfernen mit `useConfirm()` und `api.delete('/api/club/logo')` umsetzen, danach `refresh()`. Prüfen: Jest-Tests für "Logo entfernen" (DELETE gesendet, danach nur der Name) und "Entfernen abbrechen" (kein DELETE).

## 4. Integration

- [ ] 4.1 Ende-zu-Ende im Browser gegen das lokale Backend prüfen: Der Admin lädt ein PNG hoch, ein Trainer desselben Vereins sieht es auf der Startseite und im Tab "Verein". Nach dem Wechsel in einen Verein ohne Logo ist keines mehr sichtbar, und nach dem Entfernen zeigt der Kopf nur den Namen. Prüfen: Alle Schritte gelingen wie beschrieben, und `npm run lint`, `npm run typecheck`, `npm test` und `npm run build:web` sind grün.
- [ ] 4.2 `openspec validate add-club-logo-web --strict` ausführen. Prüfen: Das Ergebnis ist "valid".

## Workflow follow-up

- Nach der Abnahme archivieren (`openspec archive add-club-logo-web`). Dabei entsteht `openspec/specs/app-branding/spec.md`.
- Später, in einem eigenen Change: Logo auch in den nativen Apps zeigen, App-Icon und Splash-Screen auf das neue Produktlogo umstellen.
