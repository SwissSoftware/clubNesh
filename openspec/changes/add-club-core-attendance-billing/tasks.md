# Tasks

## 1. Projektgerüst

- [x] 1.1 `openspec/inputDocs/` in `.gitignore` eintragen (echte Personen- und Bankdaten). Prüfen: `git status --ignored` zeigt den Ordner als ignoriert, und `git add -A --dry-run` enthält keine Datei daraus.
- [x] 1.2 `backend/` mit Spring Boot 4.1, Java 25 und Maven Wrapper anlegen (Abhängigkeiten wie PayNesh: webmvc, jdbc, flyway, security, validation, mail, openpdf, bcprov, springdoc, testcontainers-postgresql, dazu `net.codecrete.qrbill:qrbill-generator`). Prüfen: `./mvnw verify` läuft mit einem leeren Kontext-Test grün.
- [x] 1.3 `app-expo/` als Expo-Projekt (TypeScript, Expo Router, Web zuerst) mit `i18next`/`react-i18next` (Deutsch als Vorlage), `expo-secure-store`, `@react-native-async-storage/async-storage`, `expo-document-picker` und der API-Adresse aus `EXPO_PUBLIC_API_BASE_URL` anlegen. Das Flutter-Grundgerüst in `app/` bleibt unverändert liegen. Prüfen: `npm run lint`, `npx tsc --noEmit` und `npm test` laufen grün, und `npx expo start --web` zeigt eine leere Startseite.
- [x] 1.4 `deploy/docker-compose.dev.yml` mit PostgreSQL 17 (Extension `pg_trgm`), Mailpit und den Rollen `clubnesh_owner`, `clubnesh_app` und `clubnesh_platform` anlegen. Prüfen: `docker-compose -f deploy/docker-compose.dev.yml up -d`, danach gelingt `psql` mit allen drei Rollen, und die Oberfläche von Mailpit ist erreichbar.
- [x] 1.5 Generator für synthetische Fixtures in den Backend-Tests: Clubdesk-CSV (45 Spalten, Gruppen mit Funktionen, Bemerkungen "Mama:"/"Schuhgrösse:", Haushalte, Firmen, fehlende Geburtsdaten), camt.054 mit Präfix-Referenzen, Bank-CSV, RaiseNow-CSV und PayPal-CSV. Prüfen: Ein Test erzeugt alle Dateien, und deren Spaltenköpfe stimmen mit der Struktur der echten Vorlagen überein.
- [ ] 1.6 CI-Workflow `.github/workflows/ci.yml` analog PayNesh einrichten (Backend-Tests, `javac -Xlint:all -Werror`, für `app-expo/` Lint, Typprüfung, Tests mit `jest-expo` und Web-Build mit `npx expo export --platform web`). Prüfen: Der erste Push zeigt einen grünen CI-Lauf.
- [x] 1.7 `README.md` mit Layout, lokaler Entwicklung, Umgebungsvariablen (`CLUBNESH_…`), Testbefehlen und dem Hinweis zu `openspec/inputDocs/` schreiben. Prüfen: Die dokumentierten Befehle laufen auf einem frischen Checkout.

## 2. Mandantenfähigkeit und Vereinseinstellungen (club-tenancy)

- [x] 2.1 Flyway-Migration für `club` und `club_counter` sowie die Grundrechte der drei Rollen schreiben. Datenquellen: Flyway als `clubnesh_owner`, die Laufzeit als `clubnesh_app` und `platformDataSource` als `clubnesh_platform`. Prüfen: Ein Integrationstest startet den Kontext gegen Testcontainers.
- [x] 2.2 `TenantContext` umsetzen: `SET LOCAL app.club_id` pro Transaktion; Repositories mit `Propagation.MANDATORY`. Prüfen: Ein Test zeigt, dass ohne Verein 0 Zeilen kommen und der Kontext nicht über den Connection-Pool weitergegeben wird.
- [x] 2.3 `RlsCoverageTest` schreiben (jede Tabelle mit `club_id` braucht `FORCE RLS` und eine Policy mit `USING`/`WITH CHECK`) und die Migrationsvorlage in `docs/migrations.md` dokumentieren. Prüfen: Der Test schlägt bei einer ungeschützten Testtabelle fehl.
- [x] 2.4 Plattform-Endpunkte "Verein anlegen" (eindeutiges Kürzel, Einladung an den Admin) und "Verein löschen" (Cascade) umsetzen. Prüfen: Integrationstests für Anlage, doppeltes Kürzel und Löschung von A, wobei B unverändert bleibt.
- [x] 2.5 Vereinseinstellungen umsetzen: Name, Adresse, Logo-Upload (PNG/JPG ≤ 2 MB), Kontakt-E-Mail, Einleitungs- und Grusstext. Prüfen: Test zum Szenario "Logo ändern" (das Logo erscheint in einem danach erzeugten PDF, sobald 8.6 umgesetzt ist; bis dahin prüft der Test die gespeicherte Datei).
- [x] 2.6 Zahlungskonten umsetzen: mehrere pro Verein, IBAN- und QR-IBAN-Validierung (IID 30000–31999), Kontoinhaber mit Adresse, Referenz-Präfix (nur Ziffern), genau ein Standardkonto für Rechnungen. Prüfen: Tests für "Ungültige IBAN", "Vereinskonto und TWINT-Konto" und "Referenz-Präfix der Bank".
- [x] 2.7 Nächste Rechnungsnr einstellbar machen, mit Prüfung gegen die höchste vergebene Nummer. Prüfen: Tests für "Clubdesk-Nummern fortführen" und "Nummer zurücksetzen".
- [x] 2.8 `audit_event` und `Audit.record(...)` einführen, dazu einen Endpunkt und eine Admin-Ansicht für das Protokoll. Prüfen: Ein Test zeigt, dass ein Export einen Audit-Eintrag erzeugt und dass Verein B ihn nicht sieht.
- [x] 2.9 Datenexport als Hintergrundjob umsetzen (ZIP, Download-Link 24 h gültig). Die Tabellen späterer Gruppen werden in ihren eigenen Tasks aufgenommen. Prüfen: Der Integrationstest öffnet das ZIP und findet nur Daten des eigenen Vereins.
- [x] 2.10 Maske "Zahlungskonten" in der App im Bereich "Verein" (`/club/accounts`, `/club/accounts/new`, `/club/accounts/[id]`): Liste mit IBAN, QR-IBAN-Kennzeichen und Standardkonto; Formular mit Bezeichnung, IBAN, Kontoinhaber (Name, Strasse, PLZ, Ort, Land), Referenz-Präfix und "Standardkonto"; Löschen mit Bestätigung. Schreibend nur für den Vereinsadmin, lesend auch für den Kassier. Die Hinweise "kein Zahlungskonto" im Zahlungs- und Rechnungsimport verweisen auf diese Maske. Prüfen: Jest-Tests für "Erstes Konto in der App erfassen" (inkl. Feldfehler vom Server), "Kassier sieht die Konten", Standardkonto wechseln und Löschen; `npm run lint`, `npm run typecheck`, `npm test` und `npm run build:web` sind grün.

## 3. Benutzer und Rollen (access-control)

- [x] 3.1 Migration für `app_user`, `user_club_role`, `session`, `one_time_token` und `login_attempt` schreiben, dazu Argon2id-Hashing mit mindestens 10 Zeichen. Prüfen: Unit-Tests für Hash und Passwortlänge.
- [x] 3.2 Login, Logout und opake Session-Tokens (30 Tage gleitend) mit Sperre nach 10 Fehlversuchen in 15 Minuten umsetzen. Prüfen: Integrationstests für Erfolg, gleiche Fehlermeldung bei unbekannter E-Mail, Sperre und Logout.
- [x] 3.3 Einladung und Passwort-Reset über Einmal-Links (24 h) umsetzen, mit `mail_outbox` und Scheduler (Grundgerüst mit Ratenbegrenzung und 3 Wiederholungen). Prüfen: Tests für Annahme, abgelaufenen Link und erneute Verwendung; im Dev-Profil landen die E-Mails in Mailpit.
- [x] 3.4 Header `X-Club-Id` auswerten: Rolle prüfen, `app.club_id` setzen, Authorities `ADMIN`, `TREASURER`, `TRAINER` laden; dazu `GET /api/me`. Prüfen: Ein Test mit einem Benutzer in den Vereinen A und B, und ein Verein ohne Rolle ergibt 403.
- [x] 3.5 Benutzerverwaltung umsetzen: einladen, Rollen vergeben und entziehen, letzter Admin geschützt, Audit-Eintrag. Prüfen: Integrationstests, darunter "Letzter Admin".
- [x] 3.6 Die Plattformbetreiber-Rolle von den Vereinsrollen trennen. Prüfen: Ein Test zeigt, dass der Betreiber ohne Vereinsrolle auf `GET /api/members` 403 erhält.
- [x] 3.7 Rechte des Kassiers (Rechnungen, Zahlungen, Beiträge, Pakete; Mitglieder und Haushalte nur lesend) und des Trainers durchsetzen. Prüfen: Tests "Trainer sieht keine Rechnungen" und "Kassier löscht Mitglied".
- [x] 3.8 App: Login, Einladung bzw. Passwort setzen, Passwort vergessen, Vereinsauswahl und -wechsel, Token-Speicherung, Logout. Prüfen: Komponententests (React Native Testing Library) für das Login-Formular und die Vereinsauswahl, dazu ein manueller Durchlauf im Browser.

## 4. Mitglieder, Haushalte, Import/Export (member-management)

- [x] 4.1 Migration für `member` (alle Clubdesk-Felder, Versandart, "nie mahnen", externe ID, fortlaufende Nummer), `guardian` (optional mit Verknüpfung zu einem Mitglied), `custom_field` und `custom_field_value`, alles mit RLS. Prüfen: `RlsCoverageTest` ist grün.
- [x] 4.2 Mitglieder-API mit Validierung (Nachname oder Firma), Status und Austritt (Entfernung aus Gruppen ab dem Austrittsdatum), Erziehungsberechtigten und Zusatzfeldern. Prüfen: Tests für "Weder Name noch Firma", "Sponsor als Firma", "Mitgliedernummer", "Mutter ist selbst Mitglied", "Austritt erfassen" und "Schuhgrösse für Trachten".
- [x] 4.3 Suche und Filter (Name, Firma, Nummer, Status, Gruppe, Funktion, Jahrgang, Haushalt, Zusatzfelder) umsetzen. Prüfen: Test "Suche nach Name" und Filtertests pro Kriterium.
- [x] 4.4 Migration und Dienst für Haushalte (`household`, `household_member`, `household_suggestion`, `household_exclusion`) mit Adressnormalisierung, automatischer Zusammenfassung bei gleichem Nachnamen, Vorschlägen bei gemischten Nachnamen, Lösen bei Umzug und Rechnungsempfänger (ältester Erwachsener mit E-Mail). Prüfen: Tests für "Familie mit gleichem Nachnamen", "Gleiche Adresse, anderer Nachname", "Umzug" und "Manuelle Trennung bleibt bestehen".
- [x] 4.5 Importpipeline mit Vorschau (Erkennung von Codierung und Trennzeichen; neu, geändert, Fehler, Duplikate), Bestätigung, Protokoll und Haushaltserkennung nach dem Import. Prüfen: Tests für "Import mit Fehlern" und "Import bestätigen".
- [x] 4.6 Clubdesk-Profil: Spaltenzuordnung, Parser für `[Gruppen]` (`Name (Funktion)` inklusive `Präsident(in)`), fehlende Gruppen und Funktionen anlegen, `Status` zuordnen, Bemerkungsschlüssel auf Felder verteilen (einstellbar; Standard: Mama und Tata als Erziehungsberechtigte, Schuhgrösse als Zusatzfeld), Aktualisierung über `[Id]`. Prüfen: Tests mit der synthetischen Clubdesk-Datei für "Gruppen mit Funktion", "Bemerkungen aufteilen" und "Wiederholter Import aktualisiert".
- [x] 4.7 Export (UTF-8 mit BOM, Clubdesk-kompatible Spalten plus ClubNesh-Spalten) und ClubNesh-Importprofil. Prüfen: Tests für "Export einer Gruppe" und "Rundreise" (0 neu, 0 geändert, 0 Fehler).
- [x] 4.8 Mitglied löschen bzw. anonymisieren, wenn Rechnungen vorhanden sind, mit Audit-Eintrag. Prüfen: Test "Mitglied mit Rechnungen löschen".
- [x] 4.9 App: Mitgliederliste mit Suche und Filtern, Detail- und Bearbeitungsformular (Erziehungsberechtigte, Zusatzfelder), Haushaltsübersicht mit Vorschlägen, Import-Assistent mit Vorschau, Export. Prüfen: Komponententests (React Native Testing Library) für das Formular und manueller Import der synthetischen Clubdesk-Datei.
- [x] 4.10 Mitglieder, Erziehungsberechtigte, Zusatzfelder und Haushalte in den Datenexport (2.9) aufnehmen. Prüfen: Der Export-Test findet die Dateien.

## 5. Gruppen und Trainingsplan (training-groups)

- [x] 5.1 Migration für `training_group` (Typ Training oder Organisation), `group_function` (Leiterkennzeichen), `group_trainer`, `group_membership` (mit Von, Bis und Funktion), `training_series`, `training` und `club_closure` schreiben, mit RLS und zusammengesetzten Fremdschlüsseln. Prüfen: `RlsCoverageTest` ist grün, und ein Fremdschlüssel auf einen anderen Verein wird abgelehnt.
- [x] 5.2 Gruppen-API zum Anlegen, Ändern und Archivieren, Gruppentypen und Funktionen; Mitglieder mit Funktion hinzufügen und entfernen (Admin und zugeordnete Trainer). Prüfen: Tests für "Organisationsgruppe ohne Trainings", "Leiter einer Tanzgruppe", "Trainer nimmt neues Kind auf" und "Austritt aus Gruppe".
- [x] 5.3 Trainerzuordnung und "Leiter als Trainer einladen" (Benutzer mit Mitglied verknüpfen, automatisch allen Gruppen mit Leiterfunktion zuordnen). Prüfen: Tests für "Zweiter Trainer" und "Leiter zweier Gruppen".
- [x] 5.4 `GroupAccess.requireTrainerOf` und `MemberForTrainer` (ohne Adresse und Rechnungsdaten, mit Zusatzfeldern). Prüfen: Tests für 403 bei einer fremden Gruppe und dafür, dass die Antwort kein Feld `address` enthält.
- [x] 5.5 Serien materialisieren, Ferien auslassen, nächtliche Verlängerung, Änderung ab einem Datum. Prüfen: Tests für "Serie mit Ferien" und "Serie ändern ohne Verlust".
- [x] 5.6 Einzelne Trainings absagen, verschieben und zusätzlich anlegen; nachträglich erfasste Ferien. Prüfen: Tests für "Training absagen" und "Nachträglich erfasste Ferien".
- [x] 5.7 App: Gruppenübersicht, Gruppendetail mit Mitgliedern, Funktionen, Trainern und Notfallkontakten, Planung von Serien und Trainings, Ferienverwaltung, Trainer-Startseite. Prüfen: Komponententest (React Native Testing Library) "Heutiges Training" und manueller Durchlauf am Handy-Viewport.
- [x] 5.8 Gruppen, Funktionen, Zugehörigkeiten, Serien und Trainings in den Datenexport aufnehmen. Prüfen: Der Export-Test findet die Dateien.

## 6. Anwesenheit (attendance-tracking)

- [x] 6.1 Migration für `attendance`, `attendance_history`, `training_trainer` und `training_guest` schreiben, mit RLS. Prüfen: `RlsCoverageTest` ist grün.
- [x] 6.2 Anwesenheitsliste (Teilnehmende laut Zugehörigkeit am Trainingsdatum, ohne Leiterfunktionen), idempotentes `PUT` mit last write wins, Ablehnung von `recordedAt` mehr als 5 Minuten in der Zukunft, Bulk "alle anwesend", keine Erfassung bei abgesagten Trainings, bei Trainings in der Zukunft nur "entschuldigt". Prüfen: Tests für "Schnelle Erfassung", "Zukünftiges Training" und dafür, dass ein älterer `recordedAt` nichts überschreibt.
- [x] 6.3 Korrekturgrenze von 14 Tagen für Trainer und Historie. Prüfen: Tests für "Späte Korrektur durch Trainer" und "Wer hat geändert".
- [x] 6.4 Trainer und Gäste pro Training. Prüfen: Test "Schnuppertraining".
- [x] 6.5 Auswertungen pro Gruppe und pro Mitglied sowie CSV-Export. Prüfen: Tests für "Quote berechnen", "Mitglied in zwei Gruppen" und "Export für Jahresbericht".
- [x] 6.6 App: Anwesenheitsansicht (Antippen, "alle anwesend", Gäste) und Auswertungen. Prüfen: Manuelle Messung, wie lange 20 Mitglieder am Handy dauern (Ziel unter einer Minute).
- [x] 6.7 Offline-Warteschlange der App (lokal speichern, "nicht übertragen", Übertragung mit Backoff, Erhalt über einen Neustart). Prüfen: Unit-Test mit simuliertem Netzausfall und manueller Test im Flugmodus.
- [x] 6.8 Anwesenheiten, Gäste und Historie in den Datenexport aufnehmen. Prüfen: Der Export-Test findet die Dateien.

## 7. Beitragsregeln (membership-fees)

- [x] 7.1 Migration für den Gruppenbeitrag (`training_group.annual_fee`), den Funktionsbeitrag (`group_function.fee`), `family_package` (Name, Betrag, abgedeckte Erwachsene) und die Beitragseinstellungen (Kindergrenze 16, Erwachsenengrenze 18, Leiterrabatt), mit RLS. Prüfen: `RlsCoverageTest` ist grün.
- [x] 7.2 API und App-Ansicht für Gruppen- und Funktionsbeiträge, Familienpakete und Grenzwerte (Kassier und Admin). Prüfen: Test "Pakete des Vereins" und manuelle Erfassung der Vereinswerte (200/280/360/200, Leiter 100, Pakete 400/600, Passiv 100).
- [x] 7.3 `FeeCalculator` als reine Funktion: beitragspflichtige Mitglieder bestimmen, Einteilung nach Alter am Stichtag, Paketwahl mit Leitern zuerst, Leiterrabatt, Funktionsbeitrag einmal pro Mitglied, Einzelbeiträge, Kinder ohne Erwachsenen einzeln, "zu prüfen". Prüfen: Unit-Tests für alle Szenarien der Spec `membership-fees` ("Beitrag gemäss Gruppe" bis "Fehlendes Geburtsdatum").
- [x] 7.4 Regressionstest mit dem synthetischen Datensatz in der Struktur des echten Exports. Prüfen: Er ergibt 11 × Familienpaket 1, 7 × Familienpaket 2 und 34 Einzelrechnungen für Kinder, und kein Mitglied ist sowohl im Paket als auch einzeln enthalten.
- [x] 7.5 Endpunkt und App-Ansicht für die Beitragsvorschau (Stichtag, Gruppenauswahl, Empfänger mit Regeln, Summen, "zu prüfen"; speichert nichts). Prüfen: Tests für "Vorschau Hauptlauf" und "Separater Lauf für Passivmitglieder".
- [x] 7.6 Leiterbeitrag ersetzt alle Gruppenbeiträge: In `FeeCalculator.liability` entfallen alle Gruppenbeiträge, sobald das Mitglied in einer ausgewählten Gruppe eine Leiterfunktion mit Funktionsbeitrag hat; Funktionen ohne Leiterkennzeichen ersetzen weiterhin nur ihre Gruppe. Javadoc anpassen. Prüfen: Unit-Tests für "Leiter tanzt in einer weiteren Gruppe" und "Funktion ohne Leiterkennzeichen"; "Leiter zweier Gruppen", "Leiterin mit Kind" und der Regressionstest aus 7.4 bleiben grün; die Vorschau zeigt für einen Trainer in "Pripremni Ansambl", der zusätzlich in "1. Ansambl" tanzt, nur CHF 100.

## 8. Rechnungen (membership-billing)

- [x] 8.1 Migration für `invoice_run` (Titel, Stichtag, Gruppenauswahl, Daten), `invoice` (Status, Empfänger-Snapshot, Konto-Snapshot, Referenz mit Unique-Index), `invoice_line` (Position, Beschreibung, Menge, Einzelpreis) und eine View für den Zahlungsstatus, mit RLS. Prüfen: `RlsCoverageTest` ist grün.
- [x] 8.2 Referenzgenerator: QR-Referenz aus Präfix, Kennziffer `7`, Nummer und Prüfziffer (Modulo 10 rekursiv), Creditor Reference (Modulo 97). Prüfen: Unit-Tests mit den SIX-Beispielwerten, ein Präfixtest und ein Test, der zeigt, dass eine Clubdesk-Referenz mit gleichem Präfix keiner ClubNesh-Referenz entspricht.
- [x] 8.3 Rechnungslauf aus `FeeCalculator`: Entwürfe pro Empfänger, Rechnungsempfänger-Regeln ("An die Eltern von …"), Positionen und Überspringen bereits verrechneter Mitglieder. Prüfen: Tests für "Hauptlauf", "Lauf zweimal erstellen", "Passivlauf separat", "Kind ohne Erziehungsberechtigten" und "Paket mit Leiterrabatt".
- [x] 8.4 Entwürfe bearbeiten und Einzelrechnungen (Mitglied, Haushalt, Firma). Prüfen: Tests für "Manuelle Korrektur" und "Sponsorenrechnung".
- [x] 8.5 "Freigeben und versenden" als Hintergrundjob: lückenlose Nummern (`FOR UPDATE`), Referenz, Snapshot, Mails in die Outbox, Sammel-PDF für Post, Fortschritt. Prüfen: Tests für "Ein Klick" (gegen Mailpit), "Kein Zahlungskonto", "Freigegebene Rechnung ändern" und einen Parallelitätstest ohne doppelte Nummern.
- [ ] 8.6 Rechnungs-PDF im Layout von Rechnung 1018 (Logo rechts, Absenderzeile, Adressfenster links, Infoblock, Titel, Tabelle, Total, Grussformel, Zahlteil auf derselben Seite, zusätzliche Informationen). Prüfen: Ein Test dekodiert den QR-Code und vergleicht Konto, Kontoinhaber, Betrag, Referenz und zusätzliche Informationen; ein visueller Vergleich mit Rechnung 1018 wird abgenommen; ein Scan in zwei Banking-Apps gelingt.
- [x] 8.7 PDF-Download für einzelne Rechnungen, Sammel-PDF und ZIP pro Lauf. Prüfen: Test "Kontrolle vor dem Druck".
- [x] 8.8 Versandstatus und erneuter Versand. Prüfen: Test "Unzustellbare E-Mail" mit simuliertem SMTP-Fehler.
- [x] 8.9 Storno und Rechnungsübersicht mit Filtern und CSV-Export. Prüfen: Tests für "Austritt vor Zahlung" und "Überfällige Rechnungen".
- [x] 8.10 App: Assistent für Rechnungsläufe (Parameter, Vorschau aus 7.5, Entwürfe mit PDF-Vorschau, "Freigeben und versenden", Downloads), Einzelrechnung, Übersicht. Prüfen: Manueller Durchlauf mit den synthetischen Daten bis zum Empfang in Mailpit.
- [x] 8.11 Rechnungen, Positionen und PDFs in den Datenexport aufnehmen. Prüfen: Der Export-Test findet `invoices.csv` und den Ordner `pdf/`.
- [x] 8.12 Rechnungsempfänger eines Haushalts ohne festgelegten Empfänger: Vorschau und Rechnungslauf verwenden `HouseholdService.defaultRecipient` (ältester Erwachsener mit E-Mail am Stichtag) statt des ersten abgedeckten Erwachsenen. Prüfen: Test "Haushalt ohne festgelegten Empfänger"; `FeeTest.householdWithEmailAtTheRecipientIsNotMissing` ist bei wiederholten Läufen stabil grün.

## 9. Zahlungsabgleich (payment-reconciliation)

- [x] 9.1 Migration für `payment` (Konto, Quelle, externe ID bzw. Hash mit Unique-Index, Gebühr, Telefon, `import_id`), `payment_import` (Protokoll), `payment_allocation`, `csv_import_profile` und `reminder`, mit RLS. Prüfen: `RlsCoverageTest` ist grün.
- [x] 9.2 camt.053/054-Adapter (StAX, Versionen .001.04 bis .001.08, XML und ZIP, nur Gutschriften, Konto über die IBAN). Prüfen: Unit-Tests für "Konto erkannt", "Unbekanntes Konto" und "Ungültige Datei" mit synthetischen Dateien.
- [ ] 9.3 Bank-CSV-Adapter mit Mapping-Assistent pro Konto, Zahlenformat `1'600.00`, QR-Referenz aus dem Freitext und TWINT-Text in Name und Telefon zerlegen. Prüfen: Tests für "Erster Import mit Mapping" und "Betrag mit Tausendertrennzeichen". Das Profil wird mit einer anonymisierten echten E-Banking-CSV abgeglichen (offene Frage im Design).
- [ ] 9.4 RaiseNow-CSV-Adapter und Erkennung der Sammelauszahlung. Prüfen: Test "Sammelauszahlung im Kontoauszug"; das Profil wird mit einer anonymisierten echten Datei abgeglichen.
- [ ] 9.5 PayPal-CSV-Adapter (abgeschlossene Zahlungseingänge in CHF, Brutto und Gebühr). Prüfen: Test "PayPal-Gebühr"; das Profil wird mit einer anonymisierten echten Datei abgeglichen.
- [x] 9.6 Gemeinsame Pipeline: Duplikatprüfung, automatische Zuordnung per Referenz, fremde Referenzen nach "zu prüfen", Importprotokoll, Rückgängig. Prüfen: Tests für "Datei doppelt importiert", "Exakte Zahlung", "Teilzahlung", "Überzahlung" und "Falsche Datei rückgängig".
- [x] 9.7 Zuordnungsvorschläge (Telefon E.164, `pg_trgm` gegenüber Mitglied, Haushalt und Erziehungsberechtigten, Betrag), manuelle Zuordnung zu mehreren Rechnungen, Lösen, Erledigen mit Grund. Prüfen: Tests für "TWINT mit Telefonnummer", "Zuordnung rückgängig" und "Ratenzahlung per TWINT".
- [x] 9.8 Barzahlung erfassen und offene Posten. Prüfen: Tests für "Bar am Training bezahlt" und "Summe offener Beiträge".
- [x] 9.9 Zahlungserinnerungen der Stufen 1 und 2 (PDF mit offenem Betrag und gleicher Referenz, E-Mail oder Sammel-PDF, ohne "nie mahnen"). Prüfen: Tests für "Erste Erinnerung", "Bezahlte Rechnung nicht mahnen" und "Nie mahnen".
- [x] 9.10 App: Import mit Format- und Kontowahl und Ergebnis, Importprotokolle mit Rückgängig, Liste "zu prüfen" mit Vorschlägen, offene Posten, Versand der Erinnerungen. Prüfen: Manueller Import aller vier synthetischen Formate mit Referenzen aus 8.10 und Kontrolle der Status.
- [x] 9.11 Zahlungen, Importe, Zuordnungen und Mahnungen in den Datenexport aufnehmen. Prüfen: Der Export-Test findet die Dateien.

## 10. Betrieb

- [x] 10.1 `deploy/docker-compose.yml` (Caddy mit `app.clubnesh.ch` sowie der Weiterleitung von `clubnesh.ch` und `www.clubnesh.ch`, Backend, PostgreSQL 17, Backup mit `pg_dump` und S3) und `.env.example` (`CLUBNESH_DOMAIN`, `CLUBNESH_WEBSITE`, `CLUBNESH_SMTP_*`) erstellen. Prüfen: Lokaler Start mit `local_certs`, danach gelingen Login und `/api/me` über HTTPS, und `clubnesh.ch` antwortet mit einer 301-Weiterleitung.
- [x] 10.2 `docs/operations.md` schreiben: Installation, DNS bei Infomaniak für `clubnesh.ch` und `clubnesh.com`, SMTP (SPF, DKIM und DMARC für `clubnesh.ch`), Backup und Wiederherstellung, Anlage des ersten Vereins mit Konten. Prüfen: Eine Wiederherstellung in eine leere Datenbank gelingt nach Anleitung.
- [x] 10.3 OpenAPI-Test analog PayNesh (`docs/api/openapi.json`). Prüfen: `./mvnw test` erzeugt die Datei.

## 11. Integrationsprüfung

- [x] 11.1 End-to-End-Isolationstest mit zwei vollständigen Vereinen: Jeder Endpunkt antwortet mit IDs des anderen Vereins mit 404 bzw. 403. Prüfen: Der Test ist in CI grün.
- [x] 11.2 End-to-End-Test der Beitragsrunde: synthetischer Clubdesk-Import, Haushalte bestätigen, Hauptlauf und Passivlauf, "Freigeben und versenden", camt-Import mit den Referenzen, TWINT-Bank-CSV mit Vorschlägen, Erinnerungen. Prüfen: Am Ende sind alle Rechnungen bezahlt bzw. gemahnt, wie es der Testdatensatz erwartet.
- [ ] 11.3 Pilotdurchlauf mit dem eigenen Verein auf Staging: echter Clubdesk-Export, Vergleich der Beitragsvorschau mit der letzten Clubdesk-Runde, 2 Wochen Anwesenheit parallel zur alten App, ein Testlauf für Rechnungen an den Vorstand mit Zahlung per Banking-App und TWINT. Prüfen: Die Vorschau stimmt nach Klärung der "zu prüfen"-Fälle mit der erwarteten Runde überein, die Testzahlungen sind korrekt zugeordnet, und die Trainer bestätigen die Erfassung.
- [x] 11.4 `openspec validate add-club-core-attendance-billing --strict` ausführen. Prüfen: Das Ergebnis ist "valid".

## Workflow follow-up

- Nach erfolgreichem Pilot die alte Anwesenheits-App kündigen und die nächste Beitragsrunde in ClubNesh durchführen.
- Change archivieren, sobald alle Tasks erledigt und geprüft sind.
- Folge-Changes planen: Dokumentenablage, Vereinswebseite, Self-Service für Mitglieder und Eltern, Selbstregistrierung und Lizenzierung für weitere Vereine, J+S-Export.
