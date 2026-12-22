# Spec Delta

## Purpose

Macht jeden Verein zu einem abgeschlossenen Mandanten auf der gemeinsamen ClubNesh-Plattform. So können mehrere Vereine dieselbe Installation nutzen, ohne die Daten der anderen zu sehen.

## ADDED Requirements

### Requirement: Datentrennung zwischen Vereinen
Das System SHALL alle vereinsbezogenen Daten (Mitglieder, Gruppen, Trainings, Anwesenheiten, Rechnungen, Zahlungen, Benutzerzuordnungen) genau einem Verein zuordnen. Ein Benutzer MUST nur Daten des Vereins lesen oder ändern können, in dem er gerade angemeldet ist.

#### Scenario: Zugriff auf fremde Daten per ID
- **WHEN** ein Benutzer des Vereins A eine Anfrage mit der ID eines Mitglieds des Vereins B sendet
- **THEN** antwortet das System mit "nicht gefunden" (HTTP 404) und gibt keine Daten des Vereins B preis

#### Scenario: Listen enthalten nur eigene Daten
- **WHEN** ein Vereinsadmin des Vereins A die Mitgliederliste abruft
- **THEN** enthält die Liste ausschliesslich Mitglieder des Vereins A

### Requirement: Verein durch Plattformbetreiber anlegen
Das System SHALL dem Plattformbetreiber erlauben, einen Verein mit Name, eindeutigem Kürzel und E-Mail des ersten Vereinsadmins anzulegen. Der erste Vereinsadmin MUST eine Einladung per E-Mail erhalten.

#### Scenario: Neuer Verein
- **WHEN** der Plattformbetreiber den Verein "FC Muster" mit Kürzel `fcmuster` und Admin-E-Mail anlegt
- **THEN** existiert der Verein ohne Daten und der Admin erhält eine Einladung, um sein Passwort zu setzen

#### Scenario: Kürzel bereits vergeben
- **WHEN** der Plattformbetreiber einen Verein mit einem bereits verwendeten Kürzel anlegt
- **THEN** lehnt das System die Anlage mit einer Fehlermeldung ab

### Requirement: Vereinseinstellungen
Das System SHALL dem Vereinsadmin erlauben, Name, Adresse, Logo, Kontakt-E-Mail und Rechnungstexte (Einleitung, Grussformel) des Vereins zu pflegen.

#### Scenario: Logo ändern
- **WHEN** der Vereinsadmin ein neues Logo (PNG oder JPG, max. 2 MB) hochlädt
- **THEN** erscheint es auf allen danach erzeugten Rechnungs-PDFs

### Requirement: Zahlungskonten
Das System SHALL mehrere Zahlungskonten pro Verein verwalten, jeweils mit Bezeichnung, IBAN oder QR-IBAN, Kontoinhaber (Name und Adresse) und optionalem QR-Referenz-Präfix der Bank. Genau ein Konto mit QR-IBAN oder IBAN MUST als Standardkonto für Rechnungen markiert sein. Der Vereinsadmin MUST die Konten in der App im Bereich "Verein" erfassen, bearbeiten, löschen und als Standardkonto markieren können. Der Kassier sieht die Konten dort, ohne sie ändern zu können.

#### Scenario: Ungültige IBAN
- **WHEN** der Vereinsadmin eine IBAN mit falscher Prüfziffer speichert
- **THEN** lehnt das System die Eingabe ab und die bisherige IBAN bleibt gespeichert

#### Scenario: Vereinskonto und TWINT-Konto
- **WHEN** der Verein ein Vereinskonto mit QR-IBAN als Standardkonto und ein zweites Konto "TWINT" erfasst
- **THEN** zeigen die Rechnungen das Vereinskonto mit dessen Kontoinhaber, und beide Konten stehen beim Zahlungsimport zur Auswahl

#### Scenario: Erstes Konto in der App erfassen
- **WHEN** der Vereinsadmin im Bereich "Verein" unter "Zahlungskonten" das erste Konto mit Bezeichnung, QR-IBAN und Kontoinhaber speichert
- **THEN** erscheint es in der Liste als Standardkonto, und der Zahlungs- und der Rechnungsimport bieten es zur Auswahl an

#### Scenario: Kassier sieht die Konten
- **WHEN** der Kassier im Bereich "Verein" die Zahlungskonten öffnet
- **THEN** sieht er alle Konten mit IBAN und Standardkonto, aber keine Schaltflächen zum Erfassen, Ändern oder Löschen

#### Scenario: Referenz-Präfix der Bank
- **WHEN** der Vereinsadmin für das QR-IBAN-Konto ein Präfix aus Ziffern hinterlegt
- **THEN** beginnen alle danach vergebenen QR-Referenzen mit diesem Präfix

### Requirement: Nummernkreis für Rechnungen
Das System SHALL dem Vereinsadmin erlauben, die nächste Rechnungsnr festzulegen. Sie MUST grösser sein als jede bereits in ClubNesh vergebene Nummer.

#### Scenario: Clubdesk-Nummern fortführen
- **WHEN** der Vereinsadmin vor der ersten Rechnung die nächste Nummer auf 1100 setzt
- **THEN** erhält die erste freigegebene Rechnung die Nummer 1100 und die folgende 1101

#### Scenario: Nummer zurücksetzen
- **WHEN** der Vereinsadmin die nächste Nummer auf 1050 setzt, obwohl bereits die Nummer 1120 vergeben ist
- **THEN** lehnt das System die Änderung ab

### Requirement: Vereinsdaten exportieren
Das System SHALL dem Vereinsadmin einen vollständigen Export aller Daten seines Vereins in einem maschinenlesbaren Format (ZIP mit CSV- bzw. JSON-Dateien und erzeugten Rechnungs-PDFs) bereitstellen.

#### Scenario: Export anfordern
- **WHEN** der Vereinsadmin den Datenexport auslöst
- **THEN** erhält er eine ZIP-Datei mit Mitgliedern, Gruppen, Trainings, Anwesenheiten, Rechnungen und Zahlungen ausschliesslich seines Vereins

### Requirement: Verein löschen
Das System SHALL dem Plattformbetreiber erlauben, einen Verein samt allen zugehörigen Daten endgültig zu löschen. Andere Vereine MUST davon unberührt bleiben.

#### Scenario: Löschung eines Vereins
- **WHEN** der Plattformbetreiber den Verein A löscht und die Löschung bestätigt
- **THEN** sind keine Daten des Vereins A mehr abrufbar und die Daten des Vereins B sind unverändert

### Requirement: Protokoll sensibler Aktionen
Das System SHALL sensible Aktionen (Anmeldung, Rollenänderung, Datenexport, Löschung von Mitgliedern, Rechnungslauf, Storno, Zahlungsimport) mit Zeitpunkt, Benutzer und Verein protokollieren. Der Vereinsadmin MUST das Protokoll seines Vereins einsehen können.

#### Scenario: Export wird protokolliert
- **WHEN** ein Vereinsadmin einen Datenexport auslöst
- **THEN** enthält das Protokoll des Vereins einen Eintrag mit Zeitpunkt, Benutzer und Aktion "Datenexport"
