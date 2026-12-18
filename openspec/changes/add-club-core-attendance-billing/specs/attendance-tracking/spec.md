# Spec Delta

## Purpose

Lässt Trainer die Anwesenheit ihrer Mitglieder pro Training schnell am Handy erfassen und macht die Beteiligung für Trainer und Vorstand auswertbar. Damit wird die bisherige Anwesenheits-App ersetzt.

## ADDED Requirements

### Requirement: Anwesenheit erfassen
Das System SHALL für jedes nicht abgesagte Training eine Liste aller Mitglieder anzeigen, die am Trainingsdatum der Gruppe angehören. Pro Mitglied MUST der Trainer einen der Status anwesend, entschuldigt oder abwesend setzen können. Mitglieder ohne Status gelten als nicht erfasst.

#### Scenario: Schnelle Erfassung
- **WHEN** ein Trainer ein Training öffnet und "alle anwesend" wählt und danach zwei Mitglieder auf abwesend setzt
- **THEN** sind alle anderen Mitglieder als anwesend und die zwei als abwesend gespeichert

#### Scenario: Zukünftiges Training
- **WHEN** ein Trainer die Anwesenheit für ein Training erfassen will, das mehr als einen Tag in der Zukunft liegt
- **THEN** lässt das System nur den Status entschuldigt zu

### Requirement: Trainer und Gäste im Training
Das System SHALL pro Training festhalten, welche Trainer es geleitet haben, und Gäste bzw. Schnupperteilnehmer mit Name und optionalem Telefon erfassen lassen, ohne dass sie Mitglied sind.

#### Scenario: Schnuppertraining
- **WHEN** ein Trainer einen Gast "Lea Muster" zum heutigen Training hinzufügt
- **THEN** erscheint der Gast in der Anwesenheit dieses Trainings, aber nicht in der Mitgliederliste

### Requirement: Korrekturen und Nachvollziehbarkeit
Das System SHALL Trainern erlauben, die Anwesenheit eines vergangenen Trainings bis 14 Tage danach zu korrigieren; danach nur noch dem Vereinsadmin. Jede Änderung MUST mit Benutzer und Zeitpunkt gespeichert werden.

#### Scenario: Späte Korrektur durch Trainer
- **WHEN** ein Trainer die Anwesenheit eines Trainings ändern will, das 20 Tage zurückliegt
- **THEN** lehnt das System die Änderung ab und verweist an den Vereinsadmin

#### Scenario: Wer hat geändert
- **WHEN** der Vereinsadmin die Anwesenheit eines Mitglieds in einem Training ansieht
- **THEN** sieht er, wer den Status wann zuletzt gesetzt hat

### Requirement: Erfassung bei schlechter Verbindung
Das System SHALL Anwesenheitsänderungen in der mobilen App bei fehlender Verbindung lokal zwischenspeichern, als "nicht übertragen" kennzeichnen und automatisch übertragen, sobald die Verbindung wieder besteht. Bei gleichzeitigen Änderungen MUST die zuletzt erfasste Änderung gelten.

#### Scenario: Turnhalle ohne Empfang
- **WHEN** ein Trainer ohne Verbindung die Anwesenheit erfasst und die App 30 Minuten später wieder online ist
- **THEN** werden die Einträge ohne weiteres Zutun übertragen und die Kennzeichnung "nicht übertragen" verschwindet

### Requirement: Auswertung pro Gruppe
Das System SHALL für eine Gruppe und einen wählbaren Zeitraum pro Mitglied die Anzahl Trainings sowie die Anzahl anwesend, entschuldigt und abwesend und die Anwesenheitsquote in Prozent anzeigen. Abgesagte Trainings MUST dabei nicht zählen.

#### Scenario: Quote berechnen
- **WHEN** im gewählten Zeitraum 20 Trainings stattgefunden haben und ein Mitglied 15 Mal anwesend war
- **THEN** zeigt die Auswertung für dieses Mitglied 75 %

### Requirement: Auswertung pro Mitglied
Das System SHALL für ein Mitglied die Anwesenheit über alle seine Gruppen in einem wählbaren Zeitraum anzeigen.

#### Scenario: Mitglied in zwei Gruppen
- **WHEN** der Vereinsadmin die Anwesenheit eines Mitglieds öffnet, das in zwei Gruppen trainiert
- **THEN** sieht er die Trainings beider Gruppen mit Datum und Status

### Requirement: Anwesenheit exportieren
Das System SHALL die Anwesenheit einer Gruppe für einen Zeitraum als CSV exportieren, mit einer Zeile pro Mitglied und einer Spalte pro Training.

#### Scenario: Export für Jahresbericht
- **WHEN** ein Trainer die Anwesenheit seiner Gruppe für das Jahr 2026 exportiert
- **THEN** erhält er eine CSV-Datei mit allen Mitgliedern und Trainings dieses Jahres und den Status als Kürzel
