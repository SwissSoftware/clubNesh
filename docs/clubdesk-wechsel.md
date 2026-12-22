# Wechsel von Clubdesk

Diese Anleitung beschreibt, wie ein Verein offene Rechnungen aus Clubdesk in ClubNesh übernimmt und danach nur noch mit
ClubNesh arbeitet (Change `import-clubdesk-invoices`, Spec `invoice-import`). Die Reihenfolge ist wichtig: Erst wenn die
Mitglieder in ClubNesh sind, lassen sich die Rechnungen den Mitgliedern zuordnen, und erst nach dem letzten
Zahlungsabgleich in Clubdesk stimmen die offenen Beträge.

## Reihenfolge

### 1. Mitglieder importieren

Den Mitgliederexport aus Clubdesk unter **Mitglieder → Import** einlesen (falls noch nicht geschehen). ClubNesh übernimmt
die Clubdesk-ID (`[Id]`) als externe ID. Über diese ID werden die Rechnungen später den Mitgliedern zugeordnet.
Rechnungen an Personen, die nicht im Mitgliederexport sind (ehemalige Mitglieder, Sponsoren), werden trotzdem
importiert und als «ohne Mitglied» gekennzeichnet.

### 2. Zahlungskonto prüfen

Unter **Verein → Zahlungskonten** muss das Konto erfasst sein, auf das die Clubdesk-Rechnungen lauten (erfassen kann es nur der Vereinsadmin): dieselbe
QR-IBAN wie in Clubdesk und das Referenz-Präfix der Bank. Clubdesk-Rechnungen haben QR-Referenzen (27 Ziffern). Sie
lassen sich nur mit einem Konto mit QR-IBAN importieren.

### 3. Letzter Zahlungsabgleich in Clubdesk

In Clubdesk alle Zahlungseingänge bis heute einlesen und abgleichen. Danach in Clubdesk **keine Zahlungen mehr
erfassen**. Sonst gilt eine Rechnung in einem System als bezahlt und im anderen als offen.

### 4. Rechnungsexport in Clubdesk erstellen

In Clubdesk die Rechnungsliste öffnen und als CSV exportieren:

- **Filter:** mindestens alle offenen Rechnungen (Status «Gestellt» und «Teilweise bezahlt»). Bezahlte und stornierte
  Rechnungen dürfen im Export sein; sie werden als bezahlt bzw. storniert übernommen. Entwürfe werden übersprungen.
- **Spalten:** der vollständige Rechnungsexport mit allen 58 Spalten. ClubNesh braucht mindestens `Nummer`,
  `Rechnungsdatum`, `Fällig am`, `Betreff`, `Betrag`, `Status`, `Offener Betrag` und `Referenznummer`, für die
  Zuordnung zu Mitgliedern `[Id]` und für den Empfänger `Nachname`, `Vorname`, `Firma`, `Adresse`, `PLZ`, `Ort`,
  `Land`, `E-Mail`, `Anrede` und `Versandart`.
- Codierung (UTF-8 oder Windows-1252) und Trennzeichen (`,` oder `;`) erkennt ClubNesh selbst.

Zum Vergleich in Clubdesk die **Anzahl offener Rechnungen und die Summe der offenen Beträge** notieren.

### 5. Rechnungen in ClubNesh importieren

Unter **Finanzen → Rechnungen → «Aus Clubdesk importieren»** (nur Vereinsadmin und Kassier):

1. Zahlungskonto wählen (das Standardkonto für Rechnungen ist vorausgewählt).
2. Datei wählen und «Vorschau anzeigen». Noch wird nichts gespeichert.
3. Die Vorschau prüfen:
   - **Neu** und **Summe offen** mit den Zahlen aus Clubdesk vergleichen (Schritt 4).
   - **Fehlerhaft** (z. B. falsche Prüfziffer, ungültiges Datum) und **Konflikt** (Rechnungsnr oder Referenz in
     ClubNesh schon vergeben) werden nicht importiert. Den Grund zeigt die Tabelle.
   - **Übersprungen**: Entwürfe und unbekannte Status, z. B. «Status nicht übernommen: Entwurf».
   - **Ohne Mitglied**: Rechnungen, deren Clubdesk-ID zu keinem Mitglied passt.
4. «Importieren» bestätigen.

Ergebnis:

- Die Rechnungen sind freigegebene ClubNesh-Rechnungen mit Clubdesk-Nummer, Rechnungsdatum, Fälligkeit, Titel, Betrag
  und QR-Referenz. Sie tragen das Kennzeichen «aus Clubdesk».
- Was in Clubdesk schon bezahlt war (`Betrag` minus `Offener Betrag`), steht als «Zahlung aus Clubdesk» bei der
  Rechnung. Diese Zahlungen erscheinen nicht unter «zu prüfen» und in der Zahlungsliste nur mit dem Filter «Aus
  Clubdesk».
- Die nächste Rechnungsnr von ClubNesh liegt über der höchsten importierten Nummer.
- Zahlungen, die schon vorher mit einer Clubdesk-Referenz eingegangen sind und unter «zu prüfen» standen, werden jetzt
  zugeordnet.
- Importierte Rechnungen werden nicht erneut versendet. Zahlungserinnerungen, Storno, manuelle Zuordnung und PDF sind
  möglich.

Derselbe Export lässt sich gefahrlos ein zweites Mal hochladen: Bereits importierte Rechnungen erscheinen als
«Bereits importiert», es entstehen keine Duplikate.

### 6. Ab jetzt nur noch ClubNesh

Kontoauszüge (camt.053/054, Bank-CSV) nur noch in ClubNesh importieren. Zahlungen mit der Referenz einer importierten
Rechnung werden automatisch zugeordnet. Nur Referenzen, zu denen es in ClubNesh keine Rechnung gibt, erscheinen unter
«zu prüfen» mit dem Grund «Referenz unbekannt». Den Rechnungsteil von Clubdesk nicht mehr verwenden.

## Rückgängig machen

Unter **Finanzen → Rechnungen → «Aus Clubdesk importieren» → Importprotokoll** lässt sich ein Import rückgängig machen,
z. B. wenn das falsche Konto gewählt wurde. Dabei werden die Rechnungen und die «Zahlungen aus Clubdesk» dieses Imports
entfernt. Danach kann die Datei neu importiert werden. Die Rechnungsnummern werden nicht zurückgesetzt.

Nicht mehr möglich ist das, sobald einer importierten Rechnung eine Bank- oder Barzahlung zugeordnet oder eine
Zahlungserinnerung versendet wurde. ClubNesh nennt dann die betroffenen Rechnungen.

## Datenschutz

Der Export enthält Personendaten. ClubNesh speichert die hochgeladene Datei nur bis zur Bestätigung oder zum Verwerfen,
höchstens 24 Stunden. Danach bleiben nur die importierten Rechnungen und das Importprotokoll (Datei, Benutzer,
Zeitpunkt, Anzahlen).

## Offene Punkte

Die Clubdesk-Schreibweisen für «Bezahlt», «Storniert» und die Werte von `Mahnstatus` sind noch nicht mit einem echten
Export bestätigt. Unbekannte Status werden übersprungen und in der Vorschau angezeigt. Ein nicht leerer `Mahnstatus`
wird als Mahnstufe 1 übernommen, oder als 2, wenn er die Ziffer 2 enthält.
