# membership-billing Specification

## Purpose

TBD - created by archiving change check-missing-invoice-emails. Update Purpose after archive.

## Requirements

### Requirement: Versandart vor der Freigabe anzeigen
Das System SHALL in einem Lauf mit Entwürfen vor "Freigeben und versenden" zeigen, wie viele Entwürfe per E-Mail und wie viele per Post gehen. Entwürfe mit Versandart E-Mail ohne Adresse MUST als eigene Liste "Ohne E-Mail – wird gedruckt" erscheinen, jeweils mit Link zum Entwurf. Der Bestätigungsdialog der Freigabe MUST diese Anzahl nennen. Die Freigabe bleibt trotzdem möglich.

#### Scenario: Lauf mit fehlenden Adressen
- **WHEN** ein Lauf 120 Entwürfe hat, davon 5 mit Versandart E-Mail ohne Adresse und 3 mit Versandart Post
- **THEN** zeigt der Lauf "112 per E-Mail, 8 per Post" und listet die 5 Entwürfe unter "Ohne E-Mail – wird gedruckt"

#### Scenario: Adresse im Entwurf nachtragen
- **WHEN** der Kassier in einem dieser 5 Entwürfe eine E-Mail-Adresse einträgt und speichert
- **THEN** verschwindet der Entwurf aus der Liste, und der Lauf zeigt "113 per E-Mail, 7 per Post"

#### Scenario: Freigabe trotz fehlender Adressen
- **WHEN** der Kassier den Lauf mit 5 Entwürfen ohne Adresse freigibt
- **THEN** nennt der Bestätigungsdialog "5 Rechnungen ohne E-Mail werden gedruckt", und nach der Bestätigung kommen diese 5 Rechnungen ins Sammel-PDF

### Requirement: Fehlende E-Mails beim Erstellen des Laufs melden
Das System SHALL nach dem Erstellen eines Laufs die Anzahl der Entwürfe ohne E-Mail-Adresse zusammen mit den übrigen Hinweisen zum Lauf melden.

#### Scenario: Lauf erstellt
- **WHEN** der Kassier einen Lauf erstellt und 4 Empfänger keine E-Mail-Adresse haben
- **THEN** meldet das System "4 Rechnungen ohne E-Mail-Adresse" mit Link zur Liste im Lauf
