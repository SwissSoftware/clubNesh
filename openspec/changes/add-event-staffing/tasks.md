# Tasks

## 1. Datenbank

- [x] 1.1 Migration `V17__events.sql` mit `event`, `event_shift`, `event_signup_person`, `event_signup` nach `docs/migrations.md` anlegen (club_id, RLS, zusammengesetzte Fremdschlüssel, `ON DELETE CASCADE`, Checks für Zeiten und `needed >= 1`, Unique-Index `(shift_id, lower(email))`). Prüfen mit: `RlsCoverageTest` und `IsolationTest` laufen grün
- [x] 1.2 Plattformtabelle `public_event_link` mit Policy nur für `clubnesh_platform` und `SECURITY DEFINER`-Funktion `set_public_event_link`/`delete_public_event_link` mit Prüfung `club_id = app_club_id()` anlegen (design.md, Entscheidung 3). Prüfen mit einem Test: `clubnesh_app` kann keinen Link für einen fremden Verein schreiben, und die Löschung des Vereins entfernt die Links

## 2. Verwaltung von Anlässen und Schichten (Backend)

- [x] 2.1 Package `ch.clubnesh.event` mit Repository und Service für Anlässe anlegen: anlegen, bearbeiten, löschen, Statuswechsel inkl. "Veröffentlichen nur mit Schicht" und "Abgesagt ist endgültig", Erzeugen und Neuerzeugen des `public_token`. Prüfen mit Service-Tests für die Szenarien aus "Anlässe verwalten" und "Status eines Anlasses"
- [x] 2.2 Schichten-Service anlegen: anlegen, bearbeiten, löschen, Reihenfolge; Ablehnung, wenn `needed` unter der aktuellen Besetzung liegt. Prüfen mit Tests zu "Schichten verwalten"
- [x] 2.3 `EventController` unter `/api/events` nur für ADMIN anlegen (Liste mit Gesamtbesetzung, Details mit Schichten, Einträgen und Mitglieder-Markierung per `LEFT JOIN` auf `lower(email)`). Prüfen mit Controller-Tests: Trainer bzw. Kassier erhalten 403, und ein Anlass eines fremden Vereins ergibt 404
- [x] 2.4 Einträge von Hand hinzufügen und entfernen, mit Option für den Mailversand. Prüfen mit Tests zu "Einträge von Hand bearbeiten" (ohne E-Mail kein Outbox-Eintrag)
- [x] 2.5 CSV-Export `GET /api/events/{id}/signups.csv` mit dem bestehenden `CsvWriter` (UTF-8 mit BOM, sortiert nach Schichtbeginn und Name). Prüfen mit einem Test, der Kopfzeile, Anzahl Zeilen und Sortierung prüft
- [x] 2.6 Audit-Einträge für Veröffentlichen, Schliessen, Absagen, Löschen, Neuerzeugen des Links und Einträge durch den Admin schreiben. Prüfen mit Tests, die die Zeilen in `audit_event` prüfen

## 3. Öffentliche API (Backend)

- [x] 3.1 Auflösung des Tokens über `PlatformDb` → `TenantContext.callAs` sowie `GET /api/public/events/{token}` und `/logo`. Die Antwort enthält nur Zahlen pro Schicht, und Entwurf bzw. unbekannter Token ergeben dieselbe 404. `SecurityConfig` gibt dafür `/api/public/**` frei. Prüfen mit Tests zu "Öffentlicher Link", inkl. Prüfung, dass das JSON keine Namen oder E-Mails enthält
- [x] 3.2 `POST /api/public/events/{token}/signups` mit Validierung, Zustimmung, max. 10 Schichten, Sperre der Schichten in fester Reihenfolge, ganz oder gar nicht, 409 bei voller Schicht bzw. doppelter E-Mail und Prüfung von Status und Frist. Prüfen mit Tests zu "Selbsteintrag in Schichten" und einem Test mit parallelen Threads für den letzten Platz
- [x] 3.3 Honeypot und Ratenbegrenzung pro IP (10 pro 10 Minuten, IP über `forward-headers-strategy: native`) einbauen. Prüfen mit Tests: Honeypot ergibt 202 ohne Datensatz, und der 11. Eintrag ergibt 429
- [x] 3.4 Persönlicher Link: `GET /api/public/signups/{token}` und `DELETE …[/shifts/{shiftId}]`. Der Token wird als Hash gespeichert, Austragen ist bis zum Anmeldeschluss bzw. Schichtbeginn möglich. Prüfen mit Tests zu "Bestätigung und Selbstaustrag"

## 4. E-Mails

- [x] 4.1 Mail-Arten `EVENT_SIGNUP_CONFIRMATION`, `EVENT_SIGNUP_REMOVED` und `EVENT_CANCELLED` (Priorität 1, Antwortadresse des Vereins, eine Mail pro Person) mit Texten in `backend/src/main/resources/i18n` (de als Vorlage) anlegen. Prüfen mit Tests, die die Outbox-Einträge für Eintrag, Löschen einer Schicht, Entfernen durch den Admin und Absage des Anlasses zählen und prüfen
- [ ] 4.2 Bestätigungs-Mail mit Anlass, Ort, Schichten in Europe/Zurich und persönlichem Link auf `CLUBNESH_APP_URL/e/signup/<token>`. Prüfen mit einem Test, der den gerenderten Text auf Zeiten und Link prüft, und von Hand in Mailpit

## 5. Datenschutz und Export

- [x] 5.1 `EventRetentionJob` (täglich 03:00 Uhr, pro Verein, Frist aus `CLUBNESH_EVENT_RETENTION_DAYS`, Standard 90) setzt die Personenfelder auf NULL, löscht `event_signup_person` und Links und setzt `purged_at`. Prüfen mit einem Test mit fester Uhr: Die Besetzung bleibt, und der persönliche Link ergibt 404
- [x] 5.2 `EventExportContributor` schreibt `events.csv`, `event_shifts.csv` und `event_signups.csv` in den Datenexport. Prüfen mit einer Erweiterung des bestehenden Export-Tests
- [x] 5.3 README (Umgebungsvariable `CLUBNESH_EVENT_RETENTION_DAYS`) und `docs/` (öffentliche Routen `/api/public/**`, Löschlauf) ergänzen. Prüfen durch Review der Doku zusammen mit dem Code

## 6. App: Eventverwaltung

- [ ] 6.1 API-Typen und Hooks unter `app-expo/src/features/events/` anlegen. Prüfen mit `npm run typecheck`
- [ ] 6.2 Tab "Events" nur für ADMIN in `src/app/(app)/_layout.tsx` und Screen `events/index` (Liste mit Status, Datum und Besetzung) einbauen. Prüfen mit einem Jest-Test, dass der Tab nur bei ADMIN erscheint
- [ ] 6.3 Screens `events/new` und `events/[id]` bauen: Anlass bearbeiten, Schichten verwalten, Statuswechsel mit Rückfrage bei Absage und beim Löschen einer besetzten Schicht, Besetzung mit Hervorhebung von Unterbesetzung, Mitglied-Markierung, Einträge von Hand, Link kopieren bzw. neu erzeugen, CSV-Download. Prüfen mit Jest-Tests unter `__tests__/events/` für Formularvalidierung und Unterbesetzung
- [ ] 6.4 Texte in `de.json` und `en.json` ergänzen. Prüfen mit `__tests__/i18n.test.ts` (gleiche Schlüssel in beiden Sprachen)

## 7. App: Öffentliche Seiten

- [ ] 7.1 Seite `src/app/e/[token].tsx` ohne Session bauen: Vereinslogo und -name, Anlass, Schichten mit "noch X von Y frei" bzw. "voll", Formular mit Pflichtfeldern, Zustimmung mit Datenschutzhinweis inkl. 90-Tage-Frist, Honeypot, Meldungen bei voller Schicht bzw. doppeltem Eintrag, Zustand bei geschlossenem und abgesagtem Anlass. Prüfen mit Jest-Tests für Validierung und die Zustände
- [ ] 7.2 Seite `src/app/e/signup/[token].tsx` bauen (eigene Einträge, Austragen einzeln bzw. alle, Hinweis nach dem Anmeldeschluss). Prüfen mit Jest-Tests für beide Zustände
- [ ] 7.3 Sicherstellen, dass das Root-Layout die `/e/...`-Routen nicht auf den Login umleitet. Prüfen mit einem Jest-Test für die Navigation ohne Session

## 8. Integration

- [ ] 8.1 End-to-End-Test im Backend: Anlass mit 2 Schichten anlegen, veröffentlichen, öffentlich eintragen, bis voll füllen, austragen, absagen, Outbox prüfen und Löschlauf ausführen. Prüfen mit `./mvnw verify` (grün)
- [ ] 8.2 Manuell im Web (`npm run web` mit Backend und Mailpit) den ganzen Ablauf auf Handy-Breite prüfen: Link öffnen, eintragen, Bestätigung in Mailpit, Austrag über den Link, Besetzung beim Admin. Prüfen mit `npm run lint`, `npm run typecheck` und `npm test` (grün)

## Workflow follow-up

- Datenschutzhinweis mit dem Vorstand abstimmen, bevor der Pilot mit dem eigenen Verein startet.
- Change nach erfolgreichem Pilot archivieren.
