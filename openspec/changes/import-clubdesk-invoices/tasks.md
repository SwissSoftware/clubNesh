# Tasks

## 1. Abstimmung mit dem Basis-Change

- [x] 1.1 In `add-club-core-attendance-billing` die Aussagen zu offenen Clubdesk-Rechnungen anpassen: Spec `payment-reconciliation` ("Automatische Zuordnung per Referenz": nur Referenzen ohne Rechnung in ClubNesh gehen nach "zu prüfen"), `proposal.md` (Abschnitt Migration) und `design.md` (Migrationsschritt 5) verweisen auf den Rechnungsimport dieses Changes. Prüfen: `openspec validate add-club-core-attendance-billing` und `openspec validate import-clubdesk-invoices` sind grün, und `grep -n "in Clubdesk zu Ende" openspec/changes/add-club-core-attendance-billing` findet nichts mehr.

## 2. Datenmodell

- [x] 2.1 Migration `V18__invoice_import.sql`: Tabelle `invoice_import` (Verein, Dateiname, Hash, Konto, Benutzer, Zeitpunkt, Status `PREVIEW`/`DONE`/`UNDONE`, Anzahlen, Summe offen, `content bytea`), in `invoice` die Spalten `source` (`CLUBNESH`/`CLUBDESK`), `import_id`, `external_id`, in `payment` die Spalte `invoice_import_id` und `CLUBDESK_IMPORT` im CHECK von `source`; RLS-Policies und Grants wie in V14/V15. Prüfen: Flyway-Migrationstest läuft grün, und der bestehende Mandanten-Isolationstest deckt `invoice_import` ab (Zugriff auf einen fremden Import ergibt 404).
- [x] 2.2 `Counters.raiseTo(name, n)` (sperrt die Zeile, hebt `highest_issued` und `next_value` nur an). Prüfen: Unit-Tests für die Szenarien "Nummern fortführen" und "Nächste Nummer schon höher" sowie ein Test, dass `setNext` danach Werte ≤ höchster importierter Nummer ablehnt.

## 3. Fixture und Parser

- [x] 3.1 Fixture-Generator um `ClubdeskInvoiceCsvFixture` erweitern: Kopfzeile identisch zum echten Export (58 Spalten, doppelte `Status`-Spalte), synthetische Namen, gültige QR-Referenzen mit Testpräfix, je ein Fall für "Gestellt", "Teilweise bezahlt", "Bezahlt", "Storniert", "Entwurf", Firma ohne Vorname, Zeile ohne Land, PLZ mit Leerzeichen, unbekannte `[Id]`, falsche Prüfziffer, Betrag `1'600.00`. Prüfen: `FixtureGeneratorTest` vergleicht die Kopfzeile mit der Spaltenliste des echten Exports (nur Spaltennamen, im Test hinterlegt) und ist grün; kein Wert aus `openspec/inputDocs/` steht im Repo.
- [x] 3.2 Schnittstelle `InvoiceImportParser` und `ClubdeskInvoiceCsvParser` in `ch.clubnesh.billing` (Codierung/Trennzeichen erkennen mit der Logik des Mitgliederimports, Spalten per Index, Pflichtspalten, Erkennung Mitgliederexport, Datum `TT.MM.JJJJ`, Beträge mit `'`, Statusabbildung, Mahnstufe, Empfängername aus Firma bzw. Nachname/Vorname, PLZ trimmen). Prüfen: Parser-Tests für die Scenarios von "Clubdesk-Rechnungsexport einlesen", "Werte der Rechnungszeile übernehmen" und "Rechnungsstatus übernehmen", jeweils mit UTF-8, UTF-8 mit BOM und Windows-1252 sowie `,` und `;`.
- [x] 3.3 Referenzprüfung: QR-Referenz (27 Ziffern, Modulo 10 rekursiv aus `PaymentReferences`) und Creditor Reference (ISO 11649) prüfen; QR-Referenz verlangt ein Konto mit QR-IBAN. Prüfen: Tests "Falsche Prüfziffer" und "Konto ohne QR-IBAN".

## 4. Import-Service und API

- [x] 4.1 `InvoiceImportService.upload` und `preview`: Datei in `invoice_import` ablegen, Zeilen klassifizieren (`NEW`, `ALREADY_IMPORTED`, `CONFLICT`, `SKIPPED`, `ERROR`, Flag `NO_MEMBER`), Zuordnung über `member.external_id` im aktuellen Verein, Zähler und Summe offen. Prüfen: Integrationstests (Testcontainers) für "Gültige Datei", "Nummer schon von ClubNesh vergeben", "Ehemaliges Mitglied" und "Gleiche Clubdesk-ID in anderem Verein".
- [x] 4.2 `confirm` in einer Transaktion: Rechnungen `ISSUED` mit `source = 'CLUBDESK'`, Snapshot aus CSV und Konto, Position `IMPORTED`, `invoice_member`, Übernahmezahlungen mit Allokation, Stornos mit Grund, `Counters.raiseTo`, Nachzuordnung offener Zahlungen mit passender Referenz, Audit-Eintrag, `content` leeren. Prüfen: Integrationstests für "Bestätigen", "Teilweise bezahlt", "Bezahlt", "Offene Rechnung", "Sponsor", "Mitglied vorhanden" (Mitglied wird im Lauf mit gleichem Titel übersprungen) und "Gleiche Datei zweimal".
- [x] 4.3 `undo` mit den Bedingungen aus Design Entscheid 6 und Löschen der Rechnungen und Übernahmezahlungen; `DELETE` zum Verwerfen einer Vorschau; geplanter Job löscht `content` nach 24 h. Prüfen: Tests "Falsches Konto gewählt", "Zahlung schon zugeordnet", "Abbrechen" und ein Test für den Aufräumjob.
- [x] 4.4 `InvoiceImportController` unter `/api/invoice-imports` mit `@PreAuthorize("hasAnyRole('ADMIN','TREASURER')")`, Upload-Limit 10 MB, verständliche Fehlermeldungen (fehlende Spalten, falscher Dateityp). Prüfen: Controller-Tests inklusive "Trainer ohne Berechtigung" (403) und OpenAPI-Dokumentation sichtbar unter `/v3/api-docs`.

## 5. Bestehende Rechnungs- und Zahlungsfunktionen

- [x] 5.1 Versand für `source = 'CLUBDESK'` im `InvoiceService` sperren (Versenden/Erneut senden), Erinnerungen, Storno, manuelle Zuordnung und PDF bleiben möglich; Rechnungsübersicht, Detail und CSV-Export liefern `source` und "ohne Mitglied". Prüfen: Tests "Erinnerung für Clubdesk-Rechnung" und "PDF einer importierten Rechnung" (QR-Code dekodieren: Referenz, Betrag, Rechnungsnr) sowie ein Test, dass "Erneut senden" abgelehnt wird.
- [x] 5.2 Zahlungsabgleich: `FOREIGN_REFERENCE` neutral als "Referenz unbekannt" beschreiben, Übernahmezahlungen aus "zu prüfen" und standardmässig aus der Zahlungsliste ausblenden (Filter "aus Clubdesk"), Undo eines Zahlungsimports lässt Übernahmezahlungen unberührt. Prüfen: Tests "Zahlung nach dem Wechsel" und "Nicht importierte Clubdesk-Referenz"; die bestehenden Tests in `payment` bleiben grün.

## 6. App

- [x] 6.1 Route `src/app/(app)/finance/invoices/import.tsx` und `src/features/billing/InvoiceImportScreen.tsx` (Datei wählen, Konto wählen mit Standardkonto vorausgewählt, Vorschau mit Zählern, Summe offen und filterbarer Tabelle, Bestätigen, Verwerfen), Eintrag "Aus Clubdesk importieren" in der Rechnungsliste nur für Admin und Kassier, Texte in der deutschen i18n-Vorlage. Prüfen: Jest-Test `__tests__/billing/invoiceImport.test.tsx` für Vorschau, Bestätigen und Fehleranzeige; `npm run lint` und `npx tsc --noEmit` grün.
- [x] 6.2 Importprotokoll mit Rückgängig (Aufbau wie `ImportLogsScreen`) sowie Badges "aus Clubdesk" und "ohne Mitglied" in `InvoiceList` und `InvoiceDetail`; Versandaktionen für importierte Rechnungen ausblenden. Prüfen: Jest-Tests für Badge, ausgeblendete Versandaktion und Undo-Fehlermeldung; `npx expo export --platform web` baut.

## 7. Dokumentation und Abnahme

- [x] 7.1 Abschnitt "Wechsel von Clubdesk" in `README.md` bzw. `docs/` ergänzen: Reihenfolge Mitgliederimport → letzter Zahlungsabgleich in Clubdesk → Rechnungsexport (welche Spalten/Filter in Clubdesk) → Import → Kontoauszüge nur noch in ClubNesh. Prüfen: Die Anleitung wird beim Pilot in 7.2 Schritt für Schritt befolgt.
- [ ] 7.2 Pilot auf Staging mit dem echten Export des eigenen Vereins (Datei bleibt lokal, nicht im Repo): Vorschau mit der Liste der offenen Posten in Clubdesk vergleichen (Anzahl und Summe), bestätigen, einen camt-Auszug mit einer Clubdesk-Referenz importieren. Prüfen: Anzahl und Summe stimmen überein, die Zahlung ist automatisch zugeordnet, die nächste Rechnungsnr liegt über der höchsten Clubdesk-Nummer; die offene Frage zur Schreibweise von "Bezahlt"/"Storniert"/`Mahnstatus` ist mit einem zweiten Export geklärt oder als Folgeaufgabe festgehalten.

## Workflow follow-up

- Change nach Abnahme mit `/opsx:archive` archivieren, nachdem `add-club-core-attendance-billing` archiviert ist (die neue Spec setzt dessen Rechnungen und Zahlungen voraus).
