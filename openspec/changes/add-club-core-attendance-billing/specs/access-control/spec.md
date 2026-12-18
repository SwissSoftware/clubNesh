# Spec Delta

## Purpose

Regelt, wer sich bei ClubNesh anmelden kann und was jede Rolle im Verein sehen und tun darf, damit Trainer, Kassier und Vorstand nur auf die Daten zugreifen, die sie für ihre Aufgabe brauchen.

## ADDED Requirements

### Requirement: Anmeldung mit E-Mail und Passwort
Das System SHALL Benutzer per E-Mail-Adresse und Passwort anmelden. Passwörter MUST mindestens 10 Zeichen lang sein und dürfen nur als Hash gespeichert werden.

#### Scenario: Erfolgreiche Anmeldung
- **WHEN** ein Benutzer seine korrekte E-Mail und sein Passwort eingibt
- **THEN** ist er angemeldet und sieht die Startseite seines Vereins

#### Scenario: Falsches Passwort
- **WHEN** ein Benutzer ein falsches Passwort eingibt
- **THEN** lehnt das System die Anmeldung mit einer Meldung ab, die nicht verrät, ob die E-Mail existiert

#### Scenario: Wiederholte Fehlversuche
- **WHEN** für dieselbe E-Mail 10 Fehlversuche innerhalb von 15 Minuten erfolgen
- **THEN** sperrt das System weitere Anmeldeversuche für diese E-Mail für 15 Minuten

### Requirement: Einladung und Passwort-Reset
Das System SHALL neue Benutzer per E-Mail-Einladung aufnehmen und vergessene Passwörter über einen per E-Mail gesendeten Link zurücksetzen lassen. Links MUST einmalig verwendbar sein und nach 24 Stunden ablaufen.

#### Scenario: Einladung annehmen
- **WHEN** ein eingeladener Benutzer den Link innerhalb von 24 Stunden öffnet und ein gültiges Passwort setzt
- **THEN** ist sein Konto aktiv und er ist angemeldet

#### Scenario: Abgelaufener Link
- **WHEN** ein Benutzer einen Reset-Link nach mehr als 24 Stunden öffnet
- **THEN** zeigt das System an, dass der Link abgelaufen ist, und bietet einen neuen Link an

### Requirement: Mitgliedschaft in mehreren Vereinen
Das System SHALL einem Benutzerkonto Rollen in mehreren Vereinen erlauben. Nach der Anmeldung MUST der Benutzer bei mehreren Vereinen den aktiven Verein wählen und später wechseln können.

#### Scenario: Trainer in zwei Vereinen
- **WHEN** ein Benutzer mit Rollen in Verein A und Verein B sich anmeldet
- **THEN** wählt er den Verein aus und sieht danach nur dessen Daten

### Requirement: Rollen im Verein
Das System SHALL die Rollen Vereinsadmin, Kassier und Trainer unterstützen. Ein Benutzer kann mehrere Rollen im selben Verein haben. Nur der Vereinsadmin MUST Benutzer einladen, Rollen vergeben und entziehen können.

#### Scenario: Rolle vergeben
- **WHEN** der Vereinsadmin einem Benutzer die Rolle Kassier gibt
- **THEN** hat der Benutzer ab seiner nächsten Anfrage die Berechtigungen des Kassiers

#### Scenario: Letzter Admin
- **WHEN** der Vereinsadmin dem letzten verbleibenden Vereinsadmin die Admin-Rolle entziehen will
- **THEN** lehnt das System die Änderung ab

### Requirement: Berechtigungen pro Rolle
Das System SHALL Berechtigungen nach Rolle durchsetzen: Vereinsadmin verwaltet alles. Kassier verwaltet Rechnungen, Zahlungen, Gruppen- und Funktionsbeiträge sowie Familienpakete und liest Mitglieder und Haushalte. Trainer liest und erfasst nur Gruppen, Trainings und Anwesenheiten der Gruppen, denen er zugeordnet ist.

#### Scenario: Trainer greift auf fremde Gruppe zu
- **WHEN** ein Trainer die Anwesenheitsliste einer Gruppe öffnet, der er nicht zugeordnet ist
- **THEN** verweigert das System den Zugriff (HTTP 403)

#### Scenario: Trainer sieht keine Rechnungen
- **WHEN** ein Benutzer nur mit Rolle Trainer die Rechnungsübersicht aufruft
- **THEN** verweigert das System den Zugriff

#### Scenario: Kassier löscht Mitglied
- **WHEN** ein Benutzer nur mit Rolle Kassier ein Mitglied löschen will
- **THEN** verweigert das System die Aktion

### Requirement: Plattformbetreiber
Das System SHALL eine vom Verein getrennte Rolle Plattformbetreiber haben, die Vereine anlegen und löschen darf. Der Plattformbetreiber MUST ohne eigene Vereinsrolle keine Mitglieder-, Anwesenheits- oder Rechnungsdaten eines Vereins sehen.

#### Scenario: Betreiber ohne Vereinsrolle
- **WHEN** der Plattformbetreiber die Mitgliederliste eines Vereins abruft, in dem er keine Rolle hat
- **THEN** verweigert das System den Zugriff
