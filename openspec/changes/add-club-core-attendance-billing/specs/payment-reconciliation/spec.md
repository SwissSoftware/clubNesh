# Spec Delta

## Purpose

Ordnet eingehende Zahlungen aus Bankdateien, TWINT/RaiseNow und PayPal den Rechnungen zu, damit der Kassier ohne manuelles Abhaken weiss, wer bezahlt hat, und säumige Mitglieder gezielt erinnern kann.

## ADDED Requirements

### Requirement: camt-Datei importieren
Das System SHALL ISO-20022-Dateien camt.053 und camt.054 (XML, auch als ZIP) importieren und dabei jede Gutschrift mit Buchungsdatum, Betrag, Referenz, Auftraggeber, Adresse und Mitteilung als Zahlung speichern. Das Zahlungskonto MUST anhand der IBAN in der Datei erkannt werden. Belastungen MUST ignoriert werden.

#### Scenario: Konto erkannt
- **WHEN** der Kassier eine camt.054-Datei des Vereinskontos importiert
- **THEN** werden die Gutschriften dem Vereinskonto zugeordnet und die Belastungen nicht gespeichert

#### Scenario: Unbekanntes Konto
- **WHEN** die IBAN in der Datei keinem Zahlungskonto des Vereins entspricht
- **THEN** lehnt das System den Import ab und nennt die IBAN aus der Datei

#### Scenario: Ungültige Datei
- **WHEN** der Kassier eine Datei hochlädt, die kein gültiges camt.053- oder camt.054-Dokument ist
- **THEN** lehnt das System den Import ab und speichert keine Zahlungen

### Requirement: Bank-CSV mit Mapping importieren
Das System SHALL CSV-Dateien aus dem E-Banking importieren. Pro Zahlungskonto MUST eine Spaltenzuordnung (Datum, Betrag bzw. Gutschrift, Text bzw. Auftraggeber, Referenz, Datumsformat, Dezimal- und Tausendertrennzeichen) gespeichert und bei späteren Importen wiederverwendet werden. Für Referenzen, die im Freitext stehen, MUST eine 27-stellige QR-Referenz erkannt werden.

#### Scenario: Erster Import mit Mapping
- **WHEN** der Kassier zum ersten Mal eine Bank-CSV für das Vereinskonto hochlädt und die Spalten zuordnet
- **THEN** zeigt das System eine Vorschau der erkannten Gutschriften und speichert die Zuordnung für dieses Konto

#### Scenario: Betrag mit Tausendertrennzeichen
- **WHEN** die CSV den Betrag "1'600.00" enthält
- **THEN** wird die Zahlung mit CHF 1600.00 gespeichert

### Requirement: RaiseNow/TWINT-CSV importieren
Das System SHALL den Transaktionsexport von RaiseNow als CSV importieren und dabei jede einzelne Zahlung mit Datum, Betrag, Name, E-Mail bzw. Telefon des Zahlenden und Zahlungsart speichern. Erscheint die Sammelauszahlung von RaiseNow später in einer Bankdatei, MUST sie als "Sammelauszahlung" markiert und weder Rechnungen zugeordnet noch doppelt gezählt werden.

#### Scenario: Sammelauszahlung im Kontoauszug
- **WHEN** zuerst die RaiseNow-CSV mit drei Zahlungen und danach eine camt-Datei mit der Gutschrift "RaiseNow Payout" importiert wird
- **THEN** werden die drei Zahlungen einzeln zugeordnet, und die Auszahlung erscheint als Sammelauszahlung ohne Zuordnung

### Requirement: PayPal-CSV importieren
Das System SHALL den Aktivitätenexport von PayPal als CSV importieren. Dabei MUST es nur abgeschlossene Zahlungseingänge in CHF mit Bruttobetrag, Gebühr, Name und E-Mail des Zahlenden speichern und den Bruttobetrag der Rechnung gutschreiben.

#### Scenario: PayPal-Gebühr
- **WHEN** eine PayPal-Zahlung über CHF 200.00 mit Gebühr CHF 6.20 importiert wird
- **THEN** wird der Rechnung CHF 200.00 gutgeschrieben und die Gebühr bei der Zahlung angezeigt

### Requirement: Doppelte Zahlungen erkennen
Das System SHALL bereits importierte Zahlungen bei jedem Format erkennen und nicht erneut speichern. Dazu dient die Transaktions-ID aus der Datei oder, falls keine vorhanden ist, die Kombination aus Konto, Datum, Betrag, Referenz und Auftraggeber.

#### Scenario: Datei doppelt importiert
- **WHEN** der Kassier dieselbe Datei zweimal importiert
- **THEN** meldet das System beim zweiten Import "0 neue Zahlungen, 25 bereits vorhanden" und ändert nichts

### Requirement: Importprotokolle
Das System SHALL zu jedem Import ein Protokoll mit Zeitpunkt, Benutzer, Datei, Format, Konto und den Anzahlen neu, bereits vorhanden, automatisch zugeordnet und zu prüfen führen. Ein Import MUST sich rückgängig machen lassen: Seine Zahlungen und deren Zuordnungen werden entfernt, und die Rechnungsstatus werden neu berechnet.

#### Scenario: Falsche Datei rückgängig
- **WHEN** der Kassier einen Import im Protokoll rückgängig macht
- **THEN** sind dessen Zahlungen entfernt, betroffene Rechnungen wieder offen, und das Protokoll zeigt den Import als rückgängig gemacht

### Requirement: Automatische Zuordnung per Referenz
Das System SHALL eine Zahlung automatisch der Rechnung zuordnen, deren Zahlungsreferenz übereinstimmt. Danach MUST der Status der Rechnung aus der Summe der zugeordneten Zahlungen folgen: bezahlt, teilbezahlt oder überzahlt. Das gilt auch für Rechnungen, die aus Clubdesk importiert wurden (Change `import-clubdesk-invoices`). Nur Referenzen, zu denen es in ClubNesh keine Rechnung gibt, MUST in die Liste "zu prüfen" gehen.

#### Scenario: Exakte Zahlung
- **WHEN** eine Zahlung über CHF 200 mit der Referenz einer offenen Rechnung über CHF 200 importiert wird
- **THEN** ist die Rechnung bezahlt, mit Zahlungsdatum

#### Scenario: Teilzahlung
- **WHEN** eine Zahlung über CHF 200 für eine Rechnung über CHF 600 importiert wird
- **THEN** ist die Rechnung teilbezahlt mit offenem Betrag CHF 400

#### Scenario: Überzahlung
- **WHEN** eine Zahlung über CHF 400 für eine Rechnung über CHF 360 importiert wird
- **THEN** ist die Rechnung bezahlt und die Zahlung als Überzahlung von CHF 40 zur Prüfung markiert

### Requirement: Zuordnungsvorschläge ohne Referenz
Das System SHALL für Zahlungen ohne Referenz, etwa TWINT-Gutschriften mit "NACHNAME, VORNAME;+41…", offene Rechnungen vorschlagen. Die Vorschläge MUST nach Übereinstimmung von Telefonnummer, Name des Mitglieds, eines Haushaltsmitglieds oder Erziehungsberechtigten und Betrag (offener Betrag oder Teilbetrag) sortiert sein.

#### Scenario: TWINT mit Telefonnummer
- **WHEN** eine TWINT-Gutschrift über CHF 80 mit Telefonnummer eingeht, die einer Mutter in einem Haushalt mit offener Rechnung gehört
- **THEN** steht diese Rechnung zuoberst in den Vorschlägen und lässt sich mit einem Klick zuordnen

### Requirement: Manuelle Zuordnung
Das System SHALL Zahlungen ohne Zuordnung, Zahlungen auf stornierte Rechnungen und Überzahlungen in einer Liste "zu prüfen" anzeigen. Der Kassier MUST sie einer oder mehreren Rechnungen zuordnen, Zuordnungen lösen oder sie mit Begründung als erledigt markieren können (z. B. Spende).

#### Scenario: Zuordnung rückgängig
- **WHEN** der Kassier eine falsch zugeordnete Zahlung von einer Rechnung löst
- **THEN** ist der Status der Rechnung neu berechnet und die Zahlung wieder in der Liste "zu prüfen"

#### Scenario: Ratenzahlung per TWINT
- **WHEN** der Kassier drei TWINT-Zahlungen über je CHF 200 derselben Rechnung über CHF 600 zuordnet
- **THEN** ist die Rechnung bezahlt

### Requirement: Barzahlung erfassen
Das System SHALL dem Kassier erlauben, eine Zahlung manuell mit Datum, Betrag, Konto oder "bar" und Bemerkung für eine Rechnung zu erfassen.

#### Scenario: Bar am Training bezahlt
- **WHEN** der Kassier für eine offene Rechnung über CHF 200 eine Barzahlung über CHF 200 erfasst
- **THEN** ist die Rechnung bezahlt und die Zahlung als manuell erfasst gekennzeichnet

### Requirement: Offene Posten
Das System SHALL eine Liste aller offenen, teilbezahlten und überfälligen Rechnungen mit offenem Betrag, Tagen seit Fälligkeit und Mahnstufe anzeigen, inklusive Summe des offenen Betrags.

#### Scenario: Summe offener Beiträge
- **WHEN** der Kassier die offenen Posten öffnet
- **THEN** sieht er die Summe aller offenen Beträge und kann nach Lauf und Mahnstufe filtern

### Requirement: Zahlungserinnerungen
Das System SHALL dem Kassier erlauben, für ausgewählte überfällige Rechnungen eine Zahlungserinnerung (Stufe 1) und danach eine Mahnung (Stufe 2) zu versenden. Beide enthalten den offenen Betrag mit unveränderter Referenz als QR-Rechnung. Empfänger mit "nie mahnen" MUST ausgeschlossen werden.

#### Scenario: Erste Erinnerung
- **WHEN** der Kassier für 12 überfällige Rechnungen Erinnerungen versendet
- **THEN** erhalten die Empfänger mit E-Mail eine E-Mail mit PDF über den offenen Betrag, die übrigen kommen ins Sammel-PDF, und die Rechnungen stehen auf Mahnstufe 1 mit Datum

#### Scenario: Bezahlte Rechnung nicht mahnen
- **WHEN** eine Rechnung zwischen Auswahl und Versand bezahlt wurde
- **THEN** wird für diese Rechnung keine Erinnerung versendet
