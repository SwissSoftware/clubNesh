# mail-delivery Specification

## Purpose

Stellt die ausgehenden E-Mails von ClubNesh (Rechnungen, Mahnungen, Einladungen, Passwort-Resets, Datenexporte) zuverlässig zu, auch wenn der E-Mail-Anbieter Tages-, Monats- oder Ratenlimits hat, und macht sichtbar, wann wartende E-Mails versendet werden.

## Requirements

### Requirement: Versandkontingent
Das System SHALL pro Instanz ein konfigurierbares Tageskontingent, Monatskontingent und eine Höchstrate pro Sekunde einhalten. Gezählt werden alle vom Anbieter angenommenen E-Mails aller Vereine im aktuellen Zeitfenster. Ist kein Kontingent konfiguriert, MUST das System ohne Begrenzung versenden.

#### Scenario: Rechnungslauf über dem Tageskontingent
- **GIVEN** ein Tageskontingent von 100, eine Reserve von 10 für vorrangige E-Mails und heute noch keine versendete E-Mail
- **WHEN** der Kassier einen Lauf mit 150 E-Mail-Rechnungen freigibt und versendet
- **THEN** gehen heute 90 Rechnungen per E-Mail raus, die übrigen 60 bleiben "E-Mail in Warteschlange" und werden am nächsten Tag ohne weiteres Zutun versendet

#### Scenario: Monatskontingent erreicht
- **WHEN** das Monatskontingent erreicht ist, das Tageskontingent aber nicht
- **THEN** versendet das System bis zum Beginn des nächsten Monats keine E-Mails mehr und lässt alle wartenden E-Mails in der Warteschlange

#### Scenario: Höchstrate
- **GIVEN** eine Höchstrate von 2 E-Mails pro Sekunde
- **WHEN** 30 E-Mails gleichzeitig fällig sind
- **THEN** übergibt das System in keiner Sekunde mehr als 2 E-Mails an den Anbieter

#### Scenario: Kein Kontingent konfiguriert
- **WHEN** weder Tages- noch Monatskontingent gesetzt sind
- **THEN** versendet das System alle fälligen E-Mails ohne Zurückstellung

### Requirement: Zurückstellen statt Fehlversuch
Eine E-Mail, die wegen erschöpftem Kontingent, eines Kontingent- oder Ratenlimits des Anbieters oder eines vorübergehenden Fehlers (SMTP 4xx, Verbindungsfehler) nicht versendet wird, MUST in der Warteschlange bleiben, ohne einen ihrer Versuche zu verbrauchen. Das System SHALL sie im nächsten möglichen Zeitfenster erneut versenden.

#### Scenario: Anbieter meldet Tageslimit
- **WHEN** der Anbieter eine E-Mail mit einer Kontingent- oder Ratenmeldung ablehnt, bevor das konfigurierte Kontingent erreicht ist
- **THEN** bleibt die E-Mail in der Warteschlange mit unveränderter Anzahl Versuche, und das System versendet bis zum nächsten Tagesfenster keine weiteren E-Mails

#### Scenario: Vorübergehender Fehler
- **WHEN** der SMTP-Server mit einem 4xx-Code antwortet oder nicht erreichbar ist
- **THEN** bleibt die E-Mail in der Warteschlange und wird nach einer Wartezeit erneut versucht, ohne als Fehlversuch zu zählen

### Requirement: Dauerhafte Fehler und Höchstalter
Das System SHALL nur dauerhafte Fehler (z. B. abgelehnte Empfängeradresse) als Fehlversuch zählen und eine E-Mail nach 3 Fehlversuchen als fehlgeschlagen markieren. Eine E-Mail, die 7 Tage nach dem Einreihen noch nicht versendet ist, MUST ebenfalls als fehlgeschlagen markiert werden.

#### Scenario: Unbekannte Adresse
- **WHEN** der Anbieter eine Rechnungs-E-Mail dreimal mit einem dauerhaften Fehler ablehnt
- **THEN** ist die E-Mail fehlgeschlagen und die Rechnung steht auf "Versand fehlgeschlagen" mit der Fehlermeldung

#### Scenario: Zu lange in der Warteschlange
- **WHEN** eine E-Mail wegen dauerhaft erschöpftem Kontingent 7 Tage nach dem Einreihen noch nicht versendet ist
- **THEN** ist sie fehlgeschlagen mit der Meldung, dass das Versandkontingent nicht ausreichte, und die Rechnung lässt sich erneut versenden oder ins Sammel-PDF übernehmen

### Requirement: Vorrang wichtiger E-Mails
Das System SHALL Einladungen, Passwort-Resets und Datenexport-Links vor Rechnungen und Mahnungen versenden und einen konfigurierbaren Teil des Tageskontingents für sie reservieren. Rechnungen und Mahnungen MUST die Reserve nicht verbrauchen.

#### Scenario: Passwort-Reset während eines grossen Laufs
- **GIVEN** ein Tageskontingent von 100 mit Reserve 10, und Rechnungen haben heute bereits 90 E-Mails verbraucht
- **WHEN** ein Benutzer sein Passwort zurücksetzen lässt
- **THEN** erhält er die Reset-E-Mail sofort, während die wartenden Rechnungen erst am nächsten Tag versendet werden

### Requirement: Versandprognose vor dem Versand
Vor "Freigeben und versenden" eines Rechnungslaufs und vor dem Versand von Mahnungen SHALL die App anzeigen, wie viele der E-Mails heute voraussichtlich versendet werden und an welchem Tag die letzte voraussichtlich versendet wird, wenn das Kontingent nicht für alle reicht.

#### Scenario: Hinweis im Bestätigungsdialog
- **GIVEN** heute sind noch 90 E-Mails für Rechnungen und Mahnungen möglich
- **WHEN** der Kassier "Freigeben und versenden" für einen Lauf mit 150 E-Mail-Empfängern öffnet
- **THEN** zeigt der Dialog, dass heute 90 E-Mails und die restlichen 60 voraussichtlich morgen versendet werden, und der Kassier kann trotzdem bestätigen

#### Scenario: Kontingent reicht
- **WHEN** das Kontingent für alle E-Mails des Laufs reicht oder kein Kontingent konfiguriert ist
- **THEN** zeigt der Dialog keinen Hinweis zum Kontingent

### Requirement: Voraussichtlicher Versandtag wartender Rechnungen
Eine Rechnung, deren E-Mail auf ein späteres Zeitfenster wartet, SHALL weiterhin den Versandstatus "E-Mail in Warteschlange" haben und zusätzlich den voraussichtlichen Versandtag anzeigen.

#### Scenario: Rechnung wartet auf morgen
- **WHEN** der Kassier eine Rechnung öffnet, deren E-Mail wegen des Tageskontingents zurückgestellt ist
- **THEN** sieht er "E-Mail in Warteschlange" mit dem Hinweis "voraussichtlich am" und dem Datum des nächsten Tages
