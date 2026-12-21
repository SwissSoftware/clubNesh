# member-management Specification

## Purpose

TBD - created by archiving change check-missing-invoice-emails. Update Purpose after archive.

## Requirements

### Requirement: Mitglieder ohne E-Mail filtern
Das System SHALL die Mitgliederliste mit dem Filter "Ohne E-Mail" auf Mitglieder einschränken, die keine eigene E-Mail-Adresse haben. Bei Mitgliedern mit Erziehungsberechtigtem MUST die E-Mail des ersten Erziehungsberechtigten bzw. die des verknüpften Mitglieds als vorhanden gelten. Der Filter MUST sich mit den übrigen Filtern kombinieren lassen.

#### Scenario: Aktive ohne E-Mail
- **WHEN** der Vereinsadmin die Filter "Ohne E-Mail" und Status "aktiv" setzt
- **THEN** zeigt die Liste alle aktiven Mitglieder ohne E-Mail-Adresse

#### Scenario: Kind mit Erziehungsberechtigtem
- **WHEN** ein Kind keine eigene E-Mail hat, sein erster Erziehungsberechtigter aber schon
- **THEN** erscheint das Kind nicht im Filter "Ohne E-Mail"

#### Scenario: Nur E-Mail-Alternative erfasst
- **WHEN** bei einem Mitglied nur die alternative E-Mail-Adresse erfasst ist
- **THEN** erscheint es im Filter "Ohne E-Mail", weil Rechnungen nur an die Haupt-E-Mail gehen

### Requirement: Haushaltsempfänger ohne E-Mail melden
Das System SHALL in der Haushaltsübersicht jeden Haushalt markieren, dessen Rechnungsempfänger keine E-Mail-Adresse hat. Hat ein anderes erwachsenes Haushaltsmitglied eine E-Mail-Adresse, MUST das System es als Empfänger vorschlagen und den Wechsel mit einer Aktion erlauben.

#### Scenario: Gewählter Empfänger ohne E-Mail
- **WHEN** der Vereinsadmin den Vater ohne E-Mail als Empfänger gewählt hat und die Mutter eine E-Mail-Adresse hat
- **THEN** zeigt die Haushaltsübersicht "Empfänger ohne E-Mail – Mutter vorschlagen", und ein Klick setzt die Mutter als Empfängerin

#### Scenario: Haushalt ganz ohne E-Mail
- **WHEN** kein Mitglied des Haushalts eine E-Mail-Adresse hat
- **THEN** zeigt die Haushaltsübersicht "Keine E-Mail im Haushalt – Rechnung geht per Post" ohne Vorschlag

#### Scenario: Mehrere E-Mails, keine Wahl getroffen
- **WHEN** beide Eltern eine E-Mail-Adresse haben und der Admin keinen Empfänger gewählt hat
- **THEN** gilt automatisch der ältere Elternteil mit E-Mail als Empfänger, und der Haushalt wird nicht markiert
