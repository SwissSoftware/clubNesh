# Spec Delta

## Purpose

Legt fest, wie die Hauptnavigation (Tab-Leiste) von ClubNesh auf verschiedenen Bildschirmgrössen dargestellt wird und wie sie bedienbar bleibt.

## ADDED Requirements

### Requirement: Tab-Leiste auf kleinen Bildschirmen ohne Text
Das System MUST in der Tab-Leiste bei einer Bildschirmbreite unter 768 px nur die Icons ohne Text anzeigen, in der Web-Version und in den Apps für Android und iOS. Ab 768 px MUST neben jedem Icon der Name des Tabs stehen. Ändert sich die Breite, MUST sich die Darstellung ohne Neuladen anpassen.

#### Scenario: Smartphone
- **WHEN** ein Vereinsadmin die App auf einem Bildschirm mit 375 px Breite öffnet
- **THEN** zeigt die Tab-Leiste sechs Icons ohne Text

#### Scenario: Grosser Bildschirm
- **WHEN** ein Vereinsadmin die Web-Version in einem Fenster mit 1280 px Breite öffnet
- **THEN** zeigt die Tab-Leiste zu jedem Icon den Namen, z. B. "Mitglieder"

#### Scenario: Fensterbreite ändert sich
- **WHEN** ein Benutzer das Browserfenster von 1280 px auf 400 px Breite verkleinert
- **THEN** verschwinden die Texte in der Tab-Leiste, ohne dass die Seite neu geladen wird

### Requirement: Tabs ohne Text bleiben erkennbar
Das System MUST auch ohne sichtbaren Text jeden Tab für Screenreader mit seinem Namen in der gewählten Sprache benennen und den aktiven Tab sichtbar hervorheben.

#### Scenario: Screenreader auf dem Smartphone
- **WHEN** ein Benutzer mit Screenreader auf einem Bildschirm mit 375 px Breite den Tab mit dem Personen-Icon ansteuert
- **THEN** liest der Screenreader den Namen "Mitglieder" vor

#### Scenario: Aktiver Tab
- **WHEN** ein Benutzer auf einem Bildschirm mit 375 px Breite den Tab "Finanzen" öffnet
- **THEN** ist dessen Icon petrolfarben auf hellgrünem Grund, und die anderen Icons sind grau
