# Design

## Context

ClubNesh wird ohne bestehenden Code neu aufgebaut (siehe proposal.md, Abschnitt "Why"). Als Vorlage dient PayNesh (`../paynesh`): Java 25, Spring Boot 4.1 mit Spring JDBC (ohne JPA), Flyway, PostgreSQL, Testcontainers, OpenPDF und springdoc. Anders als PayNesh (Flutter) wird die App mit React Native und Expo gebaut. Betrieben wird beides mit Docker Compose und Caddy. Beim Hosting gibt es einen bewussten Unterschied: PayNesh betreibt pro Betrieb ein eigenes Backend und eine eigene Datenbank. ClubNesh verwendet **eine gemeinsame Instanz für alle Vereine**. Das ist eine Entscheidung des Produktinhabers, weil viele kleine Vereine mit geringer Last günstig betrieben werden sollen.

Rahmenbedingungen: Es werden Personendaten von Minderjährigen verarbeitet (revDSG), deshalb muss das Hosting in der Schweiz liegen. Trainer erfassen in Turnhallen mit schlechtem Empfang. Die Rechnungen müssen dem Swiss Payment Standard (QR-Rechnung) entsprechen.

Beobachtungen aus den echten Unterlagen des Pilotvereins (`openspec/inputDocs/`, ausgewertet am 18.12.2026, nur Struktur und Anzahlen):
- **Clubdesk-Export:** UTF-8, Trennzeichen `,`, 45 Spalten, 147 Mitglieder. Gruppen stehen in einem Feld, die Funktion in Klammern. `Eintritt` ist überall leer. Erziehungsberechtigte (`Mama:`/`Tata:`) und Schuhgrösse stehen als "Schlüssel: Wert" in den Bemerkungen. 67 Minderjährige, davon nur 17 mit eigener E-Mail. 30 Adressen mit mehreren Mitgliedern, davon 4 mit gemischten Nachnamen. Es gibt Firmen bzw. Sponsoren und eine Zeile ohne Nachname.
- **Rechnung 1018:** eine A4-Seite mit QR-Zahlteil. Die Position ist die Gruppe. Konto ist eine QR-IBAN, als Kontoinhaber steht ein anderer Name als der Vereinsname. Die Referenz beginnt mit einem bankspezifischen Präfix.
- **Kontoauszüge:** Vereinskonto mit QR-Gutschriften (Referenz und teils "Rechnungsnr …" in der Mitteilung) und RaiseNow-Sammelauszahlungen. Ein zweites Konto erhält TWINT-Gutschriften ohne Referenz im Format `NACHNAME, VORNAME;+41…`. Teilzahlungen kommen vor (z. B. CHF 80 bzw. 60).
- **Importmenü von Clubdesk:** camt.053/054, Bank-CSV, PayPal-CSV, RaiseNow/TWINT-CSV, Text-CSV und Importprotokolle.

## Goals / Non-Goals

**Goals:**
- Die Datentrennung zwischen Vereinen wird von der Datenbank erzwungen und nicht nur von der Anwendung, damit ein vergessener Filter kein Datenleck verursacht.
- Code-Struktur, Tooling und Betrieb bleiben so nah an PayNesh, dass Wissen und Bausteine (Build, CI, PDF, Backup) direkt übertragbar sind.
- Die Anwesenheitserfassung am Handy dauert für eine Gruppe von 20 Kindern unter einer Minute.

**Non-Goals:**
- Kein Schema und keine Datenbank pro Verein, keine Subdomain pro Verein.
- Keine native Offline-Datenhaltung ausser der Warteschlange für Anwesenheiten.
- Keine Verarbeitung asynchroner E-Mail-Bounces (nur Fehler beim SMTP-Versand).
- Keine Mehrwertsteuer: Vereine sind in der Regel nicht MWST-pflichtig.

## Decisions

### 1. Stack und Repository-Layout wie PayNesh
`backend/` (Java 25, Spring Boot 4.1, Maven Wrapper, Spring JDBC, Flyway, Spring Security, Spring Mail, OpenPDF, springdoc), `app-expo/` (React Native mit Expo und TypeScript, Web zuerst; Expo Router für die Navigation, i18next mit Deutsch als Vorlage), `deploy/` (Compose, Caddy, Backup) und `docs/`. Das frühere Flutter-Grundgerüst in `app/` bleibt im Repository, wird aber nicht weiterentwickelt und nicht in CI geprüft. Das Package ist `ch.clubnesh` und ist nach Fachbereichen gegliedert: `club`, `auth`, `member`, `group`, `training`, `attendance`, `billing`, `payment`, `audit`, `common`.
- *Warum:* Der Produktinhaber kennt diesen Stack, PayNesh läuft bereits darauf, und CI, Lint und OpenAPI-Test lassen sich übernehmen.
- *Alternativen:* GraalVM Native Image (weniger RAM, aber aufwändigerer Build; bei nur einer Instanz unnötig). JPA/Hibernate mit `@TenantId` (in PayNesh nicht eingesetzt, und die Isolation käme ohnehin aus RLS). Flutter wie bei PayNesh (eingespielt; der Produktinhaber hat sich aber für React Native mit Expo entschieden, das Grundgerüst liegt noch in `app/`). Angular/React mit Capacitor (gutes Web, aber kein natives UI am Handy).

### 2. Mandantentrennung: gemeinsames Schema, `club_id` und PostgreSQL Row-Level Security
- Jede vereinsbezogene Tabelle hat `club_id uuid not null` und eine Policy `USING (club_id = current_setting('app.club_id', true)::uuid)` mit `WITH CHECK` sowie `ENABLE` und `FORCE ROW LEVEL SECURITY`.
- Es gibt zwei Datenbankrollen. `clubnesh_owner` führt die Flyway-Migrationen aus und besitzt die Tabellen. `clubnesh_app` wird zur Laufzeit verwendet, hat nur DML-Rechte und kein `BYPASSRLS`. Für Plattformbetreiber-Aktionen (Verein anlegen oder löschen, Login vor der Vereinswahl) gibt es eine dritte Rolle `clubnesh_platform` mit eigenem `DataSource`. Sie hat Zugriff nur auf die Tabellen `club`, `app_user`, `user_club_role` und `session` sowie auf die Löschfunktion.
- Der Vereinskontext wird pro Transaktion mit `SET LOCAL app.club_id = ?` gesetzt, und zwar durch einen `TenantContext`, der beim Start jeder Spring-Transaktion greift. Ohne Kontext ist die Einstellung leer, und Abfragen liefern dann keine Zeilen. Weil `SET LOCAL` mit dem Ende der Transaktion verfällt, kann der Kontext nicht über den Connection-Pool an eine andere Anfrage weitergegeben werden.
- Fremdschlüssel zwischen Vereinstabellen sind zusammengesetzt (`(club_id, member_id)`). Dadurch kann ein Datensatz nicht auf einen Datensatz eines anderen Vereins zeigen.
- Ein Test liest den Postgres-Katalog und schlägt fehl, wenn eine Tabelle mit `club_id` ohne `FORCE RLS` oder ohne Policy existiert. Ein zweiter Test legt zwei Vereine an und prüft für jeden Endpunkt, dass der Zugriff auf Daten des anderen Vereins mit 404 beantwortet wird.
- *Warum:* So gibt es nur einmal Aufwand für die Infrastruktur. Danach schützt die Datenbank jede neue Abfrage automatisch.
- *Alternativen:* Ein Schema pro Verein (Migrationen dauern mit jedem Verein länger, Pools sind komplex). Instanz pro Verein wie bei PayNesh (etwa 300–500 MB RAM pro Verein). Nur Filter in der Anwendung (ein vergessenes `WHERE` reicht für ein Leck).

### 3. Authentifizierung: opake Session-Tokens, Vereinswahl per Header
- Login mit E-Mail und Passwort. Passwörter werden mit Argon2id gehasht (Spring Security `Argon2PasswordEncoder`, Bouncy Castle ist schon aus PayNesh bekannt).
- Nach dem Login erhält der Client ein zufälliges 256-Bit-Token. In der Tabelle `session` ist nur sein SHA-256-Hash gespeichert. Das Token läuft nach 30 Tagen Inaktivität ab und kann widerrufen werden. Das Web speichert es in `sessionStorage`, die mobile App in `expo-secure-store`.
- Den aktiven Verein sendet der Client im Header `X-Club-Id`. Der Server prüft bei jeder Anfrage, ob der Benutzer in diesem Verein eine Rolle hat, setzt danach `app.club_id` und lädt die Rollen als Authorities.
- Einladungs- und Reset-Tokens sind ebenfalls gehasht, nur einmal verwendbar und 24 Stunden gültig. Fehlversuche beim Login werden in der Datenbank gezählt (pro E-Mail und Zeitfenster).
- *Alternativen:* JWT (kann nicht sofort widerrufen werden, ein Rollenentzug wirkt erst beim Ablauf) und ein externer IdP wie Keycloak (ein zusätzlicher Dienst im Betrieb, für das MVP zu schwer).

### 4. Berechtigungen im Service-Layer
Rollen werden mit `@PreAuthorize` geprüft (`ADMIN`, `TREASURER`, `TRAINER`). Den Gruppenbezug für Trainer prüft eine zentrale Methode `GroupAccess.requireTrainerOf(groupId)`, die jeder Gruppen-, Trainings- und Anwesenheitsendpunkt aufruft. Für Trainer gibt es ein eigenes DTO `MemberForTrainer` ohne Adresse und Rechnungsdaten. So kann die Datenschutzgrenze nicht durch eine Ausblendung im Frontend umgangen werden.

### 5. Trainingsplan: Serien werden zu Trainings materialisiert
Eine `training_series` mit Wochentag, Zeit, Ort und Gültigkeitszeitraum erzeugt konkrete Zeilen in `training` (höchstens bis Serienende und maximal 12 Monate im Voraus). Ein nächtlicher Job verlängert die Serien. Wird eine Serie geändert, werden nur künftige Trainings ohne Anwesenheit neu erzeugt. Ferien (`club_closure`) markieren betroffene Trainings ohne Anwesenheit als abgesagt.
- *Warum:* Anwesenheiten, Absagen und Einzeländerungen brauchen eine stabile Trainings-ID. Auswertungen bleiben einfache SQL-Abfragen.
- *Alternative:* Trainings zur Laufzeit aus einer RRULE berechnen und nur die Ausnahmen speichern. Das ist bei Änderungen der Serie fehleranfällig.

### 6. Anwesenheit: idempotentes Upsert mit Client-Zeitstempel und Warteschlange in der App
- `PUT /api/trainings/{id}/attendance/{memberId}` mit `{status, recordedAt}` ist idempotent. Der Server übernimmt einen Eintrag nur, wenn `recordedAt` neuer ist als der gespeicherte Wert (last write wins). Jede Änderung landet zusätzlich in `attendance_history` (Benutzer, Zeitpunkt, alter und neuer Status).
- Ein Bulk-Endpunkt für "alle anwesend" schreibt alle Einträge in einer Transaktion.
- Die App schreibt jede Änderung zuerst in eine lokale Warteschlange (`@react-native-async-storage/async-storage`, im Web auf `localStorage` abgebildet), zeigt den Status "nicht übertragen" an und überträgt die Einträge bei Verbindung der Reihe nach mit Wiederholung und Backoff.
- Die 14-Tage-Grenze für Trainer prüft der Server anhand des Trainingsdatums, nicht anhand von `recordedAt`. So lässt sie sich nicht durch ein manipuliertes Gerätedatum umgehen.
- *Alternative:* Volle Offline-Synchronisation mit einer lokalen Datenbank (z. B. drift). Für die Anforderung zu aufwändig.

### 7. Rechnungen: Entwurf, Freigabe mit Snapshot, PDF bei Bedarf erzeugt
- Eine `invoice` hat die Status `DRAFT`, `ISSUED` und `CANCELLED`. Den Zahlungsstatus (offen, teilbezahlt, bezahlt, überfällig) berechnet eine View aus der Summe der Zuordnungen in `payment_allocation` und der Fälligkeit.
- Bei der Freigabe wird die Rechnungsnr aus `club_counter` vergeben (`SELECT … FOR UPDATE`, lückenlos pro Verein). Ausserdem werden Empfängeradresse, Vereinsadresse, Konto und Positionen als Snapshot in der Rechnung eingefroren. Spätere Änderungen an den Stammdaten verändern eine freigegebene Rechnung damit nicht.
- Die Nummer startet beim eingestellten Wert (z. B. 1100, um Clubdesk fortzuführen). Die Einstellung lässt nur Werte über der höchsten vergebenen Nummer zu.
- Zahlungsreferenz bei QR-IBAN: Sie setzt sich zusammen aus dem Präfix des Kontos (Kunden-ID der Bank; die Clubdesk-Referenzen des Vereins beginnen alle mit demselben Präfix), der ClubNesh-Kennziffer `7`, der Rechnungsnr mit führenden Nullen und der Prüfziffer (Modulo 10 rekursiv), insgesamt 27 Ziffern. Die Kennziffer unterscheidet ClubNesh-Referenzen von Clubdesk-Referenzen mit gleichem Präfix. Bei IBAN wird eine Creditor Reference (`RF` und Modulo 97) verwendet. Die Referenz ist pro Verein eindeutig (Unique-Index).
- PDF im Layout von Clubdesk-Rechnung 1018 (A4, eine Seite): Logo und Vereinsname oben rechts, kleine Absenderzeile und Empfängeradresse links für C5-Fensterkuverts, Infoblock rechts (Rechnungsnr, Datum, Zahlbar bis), Titel fett, Einleitung, Tabelle Pos/Beschreibung/Menge/Einzelpreis/Preis (CHF), Total, Grussformel. OpenPDF erzeugt den Rechnungsteil, `net.codecrete.qrbill:qrbill-generator` (MIT-Lizenz, validiert nach SIX-Spezifikation) zeichnet Empfangsschein und Zahlteil unten auf dieselbe Seite. Die zusätzlichen Informationen lauten "Rechnungsnr: <Nr>" und der Titel. Als Zahlungsempfänger erscheint der Kontoinhaber des Kontos, nicht der Vereinsname. Die PDFs werden bei Bedarf deterministisch aus dem Snapshot erzeugt und nicht gespeichert.
- Rechnungsempfänger: der Empfänger des Haushalts, der erste Erziehungsberechtigte oder das Mitglied selbst. Ein Kind ohne Erziehungsberechtigten bekommt die Zeile "An die Eltern von …" (siehe Spec `membership-billing`).
- "Freigeben und versenden" ist ein Hintergrundjob: Er vergibt die Nummern in einer Transaktion und legt danach die Mails in die Outbox. Die Oberfläche zeigt den Fortschritt an.
- *Alternativen:* Den Zahlteil selbst zeichnen (Risiko von Abweichungen von der Spezifikation). PDFs speichern (mehr Speicher und Backup, kein Mehrwert, weil der Snapshot reicht).

### 8. E-Mail-Versand über eine Outbox
Rechnungen, Erinnerungen, Einladungen und Resets schreiben einen Eintrag in `mail_outbox`. Ein Scheduler versendet ihn per SMTP (Spring Mail, Schweizer Anbieter wie Infomaniak) mit Ratenbegrenzung und bis zu 3 Wiederholungen. Der Versandstatus wird auf die Rechnung zurückgeschrieben. Absender ist `noreply@clubnesh.ch` (SPF, DKIM und DMARC auf `clubnesh.ch`), `Reply-To` ist die Kontaktadresse des Vereins. Die SMTP-Zugangsdaten kommen wie bei PayNesh aus `CLUBNESH_SMTP_HOST`, `_PORT` (587, STARTTLS), `_USER`, `_PASSWORD` und `_FROM`.
- *Warum:* Ein Lauf mit 150 E-Mails blockiert keine HTTP-Anfrage. Nach einem Neustart geht nichts verloren und nichts wird doppelt versendet.

### 9. Zahlungsimport: ein Adapter pro Format, eine gemeinsame Pipeline
- Die Schnittstelle `PaymentFileParser` liefert eine Liste `ParsedCredit` (Konto-IBAN oder gewähltes Konto, Datum, Betrag, Gebühr, Referenz, Auftraggeber, Telefon, E-Mail, Mitteilung, externe ID). Es gibt vier Adapter:
  - **camt.053/054:** ein namespace-unabhängiger StAX-Parser für die Versionen `.001.04` bis `.001.08`, nur `CdtDbtInd=CRDT`. Das Konto wird über `Acct/Id/IBAN` erkannt, die externe ID ist `AcctSvcrRef`.
  - **Bank-CSV:** Das Mapping wird pro Konto in `csv_import_profile` gespeichert (Spalten, Datumsformat, Trennzeichen, Tausendertrennzeichen `'`). Eine QR-Referenz wird per Regex `\b\d{27}\b` mit Prüfziffer aus dem Freitext gelesen. TWINT-Texte der Form `NACHNAME, VORNAME;+41…` werden in Name und Telefon zerlegt.
  - **RaiseNow-CSV** und **PayPal-CSV:** feste Profile mit den Spaltennamen der Anbieter. Bei PayPal werden nur `Status=Abgeschlossen`, Typ Zahlungseingang und Währung CHF übernommen; Brutto und Gebühr werden getrennt gespeichert.
- Danach durchlaufen alle Formate dieselbe Pipeline: Duplikatprüfung (Unique-Index pro Verein auf der externen ID oder einem Hash), automatische Zuordnung per Referenz, Vorschläge und das Schreiben von `payment_import` (Protokoll). Gutschriften, deren Auftraggeber oder Text "RaiseNow" enthält, werden als Sammelauszahlung markiert.
- Rückgängig: Alle Zahlungen tragen die `import_id`. Ein Undo löscht die Zahlungen und Zuordnungen dieses Imports in einer Transaktion und berechnet die Rechnungsstatus neu (diese folgen ohnehin aus einer View).
- Vorschläge: Punktzahl aus Telefonnummer, normalisiert auf E.164 (+3), Namensähnlichkeit mit `pg_trgm` gegenüber Mitglied, Haushaltsmitgliedern und Erziehungsberechtigten (+2), Betrag gleich offenem Betrag (+1) oder Teilbetrag (+0,5).
- *Alternativen:* Ein generischer CSV-Assistent für alle CSV-Formate. Für RaiseNow und PayPal verworfen, weil deren Exporte immer gleich aufgebaut sind und feste Profile dem Kassier Arbeit sparen.

### 10. Audit-Log und Datenexport
`audit_event` (club_id, user_id, action, target, timestamp, details als JSON) wird im selben Service-Aufruf geschrieben wie die Aktion. Der Datenexport läuft als Hintergrundjob, schreibt eine ZIP-Datei in ein temporäres Verzeichnis und stellt einen Download-Link bereit, der 24 Stunden gültig ist. Eine Vereinslöschung läuft über die Rolle `clubnesh_platform` mit einem `DELETE` auf `club` und `ON DELETE CASCADE` über die zusammengesetzten Fremdschlüssel.

### 11. Beitragsberechnung als reine Funktion
`FeeCalculator.calculate(stichtag, gruppenAuswahl, mitglieder, haushalte, regeln)` liefert eine Liste `FeeAssignment` (Empfänger, Mitglieder, Positionen, Regel, Hinweise). Sie greift nicht auf die Datenbank zu und ist deterministisch. Die Vorschau und der Rechnungslauf rufen dieselbe Funktion auf, sodass beide immer das gleiche Ergebnis haben. Ablauf pro Haushalt bzw. Einzelmitglied:
1. Beitragspflichtige Mitglieder bestimmen: Sie sind in mindestens einer ausgewählten Gruppe mit Beitrag, oder sie haben dort eine Funktion mit Funktionsbeitrag.
2. In Kinder (Alter ≤ Kindergrenze am Stichtag), Erwachsene (≥ Erwachsenengrenze) und übrige einteilen. Wer kein Geburtsdatum hat, wird zu "zu prüfen".
3. Gibt es mindestens ein Kind und mindestens einen Erwachsenen, gilt das Paket mit der grössten Erwachsenenzahl, die noch passt. Abgedeckt werden alle Kinder und so viele Erwachsene wie das Paket vorsieht, wobei Leiter zuerst abgedeckt werden, damit ihr Rabatt greift. Pro abgedecktem Leiter kommt eine Rabattposition dazu.
4. Alle übrigen beitragspflichtigen Mitglieder erhalten Einzelbeiträge: jeden Funktionsbeitrag einmal pro Mitglied. Hat das Mitglied eine Leiterfunktion mit Funktionsbeitrag, fallen keine Gruppenbeiträge an, auch nicht in Gruppen, in denen es ohne Funktion tanzt (Leiter zahlen nur den Leiterbeitrag). Sonst kommen die Gruppenbeiträge der Gruppen dazu, in denen es keine Funktion mit Beitrag hat. Kinder ohne Erwachsenen im Paket bekommen je eine eigene Rechnung.

Die Grenzwerte (Kinder bis 16, Erwachsene ab 18, Leiterrabatt CHF 100) sind Vereinseinstellungen. Die Tests decken alle Szenarien der Spec `membership-fees` ab und zusätzlich einen anonymisierten Datensatz mit der Struktur des echten Exports. Erwartet werden dort 11 × Paket 1, 7 × Paket 2 und 34 Einzelrechnungen für Kinder. Diese Zahlen stammen aus der Analyse des Exports vom 18.12.2026.

### 12. Haushalte: gespeichert, automatisch nachgeführt, manuelle Entscheidungen haben Vorrang
`household` und `household_member` sind gespeichert, damit die Rechnungen stabil bleiben und manuelle Korrekturen bestehen bleiben. Der Erkennungsschlüssel ist die normalisierte Strasse (Kleinbuchstaben, ohne Satzzeichen, `str.` wird zu `strasse`, Umlaute vereinheitlicht) zusammen mit der PLZ. Gleicher Schlüssel und gleicher Nachname werden automatisch zusammengefasst, gleicher Schlüssel mit anderem Nachnamen ergibt einen `household_suggestion`. Manuelle Trennungen werden als `household_exclusion(member_a, member_b)` gespeichert und bei jeder Erkennung respektiert. Die Erkennung läuft nach jedem Import und jeder Adressänderung. Als Rechnungsempfänger gilt standardmässig der älteste Erwachsene mit E-Mail.

### 13. Mitglieder-Import/Export über Profile
`member_import_profile` beschreibt die Zuordnung von Spalten zu Feldern und von Bemerkungsschlüsseln zu Feldern. Mitgeliefert werden zwei Profile: **Clubdesk** (45 Spalten des Exports, `[Gruppen]` mit dem Parser `Name (Funktion)`; Klammern in Funktionen wie `Präsident(in)` bleiben erhalten; `[Id]` dient als externe ID; `Status` wird zu aktiv oder passiv) und **ClubNesh** (eigener Export). Der Export schreibt UTF-8 mit BOM (für Excel) und `,` als Trennzeichen. Die Spaltennamen sind Clubdesk-kompatibel, ergänzt um ClubNesh-Spalten (Mitgliedernummer, Haushalt, Zusatzfelder, Erziehungsberechtigte). Ein Rundreise-Test stellt sicher, dass Export und erneuter Import keine Änderungen ergeben. Felder des Clubdesk-Exports, die ClubNesh nicht braucht (`Benutzer-Id`, `E-Mail Verein`, `[Rolle]`, `Mitgliedsjahre`, `Alter`), werden beim Import ignoriert; `Jahrgang` und `Alter` werden aus dem Geburtsdatum berechnet.

### 14. Testdaten und echte Daten
Die Dateien in `openspec/inputDocs/` enthalten echte Personen- und Bankdaten. Sie kommen in `.gitignore` und werden nie als Test-Fixture verwendet. Ein Generator (`backend/src/test/.../fixtures`) erzeugt synthetische Dateien mit derselben Struktur: Clubdesk-CSV, camt.054 mit Präfix-Referenzen, Bank-CSV im Format des E-Bankings, RaiseNow- und PayPal-CSV.

### 15. Betrieb
`deploy/docker-compose.yml` enthält Caddy (HTTPS, liefert die Web-App aus, leitet `/api` an das Backend weiter), das Backend, PostgreSQL 17 und ein tägliches `pg_dump` mit Kopie auf einen Schweizer S3-kompatiblen Speicher (wie bei PayNesh). Domains wie bei PayNesh: Die App läuft unter `app.clubnesh.ch` für alle Vereine, ohne Subdomain pro Verein. `clubnesh.ch` und `www.clubnesh.ch` leiten auf die öffentliche Produktseite `https://www.clubnesh.com/` weiter. Diese Seite wird in einem späteren Change gebaut und separat auf dem Webhosting von Infomaniak betrieben. Bis dahin zeigt die Weiterleitung auf `app.clubnesh.ch`. DNS für beide Domains liegt bei Infomaniak. Die Konfiguration kommt aus Umgebungsvariablen mit Präfix `CLUBNESH_`.

## Risks / Trade-offs

- [RLS-Policy fehlt bei einer neuen Tabelle] → Ein Katalogtest in CI bricht den Build ab. Die Migrationsvorlage in `docs/` enthält die Policy.
- [Code läuft ohne Transaktion und damit ohne `app.club_id`] → Er sieht dann keine Daten (sicheres Verhalten). Repository-Methoden verlangen eine Transaktion (`Propagation.MANDATORY`).
- [Eine Instanz für alle Vereine: Ausfall oder fehlerhafte Migration trifft alle] → Migrationen werden in CI gegen eine Kopie realer Datenmengen getestet, vor jedem Deploy läuft ein Backup, und rückwärtskompatible Migrationen werden bevorzugt.
- [Ein Verein belastet die Instanz stark (z. B. ein grosser Import)] → Uploads sind begrenzt (10 MB), Rechnungsläufe und Exporte laufen als Hintergrundjobs mit begrenzter Parallelität.
- [Konflikt beim Offline-Erfassen durch zwei Trainer] → Last write wins anhand von `recordedAt`. Die Historie macht jede Änderung nachvollziehbar.
- [Zeitstempel eines Geräts mit falscher Uhr] → Der Server lehnt `recordedAt` ab, das mehr als 5 Minuten in der Zukunft liegt. Die Berechtigungsgrenzen hängen nur am Trainingsdatum.
- [QR-Rechnung von Banking-Apps nicht lesbar] → Eine geprüfte Bibliothek erzeugt den Zahlteil. Tests dekodieren den QR-Code und vergleichen ihn mit den Eingabedaten. Vor dem Go-live wird eine Rechnung manuell in zwei Banking-Apps getestet.
- [Clubdesk-CSV mit unerwarteter Codierung oder unerwartetem Format] → UTF-8 und Windows-1252 werden erkannt, das Trennzeichen `;` oder `,` wird automatisch bestimmt, und eine Vorschau erscheint vor jedem Schreibvorgang.
- [Haushaltserkennung falsch, z. B. Nachbarn mit gleichem Nachnamen im selben Mehrfamilienhaus oder getrennte Eltern] → Die Vorschau zeigt jedes Paket mit Mitgliedern. Manuelle Trennungen bleiben bestehen. Der erste Lauf wird vor der Freigabe vollständig kontrolliert.
- [Familienpakete falsch wegen fehlender Geburtsdaten (6 Tänzer:innen im Export)] → Die Fälle stehen in "zu prüfen" und werden vorsichtshalber einzeln berechnet. Freigeben ist möglich, aber die Vorschau warnt deutlich.
- [RaiseNow oder PayPal ändern das CSV-Format] → Die festen Profile prüfen beim Import die Pflichtspalten und melden fehlende Spalten verständlich. Ein neues Profil ist eine kleine Codeänderung.
- [Doppelte Zahlungen: RaiseNow-Einzelzahlungen und die Sammelauszahlung im Kontoauszug] → Die Sammelauszahlung wird erkannt und nie zugeordnet. Bleibt eine Sammelauszahlung ohne passenden RaiseNow-Import, erscheint sie in "zu prüfen".
- [Echte Personendaten gelangen ins Repository] → `openspec/inputDocs/` wird in `.gitignore` eingetragen, und die Tests verwenden nur synthetische Fixtures (Entscheidung 14).

## Migration Plan

1. Backend, App und Betrieb aufbauen. Der Plattformbetreiber legt den eigenen Verein an, mit Vereinskonto (QR-IBAN mit Referenz-Präfix), TWINT-Konto und nächster Rechnungsnr über der letzten Clubdesk-Nummer.
2. Den aktuellen Clubdesk-Export importieren: Mitglieder, Gruppen, Funktionen, Erziehungsberechtigte und Schuhgrösse aus den Bemerkungen. Danach die Haushaltsvorschläge bestätigen und fehlende Geburtsdaten ergänzen.
3. Gruppen- und Funktionsbeiträge sowie Familienpakete erfassen. Die Beitragsvorschau mit der letzten Clubdesk-Rechnungsrunde vergleichen.
4. Pilotphase: Die Trainer erfassen die Anwesenheit parallel zur alten App (2–4 Wochen). Danach wird die alte App gekündigt.
5. Den nächsten Hauptlauf und den Passivlauf in ClubNesh erstellen und per Knopfdruck versenden. Den Zahlungsabgleich mit camt und TWINT während des Laufs prüfen. Offene Clubdesk-Rechnungen werden mit dem Rechnungsimport aus dem Change `import-clubdesk-invoices` in ClubNesh übernommen (nach dem letzten Zahlungsabgleich in Clubdesk). Ihre Zahlungen werden danach per Referenz automatisch zugeordnet; nur Referenzen ohne Rechnung in ClubNesh landen unter "zu prüfen". Clubdesk bleibt bis zum Ersatz der Webseite in einem späteren Change bestehen.
6. Rollback: Bis Schritt 5 bleiben die alten Systeme unverändert in Betrieb. ClubNesh exportiert die Mitglieder im Clubdesk-kompatiblen Format, falls zurückgewechselt werden muss.

## Open Questions

- SMTP-Anbieter (voraussichtlich derselbe wie bei PayNesh): wird vor dem ersten Deploy festgelegt und betrifft nur die Konfiguration.
- Exakte Länge des Referenz-Präfixes der Bank: wird aus den Bankunterlagen zum QR-IBAN-Konto übernommen und betrifft nur einen Einstellungswert.
- Beispieldateien von RaiseNow (CSV), PayPal (CSV) und der Bank-CSV aus dem E-Banking: Sie werden vor der Umsetzung der Tasks 9.3–9.5 gebraucht, um die festen Profile abzugleichen. Sie betreffen nur die Spaltennamen.
