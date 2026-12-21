# app-branding Specification

## Purpose

Legt fest, wie ClubNesh sich und den aktiven Verein in der App darstellt: wo das Produktlogo von ClubNesh und das Vereinslogo erscheinen, wer sie sieht und wie der Vereinsadmin das Vereinslogo pflegt.

## Requirements

### Requirement: Vereinslogo in der Web-Version hochladen
Das System SHALL dem Vereinsadmin in der Web-Version erlauben, im Bereich "Verein" ein Logo (PNG oder JPG, max. 2 MB) für den aktiven Verein hochzuladen und ein bestehendes Logo zu ersetzen. Nach dem Speichern MUST das neue Logo ohne Neuladen der Seite angezeigt werden.

#### Scenario: Erstes Logo hochladen
- **WHEN** der Vereinsadmin eines Vereins ohne Logo im Bereich "Verein" eine PNG-Datei von 300 KB auswählt
- **THEN** speichert das System das Logo, zeigt eine Erfolgsmeldung, und das Logo erscheint sofort im Bereich "Verein" und im Kopf der Startseite

#### Scenario: Logo ersetzen
- **WHEN** der Vereinsadmin eines Vereins mit Logo eine neue JPG-Datei hochlädt
- **THEN** zeigt die App danach überall das neue Logo und nicht mehr das alte

### Requirement: Ungültige Logodateien ablehnen
Das System MUST Dateien, die kein PNG- oder JPG-Bild sind oder grösser als 2 MB sind, ablehnen und eine verständliche Fehlermeldung anzeigen. Ein bisher gespeichertes Logo MUST dabei unverändert bleiben.

#### Scenario: Datei zu gross
- **WHEN** der Vereinsadmin eine PNG-Datei mit 3 MB auswählt
- **THEN** erscheint die Meldung, dass das Logo höchstens 2 MB gross sein darf, und das bisherige Logo bleibt angezeigt

#### Scenario: Falscher Dateityp
- **WHEN** der Vereinsadmin eine GIF- oder PDF-Datei auswählt
- **THEN** erscheint die Meldung, dass das Logo ein PNG- oder JPG-Bild sein muss, und es wird nichts gespeichert

#### Scenario: Endung passt nicht zum Inhalt
- **WHEN** der Vereinsadmin eine Textdatei mit der Endung `.png` hochlädt
- **THEN** lehnt der Server sie ab, und die App zeigt die Fehlermeldung des Servers beim Logo-Feld

### Requirement: Vereinslogo entfernen
Das System SHALL dem Vereinsadmin in der Web-Version erlauben, das Logo des aktiven Vereins nach einer Bestätigung zu entfernen. Danach MUST die App überall nur noch den Vereinsnamen zeigen.

#### Scenario: Logo entfernen
- **WHEN** der Vereinsadmin "Logo entfernen" wählt und die Rückfrage bestätigt
- **THEN** ist das Logo gelöscht, und Startseite und Bereich "Verein" zeigen nur noch den Vereinsnamen

#### Scenario: Entfernen abbrechen
- **WHEN** der Vereinsadmin die Rückfrage zum Entfernen abbricht
- **THEN** bleibt das Logo gespeichert und angezeigt

### Requirement: Nur der Vereinsadmin pflegt das Logo
Das System MUST die Funktionen zum Hochladen und Entfernen des Logos nur Benutzern mit der Rolle Vereinsadmin im aktiven Verein anbieten. Kassier und Trainer MUST das Logo sehen, aber nicht ändern können.

#### Scenario: Trainer im Bereich "Verein"
- **WHEN** ein Benutzer, der im aktiven Verein nur Trainer ist, den Bereich "Verein" öffnet
- **THEN** sieht er das Vereinslogo, aber keine Schaltflächen zum Hochladen oder Entfernen

### Requirement: Vereinslogo für alle Benutzer anzeigen
Das System SHALL in der Web-Version allen angemeldeten Benutzern des aktiven Vereins dessen Logo im Kopf der Startseite neben dem Vereinsnamen und im Bereich "Verein" anzeigen. Hat der Verein kein Logo oder lässt es sich nicht laden, MUST nur der Vereinsname erscheinen, ohne Fehlermeldung und ohne leeren Platzhalter.

#### Scenario: Kassier sieht das Logo
- **WHEN** ein Kassier eines Vereins mit Logo die Startseite öffnet
- **THEN** sieht er im Kopf nach der ClubNesh-Bildmarke das Vereinslogo neben dem Vereinsnamen

#### Scenario: Verein ohne Logo
- **WHEN** ein Benutzer eines Vereins ohne Logo die Startseite öffnet
- **THEN** zeigt der Kopf die ClubNesh-Bildmarke und den Vereinsnamen, aber kein Vereinslogo

### Requirement: Logo des aktiven Vereins beim Vereinswechsel
Das System MUST immer das Logo des gerade aktiven Vereins anzeigen. Nach einem Vereinswechsel oder einer Abmeldung MUST kein Logo des vorherigen Vereins mehr sichtbar sein.

#### Scenario: Wechsel in einen Verein ohne Logo
- **WHEN** ein Benutzer mit Rollen in Verein A (mit Logo) und Verein B (ohne Logo) von A nach B wechselt
- **THEN** zeigt die App nur den Namen von Verein B und nicht das Logo von Verein A

### Requirement: Produktlogo von ClubNesh
Das System SHALL in der Web-Version das Produktlogo von ClubNesh (Bildmarke mit Schriftzug) auf den Seiten ohne Anmeldung (Login, Passwort vergessen, Link aus Einladung bzw. Passwort-Reset) und bei der Vereinsauswahl anzeigen. Nach der Anmeldung MUST der Kopf der Startseite oben links die ClubNesh-Bildmarke zeigen, vor dem Vereinslogo und dem Vereinsnamen. Der Browser-Tab MUST die Bildmarke als Favicon zeigen.

#### Scenario: Login-Seite
- **WHEN** jemand die Web-Version ohne Anmeldung öffnet
- **THEN** sieht er über dem Login-Formular das ClubNesh-Logo, und der Browser-Tab zeigt das ClubNesh-Favicon

#### Scenario: Startseite nach der Anmeldung
- **WHEN** ein angemeldeter Benutzer die Startseite öffnet
- **THEN** steht oben links im Kopf die ClubNesh-Bildmarke, rechts davon das Vereinslogo (falls vorhanden) und der Vereinsname

#### Scenario: Vereinsauswahl
- **WHEN** ein Benutzer mit Rollen in mehreren Vereinen nach dem Login die Vereinsauswahl sieht
- **THEN** steht das ClubNesh-Logo über der Liste der Vereine

### Requirement: Markenfarben im UI
Das System SHALL die Farben des ClubNesh-Logos in der ganzen App zurückhaltend einsetzen: Petrol für Bedienelemente wie Buttons, Links und Auswahl, Grün als Akzent für Ränder, Markierungen, Schalter und Ladeanzeigen. Text MUST dabei mindestens einen Kontrast von 4.5:1 zum Hintergrund haben, das helle Grün MUST deshalb nicht für Text verwendet werden.

#### Scenario: Karte mit Button
- **WHEN** ein Benutzer eine Seite mit einer Karte und einem Haupt-Button öffnet
- **THEN** hat die Karte oben einen grünen Rand, und der Button ist petrolfarben mit weisser Schrift

#### Scenario: Erfolgsmeldung
- **WHEN** die App eine Erfolgsmeldung zeigt
- **THEN** erscheint sie auf hellgrünem Grund mit grünem Rand und dunkler, gut lesbarer Schrift

### Requirement: Logos vorerst nur in der Web-Version
Das System MUST das Hochladen des Vereinslogos sowie die Anzeige von Vereinslogo und Produktlogo vorerst auf die Web-Version beschränken. In den Apps für Android und iOS MUST die Oberfläche unverändert bleiben.

#### Scenario: Android-App
- **WHEN** ein Vereinsadmin den Bereich "Verein" in der Android-App öffnet
- **THEN** sieht er keine Funktion zum Hochladen des Logos, und Startseite und Login zeigen kein Logo
