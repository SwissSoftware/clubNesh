# Proposal

## Why

Beim Wechsel von Clubdesk zu ClubNesh sind noch Rechnungen offen, z. B. Trainerbekleidung, Mitgliederbeiträge und Sponsoring. Bisher sieht der Plan vor, diese Rechnungen in Clubdesk zu Ende abzuwickeln (Design von `add-club-core-attendance-billing`, Migrationsschritt 5). Damit laufen beide Systeme parallel, offene Posten und Zahlungseingänge liegen an zwei Orten, und Zahlungen mit Clubdesk-Referenz landen in ClubNesh unter "zu prüfen". Für einen nahtlosen Übergang soll der Kassier den Rechnungsexport aus Clubdesk in ClubNesh importieren und danach nur noch mit ClubNesh arbeiten.

## What Changes

- Neuer Import für den Clubdesk-Rechnungsexport (CSV, 58 Spalten, analysiert am Beispiel `openspec/inputDocs/exportClubDesk.csv`) mit Vorschau vor dem Schreiben, Importprotokoll und Rückgängig.
- Importierte Rechnungen werden zu freigegebenen ClubNesh-Rechnungen. Sie behalten Clubdesk-Rechnungsnr, Rechnungsdatum, Fälligkeit, Titel, Betrag und **QR-Referenz**. Sie sind als "aus Clubdesk" gekennzeichnet.
- Die Rechnungen werden über die Clubdesk-ID (`[Id]`) dem Mitglied zugeordnet, das zuvor aus dem Clubdesk-Mitgliederexport importiert wurde. Ohne passendes Mitglied wird die Rechnung mit dem Empfänger-Snapshot aus der CSV importiert und markiert.
- Bereits bezahlte Beträge (`Betrag` minus `Offener Betrag`) werden als Übernahmezahlung aus Clubdesk erfasst. Damit stimmen offener Betrag und Zahlungsstatus nach dem Import.
- Zahlungen, die später mit einer Clubdesk-Referenz eingehen (camt, Bank-CSV), werden automatisch der importierten Rechnung zugeordnet. Bisher kamen sie in die Liste "zu prüfen".
- Importierte Rechnungen erscheinen in den offenen Posten, der Rechnungsübersicht und bei den Zahlungserinnerungen. Sie können storniert und als PDF erzeugt werden.
- Der Nummernkreis wird nach dem Import mindestens auf die höchste importierte Nummer plus 1 gesetzt, damit keine Nummer doppelt vergeben wird.
- Ein erneuter Import derselben Datei legt keine Duplikate an.

**Nicht Teil dieses Changes:** Import aus anderen Systemen als Clubdesk, Übernahme des Clubdesk-Mahnverlaufs über die Mahnstufe hinaus, Übernahme der Clubdesk-Zahlungsbuchungen im Detail (nur die Summe als Übernahmezahlung), Anlegen neuer Mitglieder aus dem Rechnungsexport.

## Capabilities

### New Capabilities
- `invoice-import`: Import von Rechnungen aus einem Fremdsystem (zuerst Clubdesk-CSV): Erkennung und Prüfung der Datei, Vorschau, Zuordnung zu Mitgliedern, Übernahme von Nummer, Referenz und bereits bezahltem Betrag, Duplikatschutz, Importprotokoll mit Rückgängig sowie die Weiterverarbeitung importierter Rechnungen (Zahlungszuordnung per Referenz, offene Posten, Erinnerungen, Nummernkreis).

### Modified Capabilities
- Keine in `openspec/specs/`. Die betroffenen Anforderungen zu Zahlungsabgleich und Nummernkreis (`payment-reconciliation`, `club-tenancy`) gibt es bisher nur im noch nicht archivierten Change `add-club-core-attendance-billing`. Die neue Spec `invoice-import` legt das Verhalten für importierte Rechnungen fest. Die Stelle in `add-club-core-attendance-billing`, die Clubdesk-Referenzen nach "zu prüfen" schickt, wird in den Tasks angepasst, damit beide Changes übereinstimmen.

## Impact

- **Backend:** neues Paket bzw. neue Klassen im Bereich `ch.clubnesh.billing` (Parser für den Clubdesk-Rechnungsexport, Import-Service, Controller unter `/api/invoice-imports`), Flyway-Migration für `invoice_import`, die Herkunft der Rechnung (`source`, `import_id`, `external_id`) und die Zahlungsart der Übernahmezahlung. Angepasst werden `PaymentService` (Status/Begründung "zu prüfen"), die Rechnungsübersicht und der Nummernkreis (`Counters`).
- **App (`app-expo/`):** neuer Importbildschirm unter Finanzen → Rechnungen mit Vorschau und Protokoll. Kennzeichnung "aus Clubdesk" in Rechnungsliste und -detail.
- **Daten/Datenschutz:** Die Beispieldatei enthält echte Personendaten. Tests verwenden einen synthetischen Generator mit derselben Struktur.
- **Abhängigkeit:** baut auf `add-club-core-attendance-billing` auf (Rechnungen, Zahlungen, Mitgliederimport mit `external_id`).
