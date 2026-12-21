# Spec Delta

## Purpose

Erstellt die Beitragsrechnungen eines Vereins als Schweizer QR-Rechnungen, versendet sie per Knopfdruck per E-Mail und stellt sie als PDF bereit. Damit wird der Rechnungsteil von Clubdesk abgelöst.

## ADDED Requirements

### Requirement: Rechnungslauf erstellen
Das System SHALL dem Kassier einen Rechnungslauf mit Titel (z. B. "Clanarina 2027"), Stichtag, Rechnungsdatum, Zahlungsfrist und einer Auswahl von Gruppen erstellen lassen. Aus der Beitragsberechnung MUST pro Rechnungsempfänger eine Rechnung im Entwurf entstehen. Mitglieder, die für denselben Titel schon eine nicht stornierte Rechnung haben, MUST übersprungen werden.

#### Scenario: Hauptlauf
- **WHEN** der Kassier den Lauf "Clanarina 2027" für die vier Tanzgruppen erstellt
- **THEN** entsteht pro Familienpaket eine Rechnung an den Haushalt und pro übrigem beitragspflichtigem Mitglied eine Einzelrechnung, und kein Mitglied eines Pakets erhält zusätzlich eine Einzelrechnung

#### Scenario: Lauf zweimal erstellen
- **WHEN** der Kassier denselben Lauf nach dem Hinzufügen eines neuen Mitglieds erneut erstellt
- **THEN** entsteht nur für das neue Mitglied eine Rechnung

#### Scenario: Passivlauf separat
- **WHEN** der Kassier einen Lauf "Passivbeitrag 2027" nur für die Gruppe "Pasivni Clanovi" erstellt
- **THEN** enthält der Lauf nur Passivmitglieder, und der Hauptlauf bleibt davon unberührt

### Requirement: Rechnungsempfänger
Das System SHALL die Rechnung eines Haushalts an dessen Rechnungsempfänger richten. Ist keiner festgelegt, MUST der am Stichtag älteste Erwachsene mit E-Mail-Adresse gelten, sonst der älteste Erwachsene. Die Einzelrechnung eines Kindes MUST an den ersten Erziehungsberechtigten gehen oder, wenn keiner erfasst ist, an die Adresse des Kindes mit der Zeile "An die Eltern von <Vorname Nachname>".

#### Scenario: Haushalt ohne festgelegten Empfänger
- **WHEN** ein Haushalt ohne festgelegten Rechnungsempfänger ein Familienpaket erhält und darin der Vater keine E-Mail-Adresse hat, die jüngere Mutter aber schon
- **THEN** ist die Rechnung an die Mutter gerichtet, unabhängig davon, welche Erwachsenen das Paket abdeckt

#### Scenario: Kind ohne Erziehungsberechtigten
- **WHEN** für ein 9-jähriges Mitglied ohne erfassten Erziehungsberechtigten eine Einzelrechnung entsteht
- **THEN** ist die Rechnung an "An die Eltern von <Vorname Nachname>" an der Adresse des Kindes gerichtet

### Requirement: Positionen
Das System SHALL jede Rechnung mit nummerierten Positionen aus Beschreibung, Menge, Einzelpreis und Preis in CHF erstellen. Beiträge erscheinen als Position pro Gruppe, Funktionsbeitrag, Familienpaket (mit den Vornamen der abgedeckten Mitglieder) oder Rabatt.

#### Scenario: Paket mit Leiterrabatt
- **WHEN** eine Rechnung für "Familienpaket 1" mit Leiterrabatt entsteht
- **THEN** enthält sie die Positionen "Familienpaket 1 (Vornamen)" CHF 400.00 und "Rabatt Leiter" CHF -100.00 und das Total CHF 300.00

### Requirement: Entwürfe prüfen
Das System SHALL Entwürfe änderbar halten (Positionen hinzufügen, ändern, entfernen, Entwurf löschen). Zu jedem Entwurf MUST eine PDF-Vorschau abrufbar sein.

#### Scenario: Manuelle Korrektur
- **WHEN** der Kassier einem Entwurf eine Position "Kostüm" CHF 50 hinzufügt
- **THEN** zeigen der Entwurf und seine PDF-Vorschau das neue Total

### Requirement: Freigeben und versenden per Knopfdruck
Das System SHALL alle Entwürfe eines Laufs mit einer Aktion freigeben und versenden. Bei der Freigabe erhält jede Rechnung die nächste Rechnungsnr und eine Zahlungsreferenz und ist danach unveränderlich. Rechnungen an Empfänger mit Versandart E-Mail und E-Mail-Adresse gehen per E-Mail; alle übrigen kommen in ein Sammel-PDF zum Drucken.

#### Scenario: Ein Klick
- **WHEN** der Kassier im Lauf mit 120 Entwürfen "Freigeben und versenden" bestätigt, wobei 70 Empfänger eine E-Mail-Adresse haben
- **THEN** sind 120 Rechnungen nummeriert und freigegeben, 70 E-Mails sind versandt, und ein Sammel-PDF mit 50 Rechnungen steht zum Download bereit

#### Scenario: Kein Zahlungskonto
- **WHEN** der Verein kein Standardkonto für Rechnungen hat und der Kassier "Freigeben und versenden" wählt
- **THEN** lehnt das System die Freigabe ab und verweist auf die Vereinseinstellungen

#### Scenario: Freigegebene Rechnung ändern
- **WHEN** der Kassier eine freigegebene Rechnung ändern will
- **THEN** bietet das System nur Storno an

### Requirement: Einzelrechnung
Das System SHALL dem Kassier erlauben, ausserhalb eines Laufs eine Rechnung an ein Mitglied, einen Haushalt oder eine Firma (z. B. Sponsor) mit frei wählbaren Positionen zu erstellen, freizugeben und zu versenden.

#### Scenario: Sponsorenrechnung
- **WHEN** der Kassier für den Sponsor "Gasthof Muster" eine Rechnung "Sponsoring 2027" über CHF 500 erstellt und freigibt
- **THEN** erhält sie die nächste Rechnungsnr und eine Referenz und erscheint in den offenen Posten

### Requirement: Rechnungs-PDF mit QR-Zahlteil
Das System SHALL pro Rechnung ein einseitiges A4-PDF erzeugen. Es enthält Logo und Vereinsname oben rechts, die Absenderzeile über der Empfängeradresse (für Fensterkuverts links), Anrede, Rechnungsnr, Datum und "Zahlbar bis", den Titel, den Einleitungstext, die Positionstabelle mit Total, die Grussformel und unten den QR-Zahlteil mit Empfangsschein. Die zusätzlichen Informationen MUST "Rechnungsnr: <Nr>" und den Titel enthalten.

#### Scenario: Zahlteil gemäss Standard
- **WHEN** eine Rechnung über das Standardkonto mit QR-IBAN freigegeben wird
- **THEN** enthält der Zahlteil die QR-IBAN mit Kontoinhaber und dessen Adresse, eine QR-Referenz mit dem Präfix des Kontos, Betrag, Zahlungspflichtigen und einen QR-Code, den Schweizer Banking-Apps lesen können

#### Scenario: Konto ohne QR-IBAN
- **WHEN** das Standardkonto eine normale IBAN hat
- **THEN** verwendet der Zahlteil eine Creditor Reference (ISO 11649)

### Requirement: PDF-Download
Das System SHALL jede freigegebene Rechnung einzeln als PDF und einen ganzen Lauf als Sammel-PDF oder als ZIP mit Einzel-PDFs zum Download anbieten.

#### Scenario: Kontrolle vor dem Druck
- **WHEN** der Kassier im Lauf "Sammel-PDF (Post)" wählt
- **THEN** erhält er ein PDF mit allen Rechnungen des Laufs ohne E-Mail-Versand, eine Rechnung pro Seite

### Requirement: Versandstatus
Das System SHALL pro Rechnung den Versandstatus anzeigen (per E-Mail versandt, Versand fehlgeschlagen, zum Drucken). Fehlgeschlagene Rechnungen MUST sich erneut versenden oder ins Sammel-PDF übernehmen lassen.

#### Scenario: Unzustellbare E-Mail
- **WHEN** der Versand an eine E-Mail-Adresse fehlschlägt
- **THEN** wird die Rechnung als "Versand fehlgeschlagen" markiert und kann nach Korrektur der Adresse erneut versendet werden

### Requirement: Storno
Das System SHALL dem Kassier erlauben, eine freigegebene, nicht bezahlte Rechnung mit Grund zu stornieren. Die Rechnungsnr MUST erhalten bleiben und darf nicht neu vergeben werden.

#### Scenario: Austritt vor Zahlung
- **WHEN** der Kassier die offene Rechnung eines ausgetretenen Mitglieds mit Grund "Austritt" storniert
- **THEN** ist die Rechnung storniert, nicht mehr in den offenen Posten, und eine später eingehende Zahlung mit dieser Referenz wird zur manuellen Prüfung markiert

### Requirement: Rechnungsübersicht
Das System SHALL alle Rechnungen mit Nummer, Empfänger, Titel, Betrag, Fälligkeit und Status (Entwurf, offen, teilbezahlt, bezahlt, überfällig, storniert) auflisten, filterbar nach Status, Lauf und Zeitraum, und als CSV exportierbar machen.

#### Scenario: Überfällige Rechnungen
- **WHEN** der Kassier nach Status "überfällig" filtert
- **THEN** zeigt die Liste alle offenen oder teilbezahlten Rechnungen, deren Zahlungsfrist abgelaufen ist
