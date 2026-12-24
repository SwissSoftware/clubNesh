# Spec Delta

## Purpose

Gibt Trainern die Werkzeuge, ihre Trainingsgruppen selbst zu führen: wer zur Gruppe gehört, wer sie trainiert und wann trainiert wird.

## ADDED Requirements

### Requirement: Neues Mitglied in der Gruppe erfassen
Das System SHALL dem Vereinsadmin und den zugeordneten Trainern erlauben, in der Gruppenansicht ein neues Mitglied zu erfassen. Mitglied und Gruppenzugehörigkeit MUST gemeinsam gespeichert werden oder gar nicht. Das Mitglied MUST aktiv sein, eine Mitgliedernummer erhalten und ab dem gewählten Datum (Vorgabe: heute) zur Gruppe gehören; dieses Datum gilt auch als Vereinseintritt.

#### Scenario: Trainer erfasst neues Kind
- **WHEN** ein Trainer in seiner Gruppe U12 "Mia Muster" als neues Mitglied erfasst
- **THEN** ist Mia als aktives Mitglied mit Mitgliedernummer angelegt und erscheint ab heute bei den Teilnehmenden und in der Anwesenheitsliste der U12

#### Scenario: Vereinsadmin erfasst mit Funktion
- **WHEN** der Vereinsadmin in der Gruppe "1. Ansambl" ein neues Mitglied mit einer Leiterfunktion erfasst
- **THEN** zeigt die Gruppe das neue Mitglied unter den Leitern

#### Scenario: Ungültige Angaben
- **WHEN** ein Trainer ein neues Mitglied mit einer unbekannten Funktion oder einem ungültigen Zusatzfeld speichert
- **THEN** meldet das System den Fehler, und es ist weder ein Mitglied noch eine Gruppenzugehörigkeit gespeichert

### Requirement: Erfassung nur in eigenen, aktiven Gruppen
Das System SHALL die Erfassung über eine Gruppe nur dem Vereinsadmin und den dieser Gruppe zugeordneten Trainern erlauben. In archivierten Gruppen MUST die Erfassung abgelehnt werden. Ausserhalb einer Gruppe MUST das Anlegen von Mitgliedern dem Vereinsadmin vorbehalten bleiben.

#### Scenario: Fremde Gruppe
- **WHEN** ein Trainer ein neues Mitglied in einer Gruppe erfassen will, der er nicht zugeordnet ist
- **THEN** verweigert das System den Zugriff (HTTP 403), und es wird kein Mitglied angelegt

#### Scenario: Kassier
- **WHEN** ein Benutzer nur mit Rolle Kassier ein neues Mitglied in einer Gruppe erfassen will
- **THEN** verweigert das System den Zugriff

#### Scenario: Archivierte Gruppe
- **WHEN** der Vereinsadmin eine archivierte Gruppe öffnet
- **THEN** wird die Erfassung nicht angeboten, und ein direkter Aufruf wird abgelehnt

### Requirement: Angaben bei der Erfassung in der Gruppe
Das System SHALL bei der Erfassung in der Gruppe Vorname, Nachname, Geburtsdatum, Geschlecht, Adresse, Telefon, E-Mail, bis zu zwei Erziehungsberechtigte mit Kontaktdaten, Zusatzfelder und Bemerkungen aufnehmen. Vorname und Nachname MUST angegeben sein. Bankdaten, Versandart, "nie mahnen" und die Verknüpfung von Erziehungsberechtigten mit Mitgliedern MUST der Mitgliederverwaltung vorbehalten bleiben.

#### Scenario: Name fehlt
- **WHEN** ein Trainer ein neues Mitglied ohne Nachname speichert
- **THEN** lehnt das System das Speichern ab und markiert das Feld

#### Scenario: Kind mit Mutter als Kontakt
- **WHEN** ein Trainer ein Kind mit der Erziehungsberechtigten "Ana Muster" (Mutter) und deren Telefonnummer erfasst
- **THEN** zeigt die Gruppe die Mutter als Notfallkontakt des Kindes

#### Scenario: Verknüpfung über die Schnittstelle
- **WHEN** ein Trainer in der Anfrage die Kennung eines anderen Mitglieds als Erziehungsberechtigten mitschickt
- **THEN** entsteht keine Verknüpfung, und der Trainer erhält keine Daten dieses Mitglieds

### Requirement: Adresse nach der Erfassung verborgen
Das System SHALL die von einem Trainer eingegebene Adresse beim Mitglied speichern und dem Vereinsadmin anzeigen. Dem Trainer MUST die Adresse nach dem Speichern verborgen bleiben, wie bei allen Mitgliedern seiner Gruppen.

#### Scenario: Trainer gibt Adresse ein
- **WHEN** ein Trainer ein neues Mitglied mit Adresse speichert
- **THEN** enthält das Mitglied in der Mitgliederverwaltung die Adresse, die Antwort an den Trainer und seine Gruppenansicht enthalten sie jedoch nicht

### Requirement: Warnung vor doppelter Erfassung
Das System SHALL vor dem Speichern warnen, wenn es im Verein bereits ein Mitglied mit gleichem Vor- und Nachnamen gibt und die Geburtsdaten übereinstimmen oder mindestens eines fehlt. Gross-/Kleinschreibung MUST dabei unbeachtet bleiben. Der Benutzer MUST die Erfassung abbrechen oder das Mitglied trotzdem neu anlegen können.

#### Scenario: Gleicher Name und gleiches Geburtsdatum
- **WHEN** ein Trainer "mia muster" mit dem Geburtsdatum eines bestehenden Mitglieds "Mia Muster" erfasst
- **THEN** warnt das System vor dem möglichen Duplikat, und es ist noch nichts gespeichert

#### Scenario: Trotzdem neu anlegen
- **WHEN** der Benutzer nach der Warnung "Trotzdem neu erfassen" wählt
- **THEN** wird das neue Mitglied angelegt und der Gruppe zugewiesen

#### Scenario: Anderes Geburtsdatum
- **WHEN** ein Mitglied gleichen Namens mit einem anderen Geburtsdatum existiert
- **THEN** speichert das System das neue Mitglied ohne Warnung

### Requirement: Bestehendes Mitglied statt Duplikat aufnehmen
Das System SHALL bei der Warnung anbieten, das bestehende Mitglied in die Gruppe aufzunehmen, sofern es nicht ausgetreten ist und der Gruppe noch nicht angehört. Einem Trainer MUST dies nur angeboten werden, wenn Name und Geburtsdatum übereinstimmen; sonst MUST die Warnung keine weiteren Angaben zum bestehenden Mitglied enthalten.

#### Scenario: Kind ist schon in einer anderen Gruppe
- **WHEN** ein Trainer ein Kind erfasst, das mit gleichem Namen und Geburtsdatum bereits Mitglied ist, und "Bestehendes Mitglied aufnehmen" wählt
- **THEN** gehört das bestehende Mitglied ab dem gewählten Datum zur Gruppe, und es entsteht kein zweites Mitglied

#### Scenario: Nur der Name stimmt überein
- **WHEN** ein Trainer ein Mitglied ohne Geburtsdatum erfasst und es ein Mitglied gleichen Namens gibt
- **THEN** weist die Warnung auf den gleichen Namen und den Vereinsadmin hin, ohne Nummer, Geburtsdatum oder Kennung des bestehenden Mitglieds

#### Scenario: Bereits in der Gruppe
- **WHEN** das bestehende Mitglied mit gleichem Namen und Geburtsdatum der Gruppe schon angehört
- **THEN** sagt die Warnung, dass es bereits in der Gruppe ist, und bietet die Aufnahme nicht an

#### Scenario: Ausgetretenes Mitglied
- **WHEN** das bestehende Mitglied mit gleichem Namen und Geburtsdatum ausgetreten ist
- **THEN** verweist die Warnung für den Wiedereintritt auf den Vereinsadmin und bietet die Aufnahme nicht an

### Requirement: Erfassung in der Gruppe protokollieren
Das System SHALL jede Neuerfassung über eine Gruppe mit Benutzer, Zeitpunkt, Mitgliedernummer und Gruppe im Protokoll festhalten. Der Eintrag MUST ohne Name und Kontaktdaten des Mitglieds auskommen.

#### Scenario: Admin prüft Neuerfassungen
- **WHEN** ein Trainer in der U12 ein neues Mitglied erfasst hat und der Vereinsadmin das Protokoll öffnet
- **THEN** sieht er einen Eintrag "Mitglied in Gruppe erfasst" mit dem Trainer, der Mitgliedernummer und der Gruppe U12
