# app-language Specification

## Purpose

TBD - created by archiving change add-language-switch. Update Purpose after archive.

## Requirements

### Requirement: Sprache der App wählen
Das System SHALL jedem angemeldeten Benutzer im Bereich "Verein" eine Auswahl der Sprache mit "Automatisch (Gerätesprache)", "Deutsch" und "English" anbieten. Die Namen der Sprachen MUST in der jeweiligen Sprache erscheinen. Eine gewählte Sprache MUST sofort ohne Neuladen gelten, auch für Seitentitel, Tabs und Datumsauswahl.

#### Scenario: Auf Deutsch umstellen
- **WHEN** ein Benutzer mit englisch eingestelltem Browser im Bereich "Verein" "Deutsch" wählt
- **THEN** erscheinen alle Texte der App sofort auf Deutsch

#### Scenario: Automatisch
- **WHEN** ein Benutzer "Automatisch (Gerätesprache)" wählt
- **THEN** erscheint die App in der Sprache des Geräts bzw. Browsers, und Deutsch, wenn diese weder Deutsch noch Englisch ist

### Requirement: Sprachwahl auf dem Gerät speichern
Das System SHALL die gewählte Sprache auf dem Gerät speichern und bei jedem Start der App verwenden, auch auf den Seiten vor der Anmeldung. Das Abmelden MUST die Wahl nicht zurücksetzen. Ohne gespeicherte Wahl MUST die Gerätesprache gelten.

#### Scenario: Neustart
- **WHEN** ein Benutzer "Deutsch" gewählt hat und die App bzw. die Seite später neu öffnet
- **THEN** erscheint bereits die Login-Seite auf Deutsch

#### Scenario: Abmelden
- **WHEN** ein Benutzer mit gewählter Sprache "English" sich abmeldet
- **THEN** bleibt die Login-Seite englisch
