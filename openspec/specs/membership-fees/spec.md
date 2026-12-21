# membership-fees Specification

## Purpose

TBD - created by archiving change check-missing-invoice-emails. Update Purpose after archive.

## Requirements

### Requirement: Empfänger ohne E-Mail in der Vorschau
Das System SHALL in der Beitragsvorschau getrennt von "zu prüfen" eine Liste "Ohne E-Mail" zeigen. Sie enthält jeden Rechnungsempfänger mit Versandart E-Mail, für den sich keine E-Mail-Adresse ermitteln lässt. Die Adresse MUST so ermittelt werden wie beim Erstellen der Entwürfe. Pro Eintrag stehen Empfänger, betroffene Mitglieder und der Hinweis "geht per Post". Die Liste MUST weder Beträge noch Regeln ändern.

#### Scenario: Haushalt mit E-Mail beim Empfänger
- **WHEN** ein Haushalt mit zwei tanzenden Erwachsenen und einem tanzenden Kind ein Familienpaket erhält und der Rechnungsempfänger eine E-Mail-Adresse hat
- **THEN** erscheint der Haushalt nicht unter "Ohne E-Mail", auch wenn das Kind keine eigene E-Mail hat

#### Scenario: Einzelmitglied ohne E-Mail
- **WHEN** ein tanzendes Einzelmitglied mit Versandart E-Mail keine E-Mail-Adresse hat
- **THEN** zeigt die Vorschau das Mitglied unter "Ohne E-Mail" mit "geht per Post", und sein Beitrag bleibt unverändert

#### Scenario: Kind mit Erziehungsberechtigtem
- **WHEN** ein Kind ohne eigene E-Mail einzeln berechnet wird und sein erster Erziehungsberechtigter eine E-Mail-Adresse hat
- **THEN** erscheint das Kind nicht unter "Ohne E-Mail"

#### Scenario: Versandart Post
- **WHEN** ein Mitglied ohne E-Mail-Adresse die Versandart Post hat
- **THEN** erscheint es nicht unter "Ohne E-Mail"
