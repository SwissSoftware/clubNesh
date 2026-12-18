# Spec Delta

## Purpose

Führt die Mitglieder eines Vereins an einem Ort, inklusive Erziehungsberechtigten, Haushalten und Zusatzfeldern. Das ist die gemeinsame Grundlage für Gruppen, Anwesenheit und Beitragsrechnungen und ersetzt die Mitgliederliste in Clubdesk.

## ADDED Requirements

### Requirement: Mitglied erfassen und bearbeiten
Das System SHALL dem Vereinsadmin erlauben, Mitglieder mit Anrede, Vorname, Nachname, Firma, Adresse, Adresszusatz, PLZ, Ort, Land, Telefon (privat, mobil, geschäftlich), E-Mail, alternativer E-Mail, Geschlecht, Geburtsdatum, Eintritt, Austritt und Bemerkungen zu pflegen. Nachname oder Firma MUST angegeben sein.

#### Scenario: Weder Name noch Firma
- **WHEN** der Vereinsadmin ein Mitglied ohne Nachname und ohne Firma speichert
- **THEN** lehnt das System das Speichern ab und markiert beide Felder

#### Scenario: Sponsor als Firma
- **WHEN** der Vereinsadmin ein Mitglied nur mit Firma "Gasthof Muster" und Adresse erfasst
- **THEN** wird das Mitglied gespeichert und in Listen unter dem Firmennamen angezeigt

#### Scenario: Mitgliedernummer
- **WHEN** ein neues Mitglied gespeichert wird
- **THEN** vergibt das System eine im Verein eindeutige, fortlaufende Mitgliedernummer

### Requirement: Rechnungsrelevante Angaben
Das System SHALL pro Mitglied die Versandart (E-Mail oder Post) und das Merkmal "nie mahnen" speichern.

#### Scenario: Nie mahnen
- **WHEN** ein Mitglied das Merkmal "nie mahnen" hat
- **THEN** wird es bei Zahlungserinnerungen nie ausgewählt

### Requirement: Zusatzfelder
Das System SHALL dem Vereinsadmin erlauben, vereinseigene Zusatzfelder (Text, Zahl, Datum oder Auswahl) zu definieren, z. B. "Schuhgrösse". Diese Felder MUST pro Mitglied erfassbar, filterbar und im Export enthalten sein.

#### Scenario: Schuhgrösse für Trachten
- **WHEN** der Vereinsadmin das Zusatzfeld "Schuhgrösse" (Zahl) anlegt und bei einem Mitglied 38 einträgt
- **THEN** zeigt die Mitgliederliste mit Filter "Schuhgrösse = 38" dieses Mitglied, und der CSV-Export enthält eine Spalte "Schuhgrösse"

### Requirement: Erziehungsberechtigte
Das System SHALL zu einem Mitglied einen oder zwei Erziehungsberechtigte mit Beziehung (z. B. Mutter, Vater), Name, E-Mail, Telefon und Adresse erfassen lassen. Ist ein Erziehungsberechtigter selbst Mitglied, MUST er mit diesem Mitglied verknüpft werden können statt doppelt erfasst.

#### Scenario: Mutter ist selbst Mitglied
- **WHEN** der Vereinsadmin bei einem Kind die Mutter aus der Mitgliederliste auswählt
- **THEN** zeigt das Kind die aktuellen Kontaktdaten der Mutter, ohne dass sie doppelt gespeichert sind

### Requirement: Haushalte automatisch erkennen
Das System SHALL Mitglieder mit gleicher Adresse (Strasse normalisiert, PLZ) und gleichem Nachnamen automatisch zu einem Haushalt zusammenfassen. Mitglieder mit gleicher Adresse, aber anderem Nachnamen, MUST als Vorschlag zur Bestätigung angezeigt werden statt automatisch zusammengefasst.

#### Scenario: Familie mit gleichem Nachnamen
- **WHEN** zwei Erwachsene und ein Kind mit Nachname "Muster" an der "Hauptstr. 5, 4500 Solothurn" bzw. "Hauptstrasse 5, 4500 Solothurn" erfasst sind
- **THEN** bilden sie automatisch einen Haushalt

#### Scenario: Gleiche Adresse, anderer Nachname
- **WHEN** an derselben Adresse Mitglieder mit den Nachnamen "Muster" und "Beispiel" wohnen
- **THEN** erscheint ein Vorschlag "Haushalt prüfen", und erst nach Bestätigung werden sie zusammengefasst

#### Scenario: Umzug
- **WHEN** ein Mitglied eines Haushalts eine neue Adresse erhält
- **THEN** wird es aus dem Haushalt gelöst, und der Vereinsadmin sieht einen Hinweis in der Haushaltsübersicht

### Requirement: Haushalte manuell pflegen
Das System SHALL dem Vereinsadmin erlauben, Mitglieder einem Haushalt hinzuzufügen, sie daraus zu lösen und den Rechnungsempfänger des Haushalts festzulegen. Manuelle Entscheidungen MUST bei späteren automatischen Erkennungen erhalten bleiben.

#### Scenario: Manuelle Trennung bleibt bestehen
- **WHEN** der Vereinsadmin zwei automatisch zusammengefasste Mitglieder trennt und danach ein Import läuft
- **THEN** fasst das System die beiden nicht erneut zusammen

### Requirement: Mitgliedschaftsstatus
Das System SHALL die Status aktiv, passiv und ausgetreten unterstützen. Beim Austritt MUST ein Austrittsdatum erfasst werden. Ausgetretene Mitglieder MUST in Standardlisten ausgeblendet sein und dürfen keinen Gruppen und Rechnungsläufen mehr zugeordnet werden.

#### Scenario: Austritt erfassen
- **WHEN** der Vereinsadmin ein Mitglied mit Austrittsdatum 31.12. auf ausgetreten setzt
- **THEN** wird das Mitglied ab dem 1.1. aus allen Gruppen entfernt und erscheint nicht mehr in der Standardliste

### Requirement: Mitglieder suchen und filtern
Das System SHALL die Mitgliederliste nach Name, Firma, Mitgliedernummer, Status, Gruppe, Funktion, Jahrgang, Haushalt und Zusatzfeldern durchsuchbar und filterbar machen.

#### Scenario: Suche nach Name
- **WHEN** der Vereinsadmin "mül" eingibt
- **THEN** zeigt die Liste alle Mitglieder, deren Vor- oder Nachname "mül" enthält, unabhängig von Gross-/Kleinschreibung

### Requirement: CSV-Import mit Vorschau
Das System SHALL Mitglieder aus einer CSV-Datei importieren (UTF-8 oder Windows-1252, Trennzeichen `,` oder `;`). Vor dem Schreiben MUST eine Vorschau mit neuen, geänderten und fehlerhaften Zeilen sowie möglichen Duplikaten (gleicher Name und gleiches Geburtsdatum) angezeigt werden.

#### Scenario: Import mit Fehlern
- **WHEN** der Vereinsadmin eine CSV mit 147 Zeilen hochlädt, von denen eine weder Nachname noch Firma hat
- **THEN** zeigt die Vorschau 146 importierbare Zeilen und einen Fehler mit Zeilennummer und Grund

#### Scenario: Import bestätigen
- **WHEN** der Vereinsadmin den Import nach der Vorschau bestätigt
- **THEN** werden nur die gültigen Zeilen übernommen, und das Ergebnis wird im Protokoll festgehalten

### Requirement: Clubdesk-Format importieren
Das System SHALL den Mitgliederexport von Clubdesk ohne manuelles Mapping importieren. Dabei MUST es die Spalte `[Gruppen]` mit Funktionen in Klammern in Gruppen und Funktionen übernehmen und `Status` (Aktiv-/Passivmitglied) zuordnen. Zeilen der Form "Schlüssel: Wert" in den Bemerkungen MUST es nach einer einstellbaren Zuordnung auf Zusatzfelder oder Erziehungsberechtigte verteilen.

#### Scenario: Gruppen mit Funktion
- **WHEN** eine Zeile `[Gruppen]` = "Vorstand (Präsident(in)), 1. Ansambl (Umetnicki Rukovodilac), Rekreativni Ansambl" enthält
- **THEN** ist das Mitglied in den Gruppen Vorstand mit Funktion "Präsident(in)", 1. Ansambl mit Funktion "Umetnicki Rukovodilac" und Rekreativni Ansambl ohne Funktion; fehlende Gruppen werden angelegt

#### Scenario: Bemerkungen aufteilen
- **WHEN** die Bemerkung "Mama: Ana Muster" lautet, der Schlüssel "Mama" auf Erziehungsberechtigte (Mutter) zugeordnet ist und "Schuhgrösse" auf das Zusatzfeld
- **THEN** erhält das Mitglied eine Erziehungsberechtigte "Ana Muster" (Mutter), und unbekannte Schlüssel bleiben in den Bemerkungen

#### Scenario: Wiederholter Import aktualisiert
- **WHEN** derselbe Clubdesk-Export mit geänderten Telefonnummern erneut importiert wird
- **THEN** erkennt das System die Mitglieder an der Clubdesk-ID, zeigt sie in der Vorschau als "geändert" und legt keine Duplikate an

### Requirement: Mitglieder exportieren
Das System SHALL die gefilterte Mitgliederliste als CSV mit allen Stammdaten, Zusatzfeldern, Gruppen samt Funktionen (Clubdesk-Schreibweise), Haushalt und Mitgliedernummer exportieren. Ein unveränderter Export MUST sich ohne Mapping und ohne Änderungen wieder importieren lassen.

#### Scenario: Export einer Gruppe
- **WHEN** der Vereinsadmin nach Gruppe "Deciji Ansambl" filtert und exportiert
- **THEN** enthält die CSV-Datei genau die Mitglieder dieser Gruppe

#### Scenario: Rundreise
- **WHEN** der Vereinsadmin alle Mitglieder exportiert und dieselbe Datei sofort wieder importiert
- **THEN** zeigt die Vorschau 0 neue, 0 geänderte und 0 fehlerhafte Zeilen

### Requirement: Mitglied löschen
Das System SHALL dem Vereinsadmin erlauben, ein Mitglied endgültig zu löschen. Hat das Mitglied Rechnungen, MUST das System stattdessen die Personendaten anonymisieren und die Rechnungsbeträge erhalten.

#### Scenario: Mitglied mit Rechnungen löschen
- **WHEN** der Vereinsadmin ein Mitglied mit bezahlten Rechnungen löscht
- **THEN** sind Name, Adresse und Kontaktdaten entfernt, und die Rechnungen bleiben mit Betrag und Status erhalten
