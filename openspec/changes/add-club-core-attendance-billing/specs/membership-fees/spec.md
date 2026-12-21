# Spec Delta

## Purpose

Berechnet die Beiträge jedes Mitglieds bzw. Haushalts aus Gruppenzugehörigkeit, Funktionen und Familienpaketen. Der Verein pflegt nur noch seine Gruppen und muss Familien nicht mehr von Hand erkennen.

## ADDED Requirements

### Requirement: Gruppenbeitrag
Das System SHALL pro Gruppe einen optionalen Jahresbeitrag in CHF verwalten. Ein Mitglied ohne Funktion in einer Gruppe mit Beitrag MUST deren Beitrag schulden, ausser es schuldet einen Leiterbeitrag (siehe "Beitrag für Funktionen"). Ist ein Mitglied in mehreren Gruppen mit Beitrag, MUST es jeden dieser Beiträge schulden.

#### Scenario: Beitrag gemäss Gruppe
- **WHEN** die Gruppenbeiträge Deciji Ansambl 200, Pripremni Ansambl 280, 1. Ansambl 360 und Rekreativni Ansambl 200 betragen und ein erwachsenes Mitglied ohne Haushalt nur in "1. Ansambl" tanzt
- **THEN** schuldet es CHF 360 mit der Position "1. Ansambl"

#### Scenario: Gruppe ohne Beitrag
- **WHEN** ein Mitglied nur in der Gruppe "Vorstand" ohne Beitrag ist
- **THEN** schuldet es keinen Beitrag

### Requirement: Beitrag für Funktionen
Das System SHALL pro Funktion einen optionalen Funktionsbeitrag verwalten (z. B. Leiter CHF 100). Er MUST pro Mitglied höchstens einmal anfallen, auch wenn es die Funktion in mehreren Gruppen hat. Der Beitrag einer Leiterfunktion MUST alle Gruppenbeiträge des Mitglieds in den ausgewählten Gruppen ersetzen, auch in Gruppen, in denen es ohne Funktion ist. Der Beitrag einer anderen Funktion MUST nur die Gruppenbeiträge der Gruppen ersetzen, in denen das Mitglied diese Funktion hat.

#### Scenario: Leiter zweier Gruppen
- **WHEN** ein Mitglied in "Pripremni Ansambl" und "1. Ansambl" die Funktion "Umetnicki Rukovodilac" mit Funktionsbeitrag CHF 100 hat
- **THEN** schuldet es CHF 100 mit der Position "Leiterbeitrag" und keine Gruppenbeiträge für diese zwei Gruppen

#### Scenario: Leiter tanzt in einer weiteren Gruppe
- **WHEN** ein Mitglied in "Pripremni Ansambl" (Beitrag CHF 200) die Leiterfunktion "Trainer" mit Funktionsbeitrag CHF 100 hat und in "1. Ansambl" (Beitrag CHF 360) ohne Funktion tanzt
- **THEN** schuldet es nur CHF 100 mit der Position "Leiterbeitrag" und keinen Gruppenbeitrag

#### Scenario: Funktion ohne Leiterkennzeichen
- **WHEN** ein Mitglied in "Sponsoren" eine Funktion ohne Leiterkennzeichen mit Funktionsbeitrag CHF 50 hat und in "1. Ansambl" ohne Funktion tanzt
- **THEN** schuldet es CHF 50 für die Funktion und CHF 360 für "1. Ansambl"

### Requirement: Familienpakete definieren
Das System SHALL dem Kassier erlauben, Familienpakete mit Name, Betrag, Anzahl abgedeckter Erwachsener und mindestens einem Kind zu definieren, zusammen mit Altersgrenzen (Kinder bis 16, Erwachsene ab 18) und einem Rabatt pro Leiter im Paket.

#### Scenario: Pakete des Vereins
- **WHEN** der Kassier "Familienpaket 1" (1 Erwachsener, CHF 400) und "Familienpaket 2" (2 Erwachsene, CHF 600) mit Kinder bis 16 und Leiterrabatt CHF 100 erfasst
- **THEN** stehen beide Pakete für die Beitragsberechnung zur Verfügung

### Requirement: Familienpaket anwenden
Das System SHALL für jeden Haushalt mit mindestens einem beitragspflichtigen Erwachsenen und einem beitragspflichtigen Kind das Paket mit der grössten passenden Erwachsenenzahl anwenden. Das Alter gilt am Stichtag des Laufs. Das Paket MUST die Beiträge aller Kinder und der abgedeckten Erwachsenen ersetzen.

#### Scenario: Ein Elternteil tanzt
- **WHEN** in einem Haushalt die Mutter (40) in "Rekreativni Ansambl" und zwei Kinder (8 und 12) in "Deciji Ansambl" tanzen
- **THEN** schuldet der Haushalt CHF 400 für "Familienpaket 1", und für die drei Mitglieder entstehen keine weiteren Beiträge

#### Scenario: Beide Eltern tanzen
- **WHEN** in einem Haushalt beide Eltern in "1. Ansambl" und ein Kind (14) in "Pripremni Ansambl" tanzen
- **THEN** schuldet der Haushalt CHF 600 für "Familienpaket 2"

#### Scenario: Weitere Erwachsene
- **WHEN** in einem Haushalt drei Erwachsene und ein Kind tanzen
- **THEN** gilt "Familienpaket 2" für zwei Erwachsene und das Kind, und der dritte Erwachsene schuldet seinen Gruppenbeitrag zusätzlich

#### Scenario: Kind über der Altersgrenze
- **WHEN** in einem Haushalt die Mutter und ein 17-jähriges Kind tanzen und kein Kind bis 16
- **THEN** wird kein Paket angewendet, und beide schulden ihre Gruppenbeiträge einzeln

### Requirement: Leiter im Familienpaket
Das System SHALL einen Leiter als beitragspflichtigen Erwachsenen des Haushalts zählen und den Paketbetrag pro Leiter im Paket um den Leiterrabatt reduzieren. Der Funktionsbeitrag des Leiters MUST dabei nicht zusätzlich anfallen.

#### Scenario: Leiterin mit Kind
- **WHEN** eine Leiterin (Funktionsbeitrag CHF 100) und ihr Kind (10) in "Deciji Ansambl" einen Haushalt bilden
- **THEN** schuldet der Haushalt "Familienpaket 1" CHF 400 abzüglich "Rabatt Leiter" CHF 100, also CHF 300

### Requirement: Kinder ohne beitragspflichtige Eltern
Das System SHALL für Kinder, in deren Haushalt kein beitragspflichtiger Erwachsener ist, den Beitrag pro Kind einzeln berechnen.

#### Scenario: Geschwister ohne tanzende Eltern
- **WHEN** zwei Geschwister (9 und 13) in "Deciji Ansambl" bzw. "Pripremni Ansambl" tanzen und die Eltern keine beitragspflichtigen Mitglieder sind
- **THEN** entstehen zwei Einzelbeiträge über CHF 200 und CHF 280

### Requirement: Unklare Fälle melden
Das System SHALL Mitglieder ohne Geburtsdatum in einem Haushalt mit Kindern und unbestätigte Haushaltsvorschläge als "zu prüfen" melden. Diese Mitglieder MUST einzeln berechnet werden, bis der Fall geklärt ist.

#### Scenario: Fehlendes Geburtsdatum
- **WHEN** in einem Haushalt mit einem tanzenden Kind ein tanzender Erwachsener kein Geburtsdatum hat
- **THEN** zeigt die Vorschau den Haushalt unter "zu prüfen" mit Grund "Geburtsdatum fehlt" und berechnet die Mitglieder einzeln

### Requirement: Beitragsvorschau
Das System SHALL für einen Stichtag und eine Auswahl von Gruppen eine Vorschau anzeigen: pro Rechnungsempfänger die Mitglieder, die angewendete Regel (Gruppenbeitrag, Funktionsbeitrag, Paket, Rabatt) und den Betrag. Dazu kommen die Summen pro Regel, die Gesamtsumme und die Liste "zu prüfen". Die Vorschau MUST nichts speichern.

#### Scenario: Vorschau Hauptlauf
- **WHEN** der Kassier die Vorschau für die vier Tanzgruppen mit Stichtag 1.1.2027 öffnet
- **THEN** sieht er die Anzahl Familienpakete 1 und 2, Einzelbeiträge, Leiterbeiträge und die Gesamtsumme, ohne dass Rechnungen entstehen

#### Scenario: Separater Lauf für Passivmitglieder
- **WHEN** die Gruppe "Pasivni Clanovi" einen Beitrag von CHF 100 hat und der Kassier eine Vorschau nur für diese Gruppe öffnet
- **THEN** enthält sie nur die Passivmitglieder mit je CHF 100 und keine Familienpakete
