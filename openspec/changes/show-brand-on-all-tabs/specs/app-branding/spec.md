# Spec Delta

## MODIFIED Requirements

### Requirement: Produktlogo von ClubNesh
Das System SHALL in der Web-Version das Produktlogo von ClubNesh (Bildmarke mit Schriftzug) auf den Seiten ohne Anmeldung (Login, Passwort vergessen, Link aus Einladung bzw. Passwort-Reset) und bei der Vereinsauswahl anzeigen. Nach der Anmeldung MUST das ClubNesh-Logo auf jedem Tab und jeder Unterseite im Kopf rechts oben stehen, in der Web-Version mit Schriftzug, in den Apps für Android und iOS nur als Bildmarke. Der Browser-Tab MUST die Bildmarke als Favicon zeigen.

#### Scenario: Login-Seite
- **WHEN** jemand die Web-Version ohne Anmeldung öffnet
- **THEN** sieht er über dem Login-Formular das ClubNesh-Logo, und der Browser-Tab zeigt das ClubNesh-Favicon

#### Scenario: Startseite nach der Anmeldung
- **WHEN** ein angemeldeter Benutzer die Startseite in der Web-Version öffnet
- **THEN** steht links im Kopf das Vereinslogo (falls vorhanden) mit dem Vereinsnamen und rechts oben das ClubNesh-Logo mit Schriftzug

#### Scenario: Anderer Tab in der Web-Version
- **WHEN** ein angemeldeter Benutzer in der Web-Version den Tab "Mitglieder", "Gruppen", "Finanzen", "Anlässe" oder "Verein" öffnet
- **THEN** steht rechts oben im Kopf das ClubNesh-Logo mit Schriftzug, an derselben Stelle wie auf der Startseite

#### Scenario: Unterseite mit Zurück-Pfeil
- **WHEN** ein angemeldeter Benutzer eine Unterseite öffnet, z. B. die Details eines Mitglieds
- **THEN** bleiben Zurück-Pfeil und Seitentitel links, und rechts oben steht weiterhin das ClubNesh-Logo

#### Scenario: Tab in der App
- **WHEN** ein angemeldeter Benutzer in der Android- oder iOS-App einen beliebigen Tab oder eine Unterseite öffnet
- **THEN** steht rechts oben im Kopf die ClubNesh-Bildmarke ohne Schriftzug

#### Scenario: Vereinsauswahl
- **WHEN** ein Benutzer mit Rollen in mehreren Vereinen nach dem Login die Vereinsauswahl sieht
- **THEN** steht das ClubNesh-Logo über der Liste der Vereine

### Requirement: Vereinslogo für alle Benutzer anzeigen
Das System SHALL in der Web-Version allen angemeldeten Benutzern des aktiven Vereins dessen Logo anzeigen: im Kopf der Startseite neben dem Vereinsnamen, im Kopf aller anderen Tabs und ihrer Unterseiten links neben dem Seitentitel (ohne Vereinsnamen) und im Bereich "Verein". Hat der Verein kein Logo oder lässt es sich nicht laden, MUST auf der Startseite nur der Vereinsname und auf den anderen Seiten nur der Seitentitel erscheinen, ohne Fehlermeldung und ohne leeren Platzhalter.

#### Scenario: Kassier sieht das Logo
- **WHEN** ein Kassier eines Vereins mit Logo die Startseite öffnet
- **THEN** sieht er links im Kopf das Vereinslogo neben dem Vereinsnamen

#### Scenario: Vereinslogo auf einem anderen Tab
- **WHEN** ein angemeldeter Benutzer eines Vereins mit Logo in der Web-Version den Tab "Mitglieder", "Gruppen", "Finanzen", "Anlässe" oder "Verein" öffnet
- **THEN** steht im Kopf links das Vereinslogo und daneben der Seitentitel, ohne Vereinsnamen, und rechts oben das ClubNesh-Logo

#### Scenario: Vereinslogo auf einer Unterseite
- **WHEN** ein angemeldeter Benutzer eines Vereins mit Logo in der Web-Version eine Unterseite öffnet, z. B. die Details eines Mitglieds
- **THEN** steht im Kopf links der Zurück-Pfeil, dann das Vereinslogo und der Seitentitel

#### Scenario: Verein ohne Logo
- **WHEN** ein Benutzer eines Vereins ohne Logo die Startseite oder einen anderen Tab öffnet
- **THEN** zeigt der Kopf links nur den Vereinsnamen (Startseite) bzw. den Seitentitel (andere Tabs) und rechts oben das ClubNesh-Logo, aber kein Vereinslogo und keinen leeren Platz dafür

### Requirement: Logos vorerst nur in der Web-Version
Das System MUST das Hochladen des Vereinslogos sowie die Anzeige des Vereinslogos vorerst auf die Web-Version beschränken. Das Produktlogo von ClubNesh MUST in den Apps für Android und iOS nur im Kopf der Seiten nach der Anmeldung erscheinen, als Bildmarke ohne Schriftzug. Login, Passwort vergessen, Links aus E-Mails und die Vereinsauswahl MUST in den Apps unverändert bleiben.

#### Scenario: Android-App
- **WHEN** ein Vereinsadmin den Bereich "Verein" in der Android-App öffnet
- **THEN** sieht er keine Funktion zum Hochladen des Logos und kein Vereinslogo, aber rechts oben die ClubNesh-Bildmarke

#### Scenario: Login in der App
- **WHEN** jemand die iOS- oder Android-App ohne Anmeldung öffnet
- **THEN** zeigt die Login-Seite wie bisher den Text-Schriftzug "ClubNesh" und kein Logo-Bild
