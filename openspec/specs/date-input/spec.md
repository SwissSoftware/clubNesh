# date-input Specification

## Purpose

Legt fest, wie Benutzer in der ClubNesh-App Daten erfassen: per Texteingabe im Schweizer Format oder per Auswahl in einem Kalender. Beide Wege werden gleich validiert und liefern dasselbe Ergebnis.

## Requirements

### Requirement: Datum per Texteingabe erfassen
Jedes Datumsfeld SHALL weiterhin die Texteingabe erlauben. Es MUST die Formate `TT.MM.JJJJ`, `TT.MM.JJ` (als 20JJ), einstellige Tage und Monate sowie `JJJJ-MM-TT` annehmen. Ein ungültiges oder nicht existierendes Datum MUST die Meldung "Datum im Format TT.MM.JJJJ eingeben." anzeigen und das Feld als leer melden. Ein leeres Feld MUST als leer gelten und keine Fehlermeldung anzeigen.

#### Scenario: Schweizer Format tippen
- **WHEN** der Benutzer "18.12.2026" in ein Datumsfeld tippt
- **THEN** meldet das Feld das Datum 18. Dezember 2026 und zeigt keine Fehlermeldung

#### Scenario: Kurzes Jahr tippen
- **WHEN** der Benutzer "1.2.27" eintippt
- **THEN** meldet das Feld das Datum 1. Februar 2027

#### Scenario: Ungültiges Datum tippen
- **WHEN** der Benutzer "31.02.2026" eintippt
- **THEN** zeigt das Feld "Datum im Format TT.MM.JJJJ eingeben." und meldet kein Datum

#### Scenario: Feld leeren
- **WHEN** der Benutzer den Text im Datumsfeld vollständig löscht
- **THEN** meldet das Feld kein Datum und zeigt keine Fehlermeldung

### Requirement: Kalender öffnen
Jedes Datumsfeld SHALL eine Kalender-Schaltfläche neben der Texteingabe anzeigen. Ihre Bedienungshilfe-Beschriftung MUST den Feldnamen enthalten. Ein Tippen darauf MUST einen Kalender mit Monatsansicht öffnen. Er öffnet beim Monat des gültigen Datums im Feld, sonst beim aktuellen Monat. Die Woche MUST am Montag beginnen.

#### Scenario: Kalender bei leerem Feld
- **WHEN** das Feld "Eintritt" leer ist und der Benutzer die Kalender-Schaltfläche "Eintritt: Kalender öffnen" antippt
- **THEN** öffnet sich der Kalender beim aktuellen Monat, und die erste Wochentagsspalte ist "Mo"

#### Scenario: Kalender bei gefülltem Feld
- **WHEN** im Feld "05.03.2025" steht und der Benutzer den Kalender öffnet
- **THEN** zeigt der Kalender den März 2025 und hebt den 5. als gewähltes Datum hervor

#### Scenario: Kalender bei ungültigem Text
- **WHEN** im Feld der ungültige Text "32.13" steht und der Benutzer den Kalender öffnet
- **THEN** öffnet sich der Kalender beim aktuellen Monat, und kein Tag ist als gewählt markiert

### Requirement: Im Kalender navigieren
Der Kalender SHALL mit Schaltflächen zum vorherigen und nächsten Monat blättern, auch über Jahresgrenzen. Er MUST eine Jahresauswahl anbieten, mit der man ohne Monat-für-Monat-Blättern in ein anderes Jahr springt. Der heutige Tag MUST erkennbar hervorgehoben sein.

#### Scenario: Über den Jahreswechsel blättern
- **WHEN** der Kalender den Dezember 2026 zeigt und der Benutzer "Nächster Monat" antippt
- **THEN** zeigt der Kalender den Januar 2027

#### Scenario: Jahr für ein Geburtsdatum wählen
- **WHEN** der Benutzer im Kalender des Felds "Geburtsdatum" die Jahresauswahl öffnet und 2012 wählt
- **THEN** zeigt der Kalender denselben Monat im Jahr 2012

### Requirement: Datum im Kalender auswählen
Ein Tippen auf einen Tag SHALL den Kalender schliessen und das Datum ins Feld übernehmen. Das Feld MUST es im Format `TT.MM.JJJJ` anzeigen und genau so melden wie ein getipptes Datum. Eine Fehlermeldung zu einem ungültigen Text MUST verschwinden. Schliessen ohne Auswahl ("Abbrechen", Hintergrund, Zurück-Taste) MUST Feldinhalt und Wert unverändert lassen.

#### Scenario: Tag antippen
- **WHEN** der Benutzer im Kalender den 19. Juni 2027 antippt
- **THEN** schliesst sich der Kalender, das Feld zeigt "19.06.2027", und das Formular erhält das Datum 19. Juni 2027

#### Scenario: Auswahl ersetzt ungültigen Text
- **WHEN** im Feld "32.13" mit der Meldung "Datum im Format TT.MM.JJJJ eingeben." steht und der Benutzer im Kalender den 3. Januar 2027 wählt
- **THEN** zeigt das Feld "03.01.2027" ohne Fehlermeldung

#### Scenario: Abhängige Felder reagieren wie beim Tippen
- **WHEN** der Benutzer im Anlassformular den Beginn per Kalender auf den 19. Juni 2027 setzt und das Ende noch leer ist
- **THEN** übernimmt das Ende-Datum den 19.06.2027 wie bei einer Texteingabe

#### Scenario: Kalender abbrechen
- **WHEN** im Feld "05.03.2025" steht und der Benutzer den Kalender öffnet, zu einem anderen Monat blättert und "Abbrechen" antippt
- **THEN** schliesst sich der Kalender, und das Feld zeigt weiterhin "05.03.2025"

### Requirement: Kalender auf allen Plattformen
Der Kalender SHALL im Web, auf iOS und auf Android gleich aussehen und gleich funktionieren. Er MUST in der Expo-Go-Laufzeit ohne eigenen Native-Build laufen. Monats- und Wochentagsnamen MUST in der Sprache der App erscheinen (Deutsch, Englisch).

#### Scenario: Englische Oberfläche
- **WHEN** die App auf Englisch eingestellt ist und der Benutzer den Kalender für März 2025 öffnet
- **THEN** zeigt der Kalender "March 2025" und die Wochentage beginnen mit "Mo"

#### Scenario: Web-Version
- **WHEN** der Benutzer die Web-Version im Browser nutzt und die Kalender-Schaltfläche antippt
- **THEN** öffnet sich derselbe Kalender wie in der mobilen App, nicht der Datumsdialog des Browsers
