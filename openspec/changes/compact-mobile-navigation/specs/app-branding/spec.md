# Spec Delta

## ADDED Requirements

### Requirement: Langer Vereinsname im Kopf der Startseite
Das System MUST die Schrift des Vereinsnamens im Kopf der Startseite verkleinern, wenn der Name in der normalen Grösse nicht auf eine Zeile passt, jedoch nicht unter 13 px. Passt er auch dann nicht, MUST er auf höchstens zwei Zeilen umbrechen und erst danach mit "…" gekürzt werden. Der Name MUST das Vereinslogo und das ClubNesh-Logo nicht überdecken.

#### Scenario: Kurzer Name
- **WHEN** ein Benutzer des Vereins "TV Alpha" die Startseite auf einem Bildschirm mit 375 px Breite öffnet
- **THEN** steht der Name in der normalen Schriftgrösse auf einer Zeile

#### Scenario: Langer Name auf dem Smartphone
- **WHEN** ein Benutzer des Vereins "Turn- und Sportverein Musterhausen" (mit Vereinslogo) die Startseite auf einem Bildschirm mit 375 px Breite öffnet
- **THEN** steht der Name in kleinerer Schrift vollständig im Kopf, auf höchstens zwei Zeilen, zwischen Vereinslogo und ClubNesh-Bildmarke

#### Scenario: Langer Name auf grossem Bildschirm
- **WHEN** derselbe Benutzer die Startseite in einem Fenster mit 1280 px Breite öffnet
- **THEN** steht der Name in der normalen Schriftgrösse auf einer Zeile

#### Scenario: Extrem langer Name
- **WHEN** der Vereinsname auch in 13 px nicht auf zwei Zeilen passt
- **THEN** endet er nach der zweiten Zeile mit "…", und die Logos bleiben ganz sichtbar

## MODIFIED Requirements

### Requirement: Produktlogo von ClubNesh
Das System SHALL in der Web-Version das Produktlogo von ClubNesh (Bildmarke mit Schriftzug) auf den Seiten ohne Anmeldung (Login, Passwort vergessen, Link aus Einladung bzw. Passwort-Reset) und bei der Vereinsauswahl anzeigen. Nach der Anmeldung MUST das ClubNesh-Logo auf jedem Tab und jeder Unterseite im Kopf rechts oben stehen, in der Web-Version ab 768 px Breite mit Schriftzug, sonst nur als Bildmarke. Der Browser-Tab MUST die Bildmarke als Favicon zeigen.

#### Scenario: Login-Seite
- **WHEN** jemand die Web-Version ohne Anmeldung öffnet
- **THEN** sieht er über dem Login-Formular das ClubNesh-Logo, und der Browser-Tab zeigt das ClubNesh-Favicon

#### Scenario: Startseite nach der Anmeldung
- **WHEN** ein angemeldeter Benutzer die Startseite in der Web-Version auf einem Bildschirm mit mindestens 768 px Breite öffnet
- **THEN** steht links im Kopf das Vereinslogo (falls vorhanden) mit dem Vereinsnamen und rechts oben das ClubNesh-Logo mit Schriftzug

#### Scenario: Anderer Tab in der Web-Version
- **WHEN** ein angemeldeter Benutzer in der Web-Version auf einem Bildschirm mit mindestens 768 px Breite den Tab "Mitglieder", "Gruppen", "Finanzen", "Anlässe" oder "Verein" öffnet
- **THEN** steht rechts oben im Kopf das ClubNesh-Logo mit Schriftzug, an derselben Stelle wie auf der Startseite

#### Scenario: Web-Version auf dem Smartphone
- **WHEN** ein angemeldeter Benutzer die Web-Version auf einem Bildschirm mit 375 px Breite öffnet und einen beliebigen Tab oder eine Unterseite aufruft
- **THEN** steht rechts oben im Kopf nur die ClubNesh-Bildmarke ohne Schriftzug

#### Scenario: Login auf dem Smartphone
- **WHEN** jemand die Web-Version ohne Anmeldung auf einem Bildschirm mit 375 px Breite öffnet
- **THEN** steht über dem Login-Formular weiterhin das ClubNesh-Logo mit Schriftzug

#### Scenario: Unterseite mit Zurück-Pfeil
- **WHEN** ein angemeldeter Benutzer eine Unterseite öffnet, z. B. die Details eines Mitglieds
- **THEN** bleiben Zurück-Pfeil und Seitentitel links, und rechts oben steht weiterhin das ClubNesh-Logo

#### Scenario: Tab in der App
- **WHEN** ein angemeldeter Benutzer in der Android- oder iOS-App einen beliebigen Tab oder eine Unterseite öffnet
- **THEN** steht rechts oben im Kopf die ClubNesh-Bildmarke ohne Schriftzug

#### Scenario: Vereinsauswahl
- **WHEN** ein Benutzer mit Rollen in mehreren Vereinen nach dem Login die Vereinsauswahl sieht
- **THEN** steht das ClubNesh-Logo über der Liste der Vereine
