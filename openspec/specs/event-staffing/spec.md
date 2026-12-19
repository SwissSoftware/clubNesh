# event-staffing Specification

## Purpose

Der Vereinsadmin plant Anlässe mit Schichten in ClubNesh und besetzt sie mit Helfern. Die Helfer tragen sich über einen öffentlichen Link ohne Login selbst ein und wieder aus.

## Requirements

### Requirement: Anlässe verwalten
Der Vereinsadmin SHALL Anlässe seines Vereins mit Titel, Beschreibung, Ort, Beginn, Ende und optionalem Anmeldeschluss anlegen, bearbeiten und löschen können. Das Ende MUST nach dem Beginn liegen. Nur Benutzer mit der Rolle Vereinsadmin im aktiven Verein dürfen Anlässe sehen oder verwalten.

#### Scenario: Anlass anlegen
- **WHEN** der Vereinsadmin einen Anlass mit Titel, Beginn und Ende speichert
- **THEN** erscheint der Anlass mit Status "Entwurf" in der Eventliste des Vereins

#### Scenario: Ende vor Beginn
- **WHEN** der Vereinsadmin einen Anlass speichert, dessen Ende vor dem Beginn liegt
- **THEN** lehnt das System die Eingabe mit einer Fehlermeldung zum Feld Ende ab

#### Scenario: Trainer oder Kassier ohne Zugriff
- **WHEN** ein Benutzer mit Rolle Trainer oder Kassier, aber ohne Rolle Vereinsadmin, die Eventliste abruft
- **THEN** antwortet das System mit "keine Berechtigung", und in der App gibt es für ihn keinen Tab "Events"

#### Scenario: Anlass eines anderen Vereins
- **WHEN** der Vereinsadmin von Verein A die ID eines Anlasses von Verein B aufruft
- **THEN** antwortet das System, als gäbe es den Anlass nicht

### Requirement: Schichten verwalten
Der Vereinsadmin SHALL pro Anlass Schichten mit Aufgabe, Beginn, Ende, benötigter Anzahl Personen (mindestens 1) und optionaler Beschreibung anlegen, bearbeiten und löschen können. Die benötigte Anzahl MUST mindestens so gross sein wie die Zahl der aktuell eingetragenen Personen.

#### Scenario: Schicht hinzufügen
- **WHEN** der Vereinsadmin zum Anlass die Schicht "Bar" von 18:00 bis 21:00 mit 4 Personen hinzufügt
- **THEN** zeigt der Anlass die Schicht mit Besetzung 0/4

#### Scenario: Anzahl unter Besetzung senken
- **WHEN** in einer Schicht 3 Personen eingetragen sind und der Vereinsadmin die benötigte Anzahl auf 2 setzt
- **THEN** lehnt das System die Änderung ab und nennt die aktuelle Besetzung

#### Scenario: Besetzte Schicht löschen
- **WHEN** der Vereinsadmin eine Schicht mit eingetragenen Personen löscht und die Rückfrage bestätigt
- **THEN** wird die Schicht gelöscht, und jede ausgetragene Person erhält eine E-Mail, dass ihr Einsatz entfällt

### Requirement: Status eines Anlasses
Ein Anlass SHALL einen der Status "Entwurf", "Veröffentlicht", "Geschlossen" oder "Abgesagt" haben. Einträge über den öffentlichen Link MUST nur bei "Veröffentlicht" und vor dem Anmeldeschluss möglich sein. Der Vereinsadmin SHALL zwischen den Status wechseln können. Ausgenommen ist "Abgesagt", das endgültig ist.

#### Scenario: Veröffentlichen
- **WHEN** der Vereinsadmin einen Entwurf mit mindestens einer Schicht veröffentlicht
- **THEN** ist der Anlass über seinen öffentlichen Link erreichbar und nimmt Einträge an

#### Scenario: Veröffentlichen ohne Schicht
- **WHEN** der Vereinsadmin einen Anlass ohne Schicht veröffentlichen will
- **THEN** lehnt das System das mit einem Hinweis ab, dass zuerst eine Schicht nötig ist

#### Scenario: Geschlossener Anlass
- **WHEN** jemand den Link eines geschlossenen Anlasses oder eines Anlasses nach dem Anmeldeschluss öffnet
- **THEN** zeigt die Seite den Anlass und die Schichten ohne Formular und mit dem Hinweis, dass keine Einträge mehr möglich sind

#### Scenario: Anlass absagen
- **WHEN** der Vereinsadmin einen Anlass absagt und die Rückfrage bestätigt
- **THEN** erhält jede eingetragene Person eine Absage per E-Mail, und der öffentliche Link zeigt "Abgesagt"

### Requirement: Öffentlicher Link
Jeder Anlass SHALL einen zufälligen, nicht erratbaren Link unter der App-Adresse haben. Die Seite des Links SHALL ohne Login Vereinsname, Vereinslogo (falls vorhanden), Titel, Beschreibung, Ort, Zeiten und die Schichten mit freien Plätzen zeigen. Namen oder Kontaktdaten anderer Helfer MUST NOT erscheinen. Der Vereinsadmin SHALL den Link kopieren und neu erzeugen können. Ein neu erzeugter Link macht den alten ungültig.

#### Scenario: Link öffnen
- **WHEN** jemand den Link eines veröffentlichten Anlasses ohne Login öffnet
- **THEN** sieht er den Anlass, und jede Schicht ist mit "noch X von Y frei" oder "voll" beschriftet

#### Scenario: Entwurf oder unbekannter Link
- **WHEN** jemand den Link eines Entwurfs oder einen unbekannten bzw. ersetzten Link öffnet
- **THEN** zeigt die Seite "Anlass nicht gefunden" und verrät nicht, ob es den Anlass gibt

#### Scenario: Keine Daten anderer Helfer
- **WHEN** jemand die öffentliche Seite oder die öffentliche API eines Anlasses mit Einträgen abruft
- **THEN** enthält die Antwort nur die Anzahl der Einträge pro Schicht und keine Namen, E-Mails oder Telefonnummern

### Requirement: Selbsteintrag in Schichten
Auf der öffentlichen Seite SHALL sich eine Person mit Vorname, Nachname, E-Mail und Telefon, optional einer Bemerkung, in eine oder mehrere Schichten mit freien Plätzen eintragen können. Sie MUST dem Datenschutzhinweis zustimmen. Eine Schicht MUST NOT mehr Einträge annehmen als benötigt, auch bei gleichzeitigen Einträgen. Dieselbe E-Mail MUST NOT zweimal in derselben Schicht stehen.

#### Scenario: Erfolgreicher Eintrag
- **WHEN** eine Person das Formular vollständig ausfüllt, die Schichten "Bar 18–21" und "Abbau 23–24" wählt und absendet
- **THEN** ist sie in beiden Schichten eingetragen, sieht eine Bestätigung auf der Seite und erhält eine Bestätigungs-E-Mail

#### Scenario: Schicht inzwischen voll
- **WHEN** zwei Personen sich gleichzeitig für den letzten freien Platz einer Schicht eintragen
- **THEN** wird genau eine eingetragen. Die andere erhält die Meldung, dass die Schicht voll ist, und es wird keine ihrer gewählten Schichten gespeichert

#### Scenario: Doppelter Eintrag
- **WHEN** sich eine E-Mail-Adresse ein zweites Mal für dieselbe Schicht einträgt
- **THEN** lehnt das System den Eintrag für diese Schicht mit einem Hinweis auf den bestehenden Eintrag ab

#### Scenario: Pflichtfelder und Zustimmung
- **WHEN** Telefon oder E-Mail fehlt, die E-Mail ungültig ist oder die Zustimmung zum Datenschutzhinweis fehlt
- **THEN** wird nichts gespeichert, und die Seite markiert die fehlenden bzw. ungültigen Felder

#### Scenario: Automatisierte Massen-Einträge
- **WHEN** von derselben Adresse in kurzer Zeit sehr viele Einträge kommen oder das versteckte Formularfeld ausgefüllt ist
- **THEN** lehnt das System die Einträge ab, ohne Einträge oder E-Mails zu erzeugen

### Requirement: Bestätigung und Selbstaustrag
Nach einem Eintrag SHALL die Person eine E-Mail mit Anlass, Ort, ihren Schichten mit Zeiten und einem persönlichen Link erhalten. Die Antwortadresse ist die Kontaktadresse des Vereins. Über den persönlichen Link SHALL sie ihre Einträge sehen und sich bis zum Anmeldeschluss aus einzelnen oder allen Schichten austragen können, danach nicht mehr.

#### Scenario: Austragen über den Link
- **WHEN** eine Person vor dem Anmeldeschluss über ihren persönlichen Link die Schicht "Bar" austrägt
- **THEN** wird der Platz wieder frei, und die Seite zeigt ihre übrigen Einträge

#### Scenario: Austragen nach Anmeldeschluss
- **WHEN** eine Person ihren persönlichen Link nach dem Anmeldeschluss öffnet
- **THEN** sieht sie ihre Einträge ohne Austragen-Knopf und mit dem Hinweis, sich beim Verein zu melden

#### Scenario: Ohne Anmeldeschluss
- **WHEN** ein Anlass keinen Anmeldeschluss hat
- **THEN** gilt der Beginn der jeweiligen Schicht als letzter Zeitpunkt für Eintrag und Austrag

### Requirement: Besetzungsübersicht für den Vereinsadmin
Der Vereinsadmin SHALL pro Anlass jede Schicht mit Besetzung (eingetragen/benötigt) und den eingetragenen Personen mit Name, E-Mail, Telefon, Bemerkung und Zeitpunkt des Eintrags sehen. Personen, deren E-Mail einem Mitglied des Vereins entspricht, SHALL das System als Mitglied markieren. In der Eventliste SHALL pro Anlass die Gesamtbesetzung sichtbar sein.

#### Scenario: Unterbesetzte Schicht erkennen
- **WHEN** der Vereinsadmin einen Anlass öffnet, bei dem die Schicht "Kasse" 1/3 besetzt ist
- **THEN** ist die Schicht als unterbesetzt hervorgehoben

#### Scenario: Mitglied erkannt
- **WHEN** sich eine Person mit der E-Mail-Adresse eines Mitglieds einträgt
- **THEN** zeigt die Übersicht den Eintrag mit dem Hinweis "Mitglied" und dem Namen des Mitglieds

### Requirement: Einträge von Hand bearbeiten
Der Vereinsadmin SHALL Personen von Hand in eine Schicht eintragen und Einträge entfernen können. Beim Eintragen von Hand sind Name und E-Mail oder Telefon nötig. Eine Bestätigungs-E-Mail SHALL nur gehen, wenn eine E-Mail erfasst ist und der Admin den Versand wählt. Wird ein Eintrag entfernt, erhält die Person eine Mitteilung per E-Mail, sofern der Admin den Versand nicht abwählt.

#### Scenario: Telefonische Zusage eintragen
- **WHEN** der Vereinsadmin eine Person mit Name und Telefon ohne E-Mail in die Schicht "Aufbau" einträgt
- **THEN** zählt der Eintrag zur Besetzung, und es wird keine E-Mail versendet

#### Scenario: Eintrag entfernen
- **WHEN** der Vereinsadmin einen Eintrag entfernt und den Mailversand bestehen lässt
- **THEN** ist der Platz wieder frei, und die Person erhält eine Mitteilung, dass ihr Einsatz entfällt

### Requirement: Export der Helferliste
Der Vereinsadmin SHALL die Helferliste eines Anlasses als CSV exportieren können (UTF-8 mit BOM, eine Zeile pro Eintrag mit Schicht, Zeiten, Name, E-Mail, Telefon, Bemerkung, Mitglied ja/nein). Anlässe, Schichten und Einträge SHALL Teil des Datenexports des Vereins sein.

#### Scenario: CSV exportieren
- **WHEN** der Vereinsadmin bei einem Anlass mit 12 Einträgen "Exportieren" wählt
- **THEN** erhält er eine CSV-Datei mit Kopfzeile und 12 Datenzeilen, sortiert nach Schichtbeginn und Name

#### Scenario: Datenexport des Vereins
- **WHEN** der Vereinsadmin den Datenexport des Vereins erstellt
- **THEN** enthält die ZIP-Datei die Anlässe, Schichten und die noch nicht gelöschten Einträge

### Requirement: Aufbewahrung der Helferdaten
90 Tage nach dem Ende eines Anlasses SHALL das System Namen, E-Mail, Telefon und Bemerkung aller Einträge dieses Anlasses automatisch löschen. Die Zahl der Einträge pro Schicht bleibt erhalten. Die öffentliche Seite MUST diese Frist im Datenschutzhinweis nennen. Wird ein Verein gelöscht, MUST das System auch seine Anlässe und Einträge löschen.

#### Scenario: Frist abgelaufen
- **WHEN** das Ende eines Anlasses mehr als 90 Tage zurückliegt und der tägliche Löschlauf läuft
- **THEN** enthält der Anlass keine Kontaktdaten mehr, zeigt aber weiterhin die Besetzung pro Schicht, und der persönliche Link der Helfer ist ungültig

#### Scenario: Anlass löschen
- **WHEN** der Vereinsadmin einen Anlass löscht
- **THEN** werden Schichten, Einträge und der öffentliche Link sofort gelöscht

### Requirement: Mehrsprachige und protokollierte Aktionen
Die Oberfläche der Eventverwaltung, die öffentlichen Seiten und die E-Mails SHALL über die Texte der App bzw. des Backends übersetzbar sein, mit Deutsch als Vorlage. Veröffentlichen, Schliessen, Absagen und Löschen eines Anlasses, das Neuerzeugen des Links sowie Einträge und Entfernungen durch den Admin SHALL im Audit-Protokoll des Vereins stehen.

#### Scenario: Absage im Protokoll
- **WHEN** der Vereinsadmin einen Anlass absagt
- **THEN** enthält das Audit-Protokoll einen Eintrag mit Benutzer, Zeitpunkt, Aktion und Anlass
