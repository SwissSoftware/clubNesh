# invoice-import Specification

## Purpose

Übernimmt bereits gestellte Rechnungen aus einem Fremdsystem (zuerst Clubdesk) in ClubNesh, damit ein Verein beim Wechsel offene Posten und eingehende Zahlungen ohne Parallelbetrieb in ClubNesh weiterführen kann.

## Requirements

### Requirement: Clubdesk-Rechnungsexport einlesen
Das System SHALL dem Vereinsadmin und dem Kassier erlauben, den Rechnungsexport von Clubdesk als CSV hochzuladen. Codierung (UTF-8 mit oder ohne BOM, Windows-1252) und Trennzeichen (`,` oder `;`) MUST automatisch erkannt werden. Die zweimal vorkommende Spalte `Status` MUST nach ihrer Position gelesen werden: die erste ist der Rechnungsstatus, die zweite der Mitgliederstatus.

#### Scenario: Gültige Datei
- **WHEN** der Kassier einen Clubdesk-Rechnungsexport mit 89 Rechnungen hochlädt
- **THEN** zeigt das System eine Vorschau mit 89 Zeilen, ohne Daten zu speichern

#### Scenario: Pflichtspalten fehlen
- **WHEN** die Datei die Spalte `Referenznummer` oder `Nummer` nicht enthält
- **THEN** lehnt das System die Datei ab und nennt die fehlenden Spalten

#### Scenario: Mitgliederexport statt Rechnungsexport
- **WHEN** der Kassier versehentlich den Clubdesk-Mitgliederexport hochlädt
- **THEN** meldet das System, dass es sich nicht um einen Rechnungsexport handelt

### Requirement: Werte der Rechnungszeile übernehmen
Das System SHALL pro Zeile Rechnungsnr (`Nummer`), Rechnungsdatum, Fälligkeit (`Fällig am`), Titel (`Betreff`), Betrag und Zahlungsreferenz (`Referenznummer`) übernehmen. Datumswerte MUST im Format `TT.MM.JJJJ` gelesen werden, Beträge mit `.` als Dezimal- und `'` als Tausendertrennzeichen. Die Rechnung MUST eine Position mit dem Titel als Beschreibung und dem Betrag erhalten.

#### Scenario: Trainerbekleidung
- **WHEN** eine Zeile die Nummer 1200, den Betreff "Trainerjacke", den Betrag "85.00" und die Fälligkeit "30.06.2026" enthält
- **THEN** entsteht die Rechnung 1200 "Trainerjacke" mit einer Position über CHF 85.00, fällig am 30.06.2026

#### Scenario: Betrag mit Tausendertrennzeichen
- **WHEN** eine Zeile den Betrag "1'600.00" enthält
- **THEN** beträgt die Rechnung CHF 1600.00

#### Scenario: Ungültige Zeile
- **WHEN** eine Zeile kein gültiges Datum, keinen Betrag oder keine Nummer enthält
- **THEN** markiert die Vorschau die Zeile als fehlerhaft mit Grund, und die Zeile wird nicht importiert

### Requirement: Rechnungsstatus übernehmen
Das System SHALL den Clubdesk-Status in einen ClubNesh-Status übersetzen: "Gestellt" und "Teilweise bezahlt" ergeben eine freigegebene Rechnung, "Bezahlt" eine freigegebene und vollständig bezahlte Rechnung, "Storniert" eine stornierte Rechnung mit Grund "Storniert in Clubdesk". Entwürfe und unbekannte Status MUST übersprungen und in der Vorschau gemeldet werden.

#### Scenario: Offene Rechnung
- **WHEN** eine Zeile den Status "Gestellt" und einen offenen Betrag gleich dem Betrag hat
- **THEN** ist die Rechnung nach dem Import offen und erscheint in den offenen Posten

#### Scenario: Unbekannter Status
- **WHEN** eine Zeile den Status "Entwurf" hat
- **THEN** wird sie nicht importiert, und die Vorschau zeigt "Status nicht übernommen: Entwurf"

### Requirement: Bereits bezahlten Betrag übernehmen
Das System SHALL für jede importierte Rechnung, deren `Offener Betrag` kleiner als der `Betrag` ist, eine Übernahmezahlung "Zahlung aus Clubdesk" über die Differenz erfassen und der Rechnung zuordnen. Ein leerer offener Betrag MUST bei Status "Bezahlt" als 0 und sonst als voller Betrag gelten. Übernahmezahlungen MUST NOT in der Liste "zu prüfen" erscheinen.

#### Scenario: Teilweise bezahlt
- **WHEN** eine Zeile den Status "Teilweise bezahlt", den Betrag "200.00" und den offenen Betrag "120.00" hat
- **THEN** ist die Rechnung teilbezahlt mit offenem Betrag CHF 120.00, und eine Zahlung aus Clubdesk über CHF 80.00 ist ihr zugeordnet

#### Scenario: Bezahlt
- **WHEN** eine Zeile den Status "Bezahlt" und keinen offenen Betrag hat
- **THEN** ist die Rechnung bezahlt und erscheint nicht in den offenen Posten

### Requirement: Rechnung dem Mitglied zuordnen
Das System SHALL eine Rechnung dem Mitglied zuordnen, dessen externe ID der Clubdesk-ID (`[Id]`) der Zeile entspricht. Empfängername und Adresse MUST aus der Zeile als Snapshot übernommen werden: `Firma` oder sonst `Nachname Vorname` bzw. `Empfänger`, dazu Anrede, Adresse, PLZ, Ort, Land und E-Mail. Ohne passendes Mitglied MUST die Rechnung trotzdem importiert und als "ohne Mitglied" gekennzeichnet werden.

#### Scenario: Mitglied vorhanden
- **WHEN** das Mitglied mit der Clubdesk-ID 1000123 aus dem Mitgliederimport existiert und eine Rechnung diese ID trägt
- **THEN** erscheint die Rechnung beim Mitglied, und das Mitglied gilt für diesen Titel als verrechnet

#### Scenario: Ehemaliges Mitglied
- **WHEN** eine Rechnung eine Clubdesk-ID trägt, zu der es in ClubNesh kein Mitglied gibt
- **THEN** wird die Rechnung mit dem Empfänger aus der Zeile importiert und in Vorschau und Rechnungsübersicht als "ohne Mitglied" gekennzeichnet

#### Scenario: Sponsor
- **WHEN** eine Zeile eine Firma und keinen Vornamen enthält
- **THEN** lautet der Empfänger der Rechnung auf die Firma

### Requirement: Zahlungskonto der importierten Rechnungen
Das System SHALL den Importierenden ein Zahlungskonto des Vereins wählen lassen, standardmässig das Standardkonto für Rechnungen. Kontodaten und Kontoinhaber MUST als Snapshot in die importierten Rechnungen übernommen werden. Ist eine Referenz eine QR-Referenz (27 Ziffern), MUST das gewählte Konto eine QR-IBAN haben, und die Prüfziffer der Referenz MUST gültig sein.

#### Scenario: Konto ohne QR-IBAN
- **WHEN** der Kassier ein Konto mit normaler IBAN wählt und die Datei QR-Referenzen enthält
- **THEN** lehnt das System den Import ab und verlangt ein Konto mit QR-IBAN

#### Scenario: Falsche Prüfziffer
- **WHEN** eine Zeile eine 27-stellige Referenz mit falscher Prüfziffer enthält
- **THEN** markiert die Vorschau die Zeile als fehlerhaft, und sie wird nicht importiert

### Requirement: Vorschau vor dem Import
Das System SHALL vor dem Schreiben eine Vorschau mit der Anzahl neuer, bereits importierter, übersprungener und fehlerhafter Zeilen, der Anzahl Rechnungen ohne Mitglied sowie der Summe der offenen Beträge anzeigen. Erst nach Bestätigung MUST das System die Rechnungen in einer Transaktion anlegen.

#### Scenario: Bestätigen
- **WHEN** der Kassier die Vorschau mit 89 neuen Rechnungen und einer Summe offener Beträge bestätigt
- **THEN** sind genau diese 89 Rechnungen angelegt, und die Summe in den offenen Posten steigt um die angezeigte Summe

#### Scenario: Abbrechen
- **WHEN** der Kassier die Vorschau verwirft
- **THEN** ist keine Rechnung angelegt

### Requirement: Duplikate und Konflikte verhindern
Das System SHALL eine Zeile als "bereits importiert" überspringen, wenn eine Rechnung mit derselben Nummer und derselben Referenz bereits existiert. Existiert die Nummer oder die Referenz bereits bei einer anderen Rechnung, MUST die Zeile als Konflikt gemeldet und nicht importiert werden.

#### Scenario: Gleiche Datei zweimal
- **WHEN** der Kassier denselben Export ein zweites Mal importiert
- **THEN** zeigt die Vorschau alle Zeilen als "bereits importiert", und es entstehen keine neuen Rechnungen oder Zahlungen

#### Scenario: Nummer schon von ClubNesh vergeben
- **WHEN** eine Zeile die Nummer 1100 trägt und ClubNesh die Nummer 1100 bereits für eine eigene Rechnung vergeben hat
- **THEN** meldet die Vorschau einen Konflikt für diese Zeile, und sie wird nicht importiert

### Requirement: Nummernkreis nach dem Import
Das System SHALL nach dem Import die nächste Rechnungsnr auf mindestens die höchste importierte Nummer plus 1 setzen. Eine bereits höhere nächste Nummer MUST unverändert bleiben. Der Nummernkreis MUST danach keine importierte Nummer mehr vergeben.

#### Scenario: Nummern fortführen
- **WHEN** die höchste importierte Nummer 1281 ist und die nächste Nummer auf 1100 steht
- **THEN** steht die nächste Nummer nach dem Import auf 1282

#### Scenario: Nächste Nummer schon höher
- **WHEN** die höchste importierte Nummer 1281 ist und die nächste Nummer auf 1300 steht
- **THEN** bleibt die nächste Nummer 1300

### Requirement: Zahlungen auf importierte Rechnungen
Das System SHALL eingehende Zahlungen mit der Referenz einer importierten Rechnung automatisch dieser Rechnung zuordnen, genauso wie bei in ClubNesh erstellten Rechnungen. Nur Referenzen, zu denen es in ClubNesh keine Rechnung gibt, MUST in die Liste "zu prüfen" gehen.

#### Scenario: Zahlung nach dem Wechsel
- **WHEN** nach dem Import eine camt-Gutschrift über CHF 200 mit der Clubdesk-Referenz einer offenen importierten Rechnung über CHF 200 importiert wird
- **THEN** ist die importierte Rechnung bezahlt, und die Zahlung erscheint nicht unter "zu prüfen"

#### Scenario: Nicht importierte Clubdesk-Referenz
- **WHEN** eine Zahlung mit einer Clubdesk-Referenz eingeht, deren Rechnung nicht importiert wurde
- **THEN** erscheint die Zahlung unter "zu prüfen" mit dem Grund "Referenz unbekannt"

### Requirement: Importierte Rechnungen weiterverarbeiten
Das System SHALL importierte Rechnungen wie eigene freigegebene Rechnungen behandeln: Sie erscheinen in Rechnungsübersicht, offenen Posten und Zahlungserinnerungen, können storniert, manuell zugeordnet und als PDF mit QR-Zahlteil erzeugt werden. Sie MUST als "aus Clubdesk" gekennzeichnet sein und MUST NOT erneut versendet werden, ausser als Zahlungserinnerung.

#### Scenario: Erinnerung für Clubdesk-Rechnung
- **WHEN** eine importierte Rechnung überfällig ist und der Kassier Zahlungserinnerungen erstellt
- **THEN** ist die importierte Rechnung mit ihrer Clubdesk-Nummer und -Referenz in den Erinnerungen enthalten

#### Scenario: PDF einer importierten Rechnung
- **WHEN** der Kassier das PDF einer importierten Rechnung öffnet
- **THEN** enthält der Zahlteil die Clubdesk-Referenz und den importierten Betrag, und die Rechnungsnr ist die Clubdesk-Nummer

### Requirement: Rechnungsimport rückgängig machen
Das System SHALL jeden Rechnungsimport mit Datei, Benutzer, Zeitpunkt und Anzahlen protokollieren. Ein Import MUST rückgängig gemacht werden können, solange keiner seiner Rechnungen eine andere Zahlung als die Übernahmezahlungen zugeordnet ist und keine Erinnerung dafür versendet wurde. Das Rückgängigmachen MUST die Rechnungen und Übernahmezahlungen des Imports entfernen.

#### Scenario: Falsches Konto gewählt
- **WHEN** der Kassier einen Import ohne weitere Zahlungen rückgängig macht
- **THEN** sind alle Rechnungen und Übernahmezahlungen dieses Imports entfernt, und die Datei kann neu importiert werden

#### Scenario: Zahlung schon zugeordnet
- **WHEN** einer importierten Rechnung bereits eine Bankzahlung zugeordnet ist
- **THEN** lehnt das System das Rückgängigmachen ab und nennt die betroffenen Rechnungen

### Requirement: Berechtigung und Datentrennung
Das System SHALL den Rechnungsimport nur Vereinsadmins und Kassieren erlauben. Importierte Rechnungen, Zahlungen und Protokolle MUST dem Verein des Importierenden gehören, und die Zuordnung zu Mitgliedern MUST nur Mitglieder dieses Vereins berücksichtigen.

#### Scenario: Trainer ohne Berechtigung
- **WHEN** ein Trainer den Rechnungsimport aufruft
- **THEN** verweigert das System den Zugriff

#### Scenario: Gleiche Clubdesk-ID in anderem Verein
- **WHEN** ein anderer Verein ein Mitglied mit derselben Clubdesk-ID hat
- **THEN** wird die Rechnung nicht diesem Mitglied zugeordnet
