# Spec Delta

## Purpose

Gibt Trainern die Werkzeuge, ihre Trainingsgruppen selbst zu führen: wer zur Gruppe gehört, wer sie trainiert und wann trainiert wird.

## ADDED Requirements

### Requirement: Gruppen verwalten
Das System SHALL dem Vereinsadmin erlauben, Trainingsgruppen mit Name, Beschreibung, Saison (optional) und Ort anzulegen, zu ändern und zu archivieren. Archivierte Gruppen MUST mit ihren Anwesenheiten lesbar bleiben, aber keine neuen Trainings erhalten.

#### Scenario: Gruppe archivieren
- **WHEN** der Vereinsadmin die Gruppe "U12 Saison 2026" archiviert
- **THEN** werden keine künftigen Trainings mehr angezeigt und die bisherigen Anwesenheiten bleiben abrufbar

### Requirement: Gruppentypen
Das System SHALL zwischen Trainingsgruppen (mit Trainingsplan und Anwesenheit) und Organisationsgruppen (z. B. Vorstand, Passivmitglieder, Sponsoren; ohne Trainings) unterscheiden.

#### Scenario: Organisationsgruppe ohne Trainings
- **WHEN** der Vereinsadmin die Gruppe "Sponsoren" als Organisationsgruppe anlegt
- **THEN** lassen sich für sie keine Trainingszeiten erfassen, und sie erscheint nicht in der Trainingsübersicht

### Requirement: Funktionen in Gruppen
Das System SHALL dem Vereinsadmin erlauben, Funktionen zu definieren (z. B. "Leiter", "Präsident(in)", "Kassier(in)") und einem Mitglied pro Gruppenzugehörigkeit höchstens eine Funktion zu geben. Eine Funktion MUST als Leiterfunktion markiert werden können.

#### Scenario: Leiter einer Tanzgruppe
- **WHEN** der Vereinsadmin einem Mitglied in der Gruppe "1. Ansambl" die Funktion "Umetnicki Rukovodilac" (Leiterfunktion) gibt
- **THEN** zeigt die Gruppe das Mitglied als Leiter, und es erscheint nicht in der Anwesenheitsliste der Teilnehmenden

### Requirement: Trainer zuordnen
Das System SHALL dem Vereinsadmin erlauben, einer Gruppe einen oder mehrere Benutzer mit Rolle Trainer zuzuordnen und sie wieder zu entfernen.

#### Scenario: Zweiter Trainer
- **WHEN** der Vereinsadmin der Gruppe U12 einen zweiten Trainer zuordnet
- **THEN** sehen beide Trainer die Gruppe U12 in ihrer Gruppenübersicht

### Requirement: Leiter als Trainer einladen
Das System SHALL dem Vereinsadmin erlauben, ein Mitglied mit E-Mail und Leiterfunktion als Benutzer einzuladen. Der Benutzer MUST danach mit dem Mitglied verknüpft und automatisch allen Gruppen als Trainer zugeordnet sein, in denen das Mitglied eine Leiterfunktion hat.

#### Scenario: Leiter zweier Gruppen
- **WHEN** der Vereinsadmin ein Mitglied, das in zwei Tanzgruppen Leiter ist, als Trainer einlädt und es die Einladung annimmt
- **THEN** sieht der neue Trainer beide Gruppen in seiner Gruppenübersicht

### Requirement: Mitglieder einer Gruppe verwalten
Das System SHALL dem Vereinsadmin und den zugeordneten Trainern erlauben, aktive oder passive Mitglieder zu einer Gruppe hinzuzufügen und zu entfernen. Ein Mitglied kann mehreren Gruppen angehören. Eintritts- und Austrittsdatum der Gruppenzugehörigkeit MUST gespeichert werden.

#### Scenario: Trainer nimmt neues Kind auf
- **WHEN** ein Trainer ein bestehendes Vereinsmitglied in seine Gruppe aufnimmt
- **THEN** erscheint das Mitglied ab heute in der Anwesenheitsliste der Gruppe

#### Scenario: Austritt aus Gruppe
- **WHEN** ein Trainer ein Mitglied aus seiner Gruppe entfernt
- **THEN** erscheint es in künftigen Trainings nicht mehr, bleibt aber in der Anwesenheit vergangener Trainings erhalten

### Requirement: Mitgliederdaten für Trainer
Das System SHALL zugeordneten Trainern für die Mitglieder ihrer Gruppen Name, Jahrgang, Telefon, E-Mail, Erziehungsberechtigte samt Kontaktdaten, Bemerkung und Zusatzfelder anzeigen. Andere Personendaten wie Adresse und Rechnungen MUST für Trainer verborgen bleiben.

#### Scenario: Notfallkontakt im Training
- **WHEN** ein Trainer im Training ein Mitglied seiner Gruppe öffnet
- **THEN** sieht er die Telefonnummern der Erziehungsberechtigten und kann sie direkt anrufen

### Requirement: Ferien und Sperrdaten
Das System SHALL dem Vereinsadmin erlauben, Zeiträume ohne Training (Ferien, Hallensperren) mit Bezeichnung, Von- und Bis-Datum für den ganzen Verein zu erfassen.

#### Scenario: Nachträglich erfasste Ferien
- **WHEN** der Vereinsadmin Sportferien erfasst, in die bereits geplante Trainings ohne Anwesenheit fallen
- **THEN** werden diese Trainings mit Grund "Sportferien" als abgesagt markiert

### Requirement: Wiederkehrende Trainingszeiten
Das System SHALL für eine Gruppe wiederkehrende Trainingszeiten mit Wochentag, Beginn, Ende, Ort und Gültigkeitszeitraum erfassen lassen und daraus die einzelnen Trainings erzeugen. Hinterlegte Ferien- bzw. Sperrdaten des Vereins MUST dabei ausgelassen werden.

#### Scenario: Serie mit Ferien
- **WHEN** ein Trainer eine Serie "jeden Dienstag 18:00–19:30 vom 1.8. bis 30.6." anlegt und der Verein Herbstferien vom 6.–19.10. hinterlegt hat
- **THEN** enthält der Plan jeden Dienstag in diesem Zeitraum, ausser den Dienstagen in den Herbstferien

### Requirement: Einzelne Trainings anpassen
Das System SHALL einzelne Trainings absagen (mit Grund), Zeit oder Ort eines einzelnen Trainings ändern und zusätzliche Trainings ausserhalb einer Serie anlegen lassen.

#### Scenario: Training absagen
- **WHEN** ein Trainer das Training vom kommenden Dienstag mit Grund "Halle belegt" absagt
- **THEN** ist das Training als abgesagt markiert und für dieses Training ist keine Anwesenheitserfassung möglich

#### Scenario: Serie ändern ohne Verlust
- **WHEN** ein Trainer die Uhrzeit einer Serie ab einem Datum ändert
- **THEN** werden nur künftige Trainings ohne erfasste Anwesenheit angepasst, und vergangene Trainings bleiben unverändert

### Requirement: Trainingsübersicht für Trainer
Das System SHALL einem Trainer auf der Startseite die nächsten Trainings seiner Gruppen in zeitlicher Reihenfolge anzeigen, mit direktem Zugang zur Anwesenheitserfassung.

#### Scenario: Heutiges Training
- **WHEN** ein Trainer am Trainingstag die App öffnet
- **THEN** steht das heutige Training seiner Gruppe zuoberst und lässt sich mit einem Tipp öffnen
