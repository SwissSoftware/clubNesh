# Design

## Context

Motivation siehe `proposal.md`. Grundlage ist der Change `add-club-core-attendance-billing` (Rechnungen in `V14__invoices.sql`, Zahlungen in `V15__payments.sql`).

Ist-Stand im Code:
- `invoice` hat die Status `DRAFT`, `ISSUED` und `CANCELLED`. Eine freigegebene Rechnung braucht `number`, `reference` und `account_iban` (CHECK-Constraint). Nummer und Referenz sind pro Verein eindeutig (Partial Unique Index). `run_id` und `recipient_member_id` dürfen leer sein.
- Der Zahlungsstatus folgt aus der View `invoice_payment_state` (Summe aus `payment_allocation`).
- `PaymentService.allocateByReference` ordnet eine Zahlung per Gleichheit der normalisierten Referenz einer `ISSUED`-Rechnung zu. Ohne Treffer gibt es den Prüfgrund `FOREIGN_REFERENCE` ("z. B. alte Clubdesk-Rechnung").
- `member.external_id` enthält die Clubdesk-`[Id]` aus dem Mitgliederimport (`UNIQUE (club_id, external_id)`).
- `Counters` führt `next_value` und `highest_issued` pro Verein. `setNext` lässt nur Werte über `highest_issued` zu.
- `payment.source` erlaubt `CAMT`, `BANK_CSV`, `RAISENOW`, `PAYPAL` und `MANUAL`.

Profil der Beispieldatei (nur Struktur, keine Personendaten): UTF-8, `,`, alle Werte in Anführungszeichen, 58 Spalten, 89 Zeilen. `Status` kommt zweimal vor (Spalte 6 Rechnungsstatus, Spalte 25 Mitgliederstatus). Rechnungsstatus: 88 × "Gestellt", 1 × "Teilweise bezahlt" (offener Betrag kleiner als Betrag). Der Export enthält also nur offene Rechnungen; die Werte "Bezahlt" und "Storniert" sind angenommen (siehe Open Questions). Alle 89 Referenzen sind 27-stellige QR-Referenzen mit demselben Bankpräfix, alle Nummern eindeutig (vierstellig). `Mahnstatus` ist überall leer. Datum `TT.MM.JJJJ`, Beträge `999.99`. `[Id]` hat 83 verschiedene Werte (mehrere Rechnungen pro Person). 74 Zeilen passen zu einer `[Id]` des Mitgliederexports `export.csv`, die übrigen 15 sind ehemalige Mitglieder oder Nichtmitglieder (3 Firmen ohne Vorname). Eine PLZ hat ein Leerzeichen am Ende. 15 Zeilen haben kein Land.

## Goals / Non-Goals

**Goals:**
- Importierte Rechnungen sind normale `ISSUED`-Rechnungen. Zahlungsabgleich, offene Posten, Erinnerungen, Storno und PDF funktionieren ohne Sonderpfade.
- Zahlungen mit Clubdesk-Referenz werden ohne Codeänderung am Abgleich automatisch zugeordnet.
- Import ist wiederholbar (idempotent) und rückgängig machbar.

**Non-Goals:**
- Keine generische Mapping-Oberfläche für beliebige Rechnungs-CSVs. Das Format ist fest auf den Clubdesk-Export ausgelegt, aber hinter einer Schnittstelle.
- Keine Aktualisierung bereits importierter Rechnungen aus einem neueren Export (z. B. inzwischen in Clubdesk bezahlt). Dafür gibt es Rückgängig und Neuimport.
- Keine Anlage von Mitgliedern aus dem Rechnungsexport.

## Decisions

### 1. Importierte Rechnungen als `ISSUED` mit Herkunft statt eigener Tabelle
Neue Spalten in `invoice`: `source text NOT NULL DEFAULT 'CLUBNESH' CHECK (source IN ('CLUBNESH','CLUBDESK'))`, `import_id uuid` (FK auf `invoice_import`, `ON DELETE CASCADE`), `external_id text` (Clubdesk-`[Id]` des Empfängers, nur zur Anzeige und Nachverfolgung).
- Alternative: eigene Tabelle `legacy_invoice`. Verworfen, weil dann Zahlungsabgleich, offene Posten, Erinnerungen und Übersicht doppelt implementiert werden müssten.
- Nummer und Referenz werden 1:1 übernommen (Referenz normalisiert wie bei Zahlungen: ohne Leerzeichen). Die bestehenden Unique-Indizes verhindern Kollisionen mit ClubNesh-Rechnungen; die ClubNesh-Kennziffer `7` in eigenen Referenzen verhindert, dass ClubNesh je eine Clubdesk-Referenz neu erzeugt.
- `delivery_status` bleibt `NONE`. Die App zeigt bei `source = 'CLUBDESK'` "aus Clubdesk" statt des Versandstatus. Die Aktionen "Versenden" und "Erneut senden" sind für diese Rechnungen gesperrt (im Service, nicht nur in der App).
- `issued_at` = Rechnungsdatum (00:00 Europe/Zurich), `created_by` = importierender Benutzer.
- Empfänger: `recipient_kind = 'MEMBER'`, `recipient_member_id` per `external_id` im aktuellen Verein (RLS sorgt für die Trennung). Bei Treffer zusätzlich `invoice_member`, damit ein späterer ClubNesh-Lauf mit gleichem Titel das Mitglied nicht doppelt verrechnet. Der Adress-Snapshot kommt immer aus der CSV (Stand der Rechnung, nicht der Stammdaten). `shipping` aus der Spalte `Versandart` (`E-Mail` → `EMAIL`, sonst `POST`).
- Eine Position `invoice_line` mit `kind = 'IMPORTED'`, Beschreibung = Betreff, Menge 1.
- Mahnstufe: `Mahnstatus` leer → 0. Ein nicht leerer Wert wird auf die Stufe 1 bzw. 2 abgebildet, wenn er mit "1" bzw. "2" beginnt, sonst 1. Ist die genaue Schreibweise bekannt, wird nur dieser Parser angepasst.

### 2. Bereits bezahlter Betrag als Übernahmezahlung
Für `Betrag − Offener Betrag > 0` wird eine `payment` mit `source = 'CLUBDESK_IMPORT'`, `kind = PAYMENT`, `booking_date` = `Geändert am` (Datumsteil) bzw. Rechnungsdatum, `import_id = NULL` und `invoice_import_id` angelegt und vollständig der Rechnung zugeordnet (`payment_allocation`). `dedup_key` = `clubdesk:<Nummer>`.
- Alternative: Spalte `paid_before_import` auf der Rechnung und Anpassung der View. Verworfen, weil Zahlungsstatus, Erinnerungen und Exporte dann zwei Quellen kennen müssten. So bleibt `invoice_payment_state` unverändert.
- Übernahmezahlungen haben keine Referenz und sind vollständig zugeordnet, deshalb fallen sie nicht unter "zu prüfen". Die Zahlungsliste filtert sie standardmässig aus und zeigt sie mit Filter "aus Clubdesk".
- Migration: CHECK von `payment.source` um `CLUBDESK_IMPORT` erweitern, neue Spalte `payment.invoice_import_id` (FK, `ON DELETE CASCADE`).

### 3. Pipeline: Parsen → Vorschau → Bestätigen, analog zum Mitgliederimport
- Tabelle `invoice_import` (Verein, Dateiname, Hash der Datei, Konto, Benutzer, Zeitpunkt, Status `PREVIEW`/`DONE`/`UNDONE`, Anzahlen, Summe offen). Der Upload speichert die geparsten Zeilen nicht dauerhaft: Die Vorschau wird beim Bestätigen aus der hochgeladenen Datei neu berechnet (Datei wird bis zur Bestätigung, max. 24 h, in `invoice_import.content bytea` gehalten und danach geleert). Grund: Die Datei enthält Personendaten, die nach dem Import nicht liegen bleiben sollen.
- Endpunkte (`@PreAuthorize("hasAnyRole('ADMIN','TREASURER')")`): `POST /api/invoice-imports` (Multipart, Konto-ID), `GET /api/invoice-imports/{id}/preview`, `POST /api/invoice-imports/{id}/confirm`, `GET /api/invoice-imports`, `POST /api/invoice-imports/{id}/undo`, `DELETE /api/invoice-imports/{id}` (Vorschau verwerfen).
- `InvoiceImportParser`-Schnittstelle mit Implementierung `ClubdeskInvoiceCsvParser`. Spalten werden per Index aus der Kopfzeile aufgelöst; bei doppeltem Namen zählt das erste Vorkommen für `Status` (Rechnungsstatus). Codierung und Trennzeichen werden mit derselben Erkennung wie beim Mitgliederimport bestimmt (gemeinsame Hilfsklasse, falls noch nicht vorhanden). Erkennung "Mitgliederexport statt Rechnungsexport": Pflichtspalten `Nummer`, `Rechnungsdatum`, `Betrag`, `Referenznummer`, `Offener Betrag` fehlen, aber `[Gruppen]` ist vorhanden.
- Zeilenklassifizierung: `NEW`, `ALREADY_IMPORTED` (Nummer und Referenz gehören zur selben bestehenden Rechnung), `CONFLICT` (nur eines davon existiert oder gehört zu einer anderen Rechnung), `SKIPPED` (Status Entwurf/unbekannt), `ERROR` (Datum, Betrag, Nummer, Prüfziffer). Zusätzliches Flag `NO_MEMBER`.
- Prüfziffer: Modulo 10 rekursiv wie in `PaymentReferences`, für 27-stellige Referenzen. `RF`-Referenzen werden nach ISO 11649 geprüft. Kontoprüfung: QR-Referenz erfordert QR-IBAN (IID 30000–31999), sonst Abbruch vor der Vorschau.
- Bestätigen läuft in einer Transaktion: Rechnungen, Positionen, `invoice_member`, Übernahmezahlungen, Allokationen, danach Nummernkreis, Audit-Eintrag.

### 4. Nummernkreis anheben
Neue Methode `Counters.raiseTo(name, highestImported)`: sperrt die Zeile (`FOR UPDATE`), setzt `highest_issued = greatest(coalesce(highest_issued,0), n)` und `next_value = greatest(next_value, n + 1)`. Damit lehnt `setNext` später automatisch Werte ≤ höchster importierter Nummer ab.
- Alternative: Nur `next_value` setzen. Verworfen, weil der Admin die Nummer danach wieder unter die importierten Nummern setzen könnte; die Freigabe würde dann am Unique-Index scheitern.
- Undo senkt den Nummernkreis nicht (Nummern dürfen Lücken haben, aber nie doppelt vergeben werden).

### 5. Abgleich und Prüfgründe
Am Abgleich ändert sich nichts: Die Referenz der importierten Rechnung steht in `invoice.reference`, `allocateByReference` findet sie. Anpassungen:
- Kommentar und App-Text von `FOREIGN_REFERENCE` lauten neutral "Referenz unbekannt" (nicht mehr "alte Clubdesk-Rechnung").
- Zahlungen, die vor dem Rechnungsimport mit Clubdesk-Referenz eingegangen sind und unter "zu prüfen" stehen, werden beim Bestätigen des Imports erneut per Referenz zugeordnet (`allocateByReference` für alle nicht zugeordneten Zahlungen mit passender Referenz). Damit ist die Reihenfolge der Importe egal.

### 6. Rückgängig
Erlaubt, wenn für keine Rechnung des Imports eine Allokation mit `payment.source <> 'CLUBDESK_IMPORT'` existiert und `reminder_level = 0` bzw. keine Erinnerung versendet wurde. Dann `DELETE FROM invoice WHERE import_id = ?` (Positionen, `invoice_member` per Cascade) und `DELETE FROM payment WHERE invoice_import_id = ?`. Status `UNDONE`, Protokoll bleibt. Erneuter Import derselben Datei ist danach möglich, weil die Duplikatprüfung auf bestehenden Rechnungen beruht, nicht auf dem Datei-Hash.

### 7. App
Unter Finanzen → Rechnungen eine Aktion "Aus Clubdesk importieren" (`src/app/(app)/finance/invoices/import.tsx`, Feature in `src/features/billing/InvoiceImportScreen.tsx`), Aufbau wie `features/payments/ImportScreen.tsx`: Datei wählen, Konto wählen, Vorschau mit Zählern und Tabelle (Filter nach Klasse), Bestätigen, danach Protokoll mit Rückgängig. `InvoiceList` und `InvoiceDetail` zeigen ein Badge "aus Clubdesk" und "ohne Mitglied".

### 8. Testdaten
Die Beispieldatei bleibt in `openspec/inputDocs/` (gitignored) und wird nie als Fixture verwendet. Der bestehende Fixture-Generator bekommt einen Clubdesk-Rechnungsexport mit identischer Kopfzeile (58 Spalten, doppelte `Status`-Spalte), synthetischen Namen, gültigen QR-Referenzen mit Testpräfix und je einem Beispiel pro Status, Teilzahlung, Firma ohne Vorname, Zeile ohne Land, PLZ mit Leerzeichen und unbekannter `[Id]`.

## Risks / Trade-offs

- [Clubdesk-Werte für "Bezahlt", "Storniert", "Entwurf" oder `Mahnstatus` weichen von den Annahmen ab] → Unbekannte Status werden übersprungen und in der Vorschau sichtbar gemeldet, nichts wird stillschweigend falsch importiert. Die Abbildung liegt an einer Stelle im Parser.
- [Rechnung in beiden Systemen bezahlt, weil Clubdesk nach dem Export weiterläuft] → Migrationsplan: Export erst nach dem letzten Zahlungsabgleich in Clubdesk, danach keine Zahlungen mehr in Clubdesk erfassen. Doppelt eingehende Zahlungen landen als `ALREADY_PAID` unter "zu prüfen".
- [Snapshot-Adresse ist veraltet] → Bewusst so: Eine gestellte Rechnung ändert sich nicht. Erinnerungen gehen an den Snapshot, wie bei eigenen Rechnungen.
- [Kontoinhaber der importierten Rechnung weicht vom Clubdesk-Original ab, falls das Konto in ClubNesh anders erfasst ist] → Die Vorschau zeigt das gewählte Konto mit Kontoinhaber an; das PDF ist ein Neudruck, nicht das Original.
- [Personendaten der hochgeladenen Datei bleiben liegen] → `content` wird nach Bestätigen, Verwerfen oder spätestens 24 h gelöscht (geplanter Job).

## Migration Plan

1. Deploy mit Flyway-Migration (`V18__invoice_import.sql`: `invoice_import`, neue Spalten in `invoice` und `payment`, erweiterte CHECKs, RLS-Policies wie bei den übrigen Tabellen).
2. Pilot: Mitgliederexport aus Clubdesk importieren (falls nicht schon geschehen), danach in Clubdesk den letzten Zahlungsabgleich machen und den Rechnungsexport erstellen.
3. Rechnungsexport importieren, Vorschau mit der Clubdesk-Liste der offenen Posten vergleichen (Anzahl und Summe), bestätigen.
4. Ab jetzt Kontoauszüge nur noch in ClubNesh importieren; Clubdesk-Rechnungsteil nicht mehr verwenden.
5. Rollback: Import rückgängig machen (solange keine Bankzahlung zugeordnet ist). Die Migration selbst ist additiv; ein Rückbau ist nicht nötig.

## Open Questions

- Genaue Clubdesk-Schreibweise der Status "Bezahlt", "Storniert", "Entwurf" und der Werte von `Mahnstatus`. Klärung mit einem Export, der auch bezahlte und gemahnte Rechnungen enthält. Betrifft nur die Abbildungstabelle im Parser.
